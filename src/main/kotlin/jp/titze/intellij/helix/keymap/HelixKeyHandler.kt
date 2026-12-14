// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.keymap

import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommandPopup
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.macro.HelixMacroManager
import jp.titze.intellij.helix.macro.HelixMacroRecorder
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixEditorState
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.ui.HelixSearchManager
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup

object HelixKeyHandler {

    internal fun recordJump(editor: Editor) {
        val project = editor.project ?: return
        HelixJumpListService.getInstance(project).recordCurrent(editor)
    }

    fun startWindowChord(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        state.setPendingSequence("C-w")
        HelixWhichKeyPopup.show(editor, "C-w")
    }

    fun handleKey(charTyped: Char, editor: Editor): Boolean {
        if (HelixJumpToWord.isActive(editor)) {
            return HelixJumpToWord.handleKey(charTyped, editor)
        }

        val state = HelixStateManager.getOrCreate(editor)

        if (state.mode.isInsertable) {
            return handleInsertableKey(charTyped, editor)
        }

        val wasRecording = HelixMacroRecorder.isRecording
        val hadPending = state.pendingSequence.isNotEmpty()
        val handled = handleNonInsertKey(charTyped, editor, state)
        if (handled && shouldRecordNormalKey(charTyped, wasRecording, hadPending)) {
            HelixMacroRecorder.recordTypedChar(charTyped)
        }
        return handled
    }

    private fun shouldRecordNormalKey(charTyped: Char, wasRecording: Boolean, hadPending: Boolean): Boolean =
        wasRecording && HelixMacroRecorder.isRecording && (hadPending || charTyped != ':')

    private fun handleNonInsertKey(charTyped: Char, editor: Editor, state: HelixEditorState): Boolean {
        val seq = state.pendingSequence

        // Check if we are waiting for the second key of a multi-key prefix
        if (seq.isNotEmpty()) {
            if (seq == "Z" && isCountDigit(charTyped, state.hasCount)) {
                state.appendCountDigit(charTyped)
                return true
            }
            return handlePendingSequence(seq, charTyped, editor, state)
        }

        // Accumulate count digits when no prefix is pending
        if (isCountDigit(charTyped, state.hasCount)) {
            state.clearPasteSession()
            state.appendCountDigit(charTyped)
            return true
        }

        // If count was entered, allow optional space separator (e.g. "100 gg")
        if (charTyped == ' ' && state.hasCount) {
            state.clearPasteSession()
            return true
        }

        // Check if character starts a multi-key sequence
        if (handlePrefixInitiation(charTyped, editor, state)) {
            state.clearPasteSession()
            return true
        }

        // Single key commands
        try {
            return handleSingleKey(charTyped, editor, state)
        } finally {
            state.clearSelectedRegister()
        }
    }

    private val PARAMETRIC_PREFIXES = setOf(
        "r", "f", "t", "F", "T", "\"", "C-r", " H", " H s", " H m", " H d",
        HelixToolWindowSwitcher.EDITOR_PREFIX,
    )
    private val MATCH_PARAMETRIC_PREFIXES = setOf("ms", "md", "mr", "ma", "mi")

    private fun isParametricPrefix(prefix: String): Boolean =
        prefix in PARAMETRIC_PREFIXES || prefix.startsWith("C-w") || isMatchSubmenu(prefix)

    private fun isMatchSubmenu(prefix: String): Boolean =
        prefix in MATCH_PARAMETRIC_PREFIXES || (prefix.startsWith("mr") && prefix.length == 3)

    private fun handlePrefixInitiation(charTyped: Char, editor: Editor, state: HelixEditorState): Boolean {
        if (charTyped == '\u0017') {
            state.clearSelectedRegister()
            startWindowChord(editor)
            return true
        }

        val stroke = HelixKeyStroke.fromChar(charTyped)
        val trieStep = HelixKeymapManager.resolveStep(state.mode, "", stroke, editor.project)
        if (trieStep is HelixKeymapResult.Branch) {
            state.clearSelectedRegister()
            state.appendKey(charTyped)
            val menuPrefix = if (charTyped == ' ') " " else charTyped.toString()
            HelixWhichKeyPopup.show(editor, menuPrefix)
            return true
        }

        return when (charTyped) {
            'g', ' ', '[', ']', 'm', 'z', 'Z', '"' -> {
                state.clearSelectedRegister()
                state.appendKey(charTyped)
                HelixWhichKeyPopup.show(editor, charTyped.toString())
                true
            }

            'f', 't', 'F', 'T' -> {
                state.clearSelectedRegister()
                state.appendKey(charTyped)
                true
            }

            'r' -> {
                state.clearSelectedRegister()
                if (HelixEditorEligibility.ensureWritable(editor)) {
                    state.appendKey(charTyped)
                }
                true
            }

            ':' -> {
                state.clearSelectedRegister()
                state.clearCount()
                HelixWhichKeyPopup.hide()
                HelixCommandPopup.show(editor)
                true
            }

            else -> false
        }
    }

