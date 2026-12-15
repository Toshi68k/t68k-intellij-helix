// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

object HelixSurroundActions {

    private val QUOTE_CYCLE = listOf('\'', '"', '`')
    private val BRACKET_CYCLE = listOf('(' to ')', '[' to ']', '{' to '}')

    private data class DelimiterReplacement(
        val openPos: Int,
        val closePos: Int,
        val newOpen: String,
        val newClose: String,
    )

    fun resolvePair(ch: Char): Pair<String, String> = when (ch) {
        '(', ')', 'b', 'p' -> "(" to ")"
        '[', ']', 'r' -> "[" to "]"
        '{', '}', 'B', 'c' -> "{" to "}"
        '<', '>', 'a' -> "<" to ">"
        '"' -> "\"" to "\""
        '\'' -> "'" to "'"
        '`' -> "`" to "`"
        else -> ch.toString() to ch.toString()
    }

    fun findEnclosingPair(document: Document, caret: Caret, delim: Char, count: Int): Pair<Int, Int>? {
        var current = findEnclosingPair(document, caret, delim) ?: return null
        val steps = count.coerceAtLeast(1)
        if (steps == 1) return current

        val text = document.charsSequence
        repeat(steps - 1) {
            current = findOuterEnclosingPair(text, current, delim) ?: return null
        }
        return current
    }

    private fun findOuterEnclosingPair(text: CharSequence, inner: Pair<Int, Int>, delim: Char): Pair<Int, Int>? {
        val startScan = inner.first - 1
        val requiredEnd = inner.second + 1
        if (startScan < 0 || requiredEnd >= text.length) return null

        if (delim == 'm') {
            val candidates = listOf('(', '[', '{', '<')
                .mapNotNull { ch ->
                    val (open, close) = resolvePair(ch)
                    findEnclosingBracketsByScanning(text, startScan, requiredEnd, open[0], close[0])
                }
            return candidates.minByOrNull { it.second - it.first }
        }

        val (open, close) = resolvePair(delim)
        if (open == close) return null
        return findEnclosingBracketsByScanning(text, startScan, requiredEnd, open[0], close[0])
    }

    fun findEnclosingPair(document: Document, caret: Caret, delim: Char): Pair<Int, Int>? {
        if (delim == 'q') {
            val candidates = listOf('"', '\'', '`')
                .mapNotNull { findEnclosingPair(document, caret, it) }
            return candidates.minByOrNull { it.second - it.first }
        }
        if (delim == 'm') {
            val candidates = listOf('(', '[', '{', '<', '"', '\'', '`')
                .mapNotNull { findEnclosingPair(document, caret, it) }
            return candidates.minByOrNull { it.second - it.first }
        }

        val (open, close) = resolvePair(delim)
        return if (open != close) {
            findEnclosingBrackets(document, caret, open[0], close[0])
        } else {
            findEnclosingSymmetric(document, caret, open[0])
        }
    }

    fun findEnclosingBracketPair(document: Document, caret: Caret): Pair<Int, Int>? {
        val candidates = BRACKET_CYCLE
            .mapNotNull { (open, _) -> findEnclosingPair(document, caret, open) }
        return candidates.minByOrNull { it.second - it.first }
    }

    private fun findEnclosingBrackets(document: Document, caret: Caret, open: Char, close: Char): Pair<Int, Int>? {
        val text = document.charsSequence
        val len = text.length
        if (len == 0) return null

        val hasActiveSelection = caret.hasSelection() && caret.offset in caret.selectionStart..caret.selectionEnd
        val selStart = if (hasActiveSelection) caret.selectionStart else caret.offset
        val selEnd = if (hasActiveSelection) caret.selectionEnd else (caret.offset + 1).coerceAtMost(len)

        val direct = findDirectBracketPair(text, caret, selStart, selEnd, hasActiveSelection, open, close)
        if (direct != null) return direct

        val startScan = (selStart - 1).coerceAtMost(len - 1)
        val requiredEnd = selEnd - 1
        return findEnclosingBracketsByScanning(text, startScan, requiredEnd, open, close)
    }

    private fun findDirectBracketPair(
        text: CharSequence,
        caret: Caret,
        selStart: Int,
        selEnd: Int,
        hasActiveSelection: Boolean,
        open: Char,
        close: Char,
    ): Pair<Int, Int>? {
        if (hasActiveSelection && selStart < selEnd && isDirectlySurrounded(text, selStart, selEnd, open, close)) {
            return Pair(selStart, selEnd - 1)
        }

        if (!caret.hasSelection() && caret.offset < text.length) {
            val cur = text[caret.offset]
            if (cur == close) {
                val matchingOpen = findMatchingOpen(text, caret.offset, open, close)
                if (matchingOpen != null) return Pair(matchingOpen, caret.offset)
            } else if (cur == open) {
                val matchingClose = findMatchingClose(text, caret.offset, open, close)
                if (matchingClose != null) return Pair(caret.offset, matchingClose)
            }
        }
        return null
    }

    private fun isDirectlySurrounded(
        text: CharSequence,
        selStart: Int,
        selEnd: Int,
        open: Char,
        close: Char,
    ): Boolean = text[selStart] == open &&
        text[selEnd - 1] == close &&
        isBalanced(text, selStart, selEnd - 1, open, close)

