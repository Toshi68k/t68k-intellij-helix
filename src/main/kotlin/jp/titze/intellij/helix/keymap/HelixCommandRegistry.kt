// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.keymap

import com.intellij.openapi.actionSystem.ActionPlaces
import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.history.HelixTimeUndoService
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.macro.HelixMacroExecutor
import jp.titze.intellij.helix.macro.HelixMacroManager
import jp.titze.intellij.helix.motion.HelixFileNavigation
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.motion.HelixViewMotions
import jp.titze.intellij.helix.settings.HelixBufferPickerMode
import jp.titze.intellij.helix.settings.HelixDiagnosticsPickerMode
import jp.titze.intellij.helix.settings.HelixGlobalSearchPickerMode
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.FocusDirection
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.toolwindow.HelixWindowFocusNavigator
import jp.titze.intellij.helix.ui.HelixBufferPickerPopup
import jp.titze.intellij.helix.ui.HelixDiagnosticsPickerPopup
import jp.titze.intellij.helix.ui.HelixDirectoryFilePickerPopup
import jp.titze.intellij.helix.ui.HelixGlobalSearchPopup
import jp.titze.intellij.helix.ui.HelixJumplistPopup
import jp.titze.intellij.helix.ui.HelixSearchManager
import jp.titze.intellij.helix.ui.HelixUndotreePopup
import java.util.concurrent.ConcurrentHashMap

data class HelixRegisteredCommand(
    val id: String,
    val description: String,
    val intelliJAction: String? = null,
    val requiresWritable: Boolean = false,
    val action: (Editor, count: Int) -> Boolean,
)

/**
 * Registry of canonical Helix commands mapping identifiers to executable actions.
 */
object HelixCommandRegistry {

    private val commands = ConcurrentHashMap<String, HelixRegisteredCommand>()

    private val WRITABLE_INTELLIJ_ACTIONS = setOf(
        "ReformatCode",
        "ReformatWithCodeCleanup",
        "OptimizeImports",
        "CommentByLineComment",
        "CommentByBlockComment",
        "EditorIndentLineOrSelection",
        "EditorUnindentSelection",
        "EditorBackSpace",
        "EditorDelete",
        "EditorEnter",
        "EditorStartNewLine",
        "EditorStartNewLineBefore",
        "RenameElement",
        "FillParagraph",
        "MoveLineUp",
        "MoveLineDown",
        "Vcs.RollbackChangedLines",
        $$"$Undo",
        $$"$Redo",
    )

    init {
        registerBuiltins()
    }

    fun register(
        id: String,
        description: String,
        intelliJAction: String? = null,
        requiresWritable: Boolean = false,
        action: (Editor, count: Int) -> Boolean,
    ) {
        commands[id] = HelixRegisteredCommand(id, description, intelliJAction, requiresWritable, action)
    }

    fun get(id: String): HelixRegisteredCommand? = commands[id]

    fun getAll(): Collection<HelixRegisteredCommand> = commands.values

    fun execute(commandId: String, editor: Editor, count: Int = 1): Boolean {
        val trimmed = commandId.trim()
        if (trimmed == "no_op") return true

        if (trimmed.startsWith("@")) {
            return HelixMacroExecutor.execute(trimmed, editor, count)
        }

        if (trimmed.startsWith(":action ")) {
            val actionId = trimmed.removePrefix(":action ").trim()
            if (actionId in WRITABLE_INTELLIJ_ACTIONS && !HelixEditorEligibility.ensureWritable(editor)) {
                return true
            }
            var success = false
            repeat(count) {
                if (HelixActionDelegate.executeAction(actionId, editor, place = ActionPlaces.ACTION_SEARCH)) {
                    success = true
                }
            }
            return success
        }

        if (trimmed.startsWith(":")) {
            HelixCommands.execute(trimmed.removePrefix(":").trim(), editor)
            return true
        }

        val registered = commands[trimmed]
        if (registered != null) {
            if (registered.requiresWritable && !HelixEditorEligibility.ensureWritable(editor)) {
                return true
            }
            return registered.action(editor, count)
        }

        if (trimmed in WRITABLE_INTELLIJ_ACTIONS && !HelixEditorEligibility.ensureWritable(editor)) {
            return true
        }

        // Fallback: check if the string itself is an IntelliJ action ID
        return HelixActionDelegate.executeAction(trimmed, editor)
    }