    private fun handlePendingSequence(prefix: String, ch: Char, editor: Editor, state: HelixEditorState): Boolean {
        if (!isParametricPrefix(prefix)) {
            val stroke = HelixKeyStroke.fromChar(ch)
            val trieStep = HelixKeymapManager.resolveStep(state.mode, prefix, stroke, editor.project)
            if (trieStep is HelixKeymapResult.Leaf) {
                state.clearPendingSequence()
                if (prefix != "Z") {
                    HelixWhichKeyPopup.hide()
                }
                val count = state.takeCount() ?: 1
                if (!isPasteCycleCommand(trieStep.command)) {
                    state.clearPasteSession()
                }
                return HelixCommandRegistry.execute(trieStep.command, editor, count)
            } else if (trieStep is HelixKeymapResult.Branch) {
                val nextPrefix = if (prefix == " ") " $ch" else "$prefix $ch"
                state.setPendingSequence(nextPrefix)
                HelixWhichKeyPopup.show(editor, nextPrefix)
                return true
            }
        }

        if (prefix != "Z") {
            HelixWhichKeyPopup.hide()
        }
        val count = state.takeCount()
        return when (prefix) {
            "r" -> {
                state.clearPendingSequence()
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                HelixActions.replaceChar(editor, ch, count ?: 1)
                true
            }

            "f", "t", "F", "T" -> {
                state.clearPendingSequence()
                jp.titze.intellij.helix.motion.HelixMotionHistory.recordFindChar(prefix[0], ch)
                HelixMotions.findCharMotion(editor, prefix[0], ch, count ?: 1)
            }

            "g" -> {
                state.clearPendingSequence()
                HelixGotoKeymap.handle(ch, editor, count)
            }

            " " -> handleSpaceChord(ch, editor, state)

            " m" -> {
                state.clearPendingSequence()
                HelixRefactorKeymap.handle(ch, editor)
            }

            " G" -> {
                state.clearPendingSequence()
                HelixDebugKeymap.handle(ch, editor)
            }

            " t" -> {
                state.clearPendingSequence()
                HelixTestKeymap.handle(ch, editor)
            }

            " v" -> {
                state.clearPendingSequence()
                HelixVcsKeymap.handle(ch, editor)
            }

            " H" -> {
                HelixHarpoonKeymap.handle(ch, editor, state)
            }

            " H s", " H m", " H d" -> {
                HelixHarpoonKeymap.handleSubmenu(prefix, ch, editor, state)
            }

            "[" -> {
                state.clearPendingSequence()
                jp.titze.intellij.helix.motion.HelixMotionHistory.recordBracket(isOpen = true, targetChar = ch)
                HelixBracketKeymap.handleOpen(ch, editor, count ?: 1)
            }

            "]" -> {
                state.clearPendingSequence()
                jp.titze.intellij.helix.motion.HelixMotionHistory.recordBracket(isOpen = false, targetChar = ch)
                HelixBracketKeymap.handleClose(ch, editor, count ?: 1)
            }

            "z" -> {
                state.clearPendingSequence()
                HelixViewKeymap.handle(ch, editor, count)
            }

            "Z" -> {
                val handled = HelixViewKeymap.handle(ch, editor, count)
                if (handled) {
                    if (!HelixWhichKeyPopup.isShowing("Z")) {
                        HelixWhichKeyPopup.show(editor, "Z")
                    }
                    true
                } else {
                    state.clearPendingSequence()
                    HelixWhichKeyPopup.hide()
                    false
                }
            }

            "m" -> HelixMatchKeymap.handle(ch, editor, state, count)

            "C-w" -> {
                if (ch != 'n') {
                    state.clearPendingSequence()
                }
                HelixWindowKeymap.handle(ch, editor)
            }

            "C-w n" -> {
                state.clearPendingSequence()
                HelixWindowKeymap.handleNew(ch, editor)
            }

            "\"" -> {
                state.clearPendingSequence()
                if (isValidRegisterChar(ch)) {
                    state.setSelectedRegister(ch)
                    true
                } else {
                    false
                }
            }

            HelixToolWindowSwitcher.EDITOR_PREFIX -> {
                HelixToolWindowSwitcher.handleEditorSelectionChar(ch, editor)
                true
            }

            else -> HelixMatchKeymap.handleSubmenu(prefix, ch, editor, state, count ?: 1)
        }
    }

