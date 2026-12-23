// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.RangeMarker
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.register.HelixYankHistoryService
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixEditorState
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixPasteSession
import jp.titze.intellij.helix.state.HelixPasteSpan
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixVisualFeedback
import java.util.concurrent.atomic.AtomicLong

@Suppress("TooManyFunctions")
object HelixRegisterActions {

    private val pasteUndoSequence = AtomicLong(0L)

    private fun nextPasteUndoGroupId(): String = "helix.paste.${pasteUndoSequence.incrementAndGet()}"

    fun deleteSelection(editor: Editor, enterInsert: Boolean = false, count: Int = 1, register: Char? = null) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project
        val state = HelixStateManager.getOrCreate(editor)
        val fileName = editor.virtualFile?.name

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending { it.selectionStart }
            val yankPieces = mutableListOf<String>()
            var hasWholeLines = false

            val doc = editor.document
            for (caret in carets) {
                if (caret.hasSelection()) {
                    var text = caret.selectedText ?: ""
                    val isWholeLines = isCaretSelectingWholeLines(doc, caret)
                    if (isWholeLines) {
                        hasWholeLines = true
                        if (!text.endsWith("\n")) {
                            text += "\n"
                        }
                    }
                    yankPieces.add(text)
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    editor.document.deleteString(start, end)
                    caret.removeSelection()
                    caret.moveToOffset(start)
                } else {
                    val offset = caret.offset
                    if (offset < editor.document.textLength) {
                        val endOffset = (offset + count).coerceAtMost(editor.document.textLength)
                        val text = editor.document.getText(TextRange(offset, endOffset))
                        yankPieces.add(text)
                        editor.document.deleteString(offset, endOffset)
                        caret.moveToOffset(offset)
                    }
                }
            }

