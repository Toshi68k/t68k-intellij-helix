// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.util.Key
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

object HelixMotions {

    private fun runForEachCaret(editor: Editor, action: (Caret) -> Unit) {
        HelixMotionUtils.runForEachCaret(editor, action)
    }

    /**
     * w: Move forward to start of next word (selects word in Normal mode, extends in Select mode)
     */
    fun moveNextWordStart(editor: Editor, count: Int = 1) = HelixWordMotions.moveNextWordStart(editor, count)

    /**
     * b: Move backward to start of previous word (selects word in Normal mode, extends in Select mode)
     */
    fun movePrevWordStart(editor: Editor, count: Int = 1) = HelixWordMotions.movePrevWordStart(editor, count)

    /**
     * e: Move forward to end of current/next word (selects in Normal mode, extends in Select mode)
     */
    fun moveWordEnd(editor: Editor, count: Int = 1) = HelixWordMotions.moveWordEnd(editor, count)

    /**
     * W: Move forward to start of next WORD (non-whitespace chunk)
     */
    fun moveNextBigWordStart(editor: Editor, count: Int = 1) = HelixWordMotions.moveNextBigWordStart(editor, count)

    /**
     * B: Move backward to start of previous WORD (non-whitespace chunk)
     */
    fun movePrevBigWordStart(editor: Editor, count: Int = 1) = HelixWordMotions.movePrevBigWordStart(editor, count)

    /**
     * E: Move forward to end of current/next WORD (non-whitespace chunk)
     */
    fun moveBigWordEnd(editor: Editor, count: Int = 1) = HelixWordMotions.moveBigWordEnd(editor, count)

