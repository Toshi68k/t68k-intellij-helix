// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.editor.ex.EditorSettingsExternalizable
import com.intellij.openapi.editor.ex.util.EditorUtil
import com.intellij.openapi.editor.markup.CustomHighlighterRenderer
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.util.Key
import com.intellij.ui.JBColor
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.settings.HelixCursorShape
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.Color
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Timer

/**
 * Renders a Helix-style block cursor on the last character inside exclusive forward selections
 * (`selectionEnd - 1`) without altering IntelliJ's logical caret offset (`selectionEnd`).
 */
object HelixExclusiveBlockCursorHighlighter {

    private data class CursorTarget(val blockOffset: Int, val isPrimary: Boolean)

    private data class HighlightEntry(
        val highlighter: RangeHighlighter,
        val targets: List<CursorTarget>,
        val mode: HelixMode,
        val shape: HelixCursorShape,
        val cursorTint: Boolean,
    )

    private data class BlinkState(var visible: Boolean = true, val timer: Timer)

    private val HIGHLIGHT_KEY = Key.create<HighlightEntry>("HelixExclusiveBlockCursorHighlighter")
    private val BLINK_KEY = Key.create<BlinkState>("HelixExclusiveBlockCursorBlinkState")
    private const val MIN_BLOCK_WIDTH_FALLBACK = 6
    private const val MIN_BLINK_PERIOD_MS = 100
    private const val DEFAULT_BLINK_PERIOD_MS = 500

    fun isExclusiveForwardSelection(caret: Caret): Boolean = caret.hasSelection() &&
        caret.selectionEnd > caret.selectionStart &&
        caret.offset == caret.selectionEnd

    fun shouldUseOverlay(editor: Editor, mode: HelixMode): Boolean {
        if (!HelixSettings.instance.alignBlockCursorOnSelection) return false
        if (mode == HelixMode.INSERT) return false
        if (!HelixEditorEligibility.isActive(editor)) return false
        return isCellCursorShape(cursorShapeFor(mode))
    }

    private fun cursorShapeFor(mode: HelixMode): HelixCursorShape = when (mode) {
        HelixMode.NORMAL -> HelixEffectiveSettings.cursorShapeNormal
        HelixMode.SELECT -> HelixEffectiveSettings.cursorShapeSelect
        HelixMode.INSERT -> HelixEffectiveSettings.cursorShapeInsert
    }

    private fun isCellCursorShape(shape: HelixCursorShape): Boolean =
        shape == HelixCursorShape.BLOCK || shape == HelixCursorShape.UNDERLINE

    fun update(editor: Editor, mode: HelixMode) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        if (hostEditor.isDisposed) return

        val doc = hostEditor.document
        if (doc.textLength == 0 || !shouldUseOverlay(hostEditor, mode)) {
            clear(hostEditor)
            return
        }

        val targets = collectTargets(hostEditor, doc.textLength)
        if (targets.isEmpty()) {
            clear(hostEditor)
            return
        }

        val shape = cursorShapeFor(mode)
        val cursorTint = HelixEffectiveSettings.cursorTint
        val existing = hostEditor.getUserData(HIGHLIGHT_KEY)
        if (existing != null && matchesExisting(existing, targets, mode, shape, cursorTint)) {
            return
        }

        clear(hostEditor, repaint = false, stopBlink = false)

        val markupModel = try {
            hostEditor.markupModel
        } catch (_: UnsupportedOperationException) {
            stopBlink(hostEditor)
            return
        }

