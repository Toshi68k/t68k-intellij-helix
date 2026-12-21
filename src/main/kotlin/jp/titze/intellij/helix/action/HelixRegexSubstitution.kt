// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.command.HelixDirectoryManager
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.settings.HelixEffectiveSettings

data class HelixRegexSubstitution(
    val wholeBuffer: Boolean,
    val pattern: String,
    val replacement: String,
    val globalFlag: Boolean,
    val caseInsensitiveFlag: Boolean,
)

object HelixRegexSubstitutionEngine {

    private data class PendingReplacement(val start: Int, val end: Int, val text: String)

    fun isSubstitutionPrefix(raw: String): Boolean {
        val clean = raw.trim().removePrefix(":")
        val body = when {
            clean.startsWith("%s") -> clean.substring(2)
            clean.startsWith("s") -> clean.substring(1)
            else -> return false
        }
        val delim = body.firstOrNull() ?: return false
        return isValidDelimiter(delim)
    }

    fun parse(raw: String, allowIncomplete: Boolean = false): HelixRegexSubstitution? {
        val clean = raw.trim().removePrefix(":")
        val wholeBuffer: Boolean
        val afterPrefix: String
        when {
            clean.startsWith("%s") -> {
                wholeBuffer = true
                afterPrefix = clean.substring(2)
            }

            clean.startsWith("s") -> {
                wholeBuffer = false
                afterPrefix = clean.substring(1)
            }

            else -> return null
        }

        val delim = afterPrefix.firstOrNull() ?: return null
        if (!isValidDelimiter(delim)) return null

        val parts = splitDelimitedParts(afterPrefix.substring(1), delim)
        val hasReplacement = parts.size >= 2
        if (!allowIncomplete && !hasReplacement) return null

        val pattern = parts[0]
        if (pattern.isEmpty()) return null

        val replacement = if (hasReplacement) parts[1] else ""
        val flags = if (parts.size >= 3) parts[2] else ""
        if (!allowIncomplete && !areValidFlags(flags)) return null

        return HelixRegexSubstitution(
            wholeBuffer = wholeBuffer,
            pattern = pattern,
            replacement = replacement,
            globalFlag = flags.contains('g'),
            caseInsensitiveFlag = flags.contains('i'),
        )
    }

    fun computePreview(
        editor: Editor,
        sub: HelixRegexSubstitution,
        maxCount: Int = HelixRegexActions.MAX_MATCH_COUNT,
    ): HelixRegexPreviewResult {
        if (editor.isDisposed || maxCount <= 0) {
            return HelixRegexPreviewResult(
                HelixRegexPreviewKind.SUBSTITUTE,
                emptyList(),
                emptyList(),
                0,
                isValidRegex = true,
            )
        }
        val regex = buildRegex(sub) ?: return HelixRegexPreviewResult(
            HelixRegexPreviewKind.SUBSTITUTE,
            emptyList(),
            emptyList(),
            0,
            isValidRegex = false,
        )

        val doc = editor.document
        val ranges = resolveTargetRanges(editor, sub.wholeBuffer)
        val matches = collectMatches(doc, regex, sub, ranges, maxCount)
        val highlightRanges = matches.map { TextRange(it.start, it.end) }

        return HelixRegexPreviewResult(
            kind = HelixRegexPreviewKind.SUBSTITUTE,
            keepRanges = emptyList(),
            secondaryRanges = highlightRanges,
            matchCount = matches.size,
            isValidRegex = true,
        )
    }

