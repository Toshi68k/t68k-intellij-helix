// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.util.Key
import com.intellij.ui.JBColor
import jp.titze.intellij.helix.action.HelixCaretSnapshot
import jp.titze.intellij.helix.action.HelixCaretUtils
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixStatusBarWidget
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Point2D
import javax.swing.JComponent
import javax.swing.SwingUtilities

object HelixJumpToWord {

    enum class JumpMode {
        GOTO_WORD,
        ADD_CARET,
    }

    private const val ALPHABET = "jfkdlsaurieowpqnvmcxz"
    private const val BADGE_ARC = 4
    private const val BADGE_PADDING_X = 4

    // High contrast badge colors: solid bright amber with dark border, bold black text
    internal val BADGE_BG = JBColor(0xFACC15, 0xFACC15)
    private val BADGE_BORDER = JBColor(0xB45309, 0xB45309)
    private val BADGE_ACTIVE_FG = JBColor(0x18181B, 0x18181B)
    private val BADGE_PREFIX_FG = JBColor(0xA16207, 0xA16207)

    // Add-caret mode badge colors: sky cyan (unmarked), emerald green (secondary), purple (primary)
    internal val ADD_CARET_BADGE_BG = JBColor(0x38BDF8, 0x38BDF8)
    private val ADD_CARET_BADGE_BORDER = JBColor(0x0369A1, 0x0369A1)
    private val ADD_CARET_BADGE_PREFIX_FG = JBColor(0x0C4A6E, 0x0C4A6E)
    internal val MARKED_CARET_BADGE_BG = JBColor(0x4ADE80, 0x4ADE80)
    private val MARKED_CARET_BADGE_BORDER = JBColor(0x15803D, 0x15803D)
    private val MARKED_CARET_BADGE_PREFIX_FG = JBColor(0x14532D, 0x14532D)
    internal val PRIMARY_CARET_BADGE_BG = JBColor(0xC084FC, 0xC084FC)
    private val PRIMARY_CARET_BADGE_BORDER = JBColor(0x7E22CE, 0x7E22CE)
    private val PRIMARY_CARET_BADGE_PREFIX_FG = JBColor(0x581C87, 0x581C87)

    private val SESSION_KEY = Key.create<JumpSession>("HelixJumpToWordSession")

    data class JumpTarget(val offset: Int, val endOffset: Int, val label: String)

    class JumpSession(
        val editor: Editor,
        val targets: List<JumpTarget>,
        val overlay: JumpOverlay,
        val mode: JumpMode = JumpMode.GOTO_WORD,
        val typedPrefix: StringBuilder = StringBuilder(),
        val undoStack: ArrayDeque<List<HelixCaretSnapshot>> = ArrayDeque(),
    )

    fun isActive(editor: Editor): Boolean = editor.getUserData(SESSION_KEY) != null

    fun activeMode(editor: Editor): JumpMode? = editor.getUserData(SESSION_KEY)?.mode

    internal fun activeSession(editor: Editor): JumpSession? = editor.getUserData(SESSION_KEY)

    fun start(editor: Editor, mode: JumpMode = JumpMode.GOTO_WORD): Boolean {
        cancel(editor)

        val wordRanges = findVisibleWordRanges(editor)
        if (wordRanges.isEmpty()) return false

        val labels = generateLabels(wordRanges.size)
        val targets = wordRanges.zip(labels) { (start, end), label ->
            JumpTarget(start, end, label)
        }

        val overlay = JumpOverlay(editor)
        val session = JumpSession(
            editor = editor,
            targets = targets,
            overlay = overlay,
            mode = mode,
        )
        editor.putUserData(SESSION_KEY, session)
        editor.contentComponent.add(overlay)
        editor.contentComponent.setComponentZOrder(overlay, 0)
        overlay.updateBounds()
        overlay.repaint()
        HelixStatusBarWidget.updateAllWidgets()
        return true
    }