        val rangeStart = targets.minOf { it.blockOffset }
        val rangeEnd = (targets.maxOf { it.blockOffset } + 1).coerceAtMost(doc.textLength)
        val highlighter = markupModel.addRangeHighlighter(
            rangeStart,
            rangeEnd,
            HighlighterLayer.SELECTION + 15,
            null,
            HighlighterTargetArea.EXACT_RANGE,
        )
        highlighter.customRenderer = CustomHighlighterRenderer { ed, _, g ->
            paintCursors(ed, targets, mode, shape, cursorTint, g)
        }
        hostEditor.putUserData(HIGHLIGHT_KEY, HighlightEntry(highlighter, targets, mode, shape, cursorTint))
        resetBlinkTimer(hostEditor)
        hostEditor.contentComponent.repaint()
    }

    fun clear(editor: Editor, repaint: Boolean = true, stopBlink: Boolean = true) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        if (stopBlink) {
            stopBlink(hostEditor)
        }
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return
        hostEditor.putUserData(HIGHLIGHT_KEY, null)
        if (!hostEditor.isDisposed) {
            try {
                hostEditor.markupModel.removeHighlighter(entry.highlighter)
            } catch (_: Exception) {
                // Highlighter or document may already be disposed
            }
            if (repaint) {
                hostEditor.contentComponent.repaint()
            }
        }
    }

    fun isCursorVisible(editor: Editor): Boolean {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        return hostEditor.getUserData(BLINK_KEY)?.visible ?: true
    }

    private fun resetBlinkTimer(hostEditor: Editor) {
        val app = ApplicationManager.getApplication()
        val editorSettings = try {
            EditorSettingsExternalizable.getInstance()
        } catch (_: Throwable) {
            null
        }
        val shouldBlink = editorSettings?.isBlinkCaret == true && app != null && !app.isUnitTestMode
        if (!shouldBlink) {
            stopBlink(hostEditor)
            return
        }
        val period = (editorSettings.blinkPeriod.takeIf { it > 0 } ?: DEFAULT_BLINK_PERIOD_MS)
            .coerceAtLeast(MIN_BLINK_PERIOD_MS)
        val existing = hostEditor.getUserData(BLINK_KEY)
        if (existing != null) {
            existing.visible = true
            existing.timer.delay = period
            existing.timer.initialDelay = period
            existing.timer.restart()
            return
        }
        val timer = Timer(period, null)
        val state = BlinkState(visible = true, timer = timer)
        timer.addActionListener { onBlinkTick(hostEditor, state) }
        hostEditor.putUserData(BLINK_KEY, state)
        timer.start()
    }

    private fun onBlinkTick(hostEditor: Editor, state: BlinkState) {
        if (hostEditor.isDisposed || !hasActiveHighlight(hostEditor)) {
            stopBlink(hostEditor)
            return
        }
        val blinkEnabled = try {
            EditorSettingsExternalizable.getInstance().isBlinkCaret
        } catch (_: Throwable) {
            false
        }
        if (!blinkEnabled) {
            state.visible = true
            stopBlink(hostEditor)
            hostEditor.contentComponent.repaint()
            return
        }
        state.visible = !state.visible
        hostEditor.contentComponent.repaint()
    }

    private fun stopBlink(hostEditor: Editor) {
        val state = hostEditor.getUserData(BLINK_KEY) ?: return
        state.timer.stop()
        hostEditor.putUserData(BLINK_KEY, null)
    }

    fun hasActiveHighlight(editor: Editor): Boolean {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return false
        return entry.highlighter.isValid
    }

    fun getActiveBlockOffsets(editor: Editor): List<Int> {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return emptyList()
        return if (entry.highlighter.isValid) entry.targets.map { it.blockOffset } else emptyList()
    }

    private fun collectTargets(editor: Editor, textLength: Int): List<CursorTarget> {
        val primary = editor.caretModel.primaryCaret
        return editor.caretModel.allCarets.mapNotNull { caret ->
            if (!isExclusiveForwardSelection(caret)) {
                null
            } else {
                val blockOffset = (caret.selectionEnd - 1).coerceIn(0, textLength - 1)
                CursorTarget(blockOffset, isPrimary = caret == primary)
            }
        }
    }

    private fun matchesExisting(
        existing: HighlightEntry,
        targets: List<CursorTarget>,
        mode: HelixMode,
        shape: HelixCursorShape,
        cursorTint: Boolean,
    ): Boolean = existing.highlighter.isValid &&
        existing.mode == mode &&
        existing.shape == shape &&
        existing.cursorTint == cursorTint &&
        existing.targets == targets

    @Suppress("LongParameterList")
    private fun paintCursors(
        editor: Editor,
        targets: List<CursorTarget>,
        mode: HelixMode,
        shape: HelixCursorShape,
        cursorTint: Boolean,
        g: Graphics,
    ) {
        val doc = editor.document
        if (editor.isDisposed || doc.textLength == 0 || !isCursorVisible(editor)) return

        val g2d = g.create() as? Graphics2D ?: return
        try {
            val lineHeight = editor.lineHeight
            val spaceWidth = resolveSpaceWidth(editor)
            val tintColor = resolveTintColor(mode, cursorTint)
            val primaryColor = resolvePrimaryColor(editor, tintColor)
            val secondaryColor = HelixStateManager.computeSecondaryCaretColor(editor, tintColor) ?: primaryColor
            val glyphColor = resolveInvertedGlyphColor(editor)
            val font = resolveEditorFont(editor)
            val text = doc.charsSequence

            for ((blockOffset, isPrimary) in targets) {
                if (blockOffset !in 0 until doc.textLength) continue
                val fill = if (isPrimary) primaryColor else secondaryColor
                paintSingleCursor(
                    editor,
                    text,
                    blockOffset,
                    lineHeight,
                    spaceWidth,
                    shape,
                    fill,
                    glyphColor,
                    font,
                    g2d,
                )
            }
        } finally {
            g2d.dispose()
        }
    }

    @Suppress("LongParameterList")
    private fun paintSingleCursor(
        editor: Editor,
        text: CharSequence,
        offset: Int,
        lineHeight: Int,
        spaceWidth: Int,
        shape: HelixCursorShape,
        fillColor: Color,
        glyphColor: Color,
        font: Font,
        g2d: Graphics2D,
    ) {
        val doc = editor.document
        val line = doc.getLineNumber(offset)
        val lineEnd = doc.getLineEndOffset(line)
        val ch = text[offset]
        val isLineBreak = ch == '\n' || ch == '\r'
        val pStart = editor.visualPositionToXY(editor.offsetToVisualPosition(offset))
        val width = if (!isLineBreak && offset < lineEnd) {
            val pEnd = editor.visualPositionToXY(editor.offsetToVisualPosition(offset + 1))
            val cellWidth = pEnd.x - pStart.x
            if (cellWidth > 0) cellWidth else spaceWidth
        } else {
            spaceWidth
        }

        if (shape == HelixCursorShape.UNDERLINE) {
            val barHeight = (lineHeight * HelixStateManager.THICKNESS_UNDERLINE).toInt().coerceAtLeast(2)
            g2d.color = fillColor
            g2d.fillRect(pStart.x, pStart.y + lineHeight - barHeight, width, barHeight)
            return
        }

        val fm = g2d.getFontMetrics(font)
        val baseline = pStart.y + editor.ascent
        val blockHeight = (fm.ascent + fm.descent).coerceIn(1, lineHeight)
        val blockY = (baseline - fm.ascent).coerceIn(pStart.y, pStart.y + lineHeight - blockHeight)

        g2d.color = fillColor
        g2d.fillRect(pStart.x, blockY, width, blockHeight)

        if (!isLineBreak && !ch.isWhitespace()) {
            g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2d.font = font
            g2d.color = glyphColor
            g2d.drawString(ch.toString(), pStart.x, baseline)
        }
    }

    private fun resolveSpaceWidth(editor: Editor): Int = try {
        val w = EditorUtil.getSpaceWidth(Font.PLAIN, editor)
        if (w > 0) w else MIN_BLOCK_WIDTH_FALLBACK
    } catch (_: Throwable) {
        MIN_BLOCK_WIDTH_FALLBACK
    }

    private fun resolveTintColor(mode: HelixMode, cursorTint: Boolean): Color? {
        if (!cursorTint) return null
        return when (mode) {
            HelixMode.NORMAL -> HelixTheme.MODE_NOR_CARET
            HelixMode.INSERT -> HelixTheme.MODE_INS_CARET
            HelixMode.SELECT -> HelixTheme.MODE_SEL_CARET
        }
    }

    private fun resolvePrimaryColor(editor: Editor, tintColor: Color?): Color {
        if (tintColor != null) return tintColor
        val scheme = try {
            editor.colorsScheme
        } catch (_: UnsupportedOperationException) {
            return HelixTheme.MODE_NOR_CARET
        }
        return scheme.getColor(EditorColors.CARET_COLOR) ?: scheme.defaultForeground
    }

    private fun resolveInvertedGlyphColor(editor: Editor): Color = try {
        editor.colorsScheme.defaultBackground
    } catch (_: UnsupportedOperationException) {
        JBColor.BLACK
    }

    private fun resolveEditorFont(editor: Editor): Font = try {
        editor.colorsScheme.getFont(EditorFontType.PLAIN)
    } catch (_: UnsupportedOperationException) {
        editor.contentComponent.font
    }
}
