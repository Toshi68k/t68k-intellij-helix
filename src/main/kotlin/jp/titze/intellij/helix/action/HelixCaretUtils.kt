// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.editor.CaretState
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType

data class HelixCaretSnapshot(
    val offset: Int,
    val selectionStart: Int,
    val selectionEnd: Int,
    val isForward: Boolean = offset >= selectionEnd || selectionStart == selectionEnd,
    val isPrimary: Boolean = false,
)

object HelixCaretUtils {

    fun captureCarets(editor: Editor): List<HelixCaretSnapshot> {
        val primaryCaret = editor.caretModel.primaryCaret
        return editor.caretModel.allCarets.map { caret ->
            val hasSelection = caret.hasSelection()
            val selStart = if (hasSelection) caret.selectionStart else caret.offset
            val selEnd = if (hasSelection) caret.selectionEnd else caret.offset
            HelixCaretSnapshot(
                offset = caret.offset,
                selectionStart = selStart,
                selectionEnd = selEnd,
                isForward = !hasSelection || caret.offset >= caret.leadSelectionOffset,
                isPrimary = caret == primaryCaret,
            )
        }
    }

    fun restoreCarets(editor: Editor, snapshot: List<HelixCaretSnapshot>, scrollToCaret: Boolean = true) {
        if (snapshot.isEmpty()) return
        val ordered = orderPrimaryLast(snapshot)
        val caretStates = ordered.map { toCaretState(editor, it) }
        val success = try {
            editor.caretModel.setCaretsAndSelections(caretStates)
            true
        } catch (_: Exception) {
            false
        }
        if (!success || editor.caretModel.caretCount != ordered.size) {
            editor.caretModel.removeSecondaryCarets()
            val primary = editor.caretModel.primaryCaret
            val first = ordered.first()
            applySnapshotToCaret(primary, first)
            for (item in ordered.drop(1)) {
                val caret = editor.caretModel.addCaret(editor.offsetToVisualPosition(item.offset))
                if (caret != null) {
                    applySnapshotToCaret(caret, item)
                }
            }
        }
        if (scrollToCaret) {
            editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        }
        jp.titze.intellij.helix.state.HelixStateManager.get(editor)?.let {
            jp.titze.intellij.helix.state.HelixStateManager.updateCursor(editor, it.mode)
        }
    }

    private fun orderPrimaryLast(snapshot: List<HelixCaretSnapshot>): List<HelixCaretSnapshot> {
        val primaryIndex = snapshot.indexOfLast { it.isPrimary }
        if (primaryIndex < 0 || primaryIndex == snapshot.lastIndex) return snapshot
        return snapshot.filterIndexed { index, _ -> index != primaryIndex } + snapshot[primaryIndex]
    }

    private fun toCaretState(editor: Editor, snap: HelixCaretSnapshot): CaretState {
        val (anchorOffset, headOffset) = selectionAnchorAndHead(snap)
        return CaretState(
            editor.offsetToLogicalPosition(snap.offset),
            editor.offsetToLogicalPosition(anchorOffset),
            editor.offsetToLogicalPosition(headOffset),
        )
    }

    private fun applySnapshotToCaret(caret: com.intellij.openapi.editor.Caret, snap: HelixCaretSnapshot) {
        val (anchorOffset, headOffset) = selectionAnchorAndHead(snap)
        caret.moveToOffset(snap.offset)
        if (anchorOffset == headOffset) {
            caret.removeSelection()
        } else {
            caret.setSelection(null, anchorOffset, null, headOffset)
        }
    }

    private fun selectionAnchorAndHead(snap: HelixCaretSnapshot): Pair<Int, Int> {
        val hasSelection = snap.selectionEnd > snap.selectionStart
        return if (!hasSelection || snap.isForward) {
            snap.selectionStart to snap.selectionEnd
        } else {
            snap.selectionEnd to snap.selectionStart
        }
    }

    fun applyCarets(editor: Editor, matches: List<Pair<Int, Int>>) {
        if (matches.isEmpty()) return
        val caretStates = matches.map { (start, end) ->
            CaretState(
                editor.offsetToLogicalPosition(end),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(end),
            )
        }
        val success = try {
            editor.caretModel.setCaretsAndSelections(caretStates)
            true
        } catch (_: Exception) {
            false
        }
        if (!success || editor.caretModel.caretCount != matches.size) {
            editor.caretModel.removeSecondaryCarets()
            val primary = editor.caretModel.primaryCaret
            val first = matches.first()
            primary.moveToOffset(first.second)
            primary.setSelection(first.first, first.second)
            for ((first1, second) in matches.drop(1)) {
                val caret = editor.caretModel.addCaret(editor.offsetToVisualPosition(second))
                if (caret != null) {
                    caret.moveToOffset(second)
                    caret.setSelection(first1, second)
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        jp.titze.intellij.helix.state.HelixStateManager.get(editor)?.let {
            jp.titze.intellij.helix.state.HelixStateManager.updateCursor(editor, it.mode)
        }
    }
}
