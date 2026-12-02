// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixIdentifierCase
import java.awt.Point
import java.awt.Rectangle

enum class JumpTargetKind {
    WORD,
    SUBWORD,
    LINE_START,
    LINE_END,
}

internal object HelixJumpTargets {

    private val WORD_REGEX = Regex("""\b\w+""")

    fun findVisibleTargets(editor: Editor, kind: JumpTargetKind): List<Pair<Int, Int>> {
        val document = editor.document
        val text = document.charsSequence
        if (text.isEmpty() || document.lineCount == 0) return emptyList()

        val visibleArea = editor.scrollingModel.visibleArea
        val (startLine, endLine) = resolveVisibleLineRange(editor, visibleArea)
        val result = mutableListOf<Pair<Int, Int>>()

        for (line in startLine..endLine) {
            val lineStart = document.getLineStartOffset(line)
            val lineEnd = document.getLineEndOffset(line)
            if (!isLineVisible(editor, lineStart, lineEnd)) continue

            when (kind) {
                JumpTargetKind.WORD -> collectWordRanges(editor, text, lineStart, lineEnd, visibleArea, result)
                JumpTargetKind.SUBWORD -> collectSubwordRanges(editor, text, lineStart, lineEnd, visibleArea, result)
                JumpTargetKind.LINE_START -> collectLineStart(editor, text, lineStart, lineEnd, visibleArea, result)
                JumpTargetKind.LINE_END -> collectLineEnd(editor, text, lineStart, lineEnd, visibleArea, result)
            }
        }
        return result
    }

    private fun resolveVisibleLineRange(editor: Editor, visibleArea: Rectangle): Pair<Int, Int> {
        val lineCount = editor.document.lineCount
        if (visibleArea.height <= 0) {
            return 0 to (lineCount - 1)
        }
        val startL = editor.xyToLogicalPosition(Point(0, visibleArea.y)).line
        val endL = editor.xyToLogicalPosition(Point(0, visibleArea.y + visibleArea.height)).line
        return startL.coerceIn(0, lineCount - 1) to endL.coerceIn(0, lineCount - 1)
    }

    private fun collectWordRanges(
        editor: Editor,
        text: CharSequence,
        lineStart: Int,
        lineEnd: Int,
        visibleArea: Rectangle,
        out: MutableList<Pair<Int, Int>>,
    ) {
        val lineText = text.subSequence(lineStart, lineEnd)
        for (match in WORD_REGEX.findAll(lineText)) {
            val wordOffset = lineStart + match.range.first
            val wordEndOffset = lineStart + match.range.last + 1
            if (isOffsetVisible(editor, wordOffset, visibleArea)) {
                out.add(wordOffset to wordEndOffset)
            }
        }
    }

    private fun collectSubwordRanges(
        editor: Editor,
        text: CharSequence,
        lineStart: Int,
        lineEnd: Int,
        visibleArea: Rectangle,
        out: MutableList<Pair<Int, Int>>,
    ) {
        val lineText = text.subSequence(lineStart, lineEnd)
        val subwords = mutableListOf<Pair<Int, Int>>()
        for (match in WORD_REGEX.findAll(lineText)) {
            subwords.clear()
            val wordStart = lineStart + match.range.first
            val wordEnd = lineStart + match.range.last + 1
            splitWordIntoSubwords(text, wordStart, wordEnd, subwords)
            for ((subStart, subEnd) in subwords) {
                if (isOffsetVisible(editor, subStart, visibleArea)) {
                    out.add(subStart to subEnd)
                }
            }
        }
    }

    internal fun splitWordIntoSubwords(
        text: CharSequence,
        wordStart: Int,
        wordEnd: Int,
        out: MutableList<Pair<Int, Int>>,
    ) {
        var segStart = -1
        for (i in wordStart until wordEnd) {
            if (text[i] != '_') {
                if (segStart == -1) segStart = i
            } else if (segStart != -1) {
                splitCamelSegment(text, segStart, i, out)
                segStart = -1
            }
        }
        if (segStart != -1) {
            splitCamelSegment(text, segStart, wordEnd, out)
        }
        if (out.isEmpty() && wordEnd > wordStart) {
            out.add(wordStart to wordEnd)
        }
    }

    private fun splitCamelSegment(text: CharSequence, segStart: Int, segEnd: Int, out: MutableList<Pair<Int, Int>>) {
        var subStart = segStart
        for (i in segStart + 1 until segEnd) {
            val prev = text[i - 1]
            val curr = text[i]
            val next = if (i + 1 < segEnd) text[i + 1] else null
            if (HelixIdentifierCase.isCamelBoundary(prev, curr, next)) {
                out.add(subStart to i)
                subStart = i
            }
        }
        out.add(subStart to segEnd)
    }

    private fun collectLineStart(
        editor: Editor,
        text: CharSequence,
        lineStart: Int,
        lineEnd: Int,
        visibleArea: Rectangle,
        out: MutableList<Pair<Int, Int>>,
    ) {
        var idx = lineStart
        while (idx < lineEnd && text[idx].isWhitespace()) {
            idx++
        }
        if (idx < lineEnd && isOffsetVisible(editor, idx, visibleArea)) {
            out.add(idx to idx)
        }
    }

    private fun collectLineEnd(
        editor: Editor,
        text: CharSequence,
        lineStart: Int,
        lineEnd: Int,
        visibleArea: Rectangle,
        out: MutableList<Pair<Int, Int>>,
    ) {
        val hasContent = (lineStart until lineEnd).any { !text[it].isWhitespace() }
        if (hasContent && isOffsetVisible(editor, lineEnd, visibleArea)) {
            out.add(lineEnd to lineEnd)
        }
    }

    private fun isLineVisible(editor: Editor, lineStart: Int, lineEnd: Int): Boolean {
        if (lineEnd <= lineStart) return false
        val folding = editor.foldingModel
        return !(folding.isOffsetCollapsed(lineStart) && folding.isOffsetCollapsed(lineEnd - 1))
    }

    private fun isOffsetVisible(editor: Editor, offset: Int, visibleArea: Rectangle): Boolean {
        if (editor.foldingModel.isOffsetCollapsed(offset)) return false
        if (visibleArea.width <= 0) return true
        val p = editor.offsetToPoint2D(offset)
        return p.x >= visibleArea.x && p.x <= visibleArea.x + visibleArea.width
    }
}
