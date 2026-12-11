// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.command.HelixDirectoryManager
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

/**
 * Reflows selections or paragraphs to `[editor].text-width` (or explicit `:reflow <width>`),
 * falling back to IntelliJ's native `FillParagraph` when no width is configured.
 */
object HelixReflowActions {

    private data class LineSpan(val startLine: Int, val endLine: Int, val hadSelection: Boolean, val caretIndex: Int)

    private val COMMENT_PREFIX_REGEX = Regex("""^(\s*(?:///|//!|//|#|--|;;|;|\*(?!\S)|>)+[ \t]?)""")
    private val INDENT_REGEX = Regex("""^(\s*)""")

    fun reflow(editor: Editor, arg: String = ""): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false

        val trimmedArg = arg.trim()
        val explicitWidth = if (trimmedArg.isNotEmpty()) {
            val parsed = trimmedArg.toIntOrNull()
            if (parsed == null || parsed < 1) {
                HelixDirectoryManager.setStatus(
                    editor,
                    HelixBundle.message("status.reflow.invalidWidth", trimmedArg),
                )
                return false
            }
            parsed
        } else {
            null
        }

        val targetWidth = explicitWidth ?: HelixEffectiveSettings.getEffectiveTextWidth(editor.project)
        if (targetWidth == null) {
            return HelixActionDelegate.executeAction("FillParagraph", editor)
        }

        val doc = editor.document
        if (doc.lineCount == 0) return true

        val spans = collectLineSpans(editor, doc)
        if (spans.isEmpty()) return true

        val isSelectMode = HelixStateManager.get(editor)?.mode == HelixMode.SELECT
        val primaryCaret = editor.caretModel.primaryCaret

        WriteCommandAction.runWriteCommandAction(editor.project) {
            // Process from bottom to top to preserve earlier line offsets
            val sortedSpans = spans.sortedByDescending { it.startLine }
            val updatedRanges = ArrayList<Triple<Int, Int, Int>>(sortedSpans.size)

            for (span in sortedSpans) {
                val startOffset = doc.getLineStartOffset(span.startLine)
                val endOffset = doc.getLineEndOffset(span.endLine)
                val original = doc.getText(com.intellij.openapi.util.TextRange(startOffset, endOffset))
                val reflowed = reflowBlock(original, targetWidth)
                if (reflowed != original) {
                    doc.replaceString(startOffset, endOffset, reflowed)
                }
                updatedRanges.add(Triple(span.caretIndex, startOffset, startOffset + reflowed.length))
            }

            if (updatedRanges.size == 1) {
                val (_, start, end) = updatedRanges[0]
                if (isSelectMode || spans[0].hadSelection) {
                    primaryCaret.setSelection(start, end)
                    primaryCaret.moveToOffset(end)
                } else {
                    primaryCaret.removeSelection()
                    primaryCaret.moveToOffset(start)
                }
            }
        }
        return true
    }

    private fun collectLineSpans(editor: Editor, doc: Document): List<LineSpan> {
        val raw = editor.caretModel.allCarets.mapIndexed { idx, caret ->
            if (caret.hasSelection()) {
                val sLine = doc.getLineNumber(caret.selectionStart)
                var eLine = doc.getLineNumber(caret.selectionEnd)
                if (eLine > sLine && caret.selectionEnd == doc.getLineStartOffset(eLine)) {
                    eLine--
                }
                LineSpan(sLine, eLine, hadSelection = true, caretIndex = idx)
            } else {
                val line = doc.getLineNumber(caret.offset.coerceIn(0, doc.textLength))
                expandParagraphRange(doc, line, idx)
            }
        }
        // Merge overlapping or adjacent line spans
        val sorted = raw.sortedBy { it.startLine }
        val merged = mutableListOf<LineSpan>()
        for (span in sorted) {
            val prev = merged.lastOrNull()
            if (prev != null && span.startLine <= prev.endLine + 1) {
                merged[merged.lastIndex] = prev.copy(
                    endLine = maxOf(prev.endLine, span.endLine),
                    hadSelection = prev.hadSelection || span.hadSelection,
                )
            } else {
                merged.add(span)
            }
        }
        return merged
    }

    private fun expandParagraphRange(doc: Document, centerLine: Int, caretIndex: Int): LineSpan {
        if (isLineBlankOrEmptyPrefix(getLineText(doc, centerLine))) {
            return LineSpan(centerLine, centerLine, hadSelection = false, caretIndex = caretIndex)
        }
        var start = centerLine
        while (start > 0 && !isLineBlankOrEmptyPrefix(getLineText(doc, start - 1))) {
            start--
        }
        var end = centerLine
        while (end < doc.lineCount - 1 && !isLineBlankOrEmptyPrefix(getLineText(doc, end + 1))) {
            end++
        }
        return LineSpan(start, end, hadSelection = false, caretIndex = caretIndex)
    }

    private fun getLineText(doc: Document, line: Int): String = doc.getText(
        com.intellij.openapi.util.TextRange(doc.getLineStartOffset(line), doc.getLineEndOffset(line)),
    )

    private fun isLineBlankOrEmptyPrefix(line: String): Boolean {
        val prefix = detectLinePrefix(line)
        return line.substring(prefix.length).isBlank()
    }

    private fun detectLinePrefix(line: String): String {
        val commentMatch = COMMENT_PREFIX_REGEX.find(line)
        if (commentMatch != null) return commentMatch.groupValues[1]
        val indentMatch = INDENT_REGEX.find(line)
        return indentMatch?.groupValues?.get(1) ?: ""
    }

    internal fun reflowBlock(text: String, width: Int): String {
        val lines = text.split("\n")
        val outputParagraphs = mutableListOf<String>()
        val currentParagraph = mutableListOf<String>()

        fun flushParagraph() {
            if (currentParagraph.isEmpty()) return
            outputParagraphs.add(reflowParagraphLines(currentParagraph, width))
            currentParagraph.clear()
        }

        for (line in lines) {
            if (isLineBlankOrEmptyPrefix(line)) {
                flushParagraph()
                outputParagraphs.add(line.trimEnd())
            } else {
                currentParagraph.add(line)
            }
        }
        flushParagraph()

        return outputParagraphs.joinToString("\n")
    }

    private fun reflowParagraphLines(lines: List<String>, width: Int): String {
        val firstLine = lines.first()
        val prefix = detectLinePrefix(firstLine)
        val trimmedPrefix = prefix.trimEnd()

        val words = lines.flatMap { line ->
            val linePrefix = detectLinePrefix(line)
            val body = if (linePrefix == prefix || linePrefix.trimEnd() == trimmedPrefix) {
                line.substring(linePrefix.length)
            } else {
                line.trimStart()
            }
            body.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        }

        if (words.isEmpty()) return trimmedPrefix

        val wrappedLines = mutableListOf<String>()
        val currentLine = StringBuilder(prefix)
        var hasWordOnLine = false

        for (word in words) {
            if (!hasWordOnLine) {
                currentLine.append(word)
                hasWordOnLine = true
            } else if (currentLine.length + 1 + word.length <= width) {
                currentLine.append(' ').append(word)
            } else {
                wrappedLines.add(currentLine.toString())
                currentLine.setLength(0)
                currentLine.append(prefix).append(word)
            }
        }
        if (hasWordOnLine) {
            wrappedLines.add(currentLine.toString())
        }
        return wrappedLines.joinToString("\n")
    }
}