    /**
     * x: Select current line (including newline). If already selected, extend selection by next line.
     */
    fun selectLine(editor: Editor, count: Int = 1) {
        val doc = editor.document
        val lineCount = doc.lineCount
        if (doc.textLength == 0 || lineCount == 0) return
        val isSelect = HelixStateManager.getOrCreate(editor).mode == HelixMode.SELECT

        runForEachCaret(editor) { caret ->
            val hasSelection = caret.hasSelection()
            val steps = count.coerceAtLeast(1)

            if (!hasSelection) {
                val line = doc.getLineNumber(caret.offset)
                val lineStart = doc.getLineStartOffset(line)
                val isEmptyLineWithNewline = doc.getLineEndOffset(line) == lineStart && line + 1 < lineCount
                // In Helix, a collapsed cursor is implicitly a 1-char selection [offset, offset + 1).
                // On an empty line with only a newline, the full line bounds are already selected,
                // so 'x' immediately extends to the next line.
                val targetLine = if (isEmptyLineWithNewline) {
                    (line + steps).coerceAtMost(lineCount - 1)
                } else {
                    (line + steps - 1).coerceAtMost(lineCount - 1)
                }
                val lineEnd = HelixMotionUtils.getLineEndWithNewline(doc, targetLine)

                if (lineStart == lineEnd) {
                    caret.moveToOffset(lineStart)
                    caret.removeSelection()
                    HelixMotionUtils.recordAnchor(caret, lineStart)
                } else {
                    val caretOffset = (lineEnd - 1).coerceAtLeast(lineStart)
                    caret.moveToOffset(caretOffset)
                    caret.setSelection(null, lineStart, null, lineEnd)
                    HelixMotionUtils.recordAnchor(caret, lineStart)
                }
            } else {
                val selStart = caret.selectionStart
                val selEnd = caret.selectionEnd
                val isBackward = isSelect && HelixMotionUtils.isSelectionBackward(caret)
                val startLine = doc.getLineNumber(selStart)
                val endLine = doc.getLineNumber((selEnd - 1).coerceAtLeast(selStart))
                val fullLineStart = doc.getLineStartOffset(startLine)
                val fullLineEnd = HelixMotionUtils.getLineEndWithNewline(doc, endLine)
                val isFullLinesSelected = selStart == fullLineStart && selEnd == fullLineEnd
                val targetEndLine = if (isFullLinesSelected) {
                    (endLine + steps).coerceAtMost(lineCount - 1)
                } else {
                    (endLine + steps - 1).coerceAtMost(lineCount - 1)
                }
                val newEnd = HelixMotionUtils.getLineEndWithNewline(doc, targetEndLine)

                if (isBackward) {
                    caret.moveToOffset(fullLineStart)
                    caret.setSelection(null, newEnd, null, fullLineStart)
                    HelixMotionUtils.recordAnchor(caret, newEnd)
                } else {
                    val caretOffset = (newEnd - 1).coerceAtLeast(fullLineStart)
                    caret.moveToOffset(caretOffset)
                    caret.setSelection(null, fullLineStart, null, newEnd)
                    HelixMotionUtils.recordAnchor(caret, fullLineStart)
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * %: Select entire buffer
     */
    fun selectAll(editor: Editor) {
        val doc = editor.document
        val textLen = doc.textLength
        if (textLen == 0) return

        editor.caretModel.removeSecondaryCarets()
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(textLen)
        caret.setSelection(0, textLen)
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * h: Move left
     */
    fun moveLeft(editor: Editor, count: Int = 1) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val target = (caret.offset - count).coerceAtLeast(0)
            applyMotion(caret, anchor, target, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * l: Move right
     */
    fun moveRight(editor: Editor, count: Int = 1) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val maxOffset = editor.document.textLength
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val target = (caret.offset + count).coerceAtMost(maxOffset)
            applyMotion(caret, anchor, target, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private data class StickyColumn(val col: Int, val expectedOffset: Int)
    private val stickyColKey = Key.create<StickyColumn>("HELIX_STICKY_PHYSICAL_COL")

    /**
     * k: Move up
     */
    fun moveUp(editor: Editor, count: Int = 1) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val currentCol = caret.offset - doc.getLineStartOffset(line)
            val sticky = caret.getUserData(stickyColKey)
            val targetCol = if (sticky != null && sticky.expectedOffset == caret.offset) {
                sticky.col
            } else {
                currentCol
            }
            val targetLine = (line - count).coerceAtLeast(0)
            val targetStart = doc.getLineStartOffset(targetLine)
            val targetEnd = doc.getLineEndOffset(targetLine)
            val target = (targetStart + targetCol).coerceAtMost(targetEnd)
            applyMotion(caret, anchor, target, isSelect)
            caret.putUserData(stickyColKey, StickyColumn(targetCol, target))
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * j: Move down
     */
    fun moveDown(editor: Editor, count: Int = 1) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        val lineCount = doc.lineCount
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val currentCol = caret.offset - doc.getLineStartOffset(line)
            val sticky = caret.getUserData(stickyColKey)
            val targetCol = if (sticky != null && sticky.expectedOffset == caret.offset) {
                sticky.col
            } else {
                currentCol
            }
            val targetLine = (line + count).coerceAtMost((lineCount - 1).coerceAtLeast(0))
            val targetStart = doc.getLineStartOffset(targetLine)
            val targetEnd = doc.getLineEndOffset(targetLine)
            val target = (targetStart + targetCol).coerceAtMost(targetEnd)
            applyMotion(caret, anchor, target, isSelect)
            caret.putUserData(stickyColKey, StickyColumn(targetCol, target))
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * gh: Move to line start (actual first character)
     */
    fun moveLineStart(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val lineStart = doc.getLineStartOffset(line)
            applyMotion(caret, anchor, lineStart, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * gs: Move to first non-whitespace character of the line
     */
    fun moveLineFirstNonWhitespace(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        val text = doc.charsSequence
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            var target = lineStart
            while (target < lineEnd && text[target].isWhitespace() && text[target] != '\n') {
                target++
            }
            applyMotion(caret, anchor, target, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * gl: Move to line end
     */
    fun moveLineEnd(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            val targetOffset = (lineEnd - 1).coerceAtLeast(lineStart)
            applyMotion(caret, anchor, targetOffset, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * gg: Move to top of document, or to line number if count is specified (1-based)
     */
    fun moveFileStart(editor: Editor, count: Int? = null) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        val lineCount = doc.lineCount
        if (doc.textLength == 0 || lineCount == 0) return

        val targetOffset = if (count != null && count > 0) {
            val targetLine = (count - 1).coerceIn(0, (lineCount - 1).coerceAtLeast(0))
            doc.getLineStartOffset(targetLine)
        } else {
            0
        }

        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            applyMotion(caret, anchor, targetOffset, isSelect)
        }

        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * ge (g-menu): Move to end of document
     */
    fun moveFileEnd(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        if (doc.textLength == 0 || doc.lineCount == 0) return
        val targetOffset = doc.getLineStartOffset(doc.lineCount - 1)
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            applyMotion(caret, anchor, targetOffset, isSelect)
        }

        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * g|: Move to column <count> (1-based, defaulting to line start)
     */
    fun gotoColumn(editor: Editor, count: Int? = null) {
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        val doc = editor.document
        val col = ((count ?: 1) - 1).coerceAtLeast(0)
        runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val line = doc.getLineNumber(caret.offset)
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            val targetOffset = (lineStart + col).coerceAtMost(lineEnd)
            applyMotion(caret, anchor, targetOffset, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun applyMotion(caret: Caret, anchor: Int, targetOffset: Int, isSelect: Boolean) {
        HelixMotionUtils.applyMotion(caret, anchor, targetOffset, isSelect)
    }

    // -------------------------------------------------------------------------
    // Forwarding delegates for backward compatibility
    // -------------------------------------------------------------------------

    fun collapseSelection(editor: Editor) = HelixSelectionMotions.collapseSelection(editor)
    fun flipSelection(editor: Editor) = HelixSelectionMotions.flipSelection(editor)
    fun keepOnlyPrimaryCaret(editor: Editor) = HelixSelectionMotions.keepOnlyPrimaryCaret(editor)
    fun copySelectionOnNextLine(editor: Editor, count: Int = 1) =
        HelixSelectionMotions.copySelectionOnNextLine(editor, count)
    fun copySelectionOnPrevLine(editor: Editor, count: Int = 1) =
        HelixSelectionMotions.copySelectionOnPrevLine(editor, count)
    fun removePrimarySelection(editor: Editor) = HelixSelectionMotions.removePrimarySelection(editor)
    fun rotateSelections(editor: Editor, forward: Boolean) = HelixSelectionMotions.rotateSelections(editor, forward)
    fun splitSelectionOnNewlines(editor: Editor) = HelixSelectionMotions.splitSelectionOnNewlines(editor)
    fun extendToLineBounds(editor: Editor, count: Int = 1) = HelixSelectionMotions.extendToLineBounds(editor, count)
    fun shrinkToLineBounds(editor: Editor) = HelixSelectionMotions.shrinkToLineBounds(editor)

    fun getPageSize(editor: Editor): Int = HelixPageMotions.getPageSize(editor)
    fun pageDown(editor: Editor, count: Int = 1) = HelixPageMotions.pageDown(editor, count)
    fun pageUp(editor: Editor, count: Int = 1) = HelixPageMotions.pageUp(editor, count)
    fun halfPageDown(editor: Editor, count: Int = 1) = HelixPageMotions.halfPageDown(editor, count)
    fun halfPageUp(editor: Editor, count: Int = 1) = HelixPageMotions.halfPageUp(editor, count)

    fun findCharMotion(editor: Editor, motion: Char, targetChar: Char, count: Int = 1): Boolean =
        HelixFindCharMotions.findCharMotion(editor, motion, targetChar, count)

    fun moveParagraph(editor: Editor, forward: Boolean, count: Int = 1) =
        HelixJumpMotions.moveParagraph(editor, forward, count)
    fun addNewline(editor: Editor, below: Boolean, count: Int = 1) = HelixJumpMotions.addNewline(editor, below, count)
    fun moveComment(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveComment(editor, forward, count)
    fun moveFunction(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveFunction(editor, forward, count)
    fun moveType(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveType(editor, forward, count)
    fun moveParameter(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveParameter(editor, forward, count)
    fun moveEntry(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveEntry(editor, forward, count)
    fun moveTest(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveTest(editor, forward, count)
    fun moveDiagnostic(editor: Editor, forward: Boolean, count: Int = 1, toEnd: Boolean = false): Boolean =
        HelixJumpMotions.moveDiagnostic(editor, forward, count, toEnd)
    fun moveChange(editor: Editor, forward: Boolean, count: Int = 1, toEnd: Boolean = false): Boolean =
        HelixJumpMotions.moveChange(editor, forward, count, toEnd)
    fun moveConflict(editor: Editor, forward: Boolean, count: Int = 1): Boolean =
        HelixJumpMotions.moveConflict(editor, forward, count)
    fun matchBrackets(editor: Editor, count: Int = 1): Boolean = HelixJumpMotions.matchBrackets(editor, count)
    fun moveXmlElement(editor: Editor, forward: Boolean, count: Int = 1) =
        HelixJumpMotions.moveXmlElement(editor, forward, count)
    fun moveVisualDown(editor: Editor, count: Int = 1) = HelixVisualMotions.moveVisualDown(editor, count)
    fun moveVisualUp(editor: Editor, count: Int = 1) = HelixVisualMotions.moveVisualUp(editor, count)
}