    private fun findEnclosingBracketsByScanning(
        text: CharSequence,
        startScan: Int,
        requiredEnd: Int,
        open: Char,
        close: Char,
    ): Pair<Int, Int>? {
        var depth = 0
        for (i in startScan downTo 0) {
            when (text[i]) {
                close -> depth++

                open -> {
                    if (depth > 0) {
                        depth--
                    } else {
                        val matchingClose = findMatchingClose(text, i, open, close)
                        if (matchingClose != null && matchingClose >= requiredEnd) {
                            return Pair(i, matchingClose)
                        }
                    }
                }
            }
        }
        return null
    }

    fun findMatchingClose(text: CharSequence, openIndex: Int, open: Char, close: Char): Int? {
        var depth = 0
        for (i in (openIndex + 1) until text.length) {
            val c = text[i]
            if (c == open) {
                depth++
            } else if (c == close) {
                if (depth == 0) {
                    return i
                }
                depth--
            }
        }
        return null
    }

    fun findMatchingOpen(text: CharSequence, closeIndex: Int, open: Char, close: Char): Int? {
        var depth = 0
        for (i in (closeIndex - 1) downTo 0) {
            val c = text[i]
            if (c == close) {
                depth++
            } else if (c == open) {
                if (depth == 0) {
                    return i
                }
                depth--
            }
        }
        return null
    }

    private fun isBalanced(text: CharSequence, start: Int, end: Int, open: Char, close: Char): Boolean {
        var depth = 0
        for (i in start..end) {
            val c = text[i]
            if (c == open) {
                depth++
            } else if (c == close) {
                depth--
                if (depth < 0) return false
                if (depth == 0 && i < end) return false
            }
        }
        return depth == 0
    }

    private fun findEnclosingSymmetric(document: Document, caret: Caret, delim: Char): Pair<Int, Int>? {
        val text = document.charsSequence
        val len = text.length
        if (len == 0) return null

        val hasActiveSelection = caret.hasSelection() && caret.offset in caret.selectionStart..caret.selectionEnd
        val selStart = if (hasActiveSelection) caret.selectionStart else caret.offset
        val selEnd = if (hasActiveSelection) caret.selectionEnd else (caret.offset + 1).coerceAtMost(len)

        // Check if selection itself starts and ends with delim
        if (hasActiveSelection && selStart < selEnd - 1) {
            if (text[selStart] == delim && text[selEnd - 1] == delim) {
                return Pair(selStart, selEnd - 1)
            }
        }

        // Search on the current line first
        val line = document.getLineNumber(caret.offset.coerceAtMost(len - 1).coerceAtLeast(0))
        val lineStart = document.getLineStartOffset(line)
        val lineEnd = document.getLineEndOffset(line)

        val linePair = findSymmetricPairInRange(text, lineStart, lineEnd, selStart, selEnd, delim)
        if (linePair != null) return linePair

        // Search in surrounding block
        val searchStart = document.getLineStartOffset((line - 100).coerceAtLeast(0))
        val searchEnd = document.getLineEndOffset((line + 100).coerceAtMost(document.lineCount - 1))
        return findSymmetricPairInRange(text, searchStart, searchEnd, selStart, selEnd, delim)
    }

    private fun findSymmetricPairInRange(
        text: CharSequence,
        rangeStart: Int,
        rangeEnd: Int,
        selStart: Int,
        selEnd: Int,
        delim: Char,
    ): Pair<Int, Int>? {
        val unescaped = mutableListOf<Int>()
        var i = rangeStart
        while (i < rangeEnd) {
            if (text[i] == delim) {
                var backslashes = 0
                var b = i - 1
                while (b >= rangeStart && text[b] == '\\') {
                    backslashes++
                    b--
                }
                if (backslashes % 2 == 0) {
                    unescaped.add(i)
                }
            }
            i++
        }

        if (unescaped.size < 2) return null

        var p = 0
        var bestPair: Pair<Int, Int>? = null
        var minSpan = Int.MAX_VALUE

        while (p + 1 < unescaped.size) {
            val o = unescaped[p]
            val c = unescaped[p + 1]

            if (o <= selStart && c >= selEnd - 1) {
                val span = c - o
                if (span < minSpan) {
                    minSpan = span
                    bestPair = Pair(o, c)
                }
            }
            p += 2
        }

        if (bestPair == null) {
            var q = 1
            while (q + 1 < unescaped.size) {
                val o = unescaped[q]
                val c = unescaped[q + 1]
                if (o <= selStart && c >= selEnd - 1) {
                    val span = c - o
                    if (span < minSpan) {
                        minSpan = span
                        bestPair = Pair(o, c)
                    }
                }
                q += 2
            }
        }

        if (bestPair != null) return bestPair

        for (idx in unescaped) {
            if (idx == selStart) {
                val pos = unescaped.indexOf(idx)
                if (pos % 2 == 0 && pos + 1 < unescaped.size) {
                    return Pair(unescaped[pos], unescaped[pos + 1])
                } else if (pos % 2 == 1) {
                    return Pair(unescaped[pos - 1], unescaped[pos])
                }
            }
        }

        return null
    }

