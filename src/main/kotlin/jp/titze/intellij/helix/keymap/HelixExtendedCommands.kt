// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.keymap

import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixScratchpadActions
import jp.titze.intellij.helix.action.HelixSelectionActions
import jp.titze.intellij.helix.action.HelixSplitActions
import jp.titze.intellij.helix.action.HelixVisualToggleActions
import jp.titze.intellij.helix.action.ScratchpadSplitDirection
import jp.titze.intellij.helix.action.SemanticOccurrenceScope
import jp.titze.intellij.helix.motion.HelixFileNavigation
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotionHistory
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.motion.HelixViewMotions
import jp.titze.intellij.helix.motion.JumpTargetKind
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixSearchManager
import jp.titze.intellij.helix.ui.HelixVcsHunkPopup
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup
import jp.titze.intellij.helix.vcs.HelixVcsHunkService

internal object HelixExtendedCommands {

    fun registerAll() {
        registerUnimpaired()
        registerSurroundAndMatch()
        registerSelectionGrooming()
        registerInsertModeCommands()
        registerNumbers()
        registerNavigationAndWindow()
        registerDapCommands()
        registerTestCommands()
        HelixRefactorCommands.registerAll()
        registerVisualToggleCommands()
        registerWorkflowCommands()
        registerVcsCommands()
        registerTransformCommands()
        registerScratchpadCommands()
        registerPsiLayoutCommands()
    }

    private fun registerUnimpaired() {
        registerUnimpairedCodeNav()
        registerUnimpairedItems()
    }