    fun apply(editor: Editor, sub: HelixRegexSubstitution): Boolean {
        if (editor.isDisposed || !HelixEditorEligibility.ensureWritable(editor)) return false
        val regex = buildRegex(sub) ?: run {
            HelixDirectoryManager.setStatus(editor, "Invalid regex: ${sub.pattern}")
            return false
        }

        val doc = editor.document
        val ranges = resolveTargetRanges(editor, sub.wholeBuffer)
        val replacements = collectMatches(doc, regex, sub, ranges, Int.MAX_VALUE)
        if (replacements.isEmpty()) {
            HelixDirectoryManager.setStatus(editor, "No matches for /${sub.pattern}/")
            return false
        }

        val descending = replacements.sortedByDescending { it.start }
        WriteCommandAction.runWriteCommandAction(editor.project) {
            for (item in descending) {
                doc.replaceString(item.start, item.end, item.text)
            }
        }
        HelixDirectoryManager.setStatus(editor, "Replaced ${replacements.size} match(es)")
        return true
    }

    private fun isValidDelimiter(ch: Char): Boolean = !ch.isLetterOrDigit() && !ch.isWhitespace() && ch != '\\'

    private fun areValidFlags(flags: String): Boolean = flags.all { it == 'g' || it == 'i' }

    private fun splitDelimitedParts(input: String, delim: Char): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < input.length && parts.size < 2) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                val next = input[i + 1]
                if (next == delim) {
                    current.append(delim)
                } else {
                    current.append('\\').append(next)
                }
                i += 2
            } else if (ch == delim) {
                parts.add(current.toString())
                current.clear()
                i++
            } else {
                current.append(ch)
                i++
            }
        }
        if (parts.size < 2) {
            parts.add(current.toString())
        } else {
            // Everything after the second delimiter is flags
            parts.add(input.substring(i))
        }
        return parts
    }

    private fun buildRegex(sub: HelixRegexSubstitution): Regex? {
        val options = mutableSetOf<RegexOption>()
        val smartCaseIgnore = HelixEffectiveSettings.searchSmartCase && sub.pattern.none { it.isUpperCase() }
        if (sub.caseInsensitiveFlag || smartCaseIgnore) {
            options.add(RegexOption.IGNORE_CASE)
        }
        return try {
            Regex(sub.pattern, options)
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveTargetRanges(editor: Editor, wholeBuffer: Boolean): List<TextRange> {
        val doc = editor.document
        if (wholeBuffer) {
            return if (doc.textLength > 0) listOf(TextRange(0, doc.textLength)) else emptyList()
        }

        val rawRanges = editor.caretModel.allCarets.mapNotNull { caret ->
            if (caret.hasSelection()) {
                val start = caret.selectionStart.coerceIn(0, doc.textLength)
                val end = caret.selectionEnd.coerceIn(start, doc.textLength)
                if (end > start) TextRange(start, end) else null
            } else {
                val line = doc.getLineNumber(caret.offset.coerceIn(0, doc.textLength))
                val start = doc.getLineStartOffset(line)
                val end = doc.getLineEndOffset(line)
                if (end > start) TextRange(start, end) else null
            }
        }
        return mergeRanges(rawRanges)
    }

    private fun mergeRanges(ranges: List<TextRange>): List<TextRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedBy { it.startOffset }
        val merged = mutableListOf(sorted.first())
        for (i in 1 until sorted.size) {
            val prev = merged.last()
            val cur = sorted[i]
            if (cur.startOffset <= prev.endOffset) {
                merged[merged.lastIndex] = TextRange(prev.startOffset, maxOf(prev.endOffset, cur.endOffset))
            } else {
                merged.add(cur)
            }
        }
        return merged
    }

    private fun collectMatches(
        doc: Document,
        regex: Regex,
        sub: HelixRegexSubstitution,
        ranges: List<TextRange>,
        maxCount: Int,
    ): List<PendingReplacement> {
        val text = doc.charsSequence
        val out = mutableListOf<PendingReplacement>()
        for (range in ranges) {
            if (out.size >= maxCount) break
            if (sub.globalFlag) {
                collectAllInRange(text, range, regex, sub.replacement, maxCount, out)
            } else {
                collectFirstPerLineInRange(doc, text, range, regex, sub.replacement, maxCount, out)
            }
        }
        return out
    }

    private fun collectAllInRange(
        text: CharSequence,
        range: TextRange,
        regex: Regex,
        template: String,
        maxCount: Int,
        out: MutableList<PendingReplacement>,
    ) {
        val segment = text.subSequence(range.startOffset, range.endOffset).toString()
        var pos = 0
        while (pos < segment.length && out.size < maxCount) {
            val match = regex.find(segment, pos) ?: break
            val mStart = range.startOffset + match.range.first
            val mEnd = range.startOffset + match.range.last + 1
            if (mEnd > mStart) {
                out.add(PendingReplacement(mStart, mEnd, expandReplacement(template, match)))
                pos = match.range.last + 1
            } else {
                pos++
            }
        }
    }

    private fun collectFirstPerLineInRange(
        doc: Document,
        text: CharSequence,
        range: TextRange,
        regex: Regex,
        template: String,
        maxCount: Int,
        out: MutableList<PendingReplacement>,
    ) {
        if (range.startOffset >= range.endOffset) return
        val startLine = doc.getLineNumber(range.startOffset)
        val lastOffset = (range.endOffset - 1).coerceAtLeast(range.startOffset)
        val endLine = doc.getLineNumber(lastOffset)
        for (line in startLine..endLine) {
            if (out.size >= maxCount) break
            val lineStart = maxOf(range.startOffset, doc.getLineStartOffset(line))
            val lineEnd = minOf(range.endOffset, doc.getLineEndOffset(line))
            if (lineStart < lineEnd) {
                val segment = text.subSequence(lineStart, lineEnd).toString()
                val match = regex.find(segment)
                if (match != null) {
                    val mStart = lineStart + match.range.first
                    val mEnd = lineStart + match.range.last + 1
                    if (mEnd > mStart) {
                        out.add(PendingReplacement(mStart, mEnd, expandReplacement(template, match)))
                    }
                }
            }
        }
    }

    internal fun expandReplacement(template: String, match: MatchResult): String {
        val out = StringBuilder(template.length)
        var i = 0
        while (i < template.length) {
            val ch = template[i]
            when {
                ch == '\\' && i + 1 < template.length -> {
                    i += appendBackslashToken(template, i + 1, match, out) + 1
                }

                ch == '$' && i + 1 < template.length -> {
                    val consumed = appendDollarToken(template, i + 1, match, out)
                    i += if (consumed > 0) {
                        consumed + 1
                    } else {
                        out.append('$')
                        1
                    }
                }

                ch == '&' -> {
                    out.append(match.value)
                    i++
                }

                else -> {
                    out.append(ch)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun appendBackslashToken(template: String, nextIdx: Int, match: MatchResult, out: StringBuilder): Int {
        val next = template[nextIdx]
        when {
            next in '0'..'9' -> {
                val groupIdx = next - '0'
                out.append(match.groupValues.getOrElse(groupIdx) { "" })
            }

            next == 'n' -> out.append('\n')

            next == 't' -> out.append('\t')

            next == 'r' -> out.append('\r')

            next == '\\' || next == '&' || next == '$' -> out.append(next)

            else -> out.append('\\').append(next)
        }
        return 1
    }

    private fun appendDollarToken(template: String, nextIdx: Int, match: MatchResult, out: StringBuilder): Int {
        val next = template[nextIdx]
        if (next in '0'..'9') {
            var end = nextIdx
            while (end < template.length && template[end] in '0'..'9') end++
            val groupIdx = template.substring(nextIdx, end).toIntOrNull() ?: return 0
            out.append(match.groupValues.getOrElse(groupIdx) { "" })
            return end - nextIdx
        }
        if (next == '{') {
            val closeIdx = template.indexOf('}', nextIdx + 1)
            if (closeIdx > nextIdx + 1) {
                val name = template.substring(nextIdx + 1, closeIdx)
                val numeric = name.toIntOrNull()
                val value = if (numeric != null) {
                    match.groupValues.getOrElse(numeric) { "" }
                } else {
                    match.groups[name]?.value ?: ""
                }
                out.append(value)
                return closeIdx - nextIdx + 1
            }
        }
        return 0
    }
}
