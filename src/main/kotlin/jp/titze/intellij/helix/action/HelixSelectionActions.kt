// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.CaretState
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.command.HelixDirectoryManager
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import kotlin.math.abs

object HelixSelectionActions {

    fun trimSelections(editor: Editor) {
        val doc = editor.document
        if (doc.textLength == 0) return
        val text = doc.charsSequence
        val primaryCaret = editor.caretModel.primaryCaret

        val newCarets = editor.caretModel.allCarets.map { caret ->
            val isPrimary = caret == primaryCaret
            if (!caret.hasSelection()) {
                val offset = caret.offset
                HelixCaretSnapshot(offset, offset, offset, isForward = true, isPrimary = isPrimary)
            } else {
                val start = caret.selectionStart
                val end = caret.selectionEnd
                val isForward = caret.offset >= caret.leadSelectionOffset

                var firstNonWs = -1
                for (i in start until end) {
                    if (!text[i].isWhitespace()) {
                        firstNonWs = i
                        break
                    }
                }

                if (firstNonWs == -1) {
                    HelixCaretSnapshot(start, start, start, isForward = true, isPrimary = isPrimary)
                } else {
                    var lastNonWs = firstNonWs
                    for (i in end - 1 downTo firstNonWs) {
                        if (!text[i].isWhitespace()) {
                            lastNonWs = i
                            break
                        }
                    }
                    val newStart = firstNonWs
                    val newEnd = lastNonWs + 1
                    val cursor = if (isForward) newEnd else newStart
                    HelixCaretSnapshot(cursor, newStart, newEnd, isForward = isForward, isPrimary = isPrimary)
                }
            }
        }

        HelixCaretUtils.restoreCarets(editor, newCarets)
    }

    fun alignSelections(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val allCarets = editor.caretModel.allCarets
        if (allCarets.size <= 1) return
        val doc = editor.document
        val project = editor.project
        val primaryCaret = editor.caretModel.primaryCaret

        val caretsByLine = allCarets.groupBy { doc.getLineNumber(it.selectionStart) }
            .mapValues { (_, carets) -> carets.sortedBy { it.selectionStart } }

        val maxColsPerLine = caretsByLine.values.maxOfOrNull { it.size } ?: 0
        if (maxColsPerLine == 0) return

        data class CaretPadInfo(
            val originalStart: Int,
            val originalEnd: Int,
            val isForward: Boolean,
            val isPrimary: Boolean,
            var padding: Int,
        )

        val lineCaretsInfo = caretsByLine.mapValues { (_, carets) ->
            carets.map {
                CaretPadInfo(
                    originalStart = it.selectionStart,
                    originalEnd = it.selectionEnd,
                    isForward = !it.hasSelection() || it.offset >= it.leadSelectionOffset,
                    isPrimary = it == primaryCaret,
                    padding = 0,
                )
            }.toMutableList()
        }

        for (colIdx in 0 until maxColsPerLine) {
            val linesWithCol = lineCaretsInfo.filter { it.value.size > colIdx }
            var maxCol = 0

            for ((line, carets) in linesWithCol) {
                val lineStart = doc.getLineStartOffset(line)
                val info = carets[colIdx]
                val prevPaddings = carets.take(colIdx).sumOf { it.padding }
                val currentCol = (info.originalStart - lineStart) + prevPaddings
                if (currentCol > maxCol) {
                    maxCol = currentCol
                }
            }

            for ((line, carets) in linesWithCol) {
                val lineStart = doc.getLineStartOffset(line)
                val info = carets[colIdx]
                val prevPaddings = carets.take(colIdx).sumOf { it.padding }
                val currentCol = (info.originalStart - lineStart) + prevPaddings
                val diff = maxCol - currentCol
                if (diff > 0) {
                    info.padding = diff
                }
            }
        }

        val sortedLines = lineCaretsInfo.keys.sorted()
        val lineReplacements = mutableMapOf<Int, String>()
        var lineCumulativeDelta = 0
        val finalSnapshots = mutableListOf<HelixCaretSnapshot>()

        for (line in sortedLines) {
            val carets = lineCaretsInfo[line] ?: continue
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            val lineText = doc.getText(TextRange(lineStart, lineEnd))

            val sb = StringBuilder()
            var lastIdx = 0
            var runningLinePadding = 0

            for (caret in carets) {
                val relOffset = (caret.originalStart - lineStart).coerceIn(0, lineText.length)
                sb.append(lineText.substring(lastIdx, relOffset))
                if (caret.padding > 0) {
                    sb.append(" ".repeat(caret.padding))
                }
                runningLinePadding += caret.padding
                lastIdx = relOffset

                val newStart = lineStart + lineCumulativeDelta + relOffset + runningLinePadding
                val origLen = caret.originalEnd - caret.originalStart
                val newEnd = newStart + origLen
                val cursor = if (caret.isForward) newEnd else newStart
                finalSnapshots.add(
                    HelixCaretSnapshot(
                        offset = cursor,
                        selectionStart = newStart,
                        selectionEnd = newEnd,
                        isForward = caret.isForward,
                        isPrimary = caret.isPrimary,
                    ),
                )
            }
            sb.append(lineText.substring(lastIdx))
            val newLineText = sb.toString()
            lineReplacements[line] = newLineText
            lineCumulativeDelta += (newLineText.length - lineText.length)
        }

        WriteCommandAction.runWriteCommandAction(project) {
            for (line in sortedLines.reversed()) {
                val newText = lineReplacements[line] ?: continue
                val lineStart = doc.getLineStartOffset(line)
                val lineEnd = doc.getLineEndOffset(line)
                doc.replaceString(lineStart, lineEnd, newText)
            }
        }

        HelixCaretUtils.restoreCarets(editor, finalSnapshots)
    }

