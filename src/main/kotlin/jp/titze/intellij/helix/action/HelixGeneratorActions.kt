// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import jp.titze.intellij.helix.command.HelixDirectoryManager
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.math.BigInteger
import java.util.UUID

object HelixGeneratorActions {

    private val ALPHA_RADIX = BigInteger.valueOf(26L)

    fun insertSequence(editor: Editor, arg: String = "") {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val tokens = tokenizeArgs(arg)
        if (tokens.size > 2) {
            HelixDirectoryManager.setStatus(editor, "Usage: :seq [start] [step]")
            return
        }

        val startToken = tokens.getOrNull(0) ?: "1"
        val stepToken = tokens.getOrNull(1) ?: "1"
        val start = startToken.toBigIntegerOrNull()
        if (start == null) {
            HelixDirectoryManager.setStatus(editor, "Invalid :seq start value: $startToken")
            return
        }
        val step = stepToken.toBigIntegerOrNull()
        if (step == null) {
            HelixDirectoryManager.setStatus(editor, "Invalid :seq step value: $stepToken")
            return
        }

        val padWidth = computeZeroPadWidth(startToken)
        applyGeneratedValues(editor, "Helix Sequence") { index ->
            val value = start + step * BigInteger.valueOf(index.toLong())
            formatSequenceValue(value, padWidth)
        }
    }

    fun insertAlphaSequence(editor: Editor, arg: String = "") {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val tokens = tokenizeArgs(arg)
        if (tokens.size > 2) {
            HelixDirectoryManager.setStatus(editor, "Usage: :alpha [start] [step]")
            return
        }

        val startToken = tokens.getOrNull(0) ?: "a"
        val stepToken = tokens.getOrNull(1) ?: "1"
        if (!isAsciiLetters(startToken)) {
            HelixDirectoryManager.setStatus(editor, "Invalid :alpha start value: $startToken")
            return
        }
        val step = stepToken.toBigIntegerOrNull()
        if (step == null) {
            HelixDirectoryManager.setStatus(editor, "Invalid :alpha step value: $stepToken")
            return
        }

        val caretCount = editor.caretModel.caretCount
        if (caretCount == 0) return
        val uppercase = startToken.all { it in 'A'..'Z' }
        val startIndex = alphaToIndex(startToken)
        val endIndex = startIndex + step * BigInteger.valueOf((caretCount - 1).toLong())
        if (startIndex < BigInteger.ZERO || endIndex < BigInteger.ZERO) {
            HelixDirectoryManager.setStatus(editor, "Invalid :alpha range: sequence goes below 'a'")
            return
        }

        applyGeneratedValues(editor, "Helix Alpha Sequence") { index ->
            indexToAlpha(startIndex + step * BigInteger.valueOf(index.toLong()), uppercase)
        }
    }

    fun insertUuid(editor: Editor, arg: String = "") {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val tokens = tokenizeArgs(arg)
        var uppercase = false
        var compact = false
        for (token in tokens) {
            when (token.lowercase()) {
                "-u", "--upper", "--uppercase", "upper" -> uppercase = true

                "-c", "--compact", "--no-hyphens", "compact" -> compact = true

                "-uc", "-cu" -> {
                    uppercase = true
                    compact = true
                }

                else -> {
                    HelixDirectoryManager.setStatus(editor, "Usage: :uuid [--upper|-u] [--compact|-c]")
                    return
                }
            }
        }

        applyGeneratedValues(editor, "Helix UUID") { _ ->
            var uuid = UUID.randomUUID().toString()
            if (compact) {
                uuid = uuid.replace("-", "")
            }
            if (uppercase) {
                uuid = uuid.uppercase()
            }
            uuid
        }
    }

    internal fun computeZeroPadWidth(startToken: String): Int {
        val digits = startToken.removePrefix("+").removePrefix("-")
        return if (digits.length > 1 && digits.startsWith('0')) digits.length else 0
    }

    internal fun formatSequenceValue(value: BigInteger, padWidth: Int): String {
        if (padWidth <= 0) return value.toString()
        val isNegative = value < BigInteger.ZERO
        val absPadded = value.abs().toString().padStart(padWidth, '0')
        return if (isNegative) "-$absPadded" else absPadded
    }

    internal fun alphaToIndex(letters: String): BigInteger {
        var acc = BigInteger.ZERO
        for (ch in letters.lowercase()) {
            acc = acc * ALPHA_RADIX + BigInteger.valueOf((ch - 'a' + 1).toLong())
        }
        return acc - BigInteger.ONE
    }

    internal fun indexToAlpha(index: BigInteger, uppercase: Boolean): String {
        require(index >= BigInteger.ZERO) { "Alpha index must be non-negative: $index" }
        var n = index + BigInteger.ONE
        val sb = StringBuilder()
        val baseChar = if (uppercase) 'A' else 'a'
        while (n > BigInteger.ZERO) {
            n -= BigInteger.ONE
            val (quot, rem) = n.divideAndRemainder(ALPHA_RADIX)
            sb.append((baseChar.code + rem.toInt()).toChar())
            n = quot
        }
        return sb.reverse().toString()
    }

    private fun applyGeneratedValues(editor: Editor, commandName: String, generator: (Int) -> String) {
        val doc = editor.document
        val primaryCaret = editor.caretModel.primaryCaret
        val sortedCarets = editor.caretModel.allCarets.sortedBy {
            if (it.hasSelection()) it.selectionStart else it.offset
        }
        if (sortedCarets.isEmpty()) return

        data class ReplacementSpec(
            val start: Int,
            val end: Int,
            val value: String,
            val isForward: Boolean,
            val isPrimary: Boolean,
        )

        val specs = sortedCarets.mapIndexed { index, caret ->
            val hasSelection = caret.hasSelection()
            val start = if (hasSelection) caret.selectionStart else caret.offset
            val end = if (hasSelection) caret.selectionEnd else caret.offset
            val isForward = if (hasSelection) caret.offset >= caret.leadSelectionOffset else true
            ReplacementSpec(start, end, generator(index), isForward, caret == primaryCaret)
        }

        var delta = 0
        val newSnapshots = mutableListOf<HelixCaretSnapshot>()
        for (spec in specs) {
            val newStart = spec.start + delta
            val newEnd = newStart + spec.value.length
            val cursorOffset = if (spec.isForward) newEnd else newStart
            newSnapshots.add(
                HelixCaretSnapshot(
                    offset = cursorOffset,
                    selectionStart = newStart,
                    selectionEnd = newEnd,
                    isForward = spec.isForward,
                    isPrimary = spec.isPrimary,
                ),
            )
            delta += spec.value.length - (spec.end - spec.start)
        }

        WriteCommandAction.runWriteCommandAction(
            editor.project,
            commandName,
            null,
            {
                for (i in specs.indices.reversed()) {
                    val spec = specs[i]
                    doc.replaceString(spec.start, spec.end, spec.value)
                }
                HelixCaretUtils.restoreCarets(editor, newSnapshots)
            },
        )

        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    private fun tokenizeArgs(arg: String): List<String> = arg.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun isAsciiLetters(token: String): Boolean =
        token.isNotEmpty() && token.all { it in 'a'..'z' || it in 'A'..'Z' }
}
