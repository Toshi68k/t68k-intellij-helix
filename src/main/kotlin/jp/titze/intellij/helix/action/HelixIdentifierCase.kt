// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

enum class IdentifierCaseStyle {
    CAMEL,
    SNAKE,
    KEBAB,
    PASCAL,
    SCREAMING_SNAKE,
}

object HelixIdentifierCase {

    private val OUTER_PUNCTUATION = setOf('"', '\'', '`', '(', ')', '[', ']', '{', '}', ',', ';', ':')

    fun transform(text: String, style: IdentifierCaseStyle): String {
        if (text.isEmpty()) return text
        if (!text.contains('\n')) {
            return transformSingleLine(text, style)
        }
        return text.split('\n').joinToString("\n") { line ->
            if (line.endsWith('\r')) {
                transformSingleLine(line.dropLast(1), style) + '\r'
            } else {
                transformSingleLine(line, style)
            }
        }
    }

    fun findIdentifierSpanAt(lineText: String, col: Int): Pair<Int, Int>? {
        if (lineText.isEmpty()) return null
        var safeCol = col.coerceIn(0, lineText.length - 1)
        if (!isIdentChar(lineText, safeCol) && safeCol > 0 && isIdentChar(lineText, safeCol - 1)) {
            safeCol--
        }
        if (!isIdentChar(lineText, safeCol)) return null

        var start = safeCol
        while (start > 0 && isIdentChar(lineText, start - 1)) {
            start--
        }
        var end = safeCol + 1
        while (end < lineText.length && isIdentChar(lineText, end)) {
            end++
        }
        return if (end > start) start to end else null
    }

    private fun transformSingleLine(segment: String, style: IdentifierCaseStyle): String {
        if (segment.isEmpty()) return segment

        var startIdx = 0
        while (startIdx < segment.length && isOuterWrapperChar(segment[startIdx])) {
            startIdx++
        }
        var endIdx = segment.length
        while (endIdx > startIdx && isOuterWrapperChar(segment[endIdx - 1])) {
            endIdx--
        }
        if (startIdx >= endIdx) return segment

        val prefix = segment.substring(0, startIdx)
        val core = segment.substring(startIdx, endIdx)
        val suffix = segment.substring(endIdx)

        val tokens = tokenize(core)
        if (tokens.isEmpty()) return segment

        val formatted = formatTokens(tokens, style)
        return prefix + formatted + suffix
    }

    fun tokenize(input: String): List<String> {
        val tokens = mutableListOf<String>()
        var chunkStart = -1

        for (i in input.indices) {
            if (input[i].isLetterOrDigit()) {
                if (chunkStart == -1) {
                    chunkStart = i
                }
            } else if (chunkStart != -1) {
                splitCamelWords(input.substring(chunkStart, i), tokens)
                chunkStart = -1
            }
        }
        if (chunkStart != -1) {
            splitCamelWords(input.substring(chunkStart), tokens)
        }
        return tokens
    }

    private fun splitCamelWords(chunk: String, out: MutableList<String>) {
        if (chunk.isEmpty()) return
        var wordStart = 0
        for (i in 1 until chunk.length) {
            val prev = chunk[i - 1]
            val curr = chunk[i]
            val next = chunk.getOrNull(i + 1)
            if (isCamelBoundary(prev, curr, next)) {
                out.add(chunk.substring(wordStart, i))
                wordStart = i
            }
        }
        out.add(chunk.substring(wordStart))
    }

    internal fun isCamelBoundary(prev: Char, curr: Char, next: Char?): Boolean {
        val lowerOrDigitToUpper = (prev.isLowerCase() || prev.isDigit()) && curr.isUpperCase()
        val acronymBoundary = prev.isUpperCase() && curr.isUpperCase() && next != null && next.isLowerCase()
        return lowerOrDigitToUpper || acronymBoundary
    }

    private fun formatTokens(tokens: List<String>, style: IdentifierCaseStyle): String = when (style) {
        IdentifierCaseStyle.CAMEL -> tokens.mapIndexed { index, token ->
            val lower = token.lowercase()
            if (index == 0) lower else capitalizeWord(lower)
        }.joinToString("")

        IdentifierCaseStyle.PASCAL -> tokens.joinToString("") { capitalizeWord(it.lowercase()) }

        IdentifierCaseStyle.SNAKE -> tokens.joinToString("_") { it.lowercase() }

        IdentifierCaseStyle.KEBAB -> tokens.joinToString("-") { it.lowercase() }

        IdentifierCaseStyle.SCREAMING_SNAKE -> tokens.joinToString("_") { it.uppercase() }
    }

    private fun capitalizeWord(lowerWord: String): String =
        lowerWord.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    private fun isOuterWrapperChar(c: Char): Boolean = c.isWhitespace() || c in OUTER_PUNCTUATION

    private fun isIdentChar(lineText: String, idx: Int): Boolean {
        if (idx !in lineText.indices) return false
        val ch = lineText[idx]
        if (ch.isLetterOrDigit() || ch == '_') return true
        if (ch == '-') {
            val prevOk = idx > 0 && lineText[idx - 1].isLetterOrDigit()
            val nextOk = idx + 1 < lineText.length && lineText[idx + 1].isLetterOrDigit()
            return prevOk && nextOk
        }
        return false
    }
}
