// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.markup.CustomHighlighterRenderer
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.util.Key
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point

object HelixPrimarySelectionHighlighter {

    private data class HighlightEntry(
        val highlighter: RangeHighlighter,
        val rangeStart: Int,
        val rangeEnd: Int,
        val cursorOffset: Int,
        val hasSelection: Boolean,
        val mode: HelixMode,
    )

    private val HIGHLIGHT_KEY = Key.create<HighlightEntry>("HelixPrimarySelectionHighlighter")

    fun update(editor: Editor, mode: HelixMode) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        if (hostEditor.isDisposed) return

        val caretModel = hostEditor.caretModel
        if (caretModel.caretCount <= 1) {
            clear(hostEditor)
            return
        }

        val doc = hostEditor.document
        if (doc.textLength == 0) {
            clear(hostEditor)
            return
        }

        val primary = caretModel.primaryCaret
        val hasSelection = primary.hasSelection()
        val cursorOffset = primary.offset.coerceIn(0, doc.textLength)
        val (rangeStart, rangeEnd) = computeRange(
            doc.textLength,
            primary.selectionStart,
            primary.selectionEnd,
            cursorOffset,
            hasSelection,
        )
        if (rangeStart >= rangeEnd) {
            clear(hostEditor)
            return
        }

        val existing = hostEditor.getUserData(HIGHLIGHT_KEY)
        if (existing != null && matchesExisting(existing, rangeStart, rangeEnd, cursorOffset, hasSelection, mode)) {
            return
        }

        clear(hostEditor, repaint = false)

        val markupModel = try {
            hostEditor.markupModel
        } catch (_: UnsupportedOperationException) {
            return
        }