    fun ensureSelectionsForward(editor: Editor) {
        var changed = false
        val newStates = editor.caretModel.allCarets.map { caret ->
            if (caret.hasSelection() && caret.offset < caret.leadSelectionOffset) {
                changed = true
                CaretState(
                    editor.offsetToLogicalPosition(caret.selectionEnd),
                    editor.offsetToLogicalPosition(caret.selectionStart),
                    editor.offsetToLogicalPosition(caret.selectionEnd),
                )
            } else {
                CaretState(
                    editor.offsetToLogicalPosition(caret.offset),
                    editor.offsetToLogicalPosition(caret.selectionStart),
                    editor.offsetToLogicalPosition(caret.selectionEnd),
                )
            }
        }
        if (changed) {
            editor.caretModel.setCaretsAndSelections(newStates)
            editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        }
    }

    private data class MergedSelection(val start: Int, var end: Int, var isForward: Boolean, var isPrimary: Boolean)

    fun mergeSelections(editor: Editor) {
        val primaryCaret = editor.caretModel.primaryCaret
        val carets = editor.caretModel.allCarets.sortedWith(
            compareBy({ it.selectionStart }, { it.selectionEnd }),
        )
        if (carets.size <= 1) return

        val merged = mutableListOf<MergedSelection>()
        var current = MergedSelection(
            start = carets[0].selectionStart,
            end = carets[0].selectionEnd,
            isForward = !carets[0].hasSelection() || carets[0].offset >= carets[0].leadSelectionOffset,
            isPrimary = carets[0] == primaryCaret,
        )

        for (i in 1 until carets.size) {
            val next = carets[i]
            val nextStart = next.selectionStart
            val nextEnd = next.selectionEnd
            val nextIsForward = !next.hasSelection() || next.offset >= next.leadSelectionOffset
            val nextIsPrimary = next == primaryCaret

            if (nextStart <= current.end) {
                current.end = maxOf(current.end, nextEnd)
                if (nextIsPrimary) {
                    current.isPrimary = true
                    current.isForward = nextIsForward
                }
            } else {
                merged.add(current)
                current = MergedSelection(
                    start = nextStart,
                    end = nextEnd,
                    isForward = nextIsForward,
                    isPrimary = nextIsPrimary,
                )
            }
        }
        merged.add(current)

        if (merged.size < carets.size) {
            val snapshots = merged.map { group ->
                val cursor = if (group.isForward) group.end else group.start
                HelixCaretSnapshot(
                    offset = cursor,
                    selectionStart = group.start,
                    selectionEnd = group.end,
                    isForward = group.isForward,
                    isPrimary = group.isPrimary,
                )
            }
            HelixCaretUtils.restoreCarets(editor, snapshots)
        }
    }

    fun mergeAllSelections(editor: Editor) {
        val carets = editor.caretModel.allCarets
        if (carets.size <= 1) return
        val minStart = carets.minOf { if (it.hasSelection()) it.selectionStart else it.offset }
        val maxEnd = carets.maxOf { if (it.hasSelection()) it.selectionEnd else it.offset }
        HelixCaretUtils.applyCarets(editor, listOf(Pair(minStart, maxEnd)))
    }