    private fun registerUnimpairedCodeNav() {
        HelixCommandRegistry.register("goto_prev_paragraph", "Go to previous paragraph") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'p')
            HelixMotions.moveParagraph(ed, forward = false, count = cnt)
            true
        }
        HelixCommandRegistry.register("goto_next_paragraph", "Go to next paragraph") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'p')
            HelixMotions.moveParagraph(ed, forward = true, count = cnt)
            true
        }
        HelixCommandRegistry.register("goto_prev_comment", "Go to previous comment") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'c')
            HelixMotions.moveComment(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_comment", "Go to next comment") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'c')
            HelixMotions.moveComment(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("goto_prev_function", "Go to previous function") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'f')
            HelixMotions.moveFunction(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_function", "Go to next function") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'f')
            HelixMotions.moveFunction(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("goto_prev_class", "Go to previous type definition") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 't')
            HelixMotions.moveType(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_class", "Go to next type definition") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 't')
            HelixMotions.moveType(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("goto_prev_diag", "Go to previous diagnostic") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'd')
            HelixMotions.moveDiagnostic(ed, forward = false, count = cnt, toEnd = false)
        }
        HelixCommandRegistry.register("goto_next_diag", "Go to next diagnostic") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'd')
            HelixMotions.moveDiagnostic(ed, forward = true, count = cnt, toEnd = false)
        }
        HelixCommandRegistry.register("goto_first_diag", "Go to first diagnostic") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'D')
            HelixMotions.moveDiagnostic(ed, forward = false, count = cnt, toEnd = true)
        }
        HelixCommandRegistry.register("goto_last_diag", "Go to last diagnostic") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'D')
            HelixMotions.moveDiagnostic(ed, forward = true, count = cnt, toEnd = true)
        }
        HelixCommandRegistry.register("goto_prev_change", "Go to previous VCS change") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'g')
            HelixMotions.moveChange(ed, forward = false, count = cnt, toEnd = false)
        }
        HelixCommandRegistry.register("goto_next_change", "Go to next VCS change") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'g')
            HelixMotions.moveChange(ed, forward = true, count = cnt, toEnd = false)
        }
        HelixCommandRegistry.register("goto_first_change", "Go to first VCS change") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'G')
            HelixMotions.moveChange(ed, forward = false, count = cnt, toEnd = true)
        }
        HelixCommandRegistry.register("goto_last_change", "Go to last VCS change") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'G')
            HelixMotions.moveChange(ed, forward = true, count = cnt, toEnd = true)
        }
        HelixCommandRegistry.register("goto_prev_conflict", "Go to previous merge conflict") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'C')
            HelixMotions.moveConflict(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_conflict", "Go to next merge conflict") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'C')
            HelixMotions.moveConflict(ed, forward = true, count = cnt)
        }
    }

    private fun registerUnimpairedItems() {
        HelixCommandRegistry.register("goto_prev_entry", "Go to previous entry") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'e')
            HelixMotions.moveEntry(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_entry", "Go to next entry") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'e')
            HelixMotions.moveEntry(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("goto_prev_spelling_error", "Go to previous spelling error") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 's')
            repeat(cnt) { HelixActionDelegate.executeAction("GotoPreviousSpellingError", ed) }
            true
        }
        HelixCommandRegistry.register("goto_next_spelling_error", "Go to next spelling error") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 's')
            repeat(cnt) { HelixActionDelegate.executeAction("GotoNextSpellingError", ed) }
            true
        }
        HelixCommandRegistry.register("goto_prev_test", "Go to previous test") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'T')
            HelixMotions.moveTest(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_test", "Go to next test") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'T')
            HelixMotions.moveTest(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("goto_prev_parameter", "Go to previous parameter") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'a')
            HelixMotions.moveParameter(ed, forward = false, count = cnt)
        }
        HelixCommandRegistry.register("goto_next_parameter", "Go to next parameter") { ed, cnt ->
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'a')
            HelixMotions.moveParameter(ed, forward = true, count = cnt)
        }
        HelixCommandRegistry.register("add_newline_above", "Add newline above", requiresWritable = true) { ed, cnt ->
            HelixMotions.addNewline(ed, below = false, count = cnt)
            true
        }
        HelixCommandRegistry.register("add_newline_below", "Add newline below", requiresWritable = true) { ed, cnt ->
            HelixMotions.addNewline(ed, below = true, count = cnt)
            true
        }
        HelixCommandRegistry.register("goto_prev_xml_element", "Go to previous XML/HTML element") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = true, targetChar = 'x')
            HelixMotions.moveXmlElement(ed, forward = false, count = cnt)
            true
        }
        HelixCommandRegistry.register("goto_next_xml_element", "Go to next XML/HTML element") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotionHistory.recordBracket(isOpen = false, targetChar = 'x')
            HelixMotions.moveXmlElement(ed, forward = true, count = cnt)
            true
        }
    }

    private fun registerSurroundAndMatch() {
        HelixCommandRegistry.register("match_brackets", "Match opening/closing bracket") { ed, cnt ->
            HelixMotionHistory.recordMatchBracket()
            HelixMotions.matchBrackets(ed, cnt)
        }
        HelixCommandRegistry.register("surround_add", "Surround add", requiresWritable = true) { ed, _ ->
            armSubmode(ed, 's')
        }
        HelixCommandRegistry.register("surround_delete", "Surround delete", requiresWritable = true) { ed, _ ->
            armSubmode(ed, 'd')
        }
        HelixCommandRegistry.register("surround_replace", "Surround replace", requiresWritable = true) { ed, _ ->
            armSubmode(ed, 'r')
        }
        HelixCommandRegistry.register("select_textobject_around", "Select textobject around") { ed, cnt ->
            armSubmode(ed, 'a', cnt)
        }
        HelixCommandRegistry.register("select_textobject_inner", "Select textobject inner") { ed, cnt ->
            armSubmode(ed, 'i', cnt)
        }
        HelixCommandRegistry.register(
            "cycle_quotes",
            "Cycle enclosing quotes (' -> \" -> `)",
            requiresWritable = true,
        ) { ed, cnt ->
            HelixActions.cycleQuotes(ed, cnt)
        }
        HelixCommandRegistry.register(
            "cycle_brackets",
            "Cycle enclosing brackets (() -> [] -> {})",
            requiresWritable = true,
        ) { ed, cnt ->
            HelixActions.cycleBrackets(ed, cnt)
        }
    }

    private fun armSubmode(editor: Editor, submodeChar: Char, count: Int = 1): Boolean {
        val state = HelixStateManager.getOrCreate(editor)
        state.clearPendingSequence()
        if (count > 1) {
            state.setCount(count)
        }
        state.appendKey('m')
        state.appendKey(submodeChar)
        return true
    }

    private fun registerSelectionGrooming() {
        HelixCommandRegistry.register("flip_selections", "Flip selection cursor and anchor") { ed, _ ->
            HelixMotions.flipSelection(ed)
            true
        }
        HelixCommandRegistry.register("ensure_selections_forward", "Ensure selections are forward") { ed, _ ->
            HelixSelectionActions.ensureSelectionsForward(ed)
            true
        }
        HelixCommandRegistry.register("remove_primary_selection", "Remove primary selection") { ed, _ ->
            HelixMotions.removePrimarySelection(ed)
            true
        }
        HelixCommandRegistry.register("clear_selection", "Clear all extra selections") { ed, _ ->
            HelixMotions.keepOnlyPrimaryCaret(ed)
            true
        }
        HelixCommandRegistry.register("merge_selections", "Merge contiguous selections") { ed, _ ->
            HelixSelectionActions.mergeSelections(ed)
            true
        }
        HelixCommandRegistry.register("merge_consecutive_selections", "Merge all selections") { ed, _ ->
            HelixSelectionActions.mergeAllSelections(ed)
            true
        }
        registerSortCommands()
        registerSelectionGroomingContinued()
        HelixCommandRegistry.register("copy_selection_on_prev_line", "Copy selection on previous line") { ed, cnt ->
            HelixMotions.copySelectionOnPrevLine(ed, cnt)
            true
        }
    }

    private fun registerSortCommands() {
        HelixCommandRegistry.register(
            "sort",
            "Sort selection contents (multi-caret) or lines alphabetically",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.sortSelections(ed, reverse = false, numeric = false)
            true
        }
        HelixCommandRegistry.register(
            "sort_reverse",
            "Sort selection contents (multi-caret) or lines in reverse",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.sortSelections(ed, reverse = true, numeric = false)
            true
        }
        HelixCommandRegistry.register(
            "sort_numeric",
            "Sort selection contents (multi-caret) or lines numerically",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.sortSelections(ed, reverse = false, numeric = true)
            true
        }
        HelixCommandRegistry.register(
            "sort_numeric_reverse",
            "Sort selection contents (multi-caret) or lines numerically in reverse",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.sortSelections(ed, reverse = true, numeric = true)
            true
        }
        HelixCommandRegistry.register(
            "sort_lines",
            "Sort selected lines or whole buffer alphabetically",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.sortLines(ed, reverse = false, numeric = false)
            true
        }
    }

    private fun registerSelectionGroomingContinued() {
        HelixCommandRegistry.register(
            "expand_selection",
            "Expand selection to parent node",
            "EditorSelectWord",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("EditorSelectWord", ed)
        }
        HelixCommandRegistry.register(
            "shrink_selection",
            "Shrink selection to child node",
            "EditorUnSelectWord",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("EditorUnSelectWord", ed)
        }
        HelixCommandRegistry.register("select_next_sibling", "Select next sibling AST node") { ed, _ ->
            HelixActions.selectNextSibling(ed)
        }
        HelixCommandRegistry.register("select_prev_sibling", "Select previous sibling AST node") { ed, _ ->
            HelixActions.selectPrevSibling(ed)
        }
        HelixCommandRegistry.register("move_parent_node_start", "Move to start of parent AST node") { ed, _ ->
            HelixActions.moveParentNodeStart(ed)
        }
        HelixCommandRegistry.register("move_parent_node_end", "Move to end of parent AST node") { ed, _ ->
            HelixActions.moveParentNodeEnd(ed)
        }
        HelixCommandRegistry.register("select_all_siblings", "Select all sibling AST elements") { ed, _ ->
            HelixActions.selectAllSiblings(ed)
        }
        HelixCommandRegistry.register("select_all_children", "Select all direct children AST elements") { ed, _ ->
            HelixActions.selectAllChildren(ed)
        }
    }

    private fun registerPsiLayoutCommands() {
        HelixCommandRegistry.register(
            "psi_split",
            "Split delimited PSI node to multi-line",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.splitNode(ed)
        }
        HelixCommandRegistry.register(
            "psi_join",
            "Join delimited PSI node to single-line",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.joinNode(ed)
        }
        HelixCommandRegistry.register(
            "psi_split_join",
            "Toggle delimited PSI node between single-line and multi-line",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toggleSplitJoinNode(ed)
        }
        HelixCommandRegistry.register(
            "swap_prev_sibling",
            "Swap AST element with previous sibling",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.swapPrevSibling(ed)
        }
        HelixCommandRegistry.register(
            "swap_next_sibling",
            "Swap AST element with next sibling",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.swapNextSibling(ed)
        }
        HelixCommandRegistry.register("split_selection_on_newlines", "Split selection on newlines") { ed, _ ->
            HelixMotions.splitSelectionOnNewlines(ed)
            true
        }
        HelixCommandRegistry.register("shrink_to_line_bounds", "Shrink to line bounds") { ed, _ ->
            HelixMotions.shrinkToLineBounds(ed)
            true
        }
        HelixCommandRegistry.register("remove_selections", "Remove matching selections") { ed, _ ->
            HelixSearchManager.startRemoveSelections(ed)
            true
        }
        HelixCommandRegistry.register(
            "rotate_selections_contents_forward",
            "Rotate selections contents forward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.rotateSelectionsContents(ed, forward = true)
            true
        }
        HelixCommandRegistry.register(
            "rotate_selections_contents_backward",
            "Rotate selections contents backward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.rotateSelectionsContents(ed, forward = false)
            true
        }
        HelixCommandRegistry.register("add_selection_next", "Add selection at next occurrence") { ed, _ ->
            HelixActions.addSelectionNext(ed)
        }
        HelixCommandRegistry.register("add_selection_prev", "Add selection at previous occurrence") { ed, _ ->
            HelixActions.addSelectionPrev(ed)
        }
        HelixCommandRegistry.register(
            "skip_selection_next",
            "Skip current selection and select next occurrence",
        ) { ed, _ ->
            HelixActions.skipSelectionNext(ed)
        }
        HelixCommandRegistry.register(
            "skip_selection_prev",
            "Skip current selection and select previous occurrence",
        ) { ed, _ ->
            HelixActions.skipSelectionPrev(ed)
        }
        HelixCommandRegistry.register("select_all_occurrences", "Select all occurrences of selection") { ed, _ ->
            HelixActions.selectAllOccurrences(ed)
        }
        HelixCommandRegistry.register(
            "select_semantic_occurrences",
            "Select all semantic references of symbol in file",
        ) { ed, _ ->
            HelixActions.selectSemanticOccurrences(ed, SemanticOccurrenceScope.FILE)
        }
        HelixCommandRegistry.register(
            "select_semantic_occurrences_in_function",
            "Select all semantic references of symbol in enclosing function",
        ) { ed, _ ->
            HelixActions.selectSemanticOccurrences(ed, SemanticOccurrenceScope.FUNCTION)
        }
        HelixCommandRegistry.register(
            "select_semantic_occurrences_in_class",
            "Select all semantic references of symbol in enclosing class",
        ) { ed, _ ->
            HelixActions.selectSemanticOccurrences(ed, SemanticOccurrenceScope.CLASS)
        }
    }

    private fun registerInsertModeCommands() {
        HelixCommandRegistry.register(
            "delete_char_backward",
            "Delete character backward",
            "EditorBackSpace",
            requiresWritable = true,
        ) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction("EditorBackSpace", ed) }
            true
        }
        HelixCommandRegistry.register(
            "delete_char_forward",
            "Delete character forward",
            "EditorDelete",
            requiresWritable = true,
        ) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction("EditorDelete", ed) }
            true
        }
        HelixCommandRegistry.register(
            "insert_newline",
            "Insert newline",
            "EditorEnter",
            requiresWritable = true,
        ) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction("EditorEnter", ed) }
            true
        }
        HelixCommandRegistry.register(
            "delete_word_backward",
            "Delete word backward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.deleteWordBackward(ed)
            true
        }
        HelixCommandRegistry.register(
            "delete_word_forward",
            "Delete word forward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.deleteWordForward(ed)
            true
        }
        HelixCommandRegistry.register(
            "kill_to_line_start",
            "Delete to line start",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.killToLineStart(ed)
            true
        }
        HelixCommandRegistry.register(
            "kill_to_line_end",
            "Delete to line end",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.killToLineEnd(ed)
            true
        }
        HelixCommandRegistry.register(
            "insert_register",
            "Insert register content",
            requiresWritable = true,
        ) { ed, _ ->
            HelixStateManager.getOrCreate(ed).setPendingSequence("C-r")
            HelixWhichKeyPopup.show(ed, "C-r")
            true
        }
        HelixCommandRegistry.register(
            "commit_undo_checkpoint",
            "Commit undo checkpoint",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.commitUndoCheckpoint(ed)
            true
        }
        HelixCommandRegistry.register(
            "signature_help",
            "Show signature help / parameter info",
            "ParameterInfo",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("ParameterInfo", ed)
        }
        HelixCommandRegistry.register("completion", "Trigger code completion", "CodeCompletion") { ed, _ ->
            HelixActionDelegate.executeAction("CodeCompletion", ed)
        }
    }

    private fun registerNumbers() {
        HelixCommandRegistry.register(
            "increment",
            "Increment number under cursor",
            requiresWritable = true,
        ) { ed, cnt ->
            HelixActions.increment(ed, cnt)
            true
        }
        HelixCommandRegistry.register(
            "decrement",
            "Decrement number under cursor",
            requiresWritable = true,
        ) { ed, cnt ->
            HelixActions.decrement(ed, cnt)
            true
        }
    }

    private fun registerNavigationAndWindow() {
        HelixCommandRegistry.register("goto_column", "Goto column") { ed, cnt ->
            HelixMotions.gotoColumn(ed, cnt)
            true
        }
        HelixCommandRegistry.register("goto_word", "Jump to word") { ed, _ ->
            HelixJumpToWord.start(ed)
        }
        HelixCommandRegistry.register("goto_subword", "Jump to subword") { ed, _ ->
            HelixJumpToWord.start(ed, HelixJumpToWord.JumpMode.GOTO_WORD, JumpTargetKind.SUBWORD)
        }
        HelixCommandRegistry.register("add_caret_to_word", "Add caret to word") { ed, _ ->
            HelixJumpToWord.start(ed, HelixJumpToWord.JumpMode.ADD_CARET)
        }
        HelixCommandRegistry.register("add_caret_to_subword", "Add caret to subword") { ed, _ ->
            HelixJumpToWord.start(ed, HelixJumpToWord.JumpMode.ADD_CARET, JumpTargetKind.SUBWORD)
        }
        HelixCommandRegistry.register("add_caret_to_line_start", "Add caret to line start") { ed, _ ->
            HelixJumpToWord.start(ed, HelixJumpToWord.JumpMode.ADD_CARET, JumpTargetKind.LINE_START)
        }
        HelixCommandRegistry.register("add_caret_to_line_end", "Add caret to line end") { ed, _ ->
            HelixJumpToWord.start(ed, HelixJumpToWord.JumpMode.ADD_CARET, JumpTargetKind.LINE_END)
        }
        HelixCommandRegistry.register(
            "goto_last_modification",
            "Jump to last change",
            "JumpToLastChange",
        ) { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("JumpToLastChange", ed)
        }
        HelixCommandRegistry.register("last_picker", "Open last picker") { ed, _ ->
            val picker = HelixSpaceKeymap.lastPickerChar ?: 'b'
            HelixSpaceKeymap.handle(picker, ed)
        }
        HelixCommandRegistry.register("select_references", "Find references / usages", "FindUsages") { ed, _ ->
            HelixActionDelegate.executeAction("HighlightUsagesInFile", ed) ||
                HelixActionDelegate.executeAction("FindUsages", ed)
        }
        HelixCommandRegistry.register("window_mode", "Enter window mode") { ed, _ ->
            HelixKeyHandler.startWindowChord(ed)
            true
        }
        HelixCommandRegistry.register("page_cursor_half_down", "Scroll half page down") { ed, cnt ->
            HelixViewMotions.scrollHalfPageDown(ed, cnt)
            true
        }
        HelixCommandRegistry.register("page_cursor_half_up", "Scroll half page up") { ed, cnt ->
            HelixViewMotions.scrollHalfPageUp(ed, cnt)
            true
        }
        HelixCommandRegistry.register("goto_file_hsplit", "Goto file in horizontal split") { ed, _ ->
            HelixFileNavigation.gotoFileInSplit(ed, vertical = false)
        }
        HelixCommandRegistry.register("goto_file_vsplit", "Goto file in vertical split") { ed, _ ->
            HelixFileNavigation.gotoFileInSplit(ed, vertical = true)
        }
        HelixCommandRegistry.register("swap_view_left", "Swap split left") { ed, _ ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", ed)
        }
        HelixCommandRegistry.register("swap_view_down", "Swap split down") { ed, _ ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", ed)
        }
        HelixCommandRegistry.register("swap_view_up", "Swap split up") { ed, _ ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", ed)
        }
        HelixCommandRegistry.register("swap_view_right", "Swap split right") { ed, _ ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", ed)
        }
        HelixCommandRegistry.register("hsplit_new", "New horizontal scratch split") { ed, _ ->
            HelixSplitActions.openScratchSplit(ed, vertical = false)
        }
        HelixCommandRegistry.register("vsplit_new", "New vertical scratch split") { ed, _ ->
            HelixSplitActions.openScratchSplit(ed, vertical = true)
        }
        HelixCommandRegistry.register("jump_prev_view", "Focus previous split", "PrevSplitter") { ed, _ ->
            HelixActionDelegate.executeAction("PrevSplitter", ed)
        }
        HelixCommandRegistry.register("jump_next_view", "Focus next split", "NextSplitter") { ed, _ ->
            HelixActionDelegate.executeAction("NextSplitter", ed)
        }
        HelixCommandRegistry.register(
            "switch_to_uppercase",
            "Switch to uppercase",
            requiresWritable = true,
        ) { ed, cnt ->
            HelixActions.toUpperCase(ed, cnt)
            true
        }
    }

    private fun registerDapCommands() {
        HelixCommandRegistry.register(
            "dap_toggle_breakpoint",
            "Toggle breakpoint",
            "ToggleLineBreakpoint",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("ToggleLineBreakpoint", ed)
        }
        HelixCommandRegistry.register("dap_continue", "Continue / Resume", "Resume") { ed, _ ->
            HelixActionDelegate.executeAction("Resume", ed)
        }
        HelixCommandRegistry.register("dap_step_in", "Step into", "StepInto") { ed, _ ->
            HelixActionDelegate.executeAction("StepInto", ed)
        }
        HelixCommandRegistry.register("dap_next", "Step over", "StepOver") { ed, _ ->
            HelixActionDelegate.executeAction("StepOver", ed)
        }
        HelixCommandRegistry.register("dap_step_out", "Step out", "StepOut") { ed, _ ->
            HelixActionDelegate.executeAction("StepOut", ed)
        }
        HelixCommandRegistry.register("dap_pause", "Pause program", "Pause") { ed, _ ->
            HelixActionDelegate.executeAction("Pause", ed)
        }
        HelixCommandRegistry.register("dap_launch", "Launch debugger", "Debug") { ed, _ ->
            HelixActionDelegate.executeAction("Debug", ed)
        }
        HelixCommandRegistry.register("dap_restart", "Restart session", "Rerun") { ed, _ ->
            HelixActionDelegate.executeAction("Rerun", ed)
        }
        HelixCommandRegistry.register("run", "Run without debugger", "RunClass") { ed, _ ->
            HelixActionDelegate.executeAction("RunClass", ed) || HelixActionDelegate.executeAction("Run", ed)
        }
        HelixCommandRegistry.register("dap_terminate", "Terminate session", "Stop") { ed, _ ->
            HelixActionDelegate.executeAction("Stop", ed)
        }
        HelixCommandRegistry.register("dap_variables", "Show debug window", "ActivateDebugToolWindow") { ed, _ ->
            HelixActionDelegate.executeAction("ActivateDebugToolWindow", ed)
        }
        HelixCommandRegistry.register("dap_evaluate", "Evaluate expression", "EvaluateExpression") { ed, _ ->
            HelixActionDelegate.executeAction("EvaluateExpression", ed)
        }
        HelixCommandRegistry.register("dap_edit_condition", "Edit breakpoint", "EditBreakpoint") { ed, _ ->
            HelixActionDelegate.executeAction("EditBreakpoint", ed)
        }
        HelixCommandRegistry.register("dap_view_breakpoints", "View breakpoints", "ViewBreakpoints") { ed, _ ->
            HelixActionDelegate.executeAction("ViewBreakpoints", ed)
        }
    }

    private fun registerTestCommands() {
        HelixCommandRegistry.register("test_run", "Run test at caret", "RunClass") { ed, _ ->
            HelixActionDelegate.executeAction("RunClass", ed) || HelixActionDelegate.executeAction("Run", ed)
        }
        HelixCommandRegistry.register("test_debug", "Debug test at caret", "DebugClass") { ed, _ ->
            HelixActionDelegate.executeAction("DebugClass", ed) || HelixActionDelegate.executeAction("Debug", ed)
        }
        HelixCommandRegistry.register("test_rerun", "Rerun last execution", "Rerun") { ed, _ ->
            HelixActionDelegate.executeAction("Rerun", ed)
        }
        HelixCommandRegistry.register("test_rerun_failed", "Rerun failed tests", "RerunFailedTests") { ed, _ ->
            HelixActionDelegate.executeAction("RerunFailedTests", ed)
        }
        HelixCommandRegistry.register("test_coverage", "Run with coverage", "RunCoverage") { ed, _ ->
            HelixActionDelegate.executeAction("RunCoverage", ed) || HelixActionDelegate.executeAction("Coverage", ed)
        }
        HelixCommandRegistry.register("goto_test", "Toggle test / subject", "GotoTest") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoTest", ed)
        }
    }

    private fun registerVisualToggleCommands() {
        HelixCommandRegistry.register("toggle_soft_wrap", "Toggle soft wrap") { ed, _ ->
            HelixVisualToggleActions.toggleSoftWrap(ed)
        }
        HelixCommandRegistry.register("toggle_inlay_hints", "Toggle inlay hints") { ed, _ ->
            HelixVisualToggleActions.toggleInlayHints(ed)
        }
        HelixCommandRegistry.register("toggle_sticky_context", "Toggle sticky context") { ed, _ ->
            HelixVisualToggleActions.toggleStickyContext(ed)
        }
        HelixCommandRegistry.register("toggle_line_numbers", "Toggle line numbers") { ed, _ ->
            HelixVisualToggleActions.toggleLineNumbers(ed)
        }
        HelixCommandRegistry.register("toggle_relative_line_numbers", "Toggle relative line numbers") { _, _ ->
            HelixVisualToggleActions.toggleRelativeLineNumbers()
        }
        HelixCommandRegistry.register("toggle_whitespace", "Toggle whitespace rendering") { ed, _ ->
            HelixVisualToggleActions.toggleWhitespace(ed)
        }
        HelixCommandRegistry.register("toggle_breadcrumbs", "Toggle breadcrumbs") { ed, _ ->
            HelixVisualToggleActions.toggleBreadcrumbs(ed)
        }
        HelixCommandRegistry.register("toggle_color_modes", "Toggle mode-colored status pill") { ed, _ ->
            HelixVisualToggleActions.handleToggleOption("color-modes", ed)
        }
        HelixCommandRegistry.register("toggle_cursor_tint", "Toggle editor cursor tint") { ed, _ ->
            HelixVisualToggleActions.handleToggleOption("cursor-tint", ed)
        }
    }

    private fun registerWorkflowCommands() {
        HelixCommandRegistry.register(
            "reopen_closed_tab",
            "Reopen last closed editor tab",
            "ReopenClosedTab",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("ReopenClosedTab", ed)
        }
        HelixCommandRegistry.register("copy_path", "Copy absolute file path", "CopyAbsolutePath") { ed, _ ->
            HelixActionDelegate.executeAction("CopyAbsolutePath", ed)
        }
        HelixCommandRegistry.register(
            "copy_relative_path",
            "Copy relative file path",
            "CopyContentRootPath",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("CopyContentRootPath", ed)
        }
        HelixCommandRegistry.register("copy_reference", "Copy symbol reference", "CopyReferencePopup") { ed, _ ->
            HelixActionDelegate.executeAction("CopyReferencePopup", ed) ||
                HelixActionDelegate.executeAction("CopyReference", ed)
        }
        HelixCommandRegistry.register("branches", "Open Git branches popup", "Git.Branches") { ed, _ ->
            HelixActionDelegate.executeAction("Git.Branches", ed) ||
                HelixActionDelegate.executeAction("Vcs.Branches", ed)
        }
        HelixCommandRegistry.register("log_open", "Open IDE log file", "ShowLog") { ed, _ ->
            HelixActionDelegate.executeAction("ShowLog", ed)
        }
        HelixCommandRegistry.register(
            "recent_locations",
            "Open recent locations popup",
            "RecentLocations",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("RecentLocations", ed)
        }
        HelixCommandRegistry.register("show_usages", "Show usages in popup", "ShowUsages") { ed, _ ->
            HelixActionDelegate.executeAction("ShowUsages", ed)
        }
        HelixCommandRegistry.register(
            "maximize_view",
            "Maximize active split view",
            "MaximizeEditorInSplit",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("MaximizeEditorInSplit", ed) ||
                HelixActionDelegate.executeAction("HideAllWindows", ed)
        }
        HelixCommandRegistry.register(
            "close_to_right",
            "Close editor tabs to the right",
            "CloseAllToTheRight",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("CloseAllToTheRight", ed)
        }
        HelixCommandRegistry.register(
            "close_unmodified",
            "Close unmodified editor tabs",
            "CloseAllUnmodifiedEditors",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("CloseAllUnmodifiedEditors", ed)
        }
    }

    private fun registerVcsCommands() {
        HelixCommandRegistry.register(
            "vcs_rollback_hunk",
            "Rollback VCS change hunk",
            "Vcs.RollbackChangedLines",
            requiresWritable = true,
        ) { ed, _ -> HelixActionDelegate.executeAction("Vcs.RollbackChangedLines", ed) }
        HelixCommandRegistry.register(
            "vcs_diff",
            "Show diff for file or selection",
            "Compare.SameVersion",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("Compare.SameVersion", ed) ||
                HelixActionDelegate.executeAction("Diff.ShowDiff", ed)
        }
        HelixCommandRegistry.register(
            "vcs_file_history",
            "Show file history",
            "Vcs.ShowTabbedFileHistory",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("Vcs.ShowTabbedFileHistory", ed) ||
                HelixActionDelegate.executeAction("Vcs.ShowHistory", ed)
        }
        HelixCommandRegistry.register(
            "vcs_stash",
            "Git stash changes",
            "Git.Stash",
        ) { ed, _ -> HelixActionDelegate.executeAction("Git.Stash", ed) }
        HelixCommandRegistry.register(
            "vcs_unstash",
            "Git unstash changes",
            "Git.Unstash",
        ) { ed, _ -> HelixActionDelegate.executeAction("Git.Unstash", ed) }
        HelixCommandRegistry.register(
            "vcs_blame",
            "Toggle Git blame / annotate",
            "Annotate",
        ) { ed, _ -> HelixActionDelegate.executeAction("Annotate", ed) }
        HelixCommandRegistry.register(
            "vcs_commit",
            "Commit changes",
            "CheckinProject",
        ) { ed, _ -> HelixActionDelegate.executeAction("CheckinProject", ed) }
        HelixCommandRegistry.register(
            "vcs_push",
            "Push commits",
            "Vcs.Push",
        ) { ed, _ -> HelixActionDelegate.executeAction("Vcs.Push", ed) }
        HelixCommandRegistry.register(
            "vcs_pull",
            "Update project / pull",
            "Vcs.UpdateProject",
        ) { ed, _ -> HelixActionDelegate.executeAction("Vcs.UpdateProject", ed) }
        HelixCommandRegistry.register(
            "vcs_log",
            "Show VCS / Git log",
            "Vcs.Show.Log",
        ) { ed, _ -> HelixActionDelegate.executeAction("Vcs.Show.Log", ed) }
        HelixCommandRegistry.register(
            "vcs_branches",
            "Show Git branches",
            "Git.Branches",
        ) { ed, _ ->
            HelixActionDelegate.executeAction("Git.Branches", ed) ||
                HelixActionDelegate.executeAction("Vcs.Branches", ed)
        }
        HelixCommandRegistry.register(
            "vcs_menu",
            "VCS operations popup",
            "Vcs.QuickListPopupAction",
        ) { ed, _ -> HelixActionDelegate.executeAction("Vcs.QuickListPopupAction", ed) }
        HelixCommandRegistry.register(
            "vcs_preview_hunk",
            "Preview VCS change hunk under cursor",
        ) { ed, _ -> HelixVcsHunkPopup.show(ed) }
        HelixCommandRegistry.register(
            "vcs_stage_hunk",
            "Stage or unstage VCS change hunk under cursor",
        ) { ed, _ -> HelixVcsHunkService.stageOrUnstageHunk(ed) }
    }

    private fun registerTransformCommands() {
        HelixCommandRegistry.register(
            "case_camel",
            "Convert identifier/selection to camelCase",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toCamelCase(ed)
            true
        }
        HelixCommandRegistry.register(
            "case_snake",
            "Convert identifier/selection to snake_case",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toSnakeCase(ed)
            true
        }
        HelixCommandRegistry.register(
            "case_kebab",
            "Convert identifier/selection to kebab-case",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toKebabCase(ed)
            true
        }
        HelixCommandRegistry.register(
            "case_pascal",
            "Convert identifier/selection to PascalCase",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toPascalCase(ed)
            true
        }
        HelixCommandRegistry.register(
            "case_screaming",
            "Convert identifier/selection to SCREAMING_SNAKE_CASE",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.toScreamingSnakeCase(ed)
            true
        }
        HelixCommandRegistry.register(
            "seq",
            "Insert or replace numeric sequence across carets",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.insertSequence(ed)
            true
        }
        HelixCommandRegistry.register(
            "alpha",
            "Insert or replace alphabetic sequence across carets",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.insertAlphaSequence(ed)
            true
        }
        HelixCommandRegistry.register(
            "uuid",
            "Insert or replace UUID v4 across carets",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.insertUuid(ed)
            true
        }
        HelixCommandRegistry.register(
            "unique",
            "Deduplicate carets by text or deduplicate lines",
        ) { ed, _ ->
            HelixActions.uniqueSelections(ed)
            true
        }
        HelixCommandRegistry.register(
            "unique_lines",
            "Deduplicate selected lines or whole buffer",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.uniqueLines(ed)
            true
        }
        HelixCommandRegistry.register(
            "reverse",
            "Reverse selections contents, single-line text, or lines",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.reverseSelections(ed)
            true
        }
        HelixCommandRegistry.register(
            "reverse_lines",
            "Reverse selected lines or whole buffer",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.reverseLines(ed)
            true
        }
        HelixCommandRegistry.register(
            "keep_every",
            "Keep every Nth caret in document order",
        ) { ed, cnt ->
            val step = if (cnt > 1) cnt else 2
            HelixActions.keepEveryCaret(ed, step.toString())
        }
        HelixCommandRegistry.register(
            "drop_every",
            "Drop every Nth caret in document order",
        ) { ed, cnt ->
            val step = if (cnt > 1) cnt else 2
            HelixActions.dropEveryCaret(ed, step.toString())
        }
    }

    private fun registerScratchpadCommands() {
        HelixCommandRegistry.register(
            "scratchpad",
            "Open or toggle persistent global scratchpad",
        ) { ed, _ ->
            HelixScratchpadActions.openOrToggleScratchpad(ed, projectScoped = false)
        }
        HelixCommandRegistry.register(
            "scratchpad_project",
            "Open or toggle persistent project scratchpad",
        ) { ed, _ ->
            HelixScratchpadActions.openOrToggleScratchpad(ed, projectScoped = true)
        }
        HelixCommandRegistry.register(
            "scratchpad_vsplit",
            "Open or toggle global scratchpad in vertical split",
        ) { ed, _ ->
            HelixScratchpadActions.openOrToggleScratchpad(
                ed,
                projectScoped = false,
                split = ScratchpadSplitDirection.VERTICAL,
            )
        }
        HelixCommandRegistry.register(
            "scratchpad_hsplit",
            "Open or toggle global scratchpad in horizontal split",
        ) { ed, _ ->
            HelixScratchpadActions.openOrToggleScratchpad(
                ed,
                projectScoped = false,
                split = ScratchpadSplitDirection.HORIZONTAL,
            )
        }
        HelixCommandRegistry.register(
            "scratchpad_append",
            "Append selection or current line to global scratchpad",
        ) { ed, _ ->
            HelixScratchpadActions.appendSelectionToScratchpad(ed, projectScoped = false)
        }
        HelixCommandRegistry.register(
            "scratchpad_project_append",
            "Append selection or current line to project scratchpad",
        ) { ed, _ ->
            HelixScratchpadActions.appendSelectionToScratchpad(ed, projectScoped = true)
        }
    }
}
