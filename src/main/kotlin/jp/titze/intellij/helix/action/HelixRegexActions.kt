// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

enum class HelixRegexPreviewKind {
    SELECT,
    SPLIT,
    KEEP,
    REMOVE,
}

data class HelixRegexPreviewResult(
    val kind: HelixRegexPreviewKind,
    val keepRanges: List<TextRange>,
    val secondaryRanges: List<TextRange>,
    val matchCount: Int,
    val isValidRegex: Boolean = true,
)

object HelixRegexActions {

    const val MAX_MATCH_COUNT = 1000

    fun selectRegex(editor: Editor, pattern: String): Boolean {
        if (pattern.isEmpty()) return false
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            Regex(Regex.escape(pattern))
        }

        val carets = editor.caretModel.allCarets
        val rangesToSearch = carets.map { caret ->
            if (caret.hasSelection()) {
                Pair(caret.selectionStart, caret.selectionEnd)
            } else {
                val offset = caret.offset
                Pair(offset, (offset + 1).coerceAtMost(doc.textLength))
            }
        }

        val allMatches = mutableListOf<Pair<Int, Int>>()
        for ((rangeStart, rangeEnd) in rangesToSearch) {
            if (rangeStart >= rangeEnd) continue
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var currentPos = 0
            while (currentPos < targetSub.length) {
                val match = regex.find(targetSub, currentPos) ?: break
                val mStart = rangeStart + match.range.first
                val mEnd = rangeStart + match.range.last + 1
                if (mEnd > mStart) {
                    allMatches.add(Pair(mStart, mEnd))
                    currentPos = match.range.last + 1
                } else {
                    currentPos++
                }
            }
        }

        if (allMatches.isEmpty()) return false