    fun rotateSelectionsContents(editor: Editor, forward: Boolean) {
        transformSelectionsContents(editor) { texts ->
            val n = texts.size
            List(n) { i ->
                if (forward) {
                    texts[(i - 1 + n) % n]
                } else {
                    texts[(i + 1) % n]
                }
            }
        }
    }

    fun sortSelections(editor: Editor, reverse: Boolean = false, numeric: Boolean = false) {
        if (editor.caretModel.caretCount > 1) {
            val comparator = HelixSortActions.buildLineComparator(reverse = reverse, numeric = numeric)
            transformSelectionsContents(editor) { texts ->
                texts.sortedWith(comparator)
            }
            return
        }
        HelixSortActions.sortLines(editor, reverse = reverse, numeric = numeric)
    }

    fun reverseSelectionsContents(editor: Editor) {
        transformSelectionsContents(editor) { texts ->
            texts.reversed()
        }
    }

    fun reverseSelections(editor: Editor) {
        if (editor.caretModel.caretCount > 1) {
            reverseSelectionsContents(editor)
            return
        }
        val primary = editor.caretModel.primaryCaret
        if (primary.hasSelection()) {
            val start = primary.selectionStart
            val end = primary.selectionEnd
            val selectedText = editor.document.getText(TextRange(start, end))
            if (!selectedText.contains('\n') && !selectedText.contains('\r')) {
                reverseSingleLineSelection(editor, start, end, selectedText)
                return
            }
        }
        HelixSortActions.reverseLines(editor)
    }