    private fun handleSpaceChord(ch: Char, editor: Editor, state: HelixEditorState): Boolean = when (ch) {
        'm' -> {
            state.setPendingSequence(" m")
            HelixWhichKeyPopup.show(editor, " m")
            true
        }

        'G' -> {
            state.setPendingSequence(" G")
            HelixWhichKeyPopup.show(editor, " G")
            true
        }

        't' -> {
            state.setPendingSequence(" t")
            HelixWhichKeyPopup.show(editor, " t")
            true
        }

        'v' -> {
            state.setPendingSequence(" v")
            HelixWhichKeyPopup.show(editor, " v")
            true
        }

        'H' -> {
            state.setPendingSequence(" H")
            HelixWhichKeyPopup.show(editor, " H")
            true
        }

        'w' -> {
            startWindowChord(editor)
            true
        }

        else -> {
            state.clearPendingSequence()
            HelixSpaceKeymap.handle(ch, editor)
        }
    }

    private fun handleMotionKey(ch: Char, editor: Editor, count: Int, rawCount: Int?): Boolean {
        when (ch) {
            'w' -> HelixMotions.moveNextWordStart(editor, count)

            'b' -> HelixMotions.movePrevWordStart(editor, count)

            'e' -> HelixMotions.moveWordEnd(editor, count)

            'W' -> HelixMotions.moveNextBigWordStart(editor, count)

            'B' -> HelixMotions.movePrevBigWordStart(editor, count)

            'E' -> HelixMotions.moveBigWordEnd(editor, count)

            'x' -> HelixMotions.selectLine(editor, count)

            'X' -> HelixMotions.extendToLineBounds(editor, count)

            '%' -> {
                recordJump(editor)
                HelixMotions.selectAll(editor)
            }

            'h' -> HelixMotions.moveLeft(editor, count)

            'j' -> {
                if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                    HelixMotions.moveVisualDown(editor, count)
                } else {
                    HelixMotions.moveDown(editor, count)
                }
            }

            'k' -> {
                if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                    HelixMotions.moveVisualUp(editor, count)
                } else {
                    HelixMotions.moveUp(editor, count)
                }
            }

            'l' -> HelixMotions.moveRight(editor, count)

            'G' -> {
                recordJump(editor)
                if (rawCount != null) {
                    HelixMotions.moveFileStart(editor, rawCount)
                } else {
                    HelixMotions.moveFileEnd(editor)
                }
            }

            ';' -> HelixMotions.collapseSelection(editor)

            ',' -> HelixMotions.keepOnlyPrimaryCaret(editor)

            '(' -> HelixMotions.rotateSelections(editor, forward = false)

            ')' -> HelixMotions.rotateSelections(editor, forward = true)

            'C' -> HelixMotions.copySelectionOnNextLine(editor, count)

            '\u0006' -> HelixMotions.pageDown(editor, count)

            '\u0002' -> HelixMotions.pageUp(editor, count)

            '\u0004' -> HelixMotions.halfPageDown(editor, count)

            '\u0015' -> HelixMotions.halfPageUp(editor, count)

            '\u000F' -> {
                val project = editor.project
                if (project != null) {
                    HelixJumpListService.getInstance(project).jumpBackward(editor, count)
                }
            }

            '\u0013' -> {
                val project = editor.project
                if (project != null) {
                    HelixJumpListService.getInstance(project).recordCurrent(editor, force = true)
                }
            }

