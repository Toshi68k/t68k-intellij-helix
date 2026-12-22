// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.CommandProcessor
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixInsertEntryMode
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.motion.HelixMotionUtils
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

@Suppress("TooManyFunctions")
object HelixActions {

    fun commitUndoCheckpoint(editor: Editor) {
        val project = editor.project ?: return
        val undoManager = UndoManager.getInstance(project)
        try {
            val method = undoManager.javaClass.getMethod("flushCurrentCommandMerger")
            method.isAccessible = true
            method.invoke(undoManager)
        } catch (_: Throwable) {
            // Not UndoManagerImpl or method renamed
        }
        CommandProcessor.getInstance().executeCommand(
            project,
            { },
            "Undo Checkpoint",
            Any(),
        )
    }

    fun deleteSelection(editor: Editor, enterInsert: Boolean = false, count: Int = 1, register: Char? = null) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.deleteSelection(editor, enterInsert, count, targetRegister)
    }

    fun deleteSelectionNoYank(editor: Editor, count: Int = 1) {
        HelixRegisterActions.deleteSelection(editor, enterInsert = false, count = count, register = '_')
    }

    fun changeSelectionNoYank(editor: Editor, count: Int = 1) {
        HelixRegisterActions.deleteSelection(editor, enterInsert = true, count = count, register = '_')
    }

    fun repeatLastMotion(editor: Editor, count: Int = 1): Boolean =
        jp.titze.intellij.helix.motion.HelixMotionHistory.repeatLastMotion(editor, count)

    fun yankSelection(editor: Editor, count: Int = 1, register: Char? = null, primaryOnly: Boolean = false) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.yankSelection(editor, count, targetRegister, primaryOnly = primaryOnly)
    }

    fun yankMainSelection(editor: Editor, count: Int = 1, register: Char? = null) {
        yankSelection(editor, count, register, primaryOnly = true)
    }

    fun yankJoined(editor: Editor, separator: String = "\n", register: Char? = null) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.yankJoined(editor, separator, targetRegister)
    }

    fun yankDiagnostic(editor: Editor): Boolean = HelixDiagnosticActions.yankDiagnostic(editor)

    @JvmOverloads
    fun paste(editor: Editor, after: Boolean = true, register: Char? = null, count: Int = 1) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.paste(editor, after, targetRegister, count = count)
    }

    fun pasteCycle(editor: Editor, after: Boolean = true, register: Char? = null) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.paste(editor, after, targetRegister, cyclePieces = true)
    }

    fun replaceWithClipboard(editor: Editor, register: Char? = null) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.replaceWithRegister(editor, targetRegister)
    }

    fun replaceWithClipboardCycle(editor: Editor, register: Char? = null) {
        val targetRegister = register ?: HelixStateManager.getOrCreate(editor).selectedRegister
        HelixRegisterActions.replaceWithRegister(editor, targetRegister, cyclePieces = true)
    }

    @JvmOverloads
    fun pasteFromHistory(
        editor: Editor,
        historyIndex: Int,
        after: Boolean = true,
        isReplace: Boolean = false,
    ): Boolean = HelixRegisterActions.pasteFromHistory(editor, historyIndex, after, isReplace)

    fun cyclePaste(editor: Editor, older: Boolean): Boolean = HelixRegisterActions.cyclePaste(editor, older)

    fun replaceChar(editor: Editor, replacement: Char, count: Int = 1) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project
        val doc = editor.document
        if (doc.textLength == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending {
                if (it.hasSelection()) it.selectionStart else it.offset
            }

            for (caret in carets) {
                if (caret.hasSelection()) {
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    val selectedText = doc.charsSequence.subSequence(start, end)
                    val sb = StringBuilder(selectedText.length)
                    val isReplacementNewline = replacement == '\n' || replacement == '\r'
                    for (i in selectedText.indices) {
                        val c = selectedText[i]
                        val isCharNewline = c == '\n' || c == '\r'
                        if (isCharNewline && !isReplacementNewline) {
                            sb.append(c)
                        } else {
                            sb.append(replacement)
                        }
                    }
                    val replacedString = sb.toString()
                    doc.replaceString(start, end, replacedString)
                    caret.setSelection(start, start + replacedString.length)
                    caret.moveToOffset(start)
                } else {
                    val offset = caret.offset
                    if (offset < doc.textLength) {
                        val lineNum = doc.getLineNumber(offset)
                        val lineEnd = doc.getLineEndOffset(lineNum)
                        val replaceCount = if (doc.charsSequence[offset] == '\n' || doc.charsSequence[offset] == '\r') {
                            1
                        } else {
                            count.coerceAtLeast(1).coerceAtMost((lineEnd - offset).coerceAtLeast(1))
                        }
                        val sb = StringBuilder(replaceCount)
                        repeat(replaceCount) {
                            sb.append(replacement)
                        }
                        val replacedString = sb.toString()
                        val replaceEnd = (offset + replaceCount).coerceAtMost(doc.textLength)
                        doc.replaceString(offset, replaceEnd, replacedString)
                        if (isSelect) {
                            caret.setSelection(offset, offset + replacedString.length)
                        } else {
                            caret.removeSelection()
                        }
                        caret.moveToOffset(offset)
                    }
                }
            }
        }

        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    fun joinLines(editor: Editor, count: Int = 1, selectSpace: Boolean = false) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project
        val doc = editor.document
        if (doc.lineCount <= 1) return

        val state = HelixStateManager.getOrCreate(editor)

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending { it.selectionStart }
            val processedLines = mutableSetOf<Int>()

            for (caret in carets) {
                val selStart = caret.selectionStart
                val selEnd = caret.selectionEnd
                val startLine = doc.getLineNumber(selStart)
                val endLine = if (selEnd > selStart) {
                    doc.getLineNumber((selEnd - 1).coerceAtLeast(0))
                } else {
                    startLine
                }

                val targetEndLine = if (startLine < endLine) {
                    endLine
                } else {
                    (startLine + count.coerceAtLeast(1)).coerceAtMost(doc.lineCount - 1)
                }

                if (targetEndLine <= startLine || !processedLines.add(startLine)) {
                    continue
                }

                val replaceStart = doc.getLineStartOffset(startLine)
                val replaceEnd = doc.getLineEndOffset(targetEndLine)

                val sb = StringBuilder()
                var joinOffsetInResult = -1

                for (lineIdx in startLine..targetEndLine) {
                    val lineStart = doc.getLineStartOffset(lineIdx)
                    val lineEnd = doc.getLineEndOffset(lineIdx)
                    val lineText = doc.getText(TextRange(lineStart, lineEnd))

                    if (lineIdx == startLine) {
                        val trimmedTrailing = lineText.trimEnd(' ', '\t', '\r')
                        sb.append(trimmedTrailing)
                        if (trimmedTrailing.isNotEmpty()) {
                            joinOffsetInResult = sb.length
                        }
                    } else {
                        val trimmed = lineText.trim(' ', '\t', '\r')
                        if (trimmed.isNotEmpty()) {
                            if (sb.isNotEmpty()) {
                                if (joinOffsetInResult == -1) {
                                    joinOffsetInResult = sb.length
                                }
                                sb.append(' ')
                            }
                            sb.append(trimmed)
                        }
                    }
                }

                val replacement = sb.toString()
                doc.replaceString(replaceStart, replaceEnd, replacement)

                val targetOffset = if (joinOffsetInResult != -1) {
                    (replaceStart + joinOffsetInResult).coerceAtMost(replaceStart + replacement.length)
                } else {
                    replaceStart
                }

                if (selectSpace && joinOffsetInResult != -1) {
                    val spaceStart = (replaceStart + joinOffsetInResult).coerceAtMost(replaceStart + replacement.length)
                    val spaceEnd = (spaceStart + 1).coerceAtMost(replaceStart + replacement.length)
                    caret.setSelection(spaceStart, spaceEnd)
                    caret.moveToOffset(spaceEnd)
                } else if (state.mode == HelixMode.SELECT) {
                    caret.setSelection(replaceStart, replaceStart + replacement.length)
                    caret.moveToOffset(replaceStart + replacement.length)
                } else {
                    caret.removeSelection()
                    caret.moveToOffset(targetOffset)
                }
            }
        }

        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    fun enterInsert(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        collapseCaretsForInsert(editor, toSelectionEnd = false)
    }

    fun enterInsertAppend(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val maxLen = editor.document.textLength
        editor.caretModel.runForEachCaret { caret ->
            val newOffset = if (caret.hasSelection()) {
                caret.selectionEnd
            } else {
                (caret.offset + 1).coerceAtMost(maxLen)
            }
            caret.removeSelection()
            caret.moveToOffset(newOffset)
        }
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)
    }

    fun enterInsertLineStart(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val doc = editor.document
        val text = doc.charsSequence
        editor.caretModel.runForEachCaret { caret ->
            val line = doc.getLineNumber(caret.offset)
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            var target = lineStart
            while (target < lineEnd && text[target].isWhitespace() && text[target] != '\n') {
                target++
            }
            caret.removeSelection()
            caret.moveToOffset(target)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)
    }

    fun enterInsertLineEnd(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val doc = editor.document
        editor.caretModel.runForEachCaret { caret ->
            val line = doc.getLineNumber(caret.offset)
            val lineEnd = doc.getLineEndOffset(line)
            caret.removeSelection()
            caret.moveToOffset(lineEnd)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)
    }

    fun openNewLineBelow(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        HelixInsertTracker.prepareEntryMode(HelixInsertEntryMode.OPEN_BELOW)
        collapseCaretsForInsert(editor, toSelectionEnd = true)
        HelixActionDelegate.executeAction("EditorStartNewLine", editor)
        HelixInsertTracker.markBaseline(editor)
    }

    fun openNewLineAbove(editor: Editor) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        HelixInsertTracker.prepareEntryMode(HelixInsertEntryMode.OPEN_ABOVE)
        collapseCaretsForInsert(editor, toSelectionEnd = false)
        HelixActionDelegate.executeAction("EditorStartNewLineBefore", editor)
        HelixInsertTracker.markBaseline(editor)
    }

    internal fun collapseCaretsForLineOpen(editor: Editor, toSelectionEnd: Boolean) {
        val doc = editor.document
        editor.caretModel.runForEachCaret { caret ->
            if (caret.hasSelection()) {
                val targetOffset = if (toSelectionEnd) {
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    val lastSelectedOffset = if (end > start) end - 1 else start
                    doc.getLineEndOffset(doc.getLineNumber(lastSelectedOffset))
                } else {
                    caret.selectionStart
                }
                caret.removeSelection()
                caret.moveToOffset(targetOffset)
            } else {
                caret.removeSelection()
            }
        }
    }

    private fun collapseCaretsForInsert(editor: Editor, toSelectionEnd: Boolean) {
        collapseCaretsForLineOpen(editor, toSelectionEnd)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)
    }

    fun toggleSelectMode(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        } else {
            val docLen = editor.document.textLength
            if (docLen > 0) {
                editor.caretModel.runForEachCaret { caret ->
                    if (!caret.hasSelection() && caret.offset < docLen) {
                        val start = caret.offset
                        caret.moveToOffset(start)
                        caret.setSelection(null, start, null, start + 1)
                        HelixMotionUtils.recordAnchor(caret, start)
                    }
                }
            }
            state.setMode(HelixMode.SELECT)
        }
    }

    fun enterNormalMode(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.NORMAL)
        state.clearPendingSequence()
    }

    // -------------------------------------------------------------------------
    // Caret snapshot & manipulation delegates (for backward compatibility)
    // -------------------------------------------------------------------------

    fun captureCarets(editor: Editor): List<HelixCaretSnapshot> = HelixCaretUtils.captureCarets(editor)

    fun restoreCarets(editor: Editor, snapshot: List<HelixCaretSnapshot>) {
        HelixCaretUtils.restoreCarets(editor, snapshot)
    }

    // -------------------------------------------------------------------------
    // Regex action delegates (for backward compatibility)
    // -------------------------------------------------------------------------

    fun selectRegex(editor: Editor, pattern: String): Boolean = HelixRegexActions.selectRegex(editor, pattern)

    fun countRegexMatches(editor: Editor, pattern: String): Int = HelixRegexActions.countRegexMatches(editor, pattern)

    fun splitSelection(editor: Editor, pattern: String): Boolean = HelixRegexActions.splitSelection(editor, pattern)

    fun previewSelectRegex(editor: Editor, pattern: String, baseSnapshot: List<HelixCaretSnapshot>): Boolean =
        HelixRegexActions.previewSelectRegex(editor, pattern, baseSnapshot)

    fun previewSplitRegex(editor: Editor, pattern: String, baseSnapshot: List<HelixCaretSnapshot>): Boolean =
        HelixRegexActions.previewSplitRegex(editor, pattern, baseSnapshot)

    fun countRegexMatchesInSnapshot(
        editor: Editor,
        pattern: String,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int = HelixRegexActions.MAX_MATCH_COUNT,
    ): Int = HelixRegexActions.countRegexMatchesInSnapshot(editor, pattern, baseSnapshot, maxCount)

    fun countDocumentRegexMatches(
        editor: Editor,
        pattern: String,
        maxCount: Int = HelixRegexActions.MAX_MATCH_COUNT,
    ): Int = HelixRegexActions.countDocumentRegexMatches(editor, pattern, maxCount)

    // -------------------------------------------------------------------------
    // Case action delegates
    // -------------------------------------------------------------------------

    fun toggleCase(editor: Editor, count: Int = 1) {
        HelixCaseActions.toggleCase(editor, count)
    }

    fun toLowerCase(editor: Editor, count: Int = 1) {
        HelixCaseActions.toLowerCase(editor, count)
    }

    fun toUpperCase(editor: Editor, count: Int = 1) {
        HelixCaseActions.toUpperCase(editor, count)
    }

    fun toCamelCase(editor: Editor) {
        HelixCaseActions.toCamelCase(editor)
    }

    fun toSnakeCase(editor: Editor) {
        HelixCaseActions.toSnakeCase(editor)
    }

    fun toKebabCase(editor: Editor) {
        HelixCaseActions.toKebabCase(editor)
    }

    fun toPascalCase(editor: Editor) {
        HelixCaseActions.toPascalCase(editor)
    }

    fun toScreamingSnakeCase(editor: Editor) {
        HelixCaseActions.toScreamingSnakeCase(editor)
    }

    fun insertSequence(editor: Editor, arg: String = "") {
        HelixGeneratorActions.insertSequence(editor, arg)
    }

    fun insertAlphaSequence(editor: Editor, arg: String = "") {
        HelixGeneratorActions.insertAlphaSequence(editor, arg)
    }

    fun insertUuid(editor: Editor, arg: String = "") {
        HelixGeneratorActions.insertUuid(editor, arg)
    }

    fun increment(editor: Editor, count: Int = 1) {
        HelixNumberActions.increment(editor, count)
    }

    fun decrement(editor: Editor, count: Int = 1) {
        HelixNumberActions.decrement(editor, count)
    }

    // -------------------------------------------------------------------------
    // Search action delegates (for backward compatibility)
    // -------------------------------------------------------------------------

    var lastSearchPattern: String?
        get() = HelixSearchActions.lastSearchPattern
        set(value) {
            HelixSearchActions.lastSearchPattern = value
        }

    var lastSearchBackward: Boolean
        get() = HelixSearchActions.lastSearchBackward
        set(value) {
            HelixSearchActions.lastSearchBackward = value
        }

    fun search(
        editor: Editor,
        pattern: String,
        backward: Boolean = false,
        count: Int = 1,
        updateDirection: Boolean = true,
    ): Boolean = HelixSearchActions.search(editor, pattern, backward, count, updateDirection)

    fun searchNext(editor: Editor, count: Int = 1): Boolean = HelixSearchActions.searchNext(editor, count)

    fun searchPrev(editor: Editor, count: Int = 1): Boolean = HelixSearchActions.searchPrev(editor, count)

    fun searchSelection(editor: Editor, detectWordBoundaries: Boolean = true): Boolean =
        HelixSearchActions.searchSelection(editor, detectWordBoundaries)

    fun previewSearch(
        editor: Editor,
        pattern: String,
        backward: Boolean = false,
        count: Int = 1,
        baseSnapshot: List<HelixCaretSnapshot>,
    ): Boolean = HelixSearchActions.previewSearch(editor, pattern, backward, count, baseSnapshot)

    // -------------------------------------------------------------------------
    // Selection manipulation delegates
    // -------------------------------------------------------------------------

    fun trimSelections(editor: Editor) = HelixSelectionActions.trimSelections(editor)

    fun alignSelections(editor: Editor) = HelixSelectionActions.alignSelections(editor)

    @JvmOverloads
    fun cycleQuotes(editor: Editor, count: Int = 1): Boolean = HelixSurroundActions.cycleQuotes(editor, count)

    @JvmOverloads
    fun cycleBrackets(editor: Editor, count: Int = 1): Boolean = HelixSurroundActions.cycleBrackets(editor, count)

    fun ensureSelectionsForward(editor: Editor) = HelixSelectionActions.ensureSelectionsForward(editor)

    fun addSelectionNext(editor: Editor): Boolean = HelixSelectionActions.addSelectionNext(editor)

    fun addSelectionPrev(editor: Editor): Boolean = HelixSelectionActions.addSelectionPrev(editor)

    fun skipSelectionNext(editor: Editor): Boolean = HelixSelectionActions.skipSelectionNext(editor)

    fun skipSelectionPrev(editor: Editor): Boolean = HelixSelectionActions.skipSelectionPrev(editor)

    fun selectAllOccurrences(editor: Editor): Boolean = HelixSelectionActions.selectAllOccurrences(editor)

    @JvmOverloads
    fun selectSemanticOccurrences(
        editor: Editor,
        scope: SemanticOccurrenceScope = SemanticOccurrenceScope.FILE,
    ): Boolean = HelixSemanticActions.selectSemanticOccurrences(editor, scope)

    fun selectSemanticOccurrences(editor: Editor, arg: String): Boolean =
        HelixSemanticActions.selectSemanticOccurrences(editor, arg)

    fun mergeSelections(editor: Editor) = HelixSelectionActions.mergeSelections(editor)

    fun mergeAllSelections(editor: Editor) = HelixSelectionActions.mergeAllSelections(editor)

    fun rotateSelectionsContents(editor: Editor, forward: Boolean) =
        HelixSelectionActions.rotateSelectionsContents(editor, forward)

    fun reverseSelectionsContents(editor: Editor) = HelixSelectionActions.reverseSelectionsContents(editor)

    fun reverseSelections(editor: Editor) = HelixSelectionActions.reverseSelections(editor)

    fun uniqueSelections(editor: Editor) = HelixSelectionActions.uniqueSelections(editor)

    @JvmOverloads
    fun keepEveryCaret(editor: Editor, arg: String = ""): Boolean = HelixSelectionActions.keepEveryCaret(editor, arg)

    @JvmOverloads
    fun dropEveryCaret(editor: Editor, arg: String = ""): Boolean = HelixSelectionActions.dropEveryCaret(editor, arg)

    fun countFilterSelectionsMatches(
        editor: Editor,
        pattern: String,
        keepMatching: Boolean,
        baseSnapshot: List<HelixCaretSnapshot>,
        maxCount: Int = HelixRegexActions.MAX_MATCH_COUNT,
    ): Int = HelixRegexActions.countFilterSelectionsMatches(editor, pattern, keepMatching, baseSnapshot, maxCount)

    fun filterSelections(editor: Editor, pattern: String, keepMatching: Boolean) =
        HelixRegexActions.filterSelections(editor, pattern, keepMatching)

    @JvmOverloads
    fun sortSelections(editor: Editor, reverse: Boolean = false, numeric: Boolean = false) =
        HelixSelectionActions.sortSelections(editor, reverse, numeric)

    @JvmOverloads
    fun sortLines(editor: Editor, reverse: Boolean = false, numeric: Boolean = false) =
        HelixSortActions.sortLines(editor, reverse, numeric)

    fun reverseLines(editor: Editor) = HelixSortActions.reverseLines(editor)

    fun uniqueLines(editor: Editor) = HelixSortActions.uniqueLines(editor)

    fun deleteWordBackward(editor: Editor) = HelixInsertActions.deleteWordBackward(editor)

    fun deleteWordForward(editor: Editor) = HelixInsertActions.deleteWordForward(editor)

    fun killToLineStart(editor: Editor) = HelixInsertActions.killToLineStart(editor)

    fun killToLineEnd(editor: Editor) = HelixInsertActions.killToLineEnd(editor)

    fun insertRegister(editor: Editor, register: Char) = HelixInsertActions.insertRegister(editor, register)

    fun selectPrevSibling(editor: Editor): Boolean = HelixAstActions.selectPrevSibling(editor)

    fun selectNextSibling(editor: Editor): Boolean = HelixAstActions.selectNextSibling(editor)

    fun moveParentNodeStart(editor: Editor): Boolean = HelixAstActions.moveParentNodeStart(editor)

    fun moveParentNodeEnd(editor: Editor): Boolean = HelixAstActions.moveParentNodeEnd(editor)

    fun selectAllSiblings(editor: Editor): Boolean = HelixAstActions.selectAllSiblings(editor)

    fun selectAllChildren(editor: Editor): Boolean = HelixAstActions.selectAllChildren(editor)

    fun splitNode(editor: Editor): Boolean = HelixPsiLayoutActions.splitNode(editor)

    fun joinNode(editor: Editor): Boolean = HelixPsiLayoutActions.joinNode(editor)

    fun toggleSplitJoinNode(editor: Editor): Boolean = HelixPsiLayoutActions.toggleSplitJoinNode(editor)

    fun swapPrevSibling(editor: Editor): Boolean = HelixPsiLayoutActions.swapPrevSibling(editor)

    fun swapNextSibling(editor: Editor): Boolean = HelixPsiLayoutActions.swapNextSibling(editor)

    fun showRegistersPicker(editor: Editor) = jp.titze.intellij.helix.ui.HelixRegistersPopup.show(editor)

    fun showMacrosPicker(editor: Editor) = jp.titze.intellij.helix.ui.HelixMacrosPopup.show(editor)

    fun showYankHistoryPicker(editor: Editor) = jp.titze.intellij.helix.ui.HelixYankHistoryPopup.show(editor)
}
