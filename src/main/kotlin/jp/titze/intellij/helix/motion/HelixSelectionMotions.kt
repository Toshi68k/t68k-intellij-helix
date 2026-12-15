// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

object HelixSelectionMotions {

    /**
     * ;: Collapse selection to single cursor
     */
    fun collapseSelection(editor: Editor) {
        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val offset = if (caret.hasSelection() && caret.offset == caret.selectionEnd) {
                (caret.selectionEnd - 1).coerceAtLeast(caret.selectionStart)
            } else {
                caret.offset
            }
            caret.removeSelection()
            caret.moveToOffset(offset)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * Alt+;: Flip selection anchor and cursor
     */
    fun flipSelection(editor: Editor) {
        HelixMotionUtils.runForEachCaret(editor) { caret ->
            if (caret.hasSelection()) {
                val start = caret.selectionStart
                val end = caret.selectionEnd
                val cursor = caret.offset
                if (cursor == start) {
                    val wasExclusive = HelixMotionUtils.isRecordedExclusive(caret)
                    val newCursor = if (wasExclusive) end else (end - 1).coerceAtLeast(start)
                    caret.moveToOffset(newCursor)
                    caret.setSelection(null, start, null, end)
                    HelixMotionUtils.recordAnchor(caret, start, isExclusive = wasExclusive)
                } else {
                    val isExclusive = cursor == end
                    caret.moveToOffset(start)
                    caret.setSelection(null, end, null, start)
                    HelixMotionUtils.recordAnchor(caret, end, isExclusive = isExclusive)
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * ,: Keep only primary caret
     */
    fun keepOnlyPrimaryCaret(editor: Editor) {
        editor.caretModel.removeSecondaryCarets()
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * C: Copy selection to next line (supports count)
     */
    fun copySelectionOnNextLine(editor: Editor, count: Int = 1) {
        copySelectionLineDelta(editor, delta = 1, count = count)
    }

    /**
     * Alt+C: Copy selection to previous line (supports count)
     */
    fun copySelectionOnPrevLine(editor: Editor, count: Int = 1) {
        copySelectionLineDelta(editor, delta = -1, count = count)
    }

    private data class CaretCoords(
        val headLine: Int,
        val headCol: Int,
        val headLineLen: Int,
        val anchorLine: Int,
        val anchorCol: Int,
        val anchorLineLen: Int,
        val trailing: Int,
        val selEndOnSameLine: Boolean,
        val hasSelection: Boolean,
    )

    private data class CopyTarget(
        val headOffset: Int,
        val anchorOffset: Int,
        val selectionEndOffset: Int,
        val hasSelection: Boolean,
    )

    private fun copySelectionLineDelta(editor: Editor, delta: Int, count: Int) {
        val doc = editor.document
        if (doc.lineCount == 0) return
        val steps = count.coerceAtLeast(1)

        var lastAddedCaret: Caret? = null

        repeat(steps) {
            val currentCarets = editor.caretModel.allCarets.toList()
            val newCaretTargets = currentCarets.mapNotNull { caret ->
                findCopyTarget(doc, caretCoords(doc, caret), delta)
            }

            for (target in newCaretTargets) {
                val alreadyExists = editor.caretModel.allCarets.any { caretMatchesTarget(it, target) }
                if (!alreadyExists) {
                    val newCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(target.headOffset), false)
                    if (newCaret != null) {
                        applyCopiedCaret(
                            newCaret,
                            target.headOffset,
                            target.anchorOffset,
                            target.selectionEndOffset,
                            target.hasSelection,
                        )
                        lastAddedCaret = newCaret
                    }
                }
            }
        }

        if (lastAddedCaret != null && editor.caretModel.allCarets.contains(lastAddedCaret)) {
            val carets = editor.caretModel.allCarets
            val primaryTarget = if (delta > 0) {
                carets.maxByOrNull { it.offset }
            } else {
                carets.minByOrNull { it.offset }
            }
            if (primaryTarget != null && primaryTarget != editor.caretModel.primaryCaret) {
                makeCaretPrimary(editor, primaryTarget)
            }
        }

        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun caretCoords(doc: Document, caret: Caret): CaretCoords {
        val headOffset = caret.offset
        val hasSelection = caret.hasSelection()
        val anchorOffset = if (hasSelection) caret.leadSelectionOffset else headOffset
        val isForward = hasSelection && headOffset >= anchorOffset
        val trailing = if (isForward) (caret.selectionEnd - headOffset).coerceAtLeast(0) else 0

        val headLine = doc.getLineNumber(headOffset)
        val headStart = doc.getLineStartOffset(headLine)
        val anchorLine = doc.getLineNumber(anchorOffset)
        val anchorStart = doc.getLineStartOffset(anchorLine)
        val selEndOnSameLine = trailing > 0 && doc.getLineNumber(caret.selectionEnd) == headLine

        return CaretCoords(
            headLine = headLine,
            headCol = headOffset - headStart,
            headLineLen = doc.getLineEndOffset(headLine) - headStart,
            anchorLine = anchorLine,
            anchorCol = anchorOffset - anchorStart,
            anchorLineLen = doc.getLineEndOffset(anchorLine) - anchorStart,
            trailing = trailing,
            selEndOnSameLine = selEndOnSameLine,
            hasSelection = hasSelection,
        )
    }

    private fun findCopyTarget(doc: Document, coords: CaretCoords, delta: Int): CopyTarget? {
        var step = 1
        while (true) {
            val targetHeadLine = coords.headLine + delta * step
            val targetAnchorLine = coords.anchorLine + delta * step
            if (targetHeadLine !in 0 until doc.lineCount || targetAnchorLine !in 0 until doc.lineCount) {
                return null
            }

            val headStart = doc.getLineStartOffset(targetHeadLine)
            val headLen = doc.getLineEndOffset(targetHeadLine) - headStart
            val anchorStart = doc.getLineStartOffset(targetAnchorLine)
            val anchorLen = doc.getLineEndOffset(targetAnchorLine) - anchorStart

            val requiredHeadCol = if (coords.selEndOnSameLine) coords.headCol + coords.trailing else coords.headCol
            val headFits = lineFitsColumn(requiredHeadCol, coords.headLineLen, headLen, coords.hasSelection)
            val anchorFits = lineFitsColumn(coords.anchorCol, coords.anchorLineLen, anchorLen, coords.hasSelection)
            if (headFits && anchorFits) {
                val targetHeadOffset = headStart + coords.headCol
                val targetSelectionEndOffset = if (coords.trailing > 0) {
                    (targetHeadOffset + coords.trailing).coerceAtMost(doc.textLength)
                } else {
                    targetHeadOffset
                }
                return CopyTarget(
                    headOffset = targetHeadOffset,
                    anchorOffset = anchorStart + coords.anchorCol,
                    selectionEndOffset = targetSelectionEndOffset,
                    hasSelection = coords.hasSelection,
                )
            }
            step++
        }
    }

    private fun lineFitsColumn(col: Int, sourceLineLen: Int, targetLineLen: Int, hasSelection: Boolean): Boolean =
        if (hasSelection || col >= sourceLineLen) {
            targetLineLen >= col
        } else {
            targetLineLen > col
        }

    private fun caretMatchesTarget(caret: Caret, target: CopyTarget): Boolean {
        if (caret.offset != target.headOffset) return false
        if (!target.hasSelection) return true
        return caret.hasSelection() && caret.leadSelectionOffset == target.anchorOffset
    }

    private fun applyCopiedCaret(
        caret: Caret,
        headOffset: Int,
        anchorOffset: Int,
        selectionEndOffset: Int,
        hasSelection: Boolean,
    ) {
        caret.moveToOffset(headOffset)
        if (!hasSelection) {
            caret.removeSelection()
            return
        }
        if (headOffset >= anchorOffset && selectionEndOffset > anchorOffset) {
            caret.setSelection(null, anchorOffset, null, selectionEndOffset)
            HelixMotionUtils.recordAnchor(caret, anchorOffset)
        } else if (headOffset < anchorOffset) {
            caret.setSelection(null, anchorOffset, null, headOffset)
            HelixMotionUtils.recordAnchor(caret, anchorOffset)
        } else {
            caret.removeSelection()
        }
    }

    private fun makeCaretPrimary(editor: Editor, targetCaret: Caret) {
        if (targetCaret == editor.caretModel.primaryCaret) return
        val offset = targetCaret.offset
        val hasSel = targetCaret.hasSelection()
        val anchor = if (hasSel) targetCaret.leadSelectionOffset else offset
        val selectionEnd = if (hasSel && offset >= anchor) targetCaret.selectionEnd else offset

        editor.caretModel.removeCaret(targetCaret)
        val newPrimary = editor.caretModel.addCaret(editor.offsetToVisualPosition(offset), true)
        if (newPrimary != null) {
            applyCopiedCaret(newPrimary, offset, anchor, selectionEnd, hasSel)
        }
        HelixStateManager.get(editor)?.let { HelixStateManager.updateCursor(editor, it.mode) }
    }

    /**
     * Alt+,: Remove primary selection
     */
    fun removePrimarySelection(editor: Editor) {
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        if (carets.size <= 1) return

        val primary = editor.caretModel.primaryCaret
        val currentIndex = carets.indexOf(primary)
        val nextCaret = if (currentIndex == -1) carets.first() else carets[(currentIndex + 1) % carets.size]

        editor.caretModel.removeCaret(primary)
        makeCaretPrimary(editor, nextCaret)
        HelixStateManager.get(editor)?.let { HelixStateManager.updateCursor(editor, it.mode) }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * ): Rotate main selection forward
     * (: Rotate main selection backward
     */
    fun rotateSelections(editor: Editor, forward: Boolean) {
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        if (carets.size <= 1) return

        val primary = editor.caretModel.primaryCaret
        val currentIndex = carets.indexOf(primary)
        val targetIndex = if (forward) {
            if (currentIndex == -1) 0 else (currentIndex + 1) % carets.size
        } else {
            if (currentIndex == -1) carets.size - 1 else (currentIndex - 1 + carets.size) % carets.size
        }

        val targetCaret = carets[targetIndex]
        makeCaretPrimary(editor, targetCaret)
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * Alt+s: Split selection on newlines
     */
    fun splitSelectionOnNewlines(editor: Editor) {
        val doc = editor.document
        val carets = editor.caretModel.allCarets.toList()
        val subselections = mutableListOf<Triple<Int, Int, Boolean>>() // anchor, head, hasSel

        for (caret in carets) {
            if (!caret.hasSelection()) {
                subselections.add(Triple(caret.offset, caret.offset, false))
                continue
            }
            val start = caret.selectionStart
            val end = caret.selectionEnd
            val isReverse = caret.offset < caret.leadSelectionOffset
            val startLine = doc.getLineNumber(start)
            val endLine = doc.getLineNumber(end)

            if (startLine == endLine) {
                val anchor = if (isReverse) end else start
                val head = if (isReverse) start else end
                subselections.add(Triple(anchor, head, true))
            } else {
                for (line in startLine..endLine) {
                    val lineStart = doc.getLineStartOffset(line)
                    val lineEnd = doc.getLineEndOffset(line)
                    val subStart = if (line == startLine) maxOf(start, lineStart) else lineStart
                    val subEnd = if (line == endLine) minOf(end, lineEnd) else lineEnd

                    // Skip zero-width subselection at endLine if it only touched col 0 due to preceding newline
                    if (line == endLine && subStart == subEnd && end == lineStart) {
                        continue
                    }

                    val anchor = if (isReverse) subEnd else subStart
                    val head = if (isReverse) subStart else subEnd
                    val hasSelection = anchor != head
                    subselections.add(Triple(anchor, head, hasSelection))
                }
            }
        }

        if (subselections.isEmpty()) return

        // Deduplicate subselections by (head, anchor)
        val distinct = subselections.distinctBy { it.second to it.first }.sortedBy { it.second }

        // Set the carets
        editor.caretModel.removeSecondaryCarets()
        val primary = editor.caretModel.primaryCaret
        val first = distinct.first()
        primary.moveToOffset(first.second)
        if (first.third) {
            primary.setSelection(first.first, first.second)
        } else {
            primary.removeSelection()
        }

        for ((first1, second, third) in distinct.drop(1)) {
            val newCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(second), false)
            if (newCaret != null) {
                newCaret.moveToOffset(second)
                if (third) {
                    newCaret.setSelection(first1, second)
                } else {
                    newCaret.removeSelection()
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    /**
     * X: Extend selection to line bounds (including trailing newline).
     */
    fun extendToLineBounds(editor: Editor, count: Int = 1) {
        val doc = editor.document
        if (doc.textLength == 0 || doc.lineCount == 0) return
        val steps = count.coerceAtLeast(1)

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val selStart = caret.selectionStart
            val selEnd = caret.selectionEnd
            val isForward = caret.offset >= caret.leadSelectionOffset

            val startLine = doc.getLineNumber(selStart)
            val baseEndLine = if (caret.hasSelection()) {
                doc.getLineNumber((selEnd - 1).coerceAtLeast(selStart))
            } else {
                startLine
            }
            val targetEndLine = (baseEndLine + steps - 1).coerceAtMost(doc.lineCount - 1)

            val newLineStart = doc.getLineStartOffset(startLine)
            val newLineEnd = HelixMotionUtils.getLineEndWithNewline(doc, targetEndLine)

            if (isForward) {
                val caretOffset = (newLineEnd - 1).coerceAtLeast(newLineStart)
                caret.moveToOffset(caretOffset)
                caret.setSelection(null, newLineStart, null, newLineEnd)
                HelixMotionUtils.recordAnchor(caret, newLineStart)
            } else {
                caret.moveToOffset(newLineStart)
                caret.setSelection(null, newLineEnd, null, newLineStart)
                HelixMotionUtils.recordAnchor(caret, newLineEnd)
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    /**
     * Alt+x: Shrink selection to line bounds (excluding trailing line breaks).
     */
    fun shrinkToLineBounds(editor: Editor) {
        val doc = editor.document
        if (doc.textLength == 0) return
        val text = doc.charsSequence

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            if (caret.hasSelection()) {
                val start = caret.selectionStart
                var end = caret.selectionEnd
                val isForward = caret.offset >= caret.leadSelectionOffset

                while (end > start && (text[end - 1] == '\n' || text[end - 1] == '\r')) {
                    end--
                }

                if (end > start) {
                    if (isForward) {
                        caret.moveToOffset(end)
                        caret.setSelection(start, end)
                    } else {
                        caret.moveToOffset(start)
                        caret.setSelection(end, start)
                    }
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }
}