        HelixCaretUtils.applyCarets(editor, allMatches.distinct().sortedBy { it.first })
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    fun countRegexMatches(editor: Editor, pattern: String): Int {
        if (pattern.isEmpty()) return 0
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                return 0
            }
        }

        val carets = editor.caretModel.allCarets
        val rangesToSearch = carets.map { caret ->
            if (caret.hasSelection()) {
                Pair(caret.selectionStart, caret.selectionEnd)
            } else {
                val offset = caret.offset
                Pair(offset, (offset + 1).coerceAtMost(doc.textLength))
            }
        }

        var count = 0
        for ((rangeStart, rangeEnd) in rangesToSearch) {
            if (rangeStart >= rangeEnd) continue
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var currentPos = 0
            while (currentPos < targetSub.length) {
                val match = regex.find(targetSub, currentPos) ?: break
                if (match.range.last >= match.range.first) {
                    count++
                    currentPos = match.range.last + 1
                } else {
                    currentPos++
                }
            }
        }
        return count
    }

    fun splitSelection(editor: Editor, pattern: String): Boolean {
        if (pattern.isEmpty()) return false
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            Regex(Regex.escape(pattern))
        }

        val carets = editor.caretModel.allCarets
        val newSelections = mutableListOf<Pair<Int, Int>>()

        for (caret in carets) {
            val rangeStart = if (caret.hasSelection()) caret.selectionStart else caret.offset
            val rangeEnd = if (caret.hasSelection()) {
                caret.selectionEnd
            } else {
                (caret.offset + 1).coerceAtMost(
                    doc.textLength,
                )
            }
            if (rangeStart >= rangeEnd) continue

            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var lastIdx = 0
            for (match in regex.findAll(targetSub)) {
                val segStart = rangeStart + lastIdx
                val segEnd = rangeStart + match.range.first
                if (segEnd > segStart) {
                    newSelections.add(Pair(segStart, segEnd))
                }
                lastIdx = match.range.last + 1
            }
            val finalStart = rangeStart + lastIdx
            if (rangeEnd > finalStart) {
                newSelections.add(Pair(finalStart, rangeEnd))
            }
        }

        if (newSelections.isEmpty()) return false
        HelixCaretUtils.applyCarets(editor, newSelections.distinct().sortedBy { it.first })
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    fun previewSelectRegex(editor: Editor, pattern: String, baseSnapshot: List<HelixCaretSnapshot>): Boolean {
        if (pattern.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                HelixCaretUtils.restoreCarets(editor, baseSnapshot)
                return false
            }
        }

        val rangesToSearch = baseSnapshot.map { caret ->
            if (caret.selectionEnd > caret.selectionStart) {
                Pair(caret.selectionStart, caret.selectionEnd)
            } else {
                val offset = caret.offset
                Pair(offset, (offset + 1).coerceAtMost(doc.textLength))
            }
        }

        val allMatches = mutableListOf<Pair<Int, Int>>()
        for ((rangeStart, rangeEnd) in rangesToSearch) {
            if (rangeStart >= rangeEnd) continue
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var currentPos = 0
            while (currentPos < targetSub.length) {
                val match = regex.find(targetSub, currentPos) ?: break
                val mStart = rangeStart + match.range.first
                val mEnd = rangeStart + match.range.last + 1
                if (mEnd > mStart) {
                    allMatches.add(Pair(mStart, mEnd))
                    currentPos = match.range.last + 1
                } else {
                    currentPos++
                }
            }
        }

        if (allMatches.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }

        HelixCaretUtils.applyCarets(editor, allMatches.distinct().sortedBy { it.first })
        return true
    }

    fun previewSplitRegex(editor: Editor, pattern: String, baseSnapshot: List<HelixCaretSnapshot>): Boolean {
        if (pattern.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                HelixCaretUtils.restoreCarets(editor, baseSnapshot)
                return false
            }
        }

        val rangesToSearch = baseSnapshot.map { caret ->
            if (caret.selectionEnd > caret.selectionStart) {
                Pair(caret.selectionStart, caret.selectionEnd)
            } else {
                val offset = caret.offset
                Pair(offset, (offset + 1).coerceAtMost(doc.textLength))
            }
        }

        val newSelections = mutableListOf<Pair<Int, Int>>()
        for ((rangeStart, rangeEnd) in rangesToSearch) {
            if (rangeStart >= rangeEnd) continue

            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var lastIdx = 0
            for (match in regex.findAll(targetSub)) {
                val segStart = rangeStart + lastIdx
                val segEnd = rangeStart + match.range.first
                if (segEnd > segStart) {
                    newSelections.add(Pair(segStart, segEnd))
                }
                lastIdx = match.range.last + 1
            }
            val finalStart = rangeStart + lastIdx
            if (rangeEnd > finalStart) {
                newSelections.add(Pair(finalStart, rangeEnd))
            }
        }

        if (newSelections.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }

        HelixCaretUtils.applyCarets(editor, newSelections.distinct().sortedBy { it.first })
        return true
    }

    fun countRegexMatchesInSnapshot(
        editor: Editor,
        pattern: String,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int = MAX_MATCH_COUNT,
    ): Int {
        if (pattern.isEmpty() || maxCount <= 0) return 0
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                return 0
            }
        }

        val rangesToSearch = baseSnapshot.mapNotNull { caret ->
            val (rangeStart, rangeEnd) = if (caret.selectionEnd > caret.selectionStart) {
                Pair(caret.selectionStart, caret.selectionEnd)
            } else {
                val offset = caret.offset
                Pair(offset, (offset + 1).coerceAtMost(doc.textLength))
            }
            if (rangeStart < rangeEnd) Pair(rangeStart, rangeEnd) else null
        }

        var count = 0
        for ((rangeStart, rangeEnd) in rangesToSearch) {
            if (count >= maxCount) break
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var currentPos = 0
            while (currentPos < targetSub.length && count < maxCount) {
                val match = regex.find(targetSub, currentPos) ?: break
                if (match.range.last >= match.range.first) {
                    count++
                    currentPos = match.range.last + 1
                } else {
                    currentPos++
                }
            }
        }
        return count
    }

    fun countDocumentRegexMatches(editor: Editor, pattern: String, maxCount: Int = MAX_MATCH_COUNT): Int {
        if (pattern.isEmpty() || maxCount <= 0) return 0
        val text = editor.document.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                return 0
            }
        }
        var count = 0
        var currentPos = 0
        while (currentPos < text.length && count < maxCount) {
            val match = regex.find(text, currentPos) ?: break
            if (match.range.last >= match.range.first) {
                count++
                currentPos = match.range.last + 1
            } else {
                currentPos++
            }
        }
        return count
    }

    fun previewFilterSelectionsRegex(
        editor: Editor,
        pattern: String,
        keepMatching: Boolean,
        baseSnapshot: List<HelixCaretSnapshot>,
    ): Boolean {
        if (pattern.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                HelixCaretUtils.restoreCarets(editor, baseSnapshot)
                return false
            }
        }

        val filteredSnapshots = baseSnapshot.filter { caret ->
            val rangeStart = caret.selectionStart
            val rangeEnd = caret.selectionEnd
            val targetSub = if (rangeEnd > rangeStart) {
                text.subSequence(rangeStart, rangeEnd).toString()
            } else {
                val offset = caret.offset
                if (offset < doc.textLength) text.subSequence(offset, offset + 1).toString() else ""
            }
            val matches = regex.containsMatchIn(targetSub)
            if (keepMatching) matches else !matches
        }

        if (filteredSnapshots.isEmpty()) {
            HelixCaretUtils.restoreCarets(editor, baseSnapshot)
            return false
        }

        HelixCaretUtils.restoreCarets(editor, filteredSnapshots)
        return true
    }

    fun countFilterSelectionsMatches(
        editor: Editor,
        pattern: String,
        keepMatching: Boolean,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int = MAX_MATCH_COUNT,
    ): Int {
        if (pattern.isEmpty()) return baseSnapshot.size.coerceAtMost(maxCount)
        if (maxCount <= 0) return 0
        val doc = editor.document
        val text = doc.charsSequence
        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(pattern))
            } catch (_: Exception) {
                return 0
            }
        }

        var count = 0
        for ((offset, rangeStart, rangeEnd) in baseSnapshot) {
            if (count >= maxCount) break
            val targetSub = if (rangeEnd > rangeStart) {
                text.subSequence(rangeStart, rangeEnd).toString()
            } else {
                if (offset < doc.textLength) text.subSequence(offset, offset + 1).toString() else ""
            }
            val matches = regex.containsMatchIn(targetSub)
            if (if (keepMatching) matches else !matches) {
                count++
            }
        }
        return count
    }

    fun filterSelections(editor: Editor, pattern: String, keepMatching: Boolean) {
        val snapshot = HelixCaretUtils.captureCarets(editor)
        previewFilterSelectionsRegex(editor, pattern, keepMatching, snapshot)
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    fun computeRegexPreview(
        editor: Editor,
        pattern: String,
        kind: HelixRegexPreviewKind,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int = MAX_MATCH_COUNT,
    ): HelixRegexPreviewResult {
        if (pattern.isEmpty() || maxCount <= 0) {
            val initialCount = if (kind == HelixRegexPreviewKind.KEEP || kind == HelixRegexPreviewKind.REMOVE) {
                baseSnapshot.size.coerceAtMost(maxCount.coerceAtLeast(0))
            } else {
                0
            }
            return HelixRegexPreviewResult(kind, emptyList(), emptyList(), initialCount, isValidRegex = true)
        }

        val regex = try {
            Regex(pattern)
        } catch (_: Exception) {
            return HelixRegexPreviewResult(kind, emptyList(), emptyList(), 0, isValidRegex = false)
        }

        val doc = editor.document
        val text = doc.charsSequence
        val textLen = doc.textLength
        return when (kind) {
            HelixRegexPreviewKind.SELECT ->
                computeSelectPreview(text, textLen, regex, baseSnapshot, maxCount)

            HelixRegexPreviewKind.SPLIT ->
                computeSplitPreview(text, textLen, regex, baseSnapshot, maxCount)

            HelixRegexPreviewKind.KEEP ->
                computeFilterPreview(text, textLen, regex, true, baseSnapshot, maxCount)

            HelixRegexPreviewKind.REMOVE ->
                computeFilterPreview(text, textLen, regex, false, baseSnapshot, maxCount)
        }
    }

    private fun snapshotSearchRanges(baseSnapshot: List<HelixCaretSnapshot>, textLength: Int): List<Pair<Int, Int>> =
        baseSnapshot.mapNotNull { caret ->
            val (start, end) = if (caret.selectionEnd > caret.selectionStart) {
                caret.selectionStart to caret.selectionEnd
            } else {
                val offset = caret.offset
                offset to (offset + 1).coerceAtMost(textLength)
            }
            if (start < end) start to end else null
        }

    private fun computeSelectPreview(
        text: CharSequence,
        textLength: Int,
        regex: Regex,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int,
    ): HelixRegexPreviewResult {
        val keepRanges = LinkedHashSet<TextRange>()
        var matchCount = 0
        for ((rangeStart, rangeEnd) in snapshotSearchRanges(baseSnapshot, textLength)) {
            if (matchCount >= maxCount) break
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var currentPos = 0
            while (currentPos < targetSub.length && matchCount < maxCount) {
                val match = regex.find(targetSub, currentPos) ?: break
                val mStart = rangeStart + match.range.first
                val mEnd = rangeStart + match.range.last + 1
                if (mEnd > mStart) {
                    keepRanges.add(TextRange(mStart, mEnd))
                    matchCount++
                    currentPos = match.range.last + 1
                } else {
                    currentPos++
                }
            }
        }
        return HelixRegexPreviewResult(
            HelixRegexPreviewKind.SELECT,
            keepRanges.toList(),
            emptyList(),
            matchCount,
        )
    }

    private fun computeSplitPreview(
        text: CharSequence,
        textLength: Int,
        regex: Regex,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int,
    ): HelixRegexPreviewResult {
        val keepRanges = LinkedHashSet<TextRange>()
        val splitRanges = LinkedHashSet<TextRange>()
        var matchCount = 0

        for ((rangeStart, rangeEnd) in snapshotSearchRanges(baseSnapshot, textLength)) {
            if (matchCount >= maxCount) break
            val targetSub = text.subSequence(rangeStart, rangeEnd).toString()
            var lastIdx = 0
            for (match in regex.findAll(targetSub)) {
                if (matchCount >= maxCount) break
                val segStart = rangeStart + lastIdx
                val segEnd = rangeStart + match.range.first
                if (segEnd > segStart && keepRanges.size < maxCount) {
                    keepRanges.add(TextRange(segStart, segEnd))
                }
                val mStart = rangeStart + match.range.first
                val mEnd = rangeStart + match.range.last + 1
                if (splitRanges.size < maxCount) {
                    splitRanges.add(if (mEnd > mStart) TextRange(mStart, mEnd) else TextRange(mStart, mStart))
                }
                matchCount++
                lastIdx = match.range.last + 1
            }
            val finalStart = rangeStart + lastIdx
            if (rangeEnd > finalStart && keepRanges.size < maxCount) {
                keepRanges.add(TextRange(finalStart, rangeEnd))
            }
        }

        if (matchCount == 0) {
            return HelixRegexPreviewResult(HelixRegexPreviewKind.SPLIT, emptyList(), emptyList(), 0)
        }
        return HelixRegexPreviewResult(
            HelixRegexPreviewKind.SPLIT,
            keepRanges.toList(),
            splitRanges.toList(),
            matchCount,
        )
    }

    private fun computeFilterPreview(
        text: CharSequence,
        textLength: Int,
        regex: Regex,
        keepMatching: Boolean,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int,
    ): HelixRegexPreviewResult {
        val keepRanges = LinkedHashSet<TextRange>()
        val removeRanges = LinkedHashSet<TextRange>()
        var keptCount = 0
        val kind = if (keepMatching) HelixRegexPreviewKind.KEEP else HelixRegexPreviewKind.REMOVE

        for ((offset, rangeStart, rangeEnd) in baseSnapshot) {
            val spanStart = if (rangeEnd > rangeStart) rangeStart else offset.coerceIn(0, textLength)
            val spanEnd = if (rangeEnd > rangeStart) rangeEnd else (spanStart + 1).coerceAtMost(textLength)
            val targetSub = if (spanEnd > spanStart) text.subSequence(spanStart, spanEnd).toString() else ""
            val matches = regex.containsMatchIn(targetSub)
            val isKept = if (keepMatching) matches else !matches
            if (isKept) {
                if (keptCount < maxCount) {
                    keptCount++
                }
                if (spanEnd > spanStart && keepRanges.size < maxCount) {
                    keepRanges.add(TextRange(spanStart, spanEnd))
                }
            } else if (spanEnd > spanStart && removeRanges.size < maxCount) {
                removeRanges.add(TextRange(spanStart, spanEnd))
            }
        }
        return HelixRegexPreviewResult(kind, keepRanges.toList(), removeRanges.toList(), keptCount)
    }
}