    fun handleKey(charTyped: Char, editor: Editor): Boolean {
        val session = editor.getUserData(SESSION_KEY) ?: return false

        session.typedPrefix.append(charTyped)
        val prefix = session.typedPrefix.toString()
        val matches = session.targets.filter { it.label.startsWith(prefix) }

        if (matches.isEmpty()) {
            if (session.mode == JumpMode.ADD_CARET && prefix.length > 1) {
                session.typedPrefix.clear()
                session.overlay.repaint()
            } else {
                cancel(editor)
            }
            return true
        }

        if (matches.size == 1 && matches.first().label == prefix) {
            val target = matches.first()
            if (session.mode == JumpMode.ADD_CARET) {
                session.typedPrefix.clear()
                executeAddCaret(editor, session, target)
                session.overlay.repaint()
                HelixStatusBarWidget.updateAllWidgets()
            } else {
                cancel(editor)
                executeJump(editor, target)
            }
            return true
        }

        session.overlay.repaint()
        return true
    }

    fun handleBackspace(editor: Editor): Boolean {
        val session = editor.getUserData(SESSION_KEY) ?: return false

        if (session.typedPrefix.isNotEmpty()) {
            session.typedPrefix.setLength(session.typedPrefix.length - 1)
            session.overlay.repaint()
            return true
        }

        if (session.mode == JumpMode.ADD_CARET && session.undoStack.isNotEmpty()) {
            val previous = session.undoStack.removeLast()
            HelixCaretUtils.restoreCarets(editor, previous, scrollToCaret = false)
            session.overlay.repaint()
            HelixStatusBarWidget.updateAllWidgets()
            return true
        }

        cancel(editor)
        return true
    }

    fun cancel(editor: Editor): Boolean {
        val session = editor.getUserData(SESSION_KEY) ?: return false
        editor.putUserData(SESSION_KEY, null)
        editor.contentComponent.remove(session.overlay)
        editor.contentComponent.repaint()
        HelixStatusBarWidget.updateAllWidgets()
        return true
    }

