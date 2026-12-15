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

    private fun isSelectionBackward(caret: Caret): Boolean {
        if (!caret.hasSelection()) return false
        val recorded = caret.getUserData(recordedAnchorKey)
        if (recorded != null && matchesRecordedState(recorded, caret)) {
            return recorded.anchor == caret.selectionEnd
        }
        return caret.offset < caret.leadSelectionOffset
    }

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
        val prevSelStart = caret.selectionStart
        val prevSelEnd = caret.selectionEnd
        val prevWasBackward = isSelectionBackward(caret)
        caret.moveToOffset(clampedHead)
        if (clampedHead >= clampedAnchor) {
            val wasBackward = hadSelection && prevWasBackward && clampedAnchor == prevSelEnd
            val effectiveAnchor = if (wasBackward && clampedAnchor > 0) clampedAnchor - 1 else clampedAnchor
            val endOffset = if (clampedHead < docLen) clampedHead + 1 else docLen
            caret.setSelection(null, effectiveAnchor, null, endOffset)
            recordAnchor(caret, effectiveAnchor)
        } else {
            val wasForward = hadSelection && !prevWasBackward && clampedAnchor == prevSelStart
            val effectiveAnchor = if ((!hadSelection || wasForward) && clampedAnchor < docLen) {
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
        isSelect: Boolean,
        hadSelection: Boolean,
        anchor: Int = fromBracket,
    ) {
        if (!isSelect) {
            caret.moveToOffset(toBracket)
            caret.removeSelection()
            return
        }

        val effectiveAnchor = if (hadSelection) anchor else fromBracket
        setInclusiveSelection(caret, effectiveAnchor, toBracket)
    }

    fun getLineEndWithNewline(doc: Document, line: Int): Int = if (line + 1 < doc.lineCount) {
        doc.getLineStartOffset(line + 1)
    } else {
        doc.getLineEndOffset(line)
    }

    fun isLineEnding(c: Char): Boolean = c == '\n' || c == '\r'

    fun isHorizontalWhitespace(c: Char): Boolean = c.isWhitespace() && !isLineEnding(c)
}