    fun executeList(commandIds: List<String>, editor: Editor, count: Int = 1): Boolean {
        var allSuccess = true
        for (cmd in commandIds) {
            if (!execute(cmd, editor, count)) {
                allSuccess = false
            }
        }
        return allSuccess
    }

    private fun registerBuiltins() {
        registerMotions()
        registerEdits()
        registerInsertTransitions()
        registerFormattingAndIndents()
        registerSelectAndHistory()
        registerSearchAndShell()
        registerPickersAndLeader()
        registerViewAndWindow()
        registerHarpoonAndBookmarks()
        HelixExtendedCommands.registerAll()
    }

    private fun registerMotions() {
        register("move_char_left", "Move left") { ed, cnt ->
            HelixMotions.moveLeft(ed, cnt)
            true
        }
        register("move_char_right", "Move right") { ed, cnt ->
            HelixMotions.moveRight(ed, cnt)
            true
        }
        register("move_line_down", "Move down") { ed, cnt ->
            if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                HelixMotions.moveVisualDown(ed, cnt)
            } else {
                HelixMotions.moveDown(ed, cnt)
            }
            true
        }
        register("move_line_up", "Move up") { ed, cnt ->
            if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                HelixMotions.moveVisualUp(ed, cnt)
            } else {
                HelixMotions.moveUp(ed, cnt)
            }
            true
        }
        register("move_visual_line_down", "Move visual line down") { ed, cnt ->
            HelixMotions.moveVisualDown(ed, cnt)
            true
        }
        register("move_visual_line_up", "Move visual line up") { ed, cnt ->
            HelixMotions.moveVisualUp(ed, cnt)
            true
        }
        register("move_next_word_start", "Move to next word start") { ed, cnt ->
            HelixMotions.moveNextWordStart(ed, cnt)
            true
        }
        register("move_prev_word_start", "Move to previous word start") { ed, cnt ->
            HelixMotions.movePrevWordStart(ed, cnt)
            true
        }
        register("move_next_word_end", "Move to next word end") { ed, cnt ->
            HelixMotions.moveWordEnd(ed, cnt)
            true
        }
        register("move_next_long_word_start", "Move next long word start") { ed, cnt ->
            HelixMotions.moveNextBigWordStart(ed, cnt)
            true
        }
        register("move_prev_long_word_start", "Move previous long word start") { ed, cnt ->
            HelixMotions.movePrevBigWordStart(ed, cnt)
            true
        }
        register("move_next_long_word_end", "Move next long word end") { ed, cnt ->
            HelixMotions.moveBigWordEnd(ed, cnt)
            true
        }
        register("extend_line", "Select current line") { ed, cnt ->
            HelixMotions.selectLine(ed, cnt)
            true
        }
        register("extend_to_line_bounds", "Extend to line bounds") { ed, cnt ->
            HelixMotions.extendToLineBounds(ed, cnt)
            true
        }
        register("select_all", "Select entire buffer") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixMotions.selectAll(ed)
            true
        }
        register("goto_line_start", "Goto line start") { ed, _ ->
            HelixMotions.moveLineStart(ed)
            true
        }
        register("goto_first_nonwhitespace", "Goto first non-whitespace") { ed, _ ->
            HelixMotions.moveLineFirstNonWhitespace(ed)
            true
        }
        register("goto_line_end", "Goto line end") { ed, _ ->
            HelixMotions.moveLineEnd(ed)
            true
        }
        register("goto_file_start", "Goto file start") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixMotions.moveFileStart(ed, cnt)
            true
        }
        register("goto_last_line", "Goto last line") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixMotions.moveFileEnd(ed)
            true
        }
        register("page_down", "Page down") { ed, cnt ->
            HelixMotions.pageDown(ed, cnt)
            true
        }
        register("page_up", "Page up") { ed, cnt ->
            HelixMotions.pageUp(ed, cnt)
            true
        }
        register("half_page_down", "Half page down") { ed, cnt ->
            HelixMotions.halfPageDown(ed, cnt)
            true
        }
        register("half_page_up", "Half page up") { ed, cnt ->
            HelixMotions.halfPageUp(ed, cnt)
            true
        }
    }

    private fun registerEdits() {
        register("delete_selection", "Delete selection", requiresWritable = true) { ed, cnt ->
            HelixActions.deleteSelection(ed, count = cnt)
            true
        }
        register("change_selection", "Change selection", requiresWritable = true) { ed, cnt ->
            HelixActions.deleteSelection(ed, enterInsert = true, count = cnt)
            true
        }
        register("delete_selection_noyank", "Delete selection without yanking", requiresWritable = true) { ed, cnt ->
            HelixActions.deleteSelectionNoYank(ed, count = cnt)
            true
        }
        register("change_selection_noyank", "Change selection without yanking", requiresWritable = true) { ed, cnt ->
            HelixActions.changeSelectionNoYank(ed, count = cnt)
            true
        }
        register("yank", "Yank selection") { ed, cnt ->
            HelixActions.yankSelection(ed, count = cnt)
            true
        }
        register("yank_to_clipboard", "Yank to system clipboard") { ed, _ ->
            HelixActions.yankSelection(ed, register = '+')
            true
        }
        register("yank_main_selection_to_clipboard", "Yank primary selection to clipboard") { ed, _ ->
            HelixActions.yankMainSelection(ed, register = '+')
            true
        }
        register("paste_after", "Paste after", requiresWritable = true) { ed, cnt ->
            HelixActions.paste(ed, after = true, count = cnt)
            true
        }
        register("paste_before", "Paste before", requiresWritable = true) { ed, cnt ->
            HelixActions.paste(ed, after = false, count = cnt)
            true
        }
        register("paste_clipboard_after", "Paste clipboard after", requiresWritable = true) { ed, _ ->
            HelixActions.paste(ed, after = true, register = '+')
            true
        }
        register("paste_clipboard_before", "Paste clipboard before", requiresWritable = true) { ed, _ ->
            HelixActions.paste(ed, after = false, register = '+')
            true
        }
        register("replace_with_yanked", "Replace with yanked", requiresWritable = true) { ed, _ ->
            HelixActions.replaceWithClipboard(ed)
            true
        }
        register("replace_clipboard", "Replace with clipboard", requiresWritable = true) { ed, _ ->
            HelixActions.replaceWithClipboard(ed, register = '+')
            true
        }
        register("paste_cycle_after", "Paste after cycling register pieces", requiresWritable = true) { ed, _ ->
            HelixActions.pasteCycle(ed, after = true)
            true
        }
        register("paste_cycle_before", "Paste before cycling register pieces", requiresWritable = true) { ed, _ ->
            HelixActions.pasteCycle(ed, after = false)
            true
        }
        register(
            "replace_cycle_with_yanked",
            "Replace selections cycling register pieces",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.replaceWithClipboardCycle(ed)
            true
        }
        register(
            "paste_history_prev",
            "Cycle pasted text to older yank history entry",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.cyclePaste(ed, older = true)
        }
        register(
            "paste_history_next",
            "Cycle pasted text to newer yank history entry",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.cyclePaste(ed, older = false)
        }
        register("join_lines", "Join lines", requiresWritable = true) { ed, cnt ->
            HelixActions.joinLines(ed, cnt)
            true
        }
        register("join_selections_space", "Join lines and select space", requiresWritable = true) { ed, cnt ->
            HelixActions.joinLines(ed, cnt, selectSpace = true)
            true
        }
    }

    private fun registerInsertTransitions() {
        register("insert_mode", "Enter insert mode", requiresWritable = true) { ed, _ ->
            HelixActions.enterInsert(ed)
            true
        }
        register("append_mode", "Enter insert mode (append)", requiresWritable = true) { ed, _ ->
            HelixActions.enterInsertAppend(ed)
            true
        }
        register("insert_at_line_start", "Insert at line start", requiresWritable = true) { ed, _ ->
            HelixActions.enterInsertLineStart(ed)
            true
        }
        register("insert_at_line_end", "Insert at line end", requiresWritable = true) { ed, _ ->
            HelixActions.enterInsertLineEnd(ed)
            true
        }
        register("open_below", "Open new line below", requiresWritable = true) { ed, _ ->
            HelixActions.openNewLineBelow(ed)
            true
        }
        register("open_above", "Open new line above", requiresWritable = true) { ed, _ ->
            HelixActions.openNewLineAbove(ed)
            true
        }
        register("repeat_last_insert", "Repeat last insert", requiresWritable = true) { ed, cnt ->
            HelixInsertTracker.repeatLastInsert(ed, cnt)
            true
        }
    }

    private fun registerFormattingAndIndents() {
        register("toggle_case", "Toggle case", requiresWritable = true) { ed, cnt ->
            HelixActions.toggleCase(ed, cnt)
            true
        }
        register("switch_to_lowercase", "Switch to lowercase", requiresWritable = true) { ed, cnt ->
            HelixActions.toLowerCase(ed, cnt)
            true
        }
        register("trim_selections", "Trim whitespace from selections") { ed, _ ->
            HelixActions.trimSelections(ed)
            true
        }
        register("align_selections", "Align selections into columns", requiresWritable = true) { ed, _ ->
            HelixActions.alignSelections(ed)
            true
        }
        register(
            "indent",
            "Indent line/selection",
            "EditorIndentLineOrSelection",
            requiresWritable = true,
        ) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction("EditorIndentLineOrSelection", ed) }
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
            true
        }
        register(
            "unindent",
            "Unindent selection",
            "EditorUnindentSelection",
            requiresWritable = true,
        ) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction("EditorUnindentSelection", ed) }
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
            true
        }
        register("repeat_last_motion", "Repeat last motion") { ed, cnt ->
            HelixActions.repeatLastMotion(ed, count = cnt)
        }
        register("format_selections", "Format selections", "ReformatCode", requiresWritable = true) { ed, _ ->
            val res = HelixActionDelegate.executeAction("ReformatCode", ed)
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
            res
        }
        register(
            "cleanup",
            "Reformat and optimize imports",
            "ReformatWithCodeCleanup",
            requiresWritable = true,
        ) { ed, _ ->
            val executed = HelixActionDelegate.executeAction("ReformatWithCodeCleanup", ed)
            val res = if (!executed) {
                val r = HelixActionDelegate.executeAction("ReformatCode", ed)
                val o = HelixActionDelegate.executeAction("OptimizeImports", ed)
                r || o
            } else {
                true
            }
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) {
                state.setMode(HelixMode.NORMAL)
            }
            res
        }
    }

    private fun registerSelectAndHistory() {
        register("record_macro", "Record macro", "StartStopMacroRecording") { ed, _ ->
            HelixMacroManager.toggleMacroRecording(ed)
        }
        register("replay_macro", "Replay macro", "PlaybackLastMacro") { ed, cnt ->
            HelixMacroManager.replayMacro(ed, cnt)
        }
        register("normal_mode", "Enter normal mode") { ed, _ ->
            val state = HelixStateManager.getOrCreate(ed)
            when (state.mode) {
                HelixMode.INSERT -> {
                    HelixActions.enterNormalMode(ed)
                    HelixMotions.collapseSelection(ed)
                }

                HelixMode.SELECT -> {
                    HelixActions.enterNormalMode(ed)
                }

                HelixMode.NORMAL -> Unit
            }
            true
        }
        register("select_mode", "Toggle select mode") { ed, _ ->
            HelixActions.toggleSelectMode(ed)
            true
        }
        register("collapse_selection", "Collapse selection to cursor") { ed, _ ->
            HelixMotions.collapseSelection(ed)
            true
        }
        register("keep_primary_selection", "Keep only primary selection") { ed, _ ->
            HelixMotions.keepOnlyPrimaryCaret(ed)
            true
        }
        register("rotate_selections_backward", "Rotate selections backward") { ed, _ ->
            HelixMotions.rotateSelections(ed, forward = false)
            true
        }
        register("rotate_selections_forward", "Rotate selections forward") { ed, _ ->
            HelixMotions.rotateSelections(ed, forward = true)
            true
        }
        register(
            "rotate_selection_contents_backward",
            "Rotate selection contents backward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.rotateSelectionsContents(ed, forward = false)
            true
        }
        register(
            "rotate_selection_contents_forward",
            "Rotate selection contents forward",
            requiresWritable = true,
        ) { ed, _ ->
            HelixActions.rotateSelectionsContents(ed, forward = true)
            true
        }
        register("copy_selection_on_next_line", "Copy selection on next line") { ed, cnt ->
            HelixMotions.copySelectionOnNextLine(ed, cnt)
            true
        }
        register("undo", "Undo", $$"$Undo", requiresWritable = true) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction($$"$Undo", ed) }
            true
        }
        register("redo", "Redo", $$"$Redo", requiresWritable = true) { ed, cnt ->
            repeat(cnt) { HelixActionDelegate.executeAction($$"$Redo", ed) }
            true
        }
        register("earlier", "Move backward in history", requiresWritable = true) { ed, cnt ->
            HelixTimeUndoService.executeEarlier(ed, cnt.toString())
            true
        }
        register("later", "Move forward in history", requiresWritable = true) { ed, cnt ->
            HelixTimeUndoService.executeLater(ed, cnt.toString())
            true
        }
        register("jump_backward", "Jump backward in jumplist") { ed, cnt ->
            ed.project?.let { HelixJumpListService.getInstance(it).jumpBackward(ed, cnt) }
            true
        }
        register("jump_forward", "Jump forward in jumplist") { ed, cnt ->
            ed.project?.let { HelixJumpListService.getInstance(it).jumpForward(ed, cnt) }
            true
        }
        register("save_selection", "Save jump location") { ed, _ ->
            ed.project?.let { HelixJumpListService.getInstance(it).recordCurrent(ed, force = true) }
            true
        }
    }

    private fun registerSearchAndShell() {
        register("keep_selections", "Keep selections matching regex") { ed, _ ->
            HelixSearchManager.startKeepSelections(ed)
            true
        }
        register("select_regex", "Select regex matches inside selections") { ed, _ ->
            HelixSearchManager.startSelect(ed, isSplit = false)
            true
        }
        register("split_regex", "Split selections on regex") { ed, _ ->
            HelixSearchManager.startSelect(ed, isSplit = true)
            true
        }
        register("search", "Search forward") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixSearchManager.startSearch(ed, backward = false, count = cnt)
            true
        }
        register("rsearch", "Search backward") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixSearchManager.startSearch(ed, backward = true, count = cnt)
            true
        }
        register("search_next", "Next search match") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixActions.searchNext(ed, cnt)
            true
        }
        register("search_prev", "Previous search match") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixActions.searchPrev(ed, cnt)
            true
        }
        register("search_selection", "Search current selection") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActions.searchSelection(ed)
            true
        }
        register("search_selection_no_word_boundaries", "Search selection (no word boundaries)") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActions.searchSelection(ed, detectWordBoundaries = false)
            true
        }
        register("shell_pipe", "Pipe selections through shell", requiresWritable = true) { ed, _ ->
            HelixSearchManager.startShellPipe(ed)
            true
        }
        register("shell_pipe_to", "Pipe selections to shell (ignore output)") { ed, _ ->
            HelixSearchManager.startShellPipeTo(ed)
            true
        }
        register("shell_insert", "Insert output of shell command", requiresWritable = true) { ed, _ ->
            HelixSearchManager.startShellInsert(ed)
            true
        }
        register("shell_append_output", "Append output of shell command", requiresWritable = true) { ed, _ ->
            HelixSearchManager.startShellAppend(ed)
            true
        }
        register("shell_keep_pipe", "Filter selections through shell") { ed, _ ->
            HelixSearchManager.startShellKeepPipe(ed)
            true
        }
    }

    private fun registerPickersAndLeader() {
        register("file_picker", "File picker", "GotoFile") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'f'
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoFile", ed) ||
                HelixActionDelegate.executeAction("SearchEverywhere", ed)
        }
        register("file_picker_in_current_directory", "File picker in current directory") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'F'
            HelixKeyHandler.recordJump(ed)
            HelixDirectoryFilePickerPopup.show(ed)
            true
        }
        register("buffer_picker", "Buffer / Tab picker", "jp.titze.intellij.helix.bufferPicker") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'b'
            HelixKeyHandler.recordJump(ed)
            if (HelixSettings.instance.bufferPickerMode == HelixBufferPickerMode.HELIX_NATIVE) {
                HelixBufferPickerPopup.show(ed)
                true
            } else {
                HelixActionDelegate.executeAction("RecentFiles", ed)
            }
        }
        register(
            "global_search",
            "Global search",
            "jp.titze.intellij.helix.globalSearchPicker",
        ) { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = '/'
            HelixKeyHandler.recordJump(ed)
            if (HelixSettings.instance.globalSearchPickerMode == HelixGlobalSearchPickerMode.HELIX_NATIVE) {
                HelixGlobalSearchPopup.show(ed)
                true
            } else {
                HelixActionDelegate.executeAction("FindInPath", ed)
            }
        }
        register("jumplist_picker", "Jumplist picker") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'j'
            HelixJumplistPopup.show(ed)
            true
        }
        register("undotree", "Undo timeline & diff preview") { ed, _ ->
            HelixUndotreePopup.show(ed)
        }
        register(
            "registers_picker",
            "Open registers picker popup",
            "jp.titze.intellij.helix.registersPicker",
        ) { ed, _ ->
            HelixActions.showRegistersPicker(ed)
            true
        }
        register(
            "yank_history",
            "Open yank history picker",
            "jp.titze.intellij.helix.yankHistoryPicker",
        ) { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = '"'
            HelixActions.showYankHistoryPicker(ed)
            true
        }
        register("macro_picker", "Open macros picker popup", "jp.titze.intellij.helix.macrosPicker") { ed, _ ->
            HelixActions.showMacrosPicker(ed)
            true
        }
        register("symbol_picker", "Symbol picker", "FileStructurePopup") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 's'
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("FileStructurePopup", ed)
        }
        register("workspace_symbol_picker", "Workspace symbol picker", "GotoSymbol") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'S'
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoSymbol", ed)
        }
        register("diagnostics_picker", "Diagnostics picker", "jp.titze.intellij.helix.diagnosticsPicker") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'd'
            if (HelixSettings.instance.diagnosticsPickerMode == HelixDiagnosticsPickerMode.HELIX_NATIVE) {
                HelixDiagnosticsPickerPopup.show(ed)
                true
            } else {
                HelixActionDelegate.executeAction("ShowErrorDescription", ed)
            }
        }
        register(
            "file_diagnostics",
            "File diagnostics picker",
            "jp.titze.intellij.helix.diagnosticsPicker",
        ) { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'd'
            HelixDiagnosticsPickerPopup.show(ed)
            true
        }
        register("workspace_diagnostics", "Workspace diagnostics", "ActivateProblemsViewToolWindow") { ed, _ ->
            HelixSpaceKeymap.lastPickerChar = 'D'
            HelixActionDelegate.executeAction("ActivateProblemsViewToolWindow", ed)
        }
        registerLeaderActions()
    }

    private fun registerLeaderActions() {
        register("file_explorer", "File explorer", "ActivateProjectToolWindow") { ed, _ ->
            HelixActionDelegate.executeAction("ActivateProjectToolWindow", ed)
        }
        register("file_explorer_buffer", "Buffer directory explorer", "SelectInProjectView") { ed, _ ->
            HelixActionDelegate.executeAction("SelectInProjectView", ed)
        }
        register("changed_file_picker", "Changed file picker", "ActivateVersionControlToolWindow") { ed, _ ->
            HelixActionDelegate.executeAction("ActivateVersionControlToolWindow", ed) ||
                HelixActionDelegate.executeAction("Vcs.Show.Local.Changes", ed)
        }
        register(
            "toggle_comments",
            "Toggle line comment",
            "CommentByLineComment",
            requiresWritable = true,
        ) { ed, _ ->
            val res = HelixActionDelegate.executeAction("CommentByLineComment", ed)
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
            res
        }
        register(
            "toggle_block_comments",
            "Toggle block comment",
            "CommentByBlockComment",
            requiresWritable = true,
        ) { ed, _ ->
            val res = HelixActionDelegate.executeAction("CommentByBlockComment", ed)
            val state = HelixStateManager.getOrCreate(ed)
            if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
            res
        }
        register("hover", "Hover / Documentation", "QuickJavaDoc") { ed, _ ->
            HelixActionDelegate.executeAction("QuickJavaDoc", ed)
        }
        register("code_action", "Code action", "ShowIntentionActions") { ed, _ ->
            HelixActionDelegate.executeAction("ShowIntentionActions", ed)
        }
        register("rename_symbol", "Rename symbol", "RenameElement", requiresWritable = true) { ed, _ ->
            HelixActionDelegate.executeAction("RenameElement", ed)
        }
        register("command_palette", "Command palette", "GotoAction") { ed, _ ->
            HelixActionDelegate.executeAction("GotoAction", ed)
        }
        register(
            "toolwindow_switcher",
            "Open tool window switcher",
            "jp.titze.intellij.helix.toolWindowSwitcher",
        ) { ed, _ ->
            HelixToolWindowSwitcher.startFromEditor(ed)
        }
    }

    private fun registerViewAndWindow() {
        register("align_view_center", "Center view") { ed, _ ->
            HelixViewMotions.alignViewCenter(ed)
            true
        }
        register("align_view_top", "Align view top") { ed, _ ->
            HelixViewMotions.alignViewTop(ed)
            true
        }
        register("align_view_bottom", "Align view bottom") { ed, _ ->
            HelixViewMotions.alignViewBottom(ed)
            true
        }
        register("align_view_middle", "Align view middle (horiz)") { ed, _ ->
            HelixViewMotions.alignViewMiddle(ed)
            true
        }
        register("scroll_down", "Scroll view down") { ed, cnt ->
            HelixViewMotions.scrollViewDown(ed, cnt)
            true
        }
        register("scroll_up", "Scroll view up") { ed, cnt ->
            HelixViewMotions.scrollViewUp(ed, cnt)
            true
        }
        register("goto_window_top", "Goto window top") { ed, _ ->
            HelixViewMotions.gotoWindowTop(ed)
            true
        }
        register("goto_window_center", "Goto window center") { ed, _ ->
            HelixViewMotions.gotoWindowCenter(ed)
            true
        }
        register("goto_window_bottom", "Goto window bottom") { ed, _ ->
            HelixViewMotions.gotoWindowBottom(ed)
            true
        }

        register("vsplit", "Vertical split", "SplitVertically") { ed, _ ->
            HelixActionDelegate.executeAction("SplitVertically", ed)
        }
        register("hsplit", "Horizontal split", "SplitHorizontally") { ed, _ ->
            HelixActionDelegate.executeAction("SplitHorizontally", ed)
        }
        register("wclose", "Close active split", "Unsplit") { ed, _ ->
            HelixActionDelegate.executeAction("Unsplit", ed) || HelixActionDelegate.executeAction("CloseContent", ed)
        }
        register("wonly", "Close other splits", "UnsplitAll") { ed, _ ->
            HelixActionDelegate.executeAction("UnsplitAll", ed)
        }
        register("wmaximize", "Maximize active split", "MaximizeEditorInSplit") { ed, _ ->
            HelixActionDelegate.executeAction("MaximizeEditorInSplit", ed) ||
                HelixActionDelegate.executeAction("HideAllWindows", ed)
        }
        register("jump_view_left", "Focus left split", "PrevSplitter") { ed, _ ->
            HelixWindowFocusNavigator.jumpFromEditor(FocusDirection.LEFT, ed)
        }
        register("jump_view_right", "Focus right split", "NextSplitter") { ed, _ ->
            HelixWindowFocusNavigator.jumpFromEditor(FocusDirection.RIGHT, ed)
        }
        register("jump_view_up", "Focus above split", "PrevSplitter") { ed, _ ->
            HelixWindowFocusNavigator.jumpFromEditor(FocusDirection.UP, ed)
        }
        register("jump_view_down", "Focus below split", "NextSplitter") { ed, _ ->
            HelixWindowFocusNavigator.jumpFromEditor(FocusDirection.DOWN, ed)
        }
        register("transpose_view", "Transpose split", "ChangeSplitOrientation") { ed, _ ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", ed)
        }
        register("goto_definition", "Goto definition", "GotoDeclaration") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoDeclaration", ed)
        }
        register("goto_declaration", "Goto declaration", "GotoDeclarationOnly") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoDeclarationOnly", ed) ||
                HelixActionDelegate.executeAction("GotoDeclaration", ed)
        }
        register("goto_implementation", "Goto implementation", "GotoImplementation") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoImplementation", ed)
        }
        register("goto_type_definition", "Goto type definition", "GotoTypeDeclaration") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("GotoTypeDeclaration", ed)
        }
        register("goto_reference", "Goto reference", "FindUsages") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixActionDelegate.executeAction("FindUsages", ed)
        }
        register("goto_next_buffer", "Next buffer / tab", "NextTab") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixFileNavigation.gotoNextBuffer(ed, cnt)
        }
        register("goto_previous_buffer", "Previous buffer / tab", "PreviousTab") { ed, cnt ->
            HelixKeyHandler.recordJump(ed)
            HelixFileNavigation.gotoPreviousBuffer(ed, cnt)
        }
        register("goto_last_accessed_file", "Last accessed file") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixFileNavigation.gotoLastAccessedFile(ed)
        }
        register("goto_last_modified_file", "Last modified file") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixFileNavigation.gotoLastModifiedFile(ed)
        }
        register("goto_file", "Goto file at caret") { ed, _ ->
            HelixKeyHandler.recordJump(ed)
            HelixFileNavigation.gotoFileAtCaret(ed)
        }
    }

    private fun registerHarpoonAndBookmarks() {
        register("harpoon_popup", "Open Harpoon quick slots popup") { ed, _ ->
            jp.titze.intellij.helix.ui.HelixHarpoonPopup.show(ed)
            true
        }
        register("harpoon_pin", "Pin current file to Harpoon quick slot") { ed, _ ->
            ed.project?.let {
                jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(it).pinCurrent(ed) != null
            } ?: false
        }
        for (i in 1..jp.titze.intellij.helix.harpoon.HelixHarpoonService.SLOT_COUNT) {
            register("harpoon_jump_$i", "Jump to Harpoon slot $i") { ed, _ ->
                ed.project?.let {
                    jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(it).jumpToSlot(i - 1, ed)
                } ?: false
            }
            register("harpoon_set_$i", "Set Harpoon slot $i") { ed, _ ->
                ed.project?.let {
                    jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(it).setSlot(i - 1, ed)
                } ?: false
            }
            register("harpoon_delete_$i", "Delete Harpoon slot $i") { ed, _ ->
                ed.project?.let {
                    jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(it).clearSlot(i - 1)
                } ?: false
            }
        }
        register("show_bookmarks", "Show Bookmarks", "ShowBookmarks") { ed, _ ->
            HelixActionDelegate.executeAction("ShowBookmarks", ed)
        }
        register("toggle_bookmark", "Toggle Bookmark", "ToggleBookmark") { ed, _ ->
            HelixActionDelegate.executeAction("ToggleBookmark", ed)
        }
        register("toggle_bookmark_mnemonic", "Toggle Bookmark with Mnemonic", "ToggleBookmarkWithMnemonic") { ed, _ ->
            HelixActionDelegate.executeAction("ToggleBookmarkWithMnemonic", ed)
        }
    }
}