    private fun executeAddCaret(editor: Editor, session: JumpSession, target: JumpTarget) {
        val primary = editor.caretModel.primaryCaret
        val existing = findCaretAtTarget(editor, target)
        if (existing != null) {
            if (existing != primary || editor.caretModel.caretCount > 1) {
                session.undoStack.addLast(HelixCaretUtils.captureCarets(editor))
                editor.caretModel.removeCaret(existing)
            } else if (!existing.hasSelection()) {
                session.undoStack.addLast(HelixCaretUtils.captureCarets(editor))
                existing.moveToOffset(target.endOffset)
                existing.setSelection(target.offset, target.endOffset)
            }
            return
        }

        val before = HelixCaretUtils.captureCarets(editor)
        if (!primary.hasSelection()) {
            val primaryTarget = session.targets.firstOrNull { isCaretOnTarget(editor, primary, it) }
            if (primaryTarget != null) {
                primary.moveToOffset(primaryTarget.endOffset)
                primary.setSelection(primaryTarget.offset, primaryTarget.endOffset)
            }
        }
        val newCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(target.endOffset), false)
        if (newCaret != null) {
            newCaret.moveToOffset(target.endOffset)
            newCaret.setSelection(target.offset, target.endOffset)
            session.undoStack.addLast(before)
        } else {
            HelixCaretUtils.restoreCarets(editor, before, scrollToCaret = false)
        }
    }

    private fun findCaretAtTarget(editor: Editor, target: JumpTarget): Caret? =
        editor.caretModel.allCarets.firstOrNull { isCaretOnTarget(editor, it, target) }

    private fun isCaretOnTarget(editor: Editor, caret: Caret, target: JumpTarget): Boolean {
        if (caret.hasSelection()) {
            return caret.selectionStart < target.endOffset && caret.selectionEnd > target.offset
        }
        if (caret.offset in target.offset until target.endOffset) return true
        return target.endOffset == editor.document.textLength && caret.offset == target.endOffset
    }

    private fun executeJump(editor: Editor, target: JumpTarget) {
        HelixKeyHandler.recordJump(editor)
        editor.caretModel.removeSecondaryCarets()
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val caret = editor.caretModel.primaryCaret

        if (isSelect) {
            val hadSelection = caret.hasSelection()
            val anchor = HelixMotionUtils.getHelixAnchor(caret)
            val docLen = editor.document.textLength
            val isBackward = target.offset < anchor

            if (isBackward) {
                val effectiveAnchor = if (!hadSelection && anchor < docLen) anchor + 1 else anchor
                caret.moveToOffset(target.offset)
                caret.setSelection(effectiveAnchor, target.offset)
            } else if (target.offset > anchor) {
                caret.moveToOffset(target.endOffset)
                caret.setSelection(anchor, target.endOffset)
            } else {
                // target.offset == anchor (jumping to the current word where cursor started)
                caret.moveToOffset(target.endOffset)
                caret.setSelection(target.offset, target.endOffset)
            }
        } else {
            caret.moveToOffset(target.endOffset)
            caret.setSelection(target.offset, target.endOffset)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    internal fun generateLabels(
        count: Int,
        alphabet: String = jp.titze.intellij.helix.settings.HelixEffectiveSettings.jumpLabelAlphabet,
    ): List<String> {
        val activeAlphabet = alphabet.ifEmpty { ALPHABET }
        if (count <= 0) return emptyList()
        if (count <= activeAlphabet.length) {
            return activeAlphabet.take(count).map { it.toString() }
        }

        val labels = ArrayList<String>(count)
        for (c1 in activeAlphabet) {
            for (c2 in activeAlphabet) {
                labels.add("$c1$c2")
                if (labels.size == count) return labels
            }
        }
        return labels
    }

    private fun findVisibleWordRanges(editor: Editor): List<Pair<Int, Int>> {
        val document = editor.document
        val text = document.charsSequence
        val textLen = text.length
        if (textLen == 0) return emptyList()

        val visibleArea = editor.scrollingModel.visibleArea
        val (startLine, endLine) = if (visibleArea.height > 0) {
            val startY = visibleArea.y
            val endY = visibleArea.y + visibleArea.height
            val startL = editor.xyToLogicalPosition(Point(0, startY)).line
            val endL = editor.xyToLogicalPosition(Point(0, endY)).line
            Pair(
                startL.coerceIn(0, document.lineCount - 1),
                endL.coerceIn(0, document.lineCount - 1),
            )
        } else {
            // Headless / unit test fallback: scan document lines
            Pair(0, document.lineCount - 1)
        }

        val wordRegex = Regex("""\b\w+""")
        val result = mutableListOf<Pair<Int, Int>>()

        for (line in startLine..endLine) {
            val lineStart = document.getLineStartOffset(line)
            val lineEnd = document.getLineEndOffset(line)
            if (!isLineVisible(editor, lineStart, lineEnd)) continue

            val lineText = text.subSequence(lineStart, lineEnd)
            for (match in wordRegex.findAll(lineText)) {
                val wordOffset = lineStart + match.range.first
                val wordEndOffset = lineStart + match.range.last + 1
                if (isWordVisible(editor, wordOffset, visibleArea.width, visibleArea.x)) {
                    result.add(Pair(wordOffset, wordEndOffset))
                }
            }
        }
        return result
    }

    private fun isLineVisible(editor: Editor, lineStart: Int, lineEnd: Int): Boolean {
        if (lineEnd <= lineStart) return false
        val folding = editor.foldingModel
        return !(folding.isOffsetCollapsed(lineStart) && folding.isOffsetCollapsed(lineEnd - 1))
    }

    private fun isWordVisible(editor: Editor, offset: Int, visibleWidth: Int, visibleX: Int): Boolean {
        if (editor.foldingModel.isOffsetCollapsed(offset)) return false
        if (visibleWidth <= 0) return true
        val p = editor.offsetToPoint2D(offset)
        return p.x >= visibleX && p.x <= visibleX + visibleWidth
    }

    class JumpOverlay(private val editor: Editor) : JComponent() {

        init {
            isOpaque = false
            addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) {
                    cancel(editor)
                    val parent = parent ?: return
                    val pt = SwingUtilities.convertPoint(this@JumpOverlay, e.point, parent)
                    parent.dispatchEvent(
                        MouseEvent(
                            parent,
                            e.id,
                            e.`when`,
                            e.modifiersEx,
                            pt.x,
                            pt.y,
                            e.clickCount,
                            e.isPopupTrigger,
                            e.button,
                        ),
                    )
                }
            })
        }

        fun updateBounds() {
            val content = editor.contentComponent
            val w = maxOf(content.width, editor.scrollingModel.visibleArea.width, 1000)
            val h = maxOf(content.height, editor.scrollingModel.visibleArea.height, 1000)
            bounds = Rectangle(0, 0, w, h)
        }

        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            HelixReadAction.run {
                if (editor.isDisposed) return@run
                updateBounds()

                val session = editor.getUserData(SESSION_KEY) ?: return@run
                val prefix = session.typedPrefix.toString()
                val targets = if (prefix.isEmpty()) {
                    session.targets
                } else {
                    session.targets.filter { it.label.startsWith(prefix) }
                }
                if (targets.isEmpty()) return@run

                paintTargets(g, session, targets, prefix)
            }
        }

        private fun paintTargets(g: Graphics, session: JumpSession, targets: List<JumpTarget>, prefix: String) {
            val g2d = g.create() as? Graphics2D ?: return
            try {
                g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

                val font = editor.colorsScheme.getFont(EditorFontType.BOLD)
                g2d.font = font
                val fm = g2d.fontMetrics

                val visibleArea = editor.scrollingModel.visibleArea
                val lineHeight = editor.lineHeight
                val badgeHeight = (lineHeight - 2).coerceAtLeast(fm.height)

                for (target in targets) {
                    val p = editor.offsetToPoint2D(target.offset)
                    if (!isBadgeInVisibleArea(p, lineHeight, visibleArea)) continue

                    val (bgColor, borderColor, prefixFg) = resolveBadgeColors(session, target)
                    val x = p.x.toInt()
                    val y = p.y.toInt() + 1
                    val textWidth = fm.stringWidth(target.label)
                    val badgeWidth = textWidth + BADGE_PADDING_X * 2

                    // Solid opaque background to completely cover the underlying code characters!
                    g2d.color = bgColor
                    g2d.fillRoundRect(x, y, badgeWidth, badgeHeight, BADGE_ARC, BADGE_ARC)
                    g2d.color = borderColor
                    g2d.drawRoundRect(x, y, badgeWidth - 1, badgeHeight - 1, BADGE_ARC, BADGE_ARC)

                    val textY = y + (badgeHeight - fm.height) / 2 + fm.ascent
                    val textX = x + BADGE_PADDING_X

                    if (prefix.isNotEmpty() && target.label.startsWith(prefix)) {
                        val prefixWidth = fm.stringWidth(prefix)
                        g2d.color = prefixFg
                        g2d.drawString(prefix, textX, textY)
                        val remaining = target.label.substring(prefix.length)
                        g2d.color = BADGE_ACTIVE_FG
                        g2d.drawString(remaining, textX + prefixWidth, textY)
                    } else {
                        g2d.color = BADGE_ACTIVE_FG
                        g2d.drawString(target.label, textX, textY)
                    }
                }
            } finally {
                g2d.dispose()
            }
        }

        internal fun resolveBadgeColors(session: JumpSession, target: JumpTarget): Triple<JBColor, JBColor, JBColor> {
            if (session.mode != JumpMode.ADD_CARET) {
                return Triple(BADGE_BG, BADGE_BORDER, BADGE_PREFIX_FG)
            }
            return HelixReadAction.compute {
                val existing = findCaretAtTarget(editor, target)
                when (existing) {
                    null -> Triple(ADD_CARET_BADGE_BG, ADD_CARET_BADGE_BORDER, ADD_CARET_BADGE_PREFIX_FG)

                    editor.caretModel.primaryCaret ->
                        Triple(PRIMARY_CARET_BADGE_BG, PRIMARY_CARET_BADGE_BORDER, PRIMARY_CARET_BADGE_PREFIX_FG)

                    else -> Triple(MARKED_CARET_BADGE_BG, MARKED_CARET_BADGE_BORDER, MARKED_CARET_BADGE_PREFIX_FG)
                }
            }
        }

        private fun isBadgeInVisibleArea(p: Point2D, lineHeight: Int, area: Rectangle): Boolean {
            if (area.height <= 0) return true
            if (p.y + lineHeight < area.y || p.y > area.y + area.height) return false
            return !(p.x + 50 < area.x || p.x > area.x + area.width)
        }
    }
}