    fun surroundAdd(editor: Editor, ch: Char): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project
        val (openStr, closeStr) = resolvePair(ch)

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending { it.selectionStart }
            for (caret in carets) {
                if (caret.hasSelection()) {
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    editor.document.insertString(end, closeStr)
                    editor.document.insertString(start, openStr)
                    val newEnd = end + openStr.length + closeStr.length
                    caret.setSelection(start, newEnd)
                    caret.moveToOffset(newEnd)
                } else {
                    val offset = caret.offset
                    val docLen = editor.document.textLength
                    if (offset < docLen) {
                        editor.document.insertString(offset + 1, closeStr)
                        editor.document.insertString(offset, openStr)
                        val newEnd = offset + 1 + openStr.length + closeStr.length
                        caret.setSelection(offset, newEnd)
                        caret.moveToOffset(newEnd)
                    } else {
                        editor.document.insertString(offset, openStr + closeStr)
                        caret.moveToOffset(offset + openStr.length)
                    }
                }
            }
        }
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    fun surroundDelete(editor: Editor, ch: Char): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project
        val doc = editor.document

        val carets = editor.caretModel.allCarets
        val pairs = carets.mapNotNull { findEnclosingPair(doc, it, ch) }.distinct()
        if (pairs.isEmpty()) return false

        val edits = pairs.flatMap { (openPos, closePos) ->
            listOf(closePos, openPos)
        }.distinct().sortedDescending()

        WriteCommandAction.runWriteCommandAction(project) {
            for (pos in edits) {
                doc.deleteString(pos, pos + 1)
            }
        }
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    fun surroundReplace(editor: Editor, fromChar: Char, toChar: Char): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project
        val doc = editor.document
        val (newOpen, newClose) = resolvePair(toChar)

        val carets = editor.caretModel.allCarets
        val pairs = carets.mapNotNull { findEnclosingPair(doc, it, fromChar) }.distinct()
        if (pairs.isEmpty()) return false

        val edits = pairs.flatMap { (openPos, closePos) ->
            listOf(closePos to newClose, openPos to newOpen)
        }.distinctBy { it.first }.sortedByDescending { it.first }

        WriteCommandAction.runWriteCommandAction(project) {
            for ((pos, replacement) in edits) {
                doc.replaceString(pos, pos + 1, replacement)
            }
        }
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    fun cycleQuotes(editor: Editor, count: Int = 1): Boolean {
        val steps = count.coerceAtLeast(1)
        return cycleDelimiters(editor, "Cycle Quotes") { doc, caret ->
            val pair = findEnclosingPair(doc, caret, 'q') ?: return@cycleDelimiters null
            val currentChar = doc.charsSequence[pair.first]
            val idx = QUOTE_CYCLE.indexOf(currentChar)
            if (idx < 0) return@cycleDelimiters null
            val nextChar = QUOTE_CYCLE[(idx + steps) % QUOTE_CYCLE.size].toString()
            DelimiterReplacement(pair.first, pair.second, nextChar, nextChar)
        }
    }

    fun cycleBrackets(editor: Editor, count: Int = 1): Boolean {
        val steps = count.coerceAtLeast(1)
        return cycleDelimiters(editor, "Cycle Brackets") { doc, caret ->
            val pair = findEnclosingBracketPair(doc, caret) ?: return@cycleDelimiters null
            val currentOpen = doc.charsSequence[pair.first]
            val idx = BRACKET_CYCLE.indexOfFirst { it.first == currentOpen }
            if (idx < 0) return@cycleDelimiters null
            val (nextOpen, nextClose) = BRACKET_CYCLE[(idx + steps) % BRACKET_CYCLE.size]
            DelimiterReplacement(pair.first, pair.second, nextOpen.toString(), nextClose.toString())
        }
    }

    private fun cycleDelimiters(
        editor: Editor,
        commandName: String,
        resolve: (Document, Caret) -> DelimiterReplacement?,
    ): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val doc = editor.document
        if (doc.textLength == 0) return false

        val replacements = editor.caretModel.allCarets
            .mapNotNull { resolve(doc, it) }
            .distinctBy { it.openPos to it.closePos }
        if (replacements.isEmpty()) return false

        val text = doc.charsSequence
        val effectiveReplacements = replacements
            .filter { rep ->
                text[rep.openPos].toString() != rep.newOpen ||
                    text[rep.closePos].toString() != rep.newClose
            }
            .sortedByDescending { it.closePos }

        if (effectiveReplacements.isNotEmpty()) {
            val snapshots = HelixCaretUtils.captureCarets(editor)
            WriteCommandAction.runWriteCommandAction(
                editor.project,
                commandName,
                null,
                {
                    for (rep in effectiveReplacements) {
                        doc.replaceString(rep.closePos, rep.closePos + 1, rep.newClose)
                        doc.replaceString(rep.openPos, rep.openPos + 1, rep.newOpen)
                    }
                    HelixCaretUtils.restoreCarets(editor, snapshots)
                },
            )
        }

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }
}