            if (yankPieces.isNotEmpty()) {
                val pieces = yankPieces.reversed()
                val fullYank = pieces.joinToString("\n")
                state.yankRegister = fullYank
                HelixRegisterManager.recordDelete(
                    text = fullYank,
                    isLinewise = hasWholeLines,
                    pieces = pieces,
                    register = register,
                    fileName = fileName,
                )
            }
        }

        if (enterInsert) {
            state.setMode(HelixMode.INSERT)
        } else if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    fun yankSelection(editor: Editor, count: Int = 1, register: Char? = null, primaryOnly: Boolean = false) {
        val state = HelixStateManager.getOrCreate(editor)
        val pieces = mutableListOf<String>()
        val ranges = mutableListOf<TextRange>()
        val doc = editor.document
        val carets = if (primaryOnly) {
            listOf(editor.caretModel.primaryCaret)
        } else {
            editor.caretModel.allCarets
        }
        val allCaretsWholeLines = carets.all { isCaretSelectingWholeLines(doc, it) }

        carets.forEach { caret ->
            if (caret.hasSelection()) {
                var text = caret.selectedText ?: ""
                if (allCaretsWholeLines && !text.endsWith("\n")) {
                    text += "\n"
                }
                pieces.add(text)
                ranges.add(TextRange(caret.selectionStart, caret.selectionEnd))
            } else {
                val offset = caret.offset
                if (offset < editor.document.textLength) {
                    val endOffset = (offset + count).coerceAtMost(editor.document.textLength)
                    pieces.add(editor.document.getText(TextRange(offset, endOffset)))
                    ranges.add(TextRange(offset, endOffset))
                } else {
                    pieces.add("")
                }
            }
        }

        if (pieces.isNotEmpty()) {
            val yanked = pieces.joinToString("\n")
            state.yankRegister = yanked
            HelixRegisterManager.recordYank(
                text = yanked,
                isLinewise = allCaretsWholeLines,
                pieces = pieces,
                register = register,
                fileName = editor.virtualFile?.name,
            )
            HelixVisualFeedback.flashYank(editor, ranges)
        }

        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    @JvmOverloads
    fun paste(
        editor: Editor,
        after: Boolean = true,
        register: Char? = null,
        cyclePieces: Boolean = false,
        count: Int = 1,
    ) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val entry = HelixRegisterManager.get(register, editor) ?: return
        val ringIndex = HelixYankHistoryService.instanceOrNull()?.findIndex(entry) ?: -1
        executePaste(editor, entry, after, cyclePieces, initialRingIndex = ringIndex, count = count)
    }

    @JvmOverloads
    fun pasteFromHistory(
        editor: Editor,
        historyIndex: Int,
        after: Boolean = true,
        isReplace: Boolean = false,
    ): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val historyEntry = HelixYankHistoryService.instanceOrNull()?.getEntry(historyIndex) ?: return false
        val registerEntry = historyEntry.toRegisterEntry()
        if (isReplace) {
            executeReplace(editor, registerEntry, cyclePieces = false, initialRingIndex = historyIndex)
        } else {
            executePaste(editor, registerEntry, after = after, cyclePieces = false, initialRingIndex = historyIndex)
        }
        return true
    }

    @JvmOverloads
    fun replaceWithRegister(editor: Editor, register: Char? = null, cyclePieces: Boolean = false) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val entry = HelixRegisterManager.get(register, editor) ?: return
        val ringIndex = HelixYankHistoryService.instanceOrNull()?.findIndex(entry) ?: -1
        executeReplace(editor, entry, cyclePieces, initialRingIndex = ringIndex)
    }

    fun cyclePaste(editor: Editor, older: Boolean): Boolean {
        if (!HelixSettings.instance.pasteCycleEnabled) return false
        val state = HelixStateManager.getOrCreate(editor)
        val session = state.pasteSession ?: return false
        if (state.mode != HelixMode.NORMAL || HelixEditorEligibility.isReadOnly(editor)) {
            state.clearPasteSession()
            return false
        }
        val entries = HelixYankHistoryService.instanceOrNull()?.getEntries().orEmpty()
        if (entries.isEmpty()) return false

        val caretsAscending = sortedCaretsAscending(editor)
        if (!isSessionApplicable(session, caretsAscending.size)) {
            state.clearPasteSession()
            return false
        }

        HelixReadAction.runWriteSafe(editor) {
            performCyclePaste(editor, state, older)
        }
        return true
    }

    private fun performCyclePaste(editor: Editor, state: HelixEditorState, older: Boolean) {
        if (!HelixSettings.instance.pasteCycleEnabled) return
        val session = state.pasteSession ?: return
        if (state.mode != HelixMode.NORMAL || HelixEditorEligibility.isReadOnly(editor)) {
            state.clearPasteSession()
            return
        }
        val entries = HelixYankHistoryService.instanceOrNull()?.getEntries().orEmpty()
        if (entries.isEmpty()) return

        val caretsAscending = sortedCaretsAscending(editor)
        if (!isSessionApplicable(session, caretsAscending.size)) {
            state.clearPasteSession()
            return
        }

        val nextIndex = computeNextRingIndex(session.ringIndex, entries.size, older)
        val nextEntry = entries[nextIndex].toRegisterEntry()
        val sourcePieces = resolveSourcePieces(nextEntry)
        val assignedPieces = assignPiecesToCarets(caretsAscending, sourcePieces, session.cyclePieces)
        val newLinewise = nextEntry.isLinewise || assignedPieces.any { (_, piece) -> piece.contains("\n") }

        val flashRanges = applyCycleMutation(editor, state, session, assignedPieces, newLinewise, nextIndex)
        HelixVisualFeedback.flashYank(editor, flashRanges)
    }

    private fun executePaste(
        editor: Editor,
        entry: HelixRegisterEntry,
        after: Boolean,
        cyclePieces: Boolean,
        initialRingIndex: Int,
        count: Int = 1,
    ) {
        val project = editor.project
        val doc = editor.document
        val state = HelixStateManager.getOrCreate(editor)
        state.clearPasteSession()

        val repeatCount = count.coerceAtLeast(1)
        var wasLinewise = false
        val createdSpansReversed = mutableListOf<HelixPasteSpan>()
        val undoGroupId = nextPasteUndoGroupId()

        state.isApplyingPasteMutation = true
        try {
            WriteCommandAction.runWriteCommandAction(
                project,
                "Helix Paste",
                undoGroupId,
                {
                    val caretsAscending = sortedCaretsAscending(editor)
                    val sourcePieces = resolveSourcePieces(entry)
                    val caretPieces = assignPiecesToCarets(caretsAscending, sourcePieces, cyclePieces)
                    val isEntryLinewise = entry.isLinewise || caretPieces.any { (_, piece) -> piece.contains("\n") }
                    wasLinewise = isEntryLinewise

                    val descendingPairs = caretPieces.sortedByDescending { (caret, _) ->
                        caretSortOffset(caret)
                    }
                    for ((caret, piece) in descendingPairs) {
                        val repeatedPiece = repeatPastePiece(piece, isEntryLinewise, repeatCount)
                        val span = if (isEntryLinewise) {
                            pasteLinewise(doc, caret, repeatedPiece, after)
                        } else {
                            pasteCharacterwise(doc, caret, repeatedPiece, after)
                        }
                        createdSpansReversed.add(span)
                    }
                },
            )
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
        } finally {
            state.isApplyingPasteMutation = false
        }

        installPasteSession(
            state = state,
            after = after,
            isReplace = false,
            cyclePieces = cyclePieces,
            ringIndex = initialRingIndex,
            wasLinewise = wasLinewise,
            spans = createdSpansReversed.reversed(),
            undoGroupId = undoGroupId,
        )
    }

    private fun executeReplace(
        editor: Editor,
        entry: HelixRegisterEntry,
        cyclePieces: Boolean,
        initialRingIndex: Int,
    ) {
        val project = editor.project
        val doc = editor.document
        val state = HelixStateManager.getOrCreate(editor)
        state.clearPasteSession()

        val createdSpansReversed = mutableListOf<HelixPasteSpan>()
        val undoGroupId = nextPasteUndoGroupId()

        state.isApplyingPasteMutation = true
        try {
            WriteCommandAction.runWriteCommandAction(
                project,
                "Helix Replace With Register",
                undoGroupId,
                {
                    val caretsAscending = sortedCaretsAscending(editor)
                    val sourcePieces = resolveSourcePieces(entry)
                    val caretPieces = assignPiecesToCarets(caretsAscending, sourcePieces, cyclePieces)

                    val descendingPairs = caretPieces.sortedByDescending { (caret, _) ->
                        caretSortOffset(caret)
                    }
                    for ((caret, piece) in descendingPairs) {
                        createdSpansReversed.add(replaceCaretText(doc, caret, piece))
                    }
                },
            )
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
        } finally {
            state.isApplyingPasteMutation = false
        }

        installPasteSession(
            state = state,
            after = false,
            isReplace = true,
            cyclePieces = cyclePieces,
            ringIndex = initialRingIndex,
            wasLinewise = entry.isLinewise,
            spans = createdSpansReversed.reversed(),
            undoGroupId = undoGroupId,
        )
    }

    private fun installPasteSession(
        state: HelixEditorState,
        after: Boolean,
        isReplace: Boolean,
        cyclePieces: Boolean,
        ringIndex: Int,
        wasLinewise: Boolean,
        spans: List<HelixPasteSpan>,
        undoGroupId: String,
    ) {
        if (!HelixSettings.instance.pasteCycleEnabled) {
            spans.forEach {
                if (it.marker.isValid) it.marker.dispose()
                if (it.charAnchor?.isValid == true) it.charAnchor.dispose()
            }
            return
        }
        state.pasteSession = HelixPasteSession(
            after = after,
            isReplace = isReplace,
            cyclePieces = cyclePieces,
            ringIndex = ringIndex,
            wasLinewise = wasLinewise,
            spans = spans,
            undoGroupId = undoGroupId,
        )
    }

    private fun isSessionApplicable(session: HelixPasteSession, caretCount: Int): Boolean {
        if (session.spans.isEmpty() || session.spans.size != caretCount) return false
        return session.spans.all { it.marker.isValid }
    }

    private fun computeNextRingIndex(currentIndex: Int, totalEntries: Int, older: Boolean): Int {
        if (currentIndex !in 0 until totalEntries) {
            return if (older) 0 else totalEntries - 1
        }
        return if (older) {
            (currentIndex + 1) % totalEntries
        } else {
            (currentIndex - 1 + totalEntries) % totalEntries
        }
    }

    private fun applyCycleMutation(
        editor: Editor,
        state: HelixEditorState,
        session: HelixPasteSession,
        assignedPieces: List<Pair<Caret, String>>,
        newLinewise: Boolean,
        nextIndex: Int,
    ): List<TextRange> {
        val doc = editor.document
        val pairedDescending = assignedPieces
            .mapIndexed { idx, (caret, piece) -> Triple(caret, session.spans[idx], piece) }
            .sortedByDescending { it.second.marker.startOffset }
        val commandName = if (session.isReplace) "Helix Replace With Register" else "Helix Paste"

        state.isApplyingPasteMutation = true
        try {
            WriteCommandAction.runWriteCommandAction(
                editor.project,
                commandName,
                session.undoGroupId,
                {
                    session.spans = when {
                        shouldRelocateCharToLine(session, newLinewise) ->
                            cycleCharToLine(doc, session.after, pairedDescending)

                        shouldRelocateLineToChar(session, newLinewise) ->
                            cycleLineToChar(doc, session.after, pairedDescending)

                        else ->
                            cycleInPlace(doc, session, newLinewise, pairedDescending)
                    }
                },
            )
            session.ringIndex = nextIndex
            session.wasLinewise = newLinewise
        } finally {
            state.isApplyingPasteMutation = false
        }
        return session.spans.map { TextRange(it.marker.startOffset, it.marker.endOffset) }
    }

    private fun shouldRelocateCharToLine(session: HelixPasteSession, newLinewise: Boolean): Boolean {
        if (session.isReplace || session.wasLinewise || !newLinewise) return false
        return session.spans.none { it.leadingNewline || it.trailingNewline }
    }

    private fun shouldRelocateLineToChar(session: HelixPasteSession, newLinewise: Boolean): Boolean =
        !session.isReplace &&
            !newLinewise &&
            session.spans.all { it.charAnchor?.isValid == true }

    private fun cycleCharToLine(
        doc: Document,
        after: Boolean,
        pairedDescending: List<Triple<Caret, HelixPasteSpan, String>>,
    ): List<HelixPasteSpan> {
        val anchorsDescending = pairedDescending.map { (caret, oldSpan, piece) ->
            val start = oldSpan.marker.startOffset
            val end = oldSpan.marker.endOffset
            val anchor = createSpanMarker(doc, start, start)
            doc.deleteString(start, end)
            if (oldSpan.marker.isValid) oldSpan.marker.dispose()
            Triple(caret, anchor, piece)
        }
        val newSpansReversed = mutableListOf<HelixPasteSpan>()
        for ((caret, anchor, piece) in anchorsDescending) {
            caret.removeSelection()
            caret.moveToOffset(anchor.startOffset.coerceIn(0, doc.textLength))
            val pasted = pasteLinewise(doc, caret, piece, after)
            newSpansReversed.add(pasted.copy(charAnchor = anchor))
        }
        return newSpansReversed.reversed()
    }

    private fun cycleLineToChar(
        doc: Document,
        after: Boolean,
        pairedDescending: List<Triple<Caret, HelixPasteSpan, String>>,
    ): List<HelixPasteSpan> {
        val anchorsDescending = pairedDescending.map { (caret, oldSpan, piece) ->
            val start = oldSpan.marker.startOffset
            val end = oldSpan.marker.endOffset
            doc.deleteString(start, end)
            if (oldSpan.marker.isValid) oldSpan.marker.dispose()
            Triple(caret, oldSpan.charAnchor, piece)
        }
        val newSpansReversed = mutableListOf<HelixPasteSpan>()
        for ((caret, anchor, piece) in anchorsDescending) {
            val offset = (anchor?.startOffset ?: caret.offset).coerceIn(0, doc.textLength)
            anchor?.takeIf { it.isValid }?.dispose()
            doc.insertString(offset, piece)
            val newEnd = offset + piece.length
            applyPasteSelection(caret, offset, newEnd, cursorAtEnd = after, isLinewise = false)
            newSpansReversed.add(HelixPasteSpan(createSpanMarker(doc, offset, newEnd)))
        }
        return newSpansReversed.reversed()
    }

    private fun cycleInPlace(
        doc: Document,
        session: HelixPasteSession,
        newLinewise: Boolean,
        pairedDescending: List<Triple<Caret, HelixPasteSpan, String>>,
    ): List<HelixPasteSpan> {
        val newSpansReversed = mutableListOf<HelixPasteSpan>()
        for ((caret, oldSpan, piece) in pairedDescending) {
            val start = oldSpan.marker.startOffset
            val end = oldSpan.marker.endOffset
            val replacement = resolveCycleReplacement(
                session = session,
                span = oldSpan,
                piece = piece,
                newLinewise = newLinewise,
                start = start,
            )
            doc.replaceString(start, end, replacement.text)
            val newEnd = start + replacement.text.length
            val selStart = replacement.selStart.coerceIn(0, doc.textLength)
            val selEnd = replacement.selEnd.coerceIn(selStart, doc.textLength)
            applyPasteSelection(
                caret,
                selStart,
                selEnd,
                cursorAtEnd = replacement.cursorAtEnd,
                isLinewise = replacement.isLinewise,
                forceSelect = replacement.forceSelect,
            )
            if (oldSpan.marker.isValid) oldSpan.marker.dispose()
            newSpansReversed.add(
                HelixPasteSpan(
                    marker = createSpanMarker(doc, start, newEnd),
                    leadingNewline = oldSpan.leadingNewline,
                    trailingNewline = oldSpan.trailingNewline,
                    charAnchor = oldSpan.charAnchor,
                ),
            )
        }
        return newSpansReversed.reversed()
    }

    private data class CycleReplacement(
        val text: String,
        val selStart: Int,
        val selEnd: Int,
        val cursorAtEnd: Boolean,
        val isLinewise: Boolean = false,
        val forceSelect: Boolean = false,
    )

    private fun resolveCycleReplacement(
        session: HelixPasteSession,
        span: HelixPasteSpan,
        piece: String,
        newLinewise: Boolean,
        start: Int,
    ): CycleReplacement {
        if (session.isReplace) {
            return CycleReplacement(piece, start, start + piece.length, cursorAtEnd = false, forceSelect = true)
        }
        if (span.leadingNewline && newLinewise) {
            val content = "\n" + piece.removeSuffix("\n")
            return CycleReplacement(
                content,
                start + 1,
                start + content.length,
                cursorAtEnd = session.after,
                isLinewise = true,
            )
        }
        if (span.trailingNewline) {
            val content = if (piece.endsWith("\n")) piece else "$piece\n"
            return CycleReplacement(
                content,
                start,
                start + content.length,
                cursorAtEnd = session.after,
                isLinewise = true,
            )
        }
        return CycleReplacement(piece, start, start + piece.length, cursorAtEnd = session.after)
    }

    private fun applyPasteSelection(
        caret: Caret,
        start: Int,
        end: Int,
        cursorAtEnd: Boolean,
        isLinewise: Boolean = false,
        forceSelect: Boolean = false,
    ) {
        if (start >= end) {
            caret.removeSelection()
            caret.moveToOffset(start)
            return
        }
        if (!forceSelect && !HelixSettings.instance.selectAfterPaste) {
            // Legacy (pre-0.14) behavior: clear selection; linewise pastes stay at start, charwise at end.
            val legacyOffset = if (isLinewise) start else end
            caret.removeSelection()
            caret.moveToOffset(legacyOffset)
            return
        }
        val anchor = if (cursorAtEnd) start else end
        val head = if (cursorAtEnd) end else start
        caret.setSelection(null, anchor, null, head)
        caret.moveToOffset(head)
    }

    private fun sortedCaretsAscending(editor: Editor): List<Caret> =
        editor.caretModel.allCarets.sortedBy { caretSortOffset(it) }

    private fun caretSortOffset(caret: Caret): Int = if (caret.hasSelection()) caret.selectionStart else caret.offset

    private fun createSpanMarker(doc: Document, start: Int, end: Int): RangeMarker =
        doc.createRangeMarker(start, end).apply {
            isGreedyToLeft = false
            isGreedyToRight = false
        }

    private fun resolveSourcePieces(entry: HelixRegisterEntry): List<String> {
        val rawPieces = entry.pieces.ifEmpty { listOf(entry.text) }
        return rawPieces.map { it.replace("\r\n", "\n").replace("\r", "\n") }
    }

    private fun assignPiecesToCarets(
        caretsAscending: List<Caret>,
        sourcePieces: List<String>,
        cyclePieces: Boolean,
    ): List<Pair<Caret, String>> {
        if (sourcePieces.isEmpty()) return emptyList()
        return caretsAscending.mapIndexed { idx, caret ->
            val pieceIdx = if (cyclePieces) {
                idx % sourcePieces.size
            } else {
                idx.coerceAtMost(sourcePieces.lastIndex)
            }
            caret to sourcePieces[pieceIdx]
        }
    }

    private fun replaceCaretText(doc: Document, caret: Caret, text: String): HelixPasteSpan {
        val start: Int
        if (caret.hasSelection()) {
            start = caret.selectionStart
            val end = caret.selectionEnd
            doc.replaceString(start, end, text)
        } else {
            start = caret.offset
            if (start < doc.textLength) {
                doc.replaceString(start, start + 1, text)
            } else {
                doc.insertString(start, text)
            }
        }
        val newEnd = start + text.length
        caret.setSelection(start, newEnd)
        caret.moveToOffset(start)
        return HelixPasteSpan(createSpanMarker(doc, start, newEnd), leadingNewline = false)
    }

    private fun isCaretSelectingWholeLines(doc: Document, caret: Caret): Boolean {
        if (!caret.hasSelection()) return false
        val startLine = doc.getLineNumber(caret.selectionStart)
        val endLine = doc.getLineNumber((caret.selectionEnd - 1).coerceAtLeast(0))
        val targetEndOffset = if (endLine + 1 < doc.lineCount) {
            doc.getLineStartOffset(endLine + 1)
        } else {
            doc.getLineEndOffset(endLine)
        }
        return caret.selectionStart == doc.getLineStartOffset(startLine) && caret.selectionEnd == targetEndOffset
    }

    private fun repeatPastePiece(piece: String, isLinewise: Boolean, count: Int): String {
        if (count <= 1) return piece
        if (!isLinewise) return piece.repeat(count)
        val hasTrailingNewline = piece.endsWith("\n")
        val clean = piece.removeSuffix("\n")
        val repeated = List(count) { clean }.joinToString("\n")
        return if (hasTrailingNewline) "$repeated\n" else repeated
    }

    private fun pasteLinewise(doc: Document, caret: Caret, textToPaste: String, after: Boolean): HelixPasteSpan {
        val hasSel = caret.hasSelection()
        val selStart = caret.selectionStart
        val selEnd = caret.selectionEnd

        val curLine = if (hasSel && caret.offset in selStart..selEnd) {
            if (after) doc.getLineNumber((selEnd - 1).coerceAtLeast(0)) else doc.getLineNumber(selStart)
        } else {
            doc.getLineNumber(caret.offset.coerceIn(0, doc.textLength))
        }

        if (after) {
            return pasteLinewiseAfter(doc, caret, textToPaste, curLine)
        }
        val insertOffset = doc.getLineStartOffset(curLine)
        val content = if (textToPaste.endsWith("\n")) textToPaste else "$textToPaste\n"
        doc.insertString(insertOffset, content)
        applyPasteSelection(caret, insertOffset, insertOffset + content.length, cursorAtEnd = false, isLinewise = true)
        return HelixPasteSpan(
            createSpanMarker(doc, insertOffset, insertOffset + content.length),
            leadingNewline = false,
            trailingNewline = true,
        )
    }

    private fun pasteLinewiseAfter(doc: Document, caret: Caret, textToPaste: String, curLine: Int): HelixPasteSpan {
        if (doc.textLength == 0) {
            val content = if (textToPaste.endsWith("\n")) textToPaste else "$textToPaste\n"
            doc.insertString(0, content)
            applyPasteSelection(caret, 0, content.length, cursorAtEnd = true, isLinewise = true)
            return HelixPasteSpan(
                createSpanMarker(doc, 0, content.length),
                leadingNewline = false,
                trailingNewline = true,
            )
        }
        if (curLine < doc.lineCount - 1) {
            val insertOffset = doc.getLineStartOffset(curLine + 1)
            val content = if (textToPaste.endsWith("\n")) textToPaste else "$textToPaste\n"
            doc.insertString(insertOffset, content)
            applyPasteSelection(
                caret,
                insertOffset,
                insertOffset + content.length,
                cursorAtEnd = true,
                isLinewise = true,
            )
            return HelixPasteSpan(
                createSpanMarker(doc, insertOffset, insertOffset + content.length),
                leadingNewline = false,
                trailingNewline = true,
            )
        }
        val lineEndOffset = doc.getLineEndOffset(curLine)
        val cleanText = textToPaste.removeSuffix("\n")
        val content = "\n$cleanText"
        doc.insertString(lineEndOffset, content)
        applyPasteSelection(
            caret,
            lineEndOffset + 1,
            lineEndOffset + content.length,
            cursorAtEnd = true,
            isLinewise = true,
        )
        return HelixPasteSpan(
            createSpanMarker(doc, lineEndOffset, lineEndOffset + content.length),
            leadingNewline = true,
        )
    }

    private fun pasteCharacterwise(doc: Document, caret: Caret, textToPaste: String, after: Boolean): HelixPasteSpan {
        val offset = if (after) {
            if (caret.hasSelection()) {
                caret.selectionEnd.coerceAtMost(doc.textLength)
            } else {
                val lineEnd = doc.getLineEndOffset(doc.getLineNumber(caret.offset))
                (caret.offset + 1).coerceAtMost(lineEnd)
            }
        } else {
            caret.selectionStart
        }
        doc.insertString(offset, textToPaste)
        val newOffset = offset + textToPaste.length
        applyPasteSelection(caret, offset, newOffset, cursorAtEnd = after)
        return HelixPasteSpan(createSpanMarker(doc, offset, newOffset), leadingNewline = false)
    }

    fun yankJoined(editor: Editor, separator: String = "\n", register: Char? = null) {
        val state = HelixStateManager.getOrCreate(editor)
        val pieces = editor.caretModel.allCarets.mapNotNull { caret ->
            if (caret.hasSelection()) {
                caret.selectedText
            } else {
                val offset = caret.offset
                if (offset < editor.document.textLength) {
                    editor.document.getText(TextRange(offset, offset + 1))
                } else {
                    null
                }
            }
        }.filter { it.isNotEmpty() }

        if (pieces.isNotEmpty()) {
            val joined = pieces.joinToString(separator)
            val ranges = editor.caretModel.allCarets.map {
                TextRange(it.selectionStart, it.selectionEnd)
            }
            state.yankRegister = joined
            HelixRegisterManager.recordYank(
                text = joined,
                isLinewise = separator.contains('\n'),
                pieces = listOf(joined),
                register = register,
                fileName = editor.virtualFile?.name,
            )
            HelixVisualFeedback.flashYank(editor, ranges)
        }

        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }
}