            else -> return false
        }
        return true
    }

    private fun handleSingleKey(ch: Char, editor: Editor, state: HelixEditorState): Boolean {
        val rawCount = state.takeCount()
        val count = rawCount ?: 1

        val stroke = HelixKeyStroke.fromChar(ch)
        val trieStep = HelixKeymapManager.resolveStep(state.mode, "", stroke, editor.project)
        if (trieStep is HelixKeymapResult.Leaf && ch != 'G') {
            if (!isPasteCycleCommand(trieStep.command)) {
                state.clearPasteSession()
            }
            return HelixCommandRegistry.execute(trieStep.command, editor, count)
        }

        state.clearPasteSession()

        if (handleMotionKey(ch, editor, count, rawCount)) {
            return true
        }

        var result = true
        when (ch) {
            // Actions
            'd' -> HelixActions.deleteSelection(editor, count = count)

            'c' -> HelixActions.deleteSelection(editor, enterInsert = true, count = count)

            'y' -> HelixActions.yankSelection(editor, count = count)

            'p' -> HelixActions.paste(editor, after = true, count = count)

            'P' -> HelixActions.paste(editor, after = false, count = count)

            'R' -> HelixActions.replaceWithClipboard(editor)

            'J' -> HelixActions.joinLines(editor, count)

            // Insert transitions
            'i' -> HelixActions.enterInsert(editor)

            'a' -> HelixActions.enterInsertAppend(editor)

            'I' -> HelixActions.enterInsertLineStart(editor)

            'A' -> HelixActions.enterInsertLineEnd(editor)

            'o' -> HelixActions.openNewLineBelow(editor)

            'O' -> HelixActions.openNewLineAbove(editor)

            // Mode & History & IDE
            'v' -> HelixActions.toggleSelectMode(editor)

            'u' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                repeat(count) { HelixActionDelegate.executeAction($$"$Undo", editor) }
            }

            'U' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                repeat(count) { HelixActionDelegate.executeAction($$"$Redo", editor) }
            }

            'Q' -> result = HelixMacroManager.toggleMacroRecording(editor)

            'q' -> result = HelixMacroManager.replayMacro(editor, count)

            'K' -> HelixSearchManager.startKeepSelections(editor)

            '=' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                HelixActionDelegate.executeAction("ReformatCode", editor)
                if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
            }

            '>' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                repeat(count) { HelixActionDelegate.executeAction("EditorIndentLineOrSelection", editor) }
                if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
            }

            '<' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                repeat(count) { HelixActionDelegate.executeAction("EditorUnindentSelection", editor) }
                if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
            }

            '~' -> HelixActions.toggleCase(editor, count)

            '`' -> HelixActions.toLowerCase(editor, count)

            '_' -> HelixActions.trimSelections(editor)

            '&' -> HelixActions.alignSelections(editor)

            's' -> HelixSearchManager.startSelect(editor, isSplit = false)

            'S' -> HelixSearchManager.startSelect(editor, isSplit = true)

            '/' -> {
                recordJump(editor)
                HelixSearchManager.startSearch(editor, backward = false, count = count)
            }

            '?' -> {
                recordJump(editor)
                HelixSearchManager.startSearch(editor, backward = true, count = count)
            }

            'n' -> {
                recordJump(editor)
                HelixActions.searchNext(editor, count)
            }

            'N' -> {
                recordJump(editor)
                HelixActions.searchPrev(editor, count)
            }

            '*' -> {
                recordJump(editor)
                HelixActions.searchSelection(editor)
            }

            '.' -> HelixInsertTracker.repeatLastInsert(editor, count)

            '|' -> HelixSearchManager.startShellPipe(editor)

            '!' -> HelixSearchManager.startShellInsert(editor)

            '$' -> HelixSearchManager.startShellKeepPipe(editor)

            else -> return false
        }
        return result
    }

    private fun handleInsertableKey(charTyped: Char, editor: Editor): Boolean {
        val state = HelixStateManager.getOrCreate(editor)
        if (state.pendingSequence == "C-r") {
            HelixWhichKeyPopup.hide()
            state.clearPendingSequence()
            HelixActions.insertRegister(editor, charTyped)
            HelixMacroRecorder.recordTypedChar(charTyped)
            return true
        }

        val handled = HelixMacroRecorder.withoutRecording {
            executeInsertableShortcutChar(charTyped, editor, state)
        }
        if (handled) {
            HelixMacroRecorder.recordTypedChar(charTyped)
        }
        return handled
    }

    private fun executeInsertableShortcutChar(charTyped: Char, editor: Editor, state: HelixEditorState): Boolean =
        when (charTyped) {
            '\u0001' -> {
                HelixActionDelegate.executeAction("EditorLineStart", editor)
                true
            }

            '\u0005' -> {
                HelixActionDelegate.executeAction("EditorLineEnd", editor)
                true
            }

            '\u0008' -> {
                HelixActionDelegate.executeAction("EditorBackSpace", editor)
                true
            }

            '\u0004' -> {
                HelixActionDelegate.executeAction("EditorDelete", editor)
                true
            }

            '\u0013' -> {
                HelixActions.commitUndoCheckpoint(editor)
                true
            }

            '\u0017' -> {
                HelixActions.deleteWordBackward(editor)
                true
            }

            '\u0015' -> {
                HelixActions.killToLineStart(editor)
                true
            }

            '\u000b' -> {
                HelixActions.killToLineEnd(editor)
                true
            }

            '\u0012' -> {
                state.setPendingSequence("C-r")
                HelixWhichKeyPopup.show(editor, "C-r")
                true
            }

            '\u0018' -> {
                HelixActionDelegate.executeAction("CodeCompletion", editor)
                true
            }

            '\u0010' -> {
                HelixActionDelegate.executeAction("ParameterInfo", editor)
                true
            }

            else -> false
        }

    private fun isValidRegisterChar(ch: Char): Boolean = ch == '_' || ch == '+' || ch == '*' || ch == '"' ||
        ch == '@' || ch in '0'..'9' || ch in 'a'..'z' || ch in 'A'..'Z' ||
        ch == '/' || ch == '%' || ch == '#' || ch == '.'

    private fun isPasteCycleCommand(command: String): Boolean =
        command == "paste_history_prev" || command == "paste_history_next"

    private fun isCountDigit(ch: Char, hasCount: Boolean): Boolean = ch in '1'..'9' || (ch == '0' && hasCount)
}