        val highlighter = markupModel.addRangeHighlighter(
            rangeStart,
            rangeEnd,
            HighlighterLayer.SELECTION + 10,
            null,
            HighlighterTargetArea.EXACT_RANGE,
        )
        highlighter.customRenderer = CustomHighlighterRenderer { ed, _, g ->
            paintPrimaryRange(ed, rangeStart, rangeEnd, cursorOffset, hasSelection, mode, g)
        }
        hostEditor.putUserData(
            HIGHLIGHT_KEY,
            HighlightEntry(highlighter, rangeStart, rangeEnd, cursorOffset, hasSelection, mode),
        )
        hostEditor.contentComponent.repaint()
    }

    fun clear(editor: Editor, repaint: Boolean = true) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return
        hostEditor.putUserData(HIGHLIGHT_KEY, null)
        if (!hostEditor.isDisposed) {
            try {
                hostEditor.markupModel.removeHighlighter(entry.highlighter)
            } catch (_: Exception) {
                // Highlighter or document might have already been disposed
            }
            if (repaint) {
                hostEditor.contentComponent.repaint()
            }
        }
    }

    fun hasActiveHighlight(editor: Editor): Boolean {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return false
        return entry.highlighter.isValid
    }

    fun getActiveHighlighter(editor: Editor): RangeHighlighter? {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return null
        return if (entry.highlighter.isValid) entry.highlighter else null
    }

    private fun matchesExisting(
        existing: HighlightEntry,
        rangeStart: Int,
        rangeEnd: Int,
        cursorOffset: Int,
        hasSelection: Boolean,
        mode: HelixMode,
    ): Boolean {
        if (!existing.highlighter.isValid || existing.mode != mode || existing.hasSelection != hasSelection) {
            return false
        }
        return existing.rangeStart == rangeStart &&
            existing.rangeEnd == rangeEnd &&
            existing.cursorOffset == cursorOffset
    }

    private fun computeRange(
        textLength: Int,
        selectionStart: Int,
        selectionEnd: Int,
        cursorOffset: Int,
        hasSelection: Boolean,
    ): Pair<Int, Int> {
        if (hasSelection) {
            val start = selectionStart.coerceIn(0, textLength)
            val end = selectionEnd.coerceIn(start, textLength)
            return start to end
        }
        val start = if (cursorOffset < textLength) cursorOffset else (textLength - 1).coerceAtLeast(0)
        val end = (start + 1).coerceAtMost(textLength)
        return start to end
    }

    private fun paintPrimaryRange(
        editor: Editor,
        rangeStart: Int,
        rangeEnd: Int,
        cursorOffset: Int,
        hasSelection: Boolean,
        mode: HelixMode,
        g: Graphics,
    ) {
        val doc = editor.document
        if (doc.textLength == 0 || editor.isDisposed) return
        val g2d = g.create() as? Graphics2D ?: return
        try {
            val lineHeight = editor.lineHeight
            val charWidth = (lineHeight / 2).coerceAtLeast(6)
            val fill = bgColorFor(mode)
            val border = borderColorFor(mode)

            if (!hasSelection) {
                paintSingleCell(editor, cursorOffset.coerceIn(0, doc.textLength), lineHeight, charWidth, border, g2d)
                return
            }

            val clampedStart = rangeStart.coerceIn(0, doc.textLength)
            val clampedEnd = rangeEnd.coerceIn(clampedStart, doc.textLength)
            if (clampedStart >= clampedEnd) return

            val startLine = doc.getLineNumber(clampedStart)
            val endLine = doc.getLineNumber(clampedEnd)
            for (line in startLine..endLine) {
                val lineStart = doc.getLineStartOffset(line)
                val lineEnd = doc.getLineEndOffset(line)
                val segStart = clampedStart.coerceAtLeast(lineStart)
                val segEnd = clampedEnd.coerceAtMost(lineEnd)
                if (segEnd <= segStart && line > startLine) continue

                val pStart = editor.visualPositionToXY(editor.offsetToVisualPosition(segStart))
                val pEnd = if (segEnd > segStart) {
                    editor.visualPositionToXY(editor.offsetToVisualPosition(segEnd))
                } else {
                    Point(pStart.x + charWidth, pStart.y)
                }
                val width = (pEnd.x - pStart.x).coerceAtLeast(charWidth)
                paintRect(g2d, pStart.x, pStart.y, width, lineHeight, fill, border)
            }
        } finally {
            g2d.dispose()
        }
    }

    private fun paintSingleCell(
        editor: Editor,
        offset: Int,
        lineHeight: Int,
        charWidth: Int,
        border: Color,
        g2d: Graphics2D,
    ) {
        val doc = editor.document
        val line = doc.getLineNumber(offset)
        val lineEnd = doc.getLineEndOffset(line)
        val pStart = editor.visualPositionToXY(editor.offsetToVisualPosition(offset))
        val width = if (offset < lineEnd) {
            val pEnd = editor.visualPositionToXY(editor.offsetToVisualPosition(offset + 1))
            (pEnd.x - pStart.x).coerceAtLeast(charWidth)
        } else {
            charWidth
        }
        paintRect(g2d, pStart.x, pStart.y, width, lineHeight, fill = null, border = border)
    }

    private fun paintRect(g2d: Graphics2D, x: Int, y: Int, width: Int, height: Int, fill: Color?, border: Color) {
        if (fill != null) {
            g2d.color = fill
            g2d.fillRect(x, y, width, height)
        }
        g2d.color = border
        g2d.drawRect(x, y, (width - 1).coerceAtLeast(1), (height - 1).coerceAtLeast(1))
    }

    private fun bgColorFor(mode: HelixMode): Color = when (mode) {
        HelixMode.NORMAL -> HelixTheme.PRIMARY_SEL_NOR_BG
        HelixMode.INSERT -> HelixTheme.PRIMARY_SEL_INS_BG
        HelixMode.SELECT -> HelixTheme.PRIMARY_SEL_SEL_BG
    }

    private fun borderColorFor(mode: HelixMode): Color = when (mode) {
        HelixMode.NORMAL -> HelixTheme.PRIMARY_SEL_NOR_BORDER
        HelixMode.INSERT -> HelixTheme.PRIMARY_SEL_INS_BORDER
        HelixMode.SELECT -> HelixTheme.PRIMARY_SEL_SEL_BORDER
    }
}