    private fun reverseSingleLineSelection(editor: Editor, start: Int, end: Int, selectedText: String) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val primary = editor.caretModel.primaryCaret
        val isForward = primary.offset >= primary.leadSelectionOffset
        val reversed = selectedText.reversed()
        WriteCommandAction.runWriteCommandAction(
            editor.project,
            "Reverse Selection",
            null,
            {
                editor.document.replaceString(start, end, reversed)
            },
        )
        val newEnd = start + reversed.length
        if (isForward) {
            primary.moveToOffset(newEnd)
            if (newEnd > start) {
                primary.setSelection(null, start, null, newEnd)
            } else {
                primary.removeSelection()
            }
        } else {
            primary.moveToOffset(start)
            if (newEnd > start) {
                primary.setSelection(null, newEnd, null, start)
            } else {
                primary.removeSelection()
            }
        }
    }

    fun uniqueSelections(editor: Editor) {
        val allCarets = editor.caretModel.allCarets
        if (allCarets.size <= 1) {
            HelixSortActions.uniqueLines(editor)
            return
        }

        val doc = editor.document
        val primaryCaret = editor.caretModel.primaryCaret
        val sortedCarets = allCarets.sortedBy { if (it.hasSelection()) it.selectionStart else it.offset }
        val seenTexts = HashSet<String>()
        val keptSnapshots = mutableListOf<HelixCaretSnapshot>()

        for (caret in sortedCarets) {
            val text = extractCaretText(doc, caret)
            if (seenTexts.add(text)) {
                val hasSelection = caret.hasSelection()
                keptSnapshots.add(
                    HelixCaretSnapshot(
                        offset = caret.offset,
                        selectionStart = if (hasSelection) caret.selectionStart else caret.offset,
                        selectionEnd = if (hasSelection) caret.selectionEnd else caret.offset,
                        isForward = !hasSelection || caret.offset >= caret.leadSelectionOffset,
                        isPrimary = caret == primaryCaret,
                    ),
                )
            }
        }

        if (keptSnapshots.isNotEmpty() && keptSnapshots.size < allCarets.size) {
            HelixCaretUtils.restoreCarets(editor, keptSnapshots)
        }
    }

    private fun extractCaretText(doc: com.intellij.openapi.editor.Document, caret: Caret): String = when {
        caret.hasSelection() -> doc.getText(TextRange(caret.selectionStart, caret.selectionEnd))
        caret.offset < doc.textLength -> doc.getText(TextRange(caret.offset, caret.offset + 1))
        else -> ""
    }

    fun keepEveryCaret(editor: Editor, arg: String = ""): Boolean =
        filterCaretsByStep(editor, arg, keepMatching = true, commandName = "keep-every")

    fun dropEveryCaret(editor: Editor, arg: String = ""): Boolean =
        filterCaretsByStep(editor, arg, keepMatching = false, commandName = "drop-every")

    private fun filterCaretsByStep(editor: Editor, arg: String, keepMatching: Boolean, commandName: String): Boolean {
        val (step, offset) = parseStepAndOffset(editor, arg, commandName) ?: return false
        val allCarets = editor.caretModel.allCarets
        if (allCarets.isEmpty()) return false

        val primaryCaret = editor.caretModel.primaryCaret
        val sortedCarets = allCarets.sortedWith(
            compareBy<Caret>(
                { caretAnchorOffset(it) },
                { it.selectionEnd },
                { it.offset },
            ),
        )
        val primaryIndex = sortedCarets.indexOf(primaryCaret).coerceAtLeast(0)
        val keptIndices = sortedCarets.indices.filter { index ->
            val matchesRule = index >= offset && (index - offset) % step == 0
            if (keepMatching) matchesRule else !matchesRule
        }

        if (keptIndices.isEmpty()) {
            HelixDirectoryManager.setStatus(
                editor,
                ":$commandName would drop all ${sortedCarets.size} caret(s); keeping existing selection(s)",
            )
            return false
        }

        if (keptIndices.size < sortedCarets.size) {
            val promotedPrimaryIndex = resolveSurvivingPrimaryIndex(sortedCarets, keptIndices, primaryIndex)
            val snapshots = keptIndices.map { index ->
                snapshotForCaret(sortedCarets[index], isPrimary = index == promotedPrimaryIndex)
            }
            HelixCaretUtils.restoreCarets(editor, snapshots)
        }

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        return true
    }

    private fun parseStepAndOffset(editor: Editor, arg: String, commandName: String): Pair<Int, Int>? {
        val tokens = arg.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 2) {
            HelixDirectoryManager.setStatus(editor, "Usage: :$commandName <N> [offset]")
            return null
        }
        val step = tokens[0].toIntOrNull()
        if (step == null || step < 1) {
            HelixDirectoryManager.setStatus(editor, "Invalid :$commandName step (must be >= 1): ${tokens[0]}")
            return null
        }
        val offsetToken = tokens.getOrNull(1) ?: return Pair(step, 0)
        val offset = offsetToken.toIntOrNull()
        if (offset == null || offset < 0) {
            HelixDirectoryManager.setStatus(editor, "Invalid :$commandName offset (must be >= 0): $offsetToken")
            return null
        }
        return Pair(step, offset)
    }

    private fun resolveSurvivingPrimaryIndex(
        sortedCarets: List<Caret>,
        keptIndices: List<Int>,
        primaryIndex: Int,
    ): Int {
        if (primaryIndex in keptIndices) return primaryIndex
        val primaryAnchor = caretAnchorOffset(sortedCarets[primaryIndex])
        return keptIndices.minWith(
            compareBy(
                { abs(caretAnchorOffset(sortedCarets[it]) - primaryAnchor) },
                { abs(it - primaryIndex) },
                { it },
            ),
        )
    }

    private fun caretAnchorOffset(caret: Caret): Int = if (caret.hasSelection()) caret.selectionStart else caret.offset

    private fun snapshotForCaret(caret: Caret, isPrimary: Boolean): HelixCaretSnapshot {
        val hasSelection = caret.hasSelection()
        return HelixCaretSnapshot(
            offset = caret.offset,
            selectionStart = if (hasSelection) caret.selectionStart else caret.offset,
            selectionEnd = if (hasSelection) caret.selectionEnd else caret.offset,
            isForward = !hasSelection || caret.offset >= caret.leadSelectionOffset,
            isPrimary = isPrimary,
        )
    }

    private fun transformSelectionsContents(editor: Editor, transform: (List<String>) -> List<String>) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val allCarets = editor.caretModel.allCarets
        if (allCarets.size <= 1) return
        val doc = editor.document
        val project = editor.project
        val primaryCaret = editor.caretModel.primaryCaret

        val sortedCarets = allCarets.sortedBy { it.selectionStart }
        val n = sortedCarets.size

        val ranges = sortedCarets.map {
            if (it.hasSelection()) {
                Pair(it.selectionStart, it.selectionEnd)
            } else {
                val start = it.offset
                val end = minOf(start + 1, doc.textLength)
                Pair(start, end)
            }
        }
        val orientations = sortedCarets.map { !it.hasSelection() || it.offset >= it.leadSelectionOffset }
        val isPrimaryFlags = sortedCarets.map { it == primaryCaret }
        val texts = ranges.map { (start, end) ->
            if (start < end) doc.getText(TextRange(start, end)) else ""
        }

        val newTexts = transform(texts)

        var delta = 0
        val newRanges = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until n) {
            val origLen = ranges[i].second - ranges[i].first
            val newLen = newTexts[i].length
            val newStart = ranges[i].first + delta
            val newEnd = newStart + newLen
            newRanges.add(Pair(newStart, newEnd))
            delta += (newLen - origLen)
        }

        val newSnapshots = List(n) { i ->
            val (start, end) = newRanges[i]
            val isFwd = orientations[i]
            val cursor = if (isFwd) end else start
            HelixCaretSnapshot(
                offset = cursor,
                selectionStart = start,
                selectionEnd = end,
                isForward = isFwd,
                isPrimary = isPrimaryFlags[i],
            )
        }

        WriteCommandAction.runWriteCommandAction(project) {
            for (i in n - 1 downTo 0) {
                val (start, end) = ranges[i]
                doc.replaceString(start, end, newTexts[i])
            }
            HelixCaretUtils.restoreCarets(editor, newSnapshots)
        }
    }

    fun addSelectionNext(editor: Editor): Boolean = addSelectionOccurrence(editor, forward = true)

    fun addSelectionPrev(editor: Editor): Boolean = addSelectionOccurrence(editor, forward = false)

    fun skipSelectionNext(editor: Editor): Boolean = skipSelectionOccurrence(editor, forward = true)

    fun skipSelectionPrev(editor: Editor): Boolean = skipSelectionOccurrence(editor, forward = false)

    private fun addSelectionOccurrence(editor: Editor, forward: Boolean): Boolean {
        val text = editor.document.charsSequence
        if (text.isEmpty()) return false

        val primary = editor.caretModel.primaryCaret
        if (!primary.hasSelection()) {
            return selectWordAtCaret(editor, primary, text)
        }

        val query = resolveOccurrenceQuery(editor, primary) ?: return false
        val unselectedMatches = findUnselectedMatches(editor, text, query)
        if (unselectedMatches.isEmpty()) return false

        val targetMatch = pickNextMatch(unselectedMatches, primary, forward)
        addSelectionMatchAsPrimary(editor, targetMatch)

        HelixRegisterManager.set('/', HelixRegisterEntry(query))
        editor.scrollingModel.scrollTo(editor.offsetToLogicalPosition(targetMatch.second), ScrollType.MAKE_VISIBLE)
        return true
    }

    private fun skipSelectionOccurrence(editor: Editor, forward: Boolean): Boolean {
        val text = editor.document.charsSequence
        if (text.isEmpty()) return false

        val primary = editor.caretModel.primaryCaret
        if (!primary.hasSelection()) {
            return selectWordAtCaret(editor, primary, text)
        }

        val query = resolveOccurrenceQuery(editor, primary) ?: return false
        val unselectedMatches = findUnselectedMatches(editor, text, query)
        val caretCount = editor.caretModel.caretCount

        if (unselectedMatches.isEmpty()) {
            if (caretCount > 1) {
                editor.caretModel.removeCaret(primary)
                editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
                return true
            }
            return false
        }

        val targetMatch = pickNextMatch(unselectedMatches, primary, forward)
        if (caretCount == 1) {
            primary.moveToOffset(targetMatch.second)
            primary.setSelection(targetMatch.first, targetMatch.second)
        } else {
            editor.caretModel.removeCaret(primary)
            addSelectionMatchAsPrimary(editor, targetMatch)
        }

        HelixRegisterManager.set('/', HelixRegisterEntry(query))
        editor.scrollingModel.scrollTo(editor.offsetToLogicalPosition(targetMatch.second), ScrollType.MAKE_VISIBLE)
        return true
    }

    fun selectAllOccurrences(editor: Editor): Boolean {
        val doc = editor.document
        val text = doc.charsSequence
        if (text.isEmpty()) return false

        val primary = editor.caretModel.primaryCaret
        val selectedText = if (primary.hasSelection()) {
            resolveOccurrenceQuery(editor, primary) ?: ""
        } else {
            val wordRange = findWordAtOffset(text, primary.offset) ?: return false
            text.subSequence(wordRange.first, wordRange.second).toString()
        }
        if (selectedText.isEmpty()) return false

        val regex = createOccurrenceRegex(selectedText, editor.project)
        val allMatches = regex.findAll(text).map { Pair(it.range.first, it.range.last + 1) }.toList()
        if (allMatches.isEmpty()) return false

        HelixCaretUtils.applyCarets(editor, allMatches)
        HelixRegisterManager.set('/', HelixRegisterEntry(selectedText))
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        return true
    }

    private fun selectWordAtCaret(editor: Editor, caret: Caret, text: CharSequence): Boolean {
        val wordRange = findWordAtOffset(text, caret.offset) ?: return false
        caret.setSelection(wordRange.first, wordRange.second)
        caret.moveToOffset(wordRange.second)
        val selectedText = text.subSequence(wordRange.first, wordRange.second).toString()
        HelixRegisterManager.set('/', HelixRegisterEntry(selectedText))
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        return true
    }

    private fun resolveOccurrenceQuery(editor: Editor, primary: Caret): String? {
        val primaryText = primary.selectedText ?: return null
        if (primaryText.isEmpty()) return null
        if (!HelixEffectiveSettings.getEffectiveSearchSmartCase(editor.project) || !hasUpperCase(primaryText)) {
            return primaryText
        }
        val lowercasePeer = editor.caretModel.allCarets.firstNotNullOfOrNull { caret ->
            val candidate = caret.selectedText ?: return@firstNotNullOfOrNull null
            if (candidate.equals(primaryText, ignoreCase = true) && !hasUpperCase(candidate)) {
                candidate
            } else {
                null
            }
        }
        return lowercasePeer ?: primaryText
    }

    private fun findUnselectedMatches(editor: Editor, text: CharSequence, query: String): List<Pair<Int, Int>> {
        val regex = createOccurrenceRegex(query, editor.project)
        val allMatches = regex.findAll(text).map { Pair(it.range.first, it.range.last + 1) }.toList()
        if (allMatches.isEmpty()) return emptyList()

        val existingSelections = editor.caretModel.allCarets.map {
            Pair(it.selectionStart, it.selectionEnd)
        }.toSet()
        return allMatches.filter { it !in existingSelections }
    }

    private fun pickNextMatch(
        unselectedMatches: List<Pair<Int, Int>>,
        primary: Caret,
        forward: Boolean,
    ): Pair<Int, Int> = if (forward) {
        val searchFrom = primary.selectionEnd
        unselectedMatches.firstOrNull { it.first >= searchFrom } ?: unselectedMatches.first()
    } else {
        val searchBefore = primary.selectionStart
        unselectedMatches.lastOrNull { it.second <= searchBefore } ?: unselectedMatches.last()
    }

    private fun addSelectionMatchAsPrimary(editor: Editor, match: Pair<Int, Int>) {
        val newCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(match.second), true)
        if (newCaret != null) {
            newCaret.moveToOffset(match.second)
            newCaret.setSelection(match.first, match.second)
        } else {
            val currentSnapshots = HelixCaretUtils.captureCarets(editor).map { it.copy(isPrimary = false) }
            val added = HelixCaretSnapshot(
                offset = match.second,
                selectionStart = match.first,
                selectionEnd = match.second,
                isForward = true,
                isPrimary = true,
            )
            HelixCaretUtils.restoreCarets(editor, currentSnapshots + added)
        }
    }

    private fun createOccurrenceRegex(selectedText: String, project: Project? = null): Regex {
        val pattern = if (isWord(selectedText)) {
            """\b${Regex.escape(selectedText)}\b"""
        } else {
            Regex.escape(selectedText)
        }
        val smartCase = HelixEffectiveSettings.getEffectiveSearchSmartCase(project)
        val options = if (smartCase && !hasUpperCase(selectedText)) {
            setOf(RegexOption.IGNORE_CASE)
        } else {
            emptySet()
        }
        return try {
            Regex(pattern, options)
        } catch (_: Exception) {
            try {
                Regex(Regex.escape(selectedText), options)
            } catch (_: Exception) {
                Regex(Regex.escape(selectedText))
            }
        }
    }

    private fun findWordAtOffset(text: CharSequence, offset: Int): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        var safeOffset = offset.coerceIn(0, text.length - 1)
        if (!isWordChar(text[safeOffset]) && safeOffset > 0 && isWordChar(text[safeOffset - 1])) {
            safeOffset--
        }
        if (!isWordChar(text[safeOffset])) return null
        var start = safeOffset
        while (start > 0 && isWordChar(text[start - 1])) start--
        var end = safeOffset
        while (end < text.length && isWordChar(text[end])) end++
        return if (end > start) Pair(start, end) else null
    }

    private fun hasUpperCase(text: CharSequence): Boolean = text.any { it.isUpperCase() }
    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
    private fun isWord(s: String): Boolean = s.isNotEmpty() && s.all { isWordChar(it) }
}
