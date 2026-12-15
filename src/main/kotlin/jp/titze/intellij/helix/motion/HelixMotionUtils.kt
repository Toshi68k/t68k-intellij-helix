// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.Key

internal object HelixMotionUtils {

    private data class RecordedAnchor(
        val selStart: Int,
        val selEnd: Int,
        val offset: Int,
        val anchor: Int,
        val isExclusive: Boolean = false,
    )

    private val recordedAnchorKey = Key.create<RecordedAnchor>("HELIX_RECORDED_ANCHOR")

    fun recordAnchor(caret: Caret, anchor: Int, isExclusive: Boolean = false) {
        if (!caret.hasSelection()) {
            caret.putUserData(recordedAnchorKey, null)
            return
        }
        caret.putUserData(
            recordedAnchorKey,
            RecordedAnchor(caret.selectionStart, caret.selectionEnd, caret.offset, anchor, isExclusive),
        )
    }

    fun isRecordedExclusive(caret: Caret): Boolean {
        if (!caret.hasSelection()) return false
        val recorded = caret.getUserData(recordedAnchorKey) ?: return false
        return matchesRecordedState(recorded, caret) && recorded.isExclusive
    }

    fun runForEachCaret(editor: Editor, action: (Caret) -> Unit) {
        editor.caretModel.runForEachCaret(action)
    }

    fun getHelixAnchor(caret: Caret): Int {
        if (!caret.hasSelection()) return caret.offset
        val recorded = caret.getUserData(recordedAnchorKey)
        if (recorded != null && matchesRecordedState(recorded, caret)) {
            return recorded.anchor
        }
        return if (caret.offset < caret.leadSelectionOffset) {
            caret.selectionEnd
        } else {
            caret.selectionStart
        }
    }

    private fun matchesRecordedState(recorded: RecordedAnchor, caret: Caret): Boolean =
        recorded.selStart == caret.selectionStart &&
            recorded.selEnd == caret.selectionEnd &&
            recorded.offset == caret.offset

    fun setInclusiveSelection(caret: Caret, anchor: Int, head: Int) {
        val docLen = caret.editor.document.textLength
        if (docLen == 0) {
            caret.moveToOffset(0)
            caret.removeSelection()
            return
        }
        val clampedHead = head.coerceIn(0, docLen)
        val clampedAnchor = anchor.coerceIn(0, docLen)
        val hadSelection = caret.hasSelection()
        caret.moveToOffset(clampedHead)
        if (clampedHead >= clampedAnchor) {
            val endOffset = if (clampedHead < docLen) clampedHead + 1 else docLen
            caret.setSelection(null, clampedAnchor, null, endOffset)
            recordAnchor(caret, clampedAnchor)
        } else {
            val effectiveAnchor = if (!hadSelection && clampedAnchor < docLen) {
                clampedAnchor + 1
            } else {
                clampedAnchor
            }
            caret.setSelection(null, effectiveAnchor, null, clampedHead)
            recordAnchor(caret, effectiveAnchor)
        }
    }

    fun applyMotion(caret: Caret, anchor: Int, targetOffset: Int, isSelect: Boolean) {
        if (isSelect) {
            setInclusiveSelection(caret, anchor, targetOffset)
        } else {
            caret.moveToOffset(targetOffset)
            caret.removeSelection()
        }
    }

    fun applySelectingMotion(caret: Caret, anchor: Int, targetOffset: Int, isInclusive: Boolean = false) {
        if (isInclusive) {
            setInclusiveSelection(caret, anchor, targetOffset)
        } else {
            caret.moveToOffset(targetOffset)
            if (anchor != targetOffset) {
                caret.setSelection(null, anchor, null, targetOffset)
            } else {
                caret.removeSelection()
            }
        }
    }

    fun isPairBracket(ch: Char): Boolean = when (ch) {
        '(', ')', '[', ']', '{', '}', '<', '>' -> true
        else -> false
    }

    fun applyBracketMotion(
        caret: Caret,
        fromBracket: Int,
        toBracket: Int,
        textLen: Int,
        isSelect: Boolean,
        hadSelection: Boolean,
        prevSelectionStart: Int,
        prevSelectionEnd: Int,
    ) {
        if (!isSelect) {
            caret.moveToOffset(toBracket)
            caret.removeSelection()
            return
        }

        val start = if (hadSelection) {
            minOf(prevSelectionStart, fromBracket, toBracket)
        } else {
            minOf(fromBracket, toBracket)
        }

        val end = if (hadSelection) {
            maxOf(prevSelectionEnd, fromBracket + 1, toBracket + 1).coerceAtMost(textLen)
        } else {
            (maxOf(fromBracket, toBracket) + 1).coerceAtMost(textLen)
        }

        if (toBracket >= fromBracket) {
            caret.moveToOffset(end)
            caret.setSelection(start, end)
        } else {
            caret.moveToOffset(start)
            caret.setSelection(end, start)
        }
    }

    fun getLineEndWithNewline(doc: Document, line: Int): Int = if (line + 1 < doc.lineCount) {
        doc.getLineStartOffset(line + 1)
    } else {
        doc.getLineEndOffset(line)
    }

    fun isLineEnding(c: Char): Boolean = c == '\n' || c == '\r'

    fun isHorizontalWhitespace(c: Char): Boolean = c.isWhitespace() && !isLineEnding(c)
}
