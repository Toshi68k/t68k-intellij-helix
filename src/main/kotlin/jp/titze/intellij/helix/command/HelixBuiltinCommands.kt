// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixSplitActions
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.config.HelixConfigWatcher
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.motion.HelixFileNavigation
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixScratchSplitMode
import jp.titze.intellij.helix.settings.HelixSearchUiMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixDirectoryFilePickerPopup
import jp.titze.intellij.helix.ui.HelixJumplistPopup
import jp.titze.intellij.helix.ui.HelixMacrosPopup
import jp.titze.intellij.helix.ui.HelixRegistersPopup
import jp.titze.intellij.helix.ui.HelixSearchManager

internal object HelixBuiltinCommands {

    private val BASE_LIST = listOf(
        HelixCommandItem(
            "config-reload",
            listOf("reload-config"),
            "Reload Helix keymap configuration from intellij.toml or config.toml",
        ) { _ ->
            val result = HelixConfigLoader.loadConfig()
            HelixConfigWatcher.notifyReloadResult(result)
        },
        HelixCommandItem(
            "config-open",
            emptyList(),
            "Open or create Helix intellij.toml in editor",
        ) { editor ->
            HelixConfigLoader.openOrCreateConfigFile(editor.project)
        },
        HelixCommandItem(
            "config-open-project",
            listOf("config-open-workspace", "project-config-open", "workspace-config-open"),
            "Open or create project-local .helix/intellij.toml in editor",
        ) { editor ->
            HelixConfigLoader.openOrCreateProjectConfigFile(editor.project)
        },
        HelixCommandItem(
            "log-open",
            listOf("log_open", "show-log", "show_log", "open-log"),
            "Open IDE log file in editor (ShowLog)",
        ) { editor ->
            HelixActionDelegate.executeAction("ShowLog", editor)
        },
        HelixCommandItem("toggle-helix", emptyList(), "Toggle Helix modal editing mode globally") { _ ->
            val settings = HelixSettings.instance
            settings.enabled = !settings.enabled
            HelixEditorEligibility.refreshAllEditors()
        },
        HelixCommandItem(
            "tool-windows",
            listOf("toolwindows", "toolwindow-switcher", "tw"),
            "Open dynamic tool window switcher popup",
        ) { editor ->
            jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher.startFromEditor(editor)
        },
        HelixCommandItem("write", listOf("w"), "Save all modified files") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem("quit", listOf("q"), "Close active editor tab") { editor ->
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem("write-quit", listOf("wq", "x", "exit", "xit"), "Save all and close tab") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem("update", listOf("u"), "Save all modified files") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem(
            "yank-join",
            listOf("yank_join"),
            "Join and yank selections to clipboard",
        ) { editor ->
            HelixActions.yankJoined(editor)
        },
        HelixCommandItem("write-all", listOf("wa"), "Save all modified files") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem("quit-all", listOf("qa"), "Close all editor tabs") { editor ->
            HelixActionDelegate.executeAction("CloseAllEditors", editor)
        },
        HelixCommandItem("cquit", listOf("cq"), "Close active editor tab") { editor ->
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem("vsplit", listOf("vsp"), "Split editor vertically") { editor ->
            HelixActionDelegate.executeAction("SplitVertically", editor)
        },
        HelixCommandItem("hsplit", listOf("sp"), "Split editor horizontally") { editor ->
            HelixActionDelegate.executeAction("SplitHorizontally", editor)
        },
        HelixCommandItem("unsplit", listOf("only"), "Close all other splits") { editor ->
            HelixActionDelegate.executeAction("UnsplitAll", editor)
        },
        HelixCommandItem("close-split", listOf("close", "clo"), "Close active split") { editor ->
            HelixActionDelegate.executeAction("Unsplit", editor) ||
                HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem(
            "maximize-view",
            listOf("maximize-editor", "maximize", "wmaximize", "toggle-maximize"),
            "Maximize active editor split or toggle full window (MaximizeEditorInSplit)",
        ) { editor ->
            HelixActionDelegate.executeAction("MaximizeEditorInSplit", editor) ||
                HelixActionDelegate.executeAction("HideAllWindows", editor)
        },
        HelixCommandItem(
            "swap-split",
            listOf("change-split-orientation", "transpose-view", "transpose_view"),
            "Swap current split view direction (ChangeSplitOrientation)",
        ) { editor ->
            HelixActionDelegate.executeAction("ChangeSplitOrientation", editor)
        },
        HelixCommandItem(
            "goto-file-hsplit",
            listOf("goto_file_hsplit", "hsplit-new"),
            "Open declaration or file at cursor in a horizontal split",
        ) { editor ->
            HelixFileNavigation.gotoFileInSplit(editor, vertical = false)
        },
        HelixCommandItem(
            "goto-file-vsplit",
            listOf("goto_file_vsplit", "vsplit-new"),
            "Open declaration or file at cursor in a vertical split",
        ) { editor ->
            HelixFileNavigation.gotoFileInSplit(editor, vertical = true)
        },
        HelixCommandItem("format", emptyList(), "Format buffer using IDE code formatter") { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("ReformatCode", editor)
            }
        },
        HelixCommandItem("fold", listOf("collapse-region"), "Fold block under cursor (CollapseRegion)") { editor ->
            HelixActionDelegate.executeAction("CollapseRegion", editor)
        },
        HelixCommandItem("unfold", listOf("expand-region"), "Unfold block under cursor (ExpandRegion)") { editor ->
            HelixActionDelegate.executeAction("ExpandRegion", editor)
        },
        HelixCommandItem(
            "fold-all",
            listOf("fold_all", "collapse-all-regions"),
            "Fold all methods and classes in file (CollapseAllRegions)",
        ) { editor ->
            HelixActionDelegate.executeAction("CollapseAllRegions", editor)
        },
        HelixCommandItem(
            "unfold-all",
            listOf("unfold_all", "expand-all-regions"),
            "Expand all folds in file (ExpandAllRegions)",
        ) { editor ->
            HelixActionDelegate.executeAction("ExpandAllRegions", editor)
        },
        HelixCommandItem(
            "optimize-imports",
            listOf("optimize_imports", "oi"),
            "Optimize and clean imports in current file",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("OptimizeImports", editor)
            }
        },
        HelixCommandItem(
            "cleanup",
            listOf("clean", "code-cleanup", "format-cleanup", "reformat-cleanup"),
            "Format code and optimize imports in current buffer (ReformatWithCodeCleanup)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor) &&
                !HelixActionDelegate.executeAction("ReformatWithCodeCleanup", editor)
            ) {
                HelixActionDelegate.executeAction("ReformatCode", editor)
                HelixActionDelegate.executeAction("OptimizeImports", editor)
            }
        },
        HelixCommandItem(
            "goto-test",
            listOf("goto_test", "test"),
            "Navigate to or create test for current class (GotoTest)",
        ) { editor -> HelixActionDelegate.executeAction("GotoTest", editor) },
        HelixCommandItem(
            "goto-declaration",
            listOf("goto_declaration", "declaration"),
            "Jump to declaration (GotoDeclarationOnly)",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoDeclarationOnly", editor) ||
                HelixActionDelegate.executeAction("GotoDeclaration", editor)
        },
        HelixCommandItem(
            "goto-definition",
            listOf("goto_definition", "definition"),
            "Jump to definition or declaration (GotoDeclaration)",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoDeclaration", editor)
        },
        HelixCommandItem(
            "goto-prev-spelling-error",
            listOf("goto_prev_spelling_error", "prev-spelling-error"),
            "Jump to previous spelling error ([s)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            HelixKeyHandler.recordJump(editor)
            repeat(count) { HelixActionDelegate.executeAction("GotoPreviousSpellingError", editor) }
        },
        HelixCommandItem(
            "goto-next-spelling-error",
            listOf("goto_next_spelling_error", "next-spelling-error"),
            "Jump to next spelling error (]s)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            HelixKeyHandler.recordJump(editor)
            repeat(count) { HelixActionDelegate.executeAction("GotoNextSpellingError", editor) }
        },
        HelixCommandItem(
            "goto-prev-entry",
            listOf("goto_prev_entry", "prev-entry"),
            "Jump to previous entry ([e)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            HelixKeyHandler.recordJump(editor)
            HelixMotions.moveEntry(editor, forward = false, count = count)
        },
        HelixCommandItem(
            "goto-next-entry",
            listOf("goto_next_entry", "next-entry"),
            "Jump to next entry (]e)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            HelixKeyHandler.recordJump(editor)
            HelixMotions.moveEntry(editor, forward = true, count = count)
        },
        HelixCommandItem(
            "move-line-up",
            listOf("move_line_up"),
            "Move active line or selection up (MoveLineUp)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction("MoveLineUp", editor) }
            }
        },
        HelixCommandItem(
            "move-line-down",
            listOf("move_line_down"),
            "Move active line or selection down (MoveLineDown)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction("MoveLineDown", editor) }
            }
        },
        HelixCommandItem("earlier", listOf("undo-earlier"), "Undo earlier changes (Alt+u)") { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction($$"$Undo", editor) }
            }
        },
        HelixCommandItem("later", listOf("redo-later"), "Redo later changes (Alt+U)") { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction($$"$Redo", editor) }
            }
        },
        HelixCommandItem(
            "commit-undo-checkpoint",
            listOf("checkpoint", "commit_undo_checkpoint"),
            "Commit an undo checkpoint",
        ) { editor ->
            HelixActions.commitUndoCheckpoint(editor)
        },
        HelixCommandItem("reload", emptyList(), "Synchronize / reload buffer from disk") { editor ->
            HelixActionDelegate.executeAction("Synchronize", editor)
        },
        HelixCommandItem("toggle-search-ui", emptyList(), "Toggle search UI (Stock Helix / Popup)") { _ ->
            HelixSettings.instance.searchUiMode =
                if (HelixSettings.instance.searchUiMode == HelixSearchUiMode.STOCK_HELIX) {
                    HelixSearchUiMode.POPUP
                } else {
                    HelixSearchUiMode.STOCK_HELIX
                }
        },
        HelixCommandItem("set-search-ui-stock", emptyList(), "Set search UI to Stock Helix inline bar") { _ ->
            HelixSettings.instance.searchUiMode = HelixSearchUiMode.STOCK_HELIX
        },
        HelixCommandItem("set-search-ui-popup", emptyList(), "Set search UI to Popup dialog") { _ ->
            HelixSettings.instance.searchUiMode = HelixSearchUiMode.POPUP
        },
        HelixCommandItem(
            "toggle-line-navigation",
            listOf("toggle-line-nav", "line-navigation-mode", "toggle-line-navigation-mode"),
            "Toggle line navigation mode (Stock Helix visual j/k <-> Vim physical j/k)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode =
                if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                    HelixLineNavigationMode.VIM_STANDARD
                } else {
                    HelixLineNavigationMode.HELIX_STANDARD
                }
        },
        HelixCommandItem(
            "set-line-nav-helix",
            listOf("set-line-nav-stock"),
            "Set line navigation to Stock Helix (j/k: visual line, gj/gk: physical line)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        },
        HelixCommandItem(
            "set-line-nav-vim",
            listOf("set-line-nav-physical"),
            "Set line navigation to Vim Standard (j/k: physical line, gj/gk: visual line)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        },
        HelixCommandItem(
            "toggle-scratch-mode",
            listOf("toggle-scratch", "scratch-mode"),
            "Toggle scratch split mode (Interactive picker <-> Instant empty buffer)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode =
                if (HelixSettings.instance.scratchSplitMode == HelixScratchSplitMode.INTERACTIVE) {
                    HelixScratchSplitMode.EMPTY_BUFFER
                } else {
                    HelixScratchSplitMode.INTERACTIVE
                }
        },
        HelixCommandItem(
            "set-scratch-mode-interactive",
            listOf("set-scratch-mode-file"),
            "Set scratch split mode to interactive language picker (NewScratchFile)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE
        },
        HelixCommandItem(
            "set-scratch-mode-buffer",
            listOf("set-scratch-mode-plain", "set-scratch-mode-helix"),
            "Set scratch split mode to instant empty buffer (NewScratchBuffer)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
        },
        HelixCommandItem("jumps", emptyList(), "Open jumplist picker") { editor ->
            HelixJumplistPopup.show(editor)
        },
        HelixCommandItem("registers", listOf("reg"), "Open registers picker popup") { editor ->
            HelixRegistersPopup.show(editor)
        },
        HelixCommandItem("macros", listOf("macro", "macro-picker"), "Open macros picker popup") { editor ->
            HelixMacrosPopup.show(editor)
        },
        HelixCommandItem("harpoon", listOf("pins", "quick-slots"), "Open Harpoon / Quick slots picker") { editor ->
            jp.titze.intellij.helix.ui.HelixHarpoonPopup.show(editor)
        },
        HelixCommandItem("pin", listOf("harpoon-add"), "Pin current file to Harpoon quick slot") { editor ->
            val project = editor.project ?: return@HelixCommandItem
            jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(project).pinCurrent(editor)
        },
        HelixCommandItem("bookmarks", listOf("show-bookmarks"), "Open IntelliJ Bookmarks list (ShowBookmarks)") { ed ->
            HelixActionDelegate.executeAction("ShowBookmarks", ed)
        },
        HelixCommandItem("bookmark-toggle", emptyList(), "Toggle bookmark on current line (ToggleBookmark)") { ed ->
            HelixActionDelegate.executeAction("ToggleBookmark", ed)
        },
        HelixCommandItem(
            "bookmark-mnemonic",
            listOf("bookmark-with-mnemonic"),
            "Toggle bookmark with mnemonic (ToggleBookmarkWithMnemonic)",
        ) { ed ->
            HelixActionDelegate.executeAction("ToggleBookmarkWithMnemonic", ed)
        },
        HelixCommandItem("switch-case", listOf("switch_case"), "Switch case of selected text (~)") { editor ->
            HelixActions.toggleCase(editor)
        },
        HelixCommandItem("switch-to-lowercase", listOf("switch_to_lowercase"), "Set selected text to lower case (`)") {
            HelixActions.toLowerCase(it)
        },
        HelixCommandItem(
            "switch-to-uppercase",
            listOf("switch_to_uppercase"),
            "Set selected text to upper case (Alt+`)",
        ) { editor ->
            HelixActions.toUpperCase(editor)
        },
        HelixCommandItem(
            "increment",
            listOf("inc"),
            "Increment integer under cursor or selection (Ctrl+a)",
        ) { editor ->
            val state = HelixStateManager.getOrCreate(editor)
            val count = state.takeCount() ?: 1
            HelixActions.increment(editor, count)
        },
        HelixCommandItem(
            "decrement",
            listOf("dec"),
            "Decrement integer under cursor or selection (Ctrl+x)",
        ) { editor ->
            val state = HelixStateManager.getOrCreate(editor)
            val count = state.takeCount() ?: 1
            HelixActions.decrement(editor, count)
        },
        HelixCommandItem(
            "trim-selections",
            listOf("trim_selections"),
            "Trim whitespace from selections (_)",
        ) { editor -> HelixActions.trimSelections(editor) },
        HelixCommandItem(
            "align-selections",
            listOf("align_selections"),
            "Align selections by padding with whitespace (&)",
        ) { editor -> HelixActions.alignSelections(editor) },
        HelixCommandItem(
            "keep-selections",
            listOf("keep_selections"),
            "Filter selections by regex, keeping matching (K / Alt+k)",
        ) { editor -> HelixSearchManager.startKeepSelections(editor) },
        HelixCommandItem(
            "hover",
            listOf("doc"),
            "Show hover / documentation popup (space + k)",
        ) { editor -> HelixActionDelegate.executeAction("QuickJavaDoc", editor) },
        HelixCommandItem(
            "remove-selections",
            listOf("remove_selections"),
            "Filter selections by regex, removing matching (Alt+K)",
        ) { editor -> HelixSearchManager.startRemoveSelections(editor) },
        HelixCommandItem(
            "ensure-selections-forward",
            listOf("ensure_selections_forward"),
            "Flip backward selections forward (Alt+:)",
        ) { editor -> HelixActions.ensureSelectionsForward(editor) },
        HelixCommandItem(
            "merge-selections",
            listOf("merge_selections", "merge_consecutive_selections"),
            "Merge contiguous or overlapping selections (Alt+_)",
        ) { editor -> HelixActions.mergeSelections(editor) },
        HelixCommandItem(
            "merge-all-selections",
            listOf("merge_all_selections"),
            "Merge all selections into single span (Alt+-)",
        ) { editor -> HelixActions.mergeAllSelections(editor) },
        HelixCommandItem(
            "join-selections-space",
            listOf("join_selections_space"),
            "Join lines and select inserted space (Alt+J)",
        ) { editor -> HelixActions.joinLines(editor, selectSpace = true) },
        HelixCommandItem(
            "delete-noyank",
            listOf("delete_noyank"),
            "Delete selection without yanking (Alt+d)",
        ) { editor -> HelixActions.deleteSelectionNoYank(editor) },
        HelixCommandItem(
            "change-noyank",
            listOf("change_noyank"),
            "Change selection without yanking (Alt+c)",
        ) { editor -> HelixActions.changeSelectionNoYank(editor) },
        HelixCommandItem(
            "yank-to-clipboard",
            listOf("yank_to_clipboard", "clipboard-yank"),
            "Yank active selections to system clipboard (space + y)",
        ) { editor -> HelixActions.yankSelection(editor, register = '+') },
        HelixCommandItem(
            "yank-main-selection-to-clipboard",
            listOf("yank_main_selection_to_clipboard", "clipboard-yank-primary"),
            "Yank main selection to system clipboard (space + Y)",
        ) { editor -> HelixActions.yankMainSelection(editor, register = '+') },
        HelixCommandItem(
            "repeat-last-motion",
            listOf("repeat_last_motion"),
            "Repeat last motion (Alt+.)",
        ) { editor -> HelixActions.repeatLastMotion(editor) },
        HelixCommandItem(
            "rotate-selection-contents-forward",
            listOf("rotate_selections_contents_forward"),
            "Cycle text contents forward without moving carets (Alt+))",
        ) { editor -> HelixActions.rotateSelectionsContents(editor, forward = true) },
        HelixCommandItem(
            "rotate-selection-contents-backward",
            listOf("rotate_selections_contents_backward"),
            "Cycle text contents backward without moving carets (Alt+()",
        ) { editor -> HelixActions.rotateSelectionsContents(editor, forward = false) },
        HelixCommandItem(
            "reverse-selection-contents",
            listOf("reverse_selection_contents", "reverse-selections-contents", "reverse_selections_contents"),
            "Reverse text contents between active selections",
        ) { editor -> HelixActions.reverseSelectionsContents(editor) },
        HelixCommandItem(
            "select-next-occurrence",
            listOf("add_selection_next", "select-next", "select_next_occurrence"),
            "Add cursor at next occurrence of selection / word",
        ) { editor -> HelixActions.addSelectionNext(editor) },
        HelixCommandItem(
            "select-prev-occurrence",
            listOf("add_selection_prev", "select-prev", "select_prev_occurrence"),
            "Add cursor at previous occurrence of selection / word",
        ) { editor -> HelixActions.addSelectionPrev(editor) },
        HelixCommandItem(
            "skip-next-occurrence",
            listOf("skip_selection_next", "skip-next", "skip_next_occurrence"),
            "Drop current primary selection and jump to next occurrence",
        ) { editor -> HelixActions.skipSelectionNext(editor) },
        HelixCommandItem(
            "skip-prev-occurrence",
            listOf("skip_selection_prev", "skip-prev", "skip_prev_occurrence"),
            "Drop current primary selection and jump to previous occurrence",
        ) { editor -> HelixActions.skipSelectionPrev(editor) },
        HelixCommandItem(
            "select-all-occurrences",
            listOf("select_all_occurrences", "select-all-matches", "select_all_matches"),
            "Select all occurrences of selection / word across buffer",
        ) { editor -> HelixActions.selectAllOccurrences(editor) },
        HelixCommandItem(
            "add-caret-word",
            listOf("add_caret_to_word", "add-caret-to-word"),
            "Add carets across visible words via jump badges (gW, Tab switches target mode)",
        ) { editor ->
            jp.titze.intellij.helix.motion.HelixJumpToWord.start(
                editor,
                jp.titze.intellij.helix.motion.HelixJumpToWord.JumpMode.ADD_CARET,
            )
        },
        HelixCommandItem(
            "goto-subword",
            listOf("goto_subword", "jump-subword"),
            "Jump to visible CamelCase / snake_case subword via badges",
        ) { editor ->
            jp.titze.intellij.helix.motion.HelixJumpToWord.start(
                editor,
                jp.titze.intellij.helix.motion.HelixJumpToWord.JumpMode.GOTO_WORD,
                jp.titze.intellij.helix.motion.JumpTargetKind.SUBWORD,
            )
        },
        HelixCommandItem(
            "add-caret-subword",
            listOf("add_caret_to_subword", "add_caret_subword", "add-caret-to-subword"),
            "Add carets across visible CamelCase / snake_case subwords via jump badges",
        ) { editor ->
            jp.titze.intellij.helix.motion.HelixJumpToWord.start(
                editor,
                jp.titze.intellij.helix.motion.HelixJumpToWord.JumpMode.ADD_CARET,
                jp.titze.intellij.helix.motion.JumpTargetKind.SUBWORD,
            )
        },
        HelixCommandItem(
            "add-caret-line-start",
            listOf("add_caret_to_line_start", "add_caret_line_start", "add-caret-to-line-start"),
            "Add carets at first non-whitespace of visible lines via jump badges",
        ) { editor ->
            jp.titze.intellij.helix.motion.HelixJumpToWord.start(
                editor,
                jp.titze.intellij.helix.motion.HelixJumpToWord.JumpMode.ADD_CARET,
                jp.titze.intellij.helix.motion.JumpTargetKind.LINE_START,
            )
        },
        HelixCommandItem(
            "add-caret-line-end",
            listOf("add_caret_to_line_end", "add_caret_line_end", "add-caret-to-line-end"),
            "Add carets at end of visible lines via jump badges",
        ) { editor ->
            jp.titze.intellij.helix.motion.HelixJumpToWord.start(
                editor,
                jp.titze.intellij.helix.motion.HelixJumpToWord.JumpMode.ADD_CARET,
                jp.titze.intellij.helix.motion.JumpTargetKind.LINE_END,
            )
        },
        HelixCommandItem(
            "yank-diagnostic",
            listOf("yank_diagnostic", "yank-diag", "yank_diag"),
            "Yank diagnostic under cursor to clipboard and active register",
        ) { editor -> HelixActions.yankDiagnostic(editor) },
        HelixCommandItem(
            "reset-diff-change",
            listOf(
                "reset_diff_change",
                "diffget",
                "diffg",
                "rollback-hunk",
                "rollback_hunk",
                "revert-hunk",
                "revert_hunk",
            ),
            "Revert VCS git hunk under cursor (Vcs.RollbackChangedLines)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Vcs.RollbackChangedLines", editor)
            }
        },
        HelixCommandItem(
            "reflow",
            listOf("reflow-paragraph", "fill-paragraph"),
            "Hard-wrap selected lines or comments to editor column margin (FillParagraph)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("FillParagraph", editor)
            }
        },
        HelixCommandItem(
            "clear-register",
            listOf("clear_register"),
            "Clear contents of a specific register or all registers",
        ) { _ -> HelixRegisterManager.clear() },
        HelixCommandItem(
            "copy-path",
            listOf("copy_path", "copy-absolute-path", "copy_absolute_path"),
            "Copy absolute file path to clipboard (CopyAbsolutePath)",
        ) { editor ->
            HelixActionDelegate.executeAction("CopyAbsolutePath", editor)
        },
        HelixCommandItem(
            "copy-relative-path",
            listOf("copy_relative_path"),
            "Copy content root relative file path to clipboard (CopyContentRootPath)",
        ) { editor ->
            HelixActionDelegate.executeAction("CopyContentRootPath", editor)
        },
        HelixCommandItem(
            "copy-reference",
            listOf("copy_reference", "copy-symbol"),
            "Copy symbol reference to clipboard (CopyReferencePopup)",
        ) { editor ->
            HelixActionDelegate.executeAction("CopyReferencePopup", editor) ||
                HelixActionDelegate.executeAction("CopyReference", editor)
        },
        HelixCommandItem(
            "file-explorer-buffer",
            listOf(
                "file_explorer_buffer",
                "file-explorer-in-current-buffer-directory",
                "file_explorer_in_current_buffer_directory",
            ),
            "Open project explorer focused on current buffer directory (space + E)",
        ) { editor -> HelixActionDelegate.executeAction("SelectInProjectView", editor) },
        HelixCommandItem(
            "extend-to-line-bounds",
            listOf("extend_to_line_bounds", "extend_line_below"),
            "Extend selection to whole line bounds (X)",
        ) { editor -> HelixMotions.extendToLineBounds(editor) },
        HelixCommandItem(
            "shrink-to-line-bounds",
            listOf("shrink_to_line_bounds"),
            "Shrink selection to line bounds excluding line breaks (Alt+x)",
        ) { editor -> HelixMotions.shrinkToLineBounds(editor) },
        HelixCommandItem(
            "record-macro",
            listOf("macro-record"),
            "Start or stop recording a keyboard macro (Q)",
        ) { editor ->
            HelixActionDelegate.executeAction("StartStopMacroRecording", editor)
            HelixStateManager.getOrCreate(editor).notifyListeners()
        },
        HelixCommandItem(
            "replay-macro",
            listOf("macro-play", "playback-macro"),
            "Replay the last recorded keyboard macro (q)",
        ) { editor ->
            HelixActionDelegate.executeAction("PlaybackLastMacro", editor)
        },
        HelixCommandItem(
            "sort",
            emptyList(),
            "Sort selection contents (multi-caret) or lines alphabetically",
        ) { editor ->
            HelixActions.sortSelections(editor, reverse = false, numeric = false)
        },
        HelixCommandItem(
            "sort-reverse",
            listOf("sort -r", "sort_reverse"),
            "Sort selection contents (multi-caret) or lines in reverse",
        ) { editor ->
            HelixActions.sortSelections(editor, reverse = true, numeric = false)
        },
        HelixCommandItem(
            "sort-numeric",
            listOf("sort -n", "sort_numeric"),
            "Sort selection contents (multi-caret) or lines numerically",
        ) { editor ->
            HelixActions.sortSelections(editor, reverse = false, numeric = true)
        },
        HelixCommandItem(
            "sort-numeric-reverse",
            listOf("sort -rn", "sort -nr", "sort_numeric_reverse"),
            "Sort selection contents (multi-caret) or lines numerically in reverse",
        ) { editor ->
            HelixActions.sortSelections(editor, reverse = true, numeric = true)
        },
        HelixCommandItem(
            "terminal",
            listOf("sh"),
            "Open / toggle built-in terminal (ActivateTerminalToolWindow)",
        ) { editor ->
            HelixActionDelegate.executeAction("ActivateTerminalToolWindow", editor)
        },
        HelixCommandItem("pwd", emptyList(), "Display current working directory") { editor ->
            HelixDirectoryManager.printWorkingDirectory(editor)
        },
        HelixCommandItem("cd", emptyList(), "Change working directory") { editor ->
            HelixDirectoryManager.changeDirectory("", editor)
        },
        HelixCommandItem(
            "goto-line-start",
            listOf("goto_line_start", "line-start"),
            "Move cursor to line start (Ctrl+a, gh)",
        ) { editor -> HelixActionDelegate.executeAction("EditorLineStart", editor) },
        HelixCommandItem(
            "goto-line-end",
            listOf("goto_line_end", "line-end"),
            "Move cursor to line end (Ctrl+e, gl)",
        ) { editor -> HelixActionDelegate.executeAction("EditorLineEnd", editor) },
        HelixCommandItem(
            "delete-char-backward",
            listOf("delete_char_backward"),
            "Delete character backward (Ctrl+h, Backspace)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("EditorBackSpace", editor)
            }
        },
        HelixCommandItem(
            "delete-char-forward",
            listOf("delete_char_forward"),
            "Delete character forward (Ctrl+d, Delete)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("EditorDelete", editor)
            }
        },
        HelixCommandItem(
            "delete-word-backward",
            listOf("delete_word_backward"),
            "Delete previous word (Ctrl+w, Alt+Backspace)",
        ) { editor -> HelixActions.deleteWordBackward(editor) },
        HelixCommandItem(
            "delete-word-forward",
            listOf("delete_word_forward"),
            "Delete next word (Alt+d, Alt+Delete)",
        ) { editor -> HelixActions.deleteWordForward(editor) },
        HelixCommandItem(
            "kill-to-line-start",
            listOf("kill_to_line_start"),
            "Delete from cursor to line start (Ctrl+u)",
        ) { editor -> HelixActions.killToLineStart(editor) },
        HelixCommandItem(
            "kill-to-line-end",
            listOf("kill_to_line_end"),
            "Delete from cursor to line end (Ctrl+k)",
        ) { editor -> HelixActions.killToLineEnd(editor) },
        HelixCommandItem(
            "completion",
            listOf("complete"),
            "Trigger code completion menu (Ctrl+x)",
        ) { editor -> HelixActionDelegate.executeAction("CodeCompletion", editor) },
        HelixCommandItem(
            "signature-help",
            listOf("signature_help", "param-info", "parameter-info"),
            "Show signature help / parameter info (Ctrl+p)",
        ) { editor -> HelixActionDelegate.executeAction("ParameterInfo", editor) },
        HelixCommandItem(
            "select_prev_sibling",
            listOf("select-prev-sibling"),
            "Select previous sibling AST element (Alt+p, Alt+Left)",
        ) { editor -> HelixActions.selectPrevSibling(editor) },
        HelixCommandItem(
            "select_next_sibling",
            listOf("select-next-sibling"),
            "Select next sibling AST element (Alt+n, Alt+Right)",
        ) { editor -> HelixActions.selectNextSibling(editor) },
        HelixCommandItem(
            "move_parent_node_start",
            listOf("move-parent-node-start"),
            "Move or extend to start of parent AST node (Alt+b)",
        ) { editor -> HelixActions.moveParentNodeStart(editor) },
        HelixCommandItem(
            "move_parent_node_end",
            listOf("move-parent-node-end"),
            "Move or extend to end of parent AST node (Alt+e)",
        ) { editor -> HelixActions.moveParentNodeEnd(editor) },
        HelixCommandItem(
            "select_all_siblings",
            listOf("select-all-siblings"),
            "Select all sibling AST elements (Alt+a)",
        ) { editor -> HelixActions.selectAllSiblings(editor) },
        HelixCommandItem(
            "select_all_children",
            listOf("select-all-children"),
            "Select all direct children nodes (Alt+I)",
        ) { editor -> HelixActions.selectAllChildren(editor) },
        HelixCommandItem(
            "open",
            listOf("edit", "e", "file-picker", "file_picker"),
            "Open file picker or open file by path",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoFile", editor) ||
                HelixActionDelegate.executeAction("SearchEverywhere", editor)
        },
        HelixCommandItem(
            "file-picker-in-current-directory",
            listOf("file_picker_in_current_directory"),
            "Open file picker in current directory",
        ) { editor ->
            HelixKeyHandler.recordJump(editor)
            HelixDirectoryFilePickerPopup.show(editor)
        },
        HelixCommandItem("buffer", listOf("b"), "Open buffer switcher (RecentFiles)") { editor ->
            HelixActionDelegate.executeAction("RecentFiles", editor)
        },
        HelixCommandItem("find", emptyList(), "Find in project files (FindInPath)") { editor ->
            HelixActionDelegate.executeAction("FindInPath", editor)
        },
        HelixCommandItem("buffer-close", listOf("bc", "bclose"), "Close active editor tab") { editor ->
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem(
            "buffer-close-others",
            listOf("bco", "bcloseother"),
            "Close all other editor tabs",
        ) { editor ->
            HelixActionDelegate.executeAction("CloseAllEditorsButActive", editor)
        },
        HelixCommandItem("buffer-close-all", listOf("bca", "bcloseall"), "Close all editor tabs") { editor ->
            HelixActionDelegate.executeAction("CloseAllEditors", editor)
        },
        HelixCommandItem(
            "close-to-right",
            listOf("close-right", "buffer-close-right", "bcr"),
            "Close editor tabs to the right of active tab (CloseAllToTheRight)",
        ) { editor ->
            HelixActionDelegate.executeAction("CloseAllToTheRight", editor)
        },
        HelixCommandItem(
            "close-unmodified",
            listOf("buffer-close-unmodified", "bcu"),
            "Close all unmodified editor tabs (CloseAllUnmodifiedEditors)",
        ) { editor ->
            HelixActionDelegate.executeAction("CloseAllUnmodifiedEditors", editor)
        },
        HelixCommandItem("buffer-next", listOf("bn"), "Switch to next editor tab") { editor ->
            HelixFileNavigation.gotoNextBuffer(editor)
        },
        HelixCommandItem("buffer-previous", listOf("bp"), "Switch to previous editor tab") { editor ->
            HelixFileNavigation.gotoPreviousBuffer(editor)
        },
        HelixCommandItem("new", listOf("n"), "Create new scratch file / buffer") { editor ->
            HelixSplitActions.openScratch(editor)
        },
        HelixCommandItem(
            "new-buffer",
            listOf("new_buffer", "scratch-buffer", "scratch_buffer"),
            "Create instant plain-text scratch buffer (NewScratchBuffer)",
        ) { editor ->
            HelixSplitActions.openScratch(editor, "NewScratchBuffer")
        },
        HelixCommandItem(
            "reopen-closed-tab",
            listOf("reopen", "reopen_closed_tab", "reopen-tab", "undo-close-tab"),
            "Reopen last closed editor tab (ReopenClosedTab)",
        ) { editor ->
            HelixActionDelegate.executeAction("ReopenClosedTab", editor)
        },
        HelixCommandItem(
            "pipe",
            listOf("shell-pipe", "shell_pipe"),
            "Pipe selections into shell command and replace",
        ) { editor -> HelixSearchManager.startShellPipe(editor) },
        HelixCommandItem(
            "pipe-to",
            listOf("shell-pipe-to", "shell_pipe_to"),
            "Pipe selections into shell command ignoring output",
        ) { editor -> HelixSearchManager.startShellPipeTo(editor) },
        HelixCommandItem(
            "insert-output",
            listOf("insert_output", "shell_insert_output"),
            "Insert shell output before selections",
        ) { editor -> HelixSearchManager.startShellInsert(editor) },
        HelixCommandItem(
            "append-output",
            listOf("append_output", "shell_append_output"),
            "Append shell output after selections",
        ) { editor -> HelixSearchManager.startShellAppend(editor) },
        HelixCommandItem(
            "keep-pipe",
            listOf("keep_pipe", "shell_keep_pipe"),
            "Filter selections through shell command exit code",
        ) { editor -> HelixSearchManager.startShellKeepPipe(editor) },
        HelixCommandItem(
            "run-shell-command",
            listOf("run_shell_command"),
            "Run a shell command asynchronously",
        ) { editor -> HelixActionDelegate.executeAction("ActivateTerminalToolWindow", editor) },
        HelixCommandItem(
            "dap-toggle-breakpoint",
            listOf("dap_toggle_breakpoint", "breakpoint", "toggle-breakpoint"),
            "Toggle line breakpoint (space + G b)",
        ) { editor -> HelixActionDelegate.executeAction("ToggleLineBreakpoint", editor) },
        HelixCommandItem(
            "dap-continue",
            listOf("dap_continue", "continue", "resume"),
            "Continue / resume program execution (space + G c)",
        ) { editor -> HelixActionDelegate.executeAction("Resume", editor) },
        HelixCommandItem(
            "dap-step-in",
            listOf("dap_step_in", "step-in"),
            "Step into function / method (space + G s)",
        ) { editor -> HelixActionDelegate.executeAction("StepInto", editor) },
        HelixCommandItem(
            "dap-next",
            listOf("dap_next", "step-over", "next"),
            "Step over next statement (space + G n)",
        ) { editor -> HelixActionDelegate.executeAction("StepOver", editor) },
        HelixCommandItem(
            "dap-step-out",
            listOf("dap_step_out", "step-out"),
            "Step out of current stack frame (space + G o)",
        ) { editor -> HelixActionDelegate.executeAction("StepOut", editor) },
        HelixCommandItem(
            "dap-terminate",
            listOf("dap_terminate"),
            "Terminate debug session (space + G t)",
        ) { editor -> HelixActionDelegate.executeAction("Stop", editor) },
        HelixCommandItem(
            "dap-restart",
            listOf("dap_restart", "restart"),
            "Restart debugging session (space + G r)",
        ) { editor -> HelixActionDelegate.executeAction("Rerun", editor) },
        HelixCommandItem(
            "dap-pause",
            listOf("dap_pause", "pause"),
            "Pause program execution (space + G p)",
        ) { editor -> HelixActionDelegate.executeAction("Pause", editor) },
        HelixCommandItem(
            "dap-launch",
            listOf("dap_launch", "debug"),
            "Launch active debug target (space + G l)",
        ) { editor -> HelixActionDelegate.executeAction("Debug", editor) },
        HelixCommandItem(
            "dap-variables",
            listOf("dap_variables", "variables", "dap-ui"),
            "Show debug panel and variables (space + G v)",
        ) { editor -> HelixActionDelegate.executeAction("ActivateDebugToolWindow", editor) },
        HelixCommandItem(
            "dap-evaluate",
            listOf("dap_evaluate", "evaluate", "eval"),
            "Evaluate expression popup (space + G k)",
        ) { editor -> HelixActionDelegate.executeAction("EvaluateExpression", editor) },
        HelixCommandItem(
            "dap-edit-condition",
            listOf("dap_edit_condition", "edit-breakpoint"),
            "Edit breakpoint condition and log (space + G e)",
        ) { editor -> HelixActionDelegate.executeAction("EditBreakpoint", editor) },
        HelixCommandItem(
            "dap-view-breakpoints",
            listOf("dap_view_breakpoints", "breakpoints", "list-breakpoints"),
            "View all breakpoints (space + G B)",
        ) { editor -> HelixActionDelegate.executeAction("ViewBreakpoints", editor) },
        HelixCommandItem(
            "run",
            listOf("run-context", "run_context"),
            "Run context configuration or file (RunClass)",
        ) { editor ->
            HelixActionDelegate.executeAction("RunClass", editor) ||
                HelixActionDelegate.executeAction("Run", editor)
        },
        HelixCommandItem(
            "run-target",
            listOf("run_target"),
            "Run active configuration (Run)",
        ) { editor ->
            HelixActionDelegate.executeAction("Run", editor)
        },
        HelixCommandItem(
            "rerun",
            listOf("rerun-test", "rerun_test"),
            "Rerun last execution (Rerun)",
        ) { editor ->
            HelixActionDelegate.executeAction("Rerun", editor)
        },
        HelixCommandItem(
            "test-run",
            listOf("test_run", "test-at-caret"),
            "Run test method or class at caret (RunClass / Run)",
        ) { editor ->
            HelixActionDelegate.executeAction("RunClass", editor) ||
                HelixActionDelegate.executeAction("Run", editor)
        },
        HelixCommandItem(
            "test-debug",
            listOf("test_debug"),
            "Debug test method or class at caret (DebugClass / Debug)",
        ) { editor ->
            HelixActionDelegate.executeAction("DebugClass", editor) ||
                HelixActionDelegate.executeAction("Debug", editor)
        },
        HelixCommandItem(
            "test-rerun-failed",
            listOf("test_rerun_failed", "rerun-failed"),
            "Rerun failed tests (RerunFailedTests)",
        ) { editor ->
            HelixActionDelegate.executeAction("RerunFailedTests", editor)
        },
        HelixCommandItem(
            "test-coverage",
            listOf("test_coverage", "coverage"),
            "Run test with coverage (RunCoverage / Coverage)",
        ) { editor ->
            HelixActionDelegate.executeAction("RunCoverage", editor) ||
                HelixActionDelegate.executeAction("Coverage", editor)
        },
        HelixCommandItem(
            "build",
            listOf("make", "compile"),
            "Build project / compile dirty files (CompileDirty)",
        ) { editor ->
            HelixActionDelegate.executeAction("CompileDirty", editor) ||
                HelixActionDelegate.executeAction("Make", editor)
        },
        HelixCommandItem(
            "stop",
            listOf("terminate", "kill"),
            "Stop running or debugging process (Stop)",
        ) { editor ->
            HelixActionDelegate.executeAction("Stop", editor)
        },
        HelixCommandItem(
            "blame",
            listOf("annotate", "git-blame", "git_blame"),
            "Toggle Git blame annotations (Annotate)",
        ) { editor ->
            HelixActionDelegate.executeAction("Annotate", editor)
        },
        HelixCommandItem(
            "diff",
            listOf("show-diff", "show_diff", "git-diff"),
            "Compare file with repository version (Compare.SameVersion)",
        ) { editor ->
            HelixActionDelegate.executeAction("Compare.SameVersion", editor) ||
                HelixActionDelegate.executeAction("Diff.ShowDiff", editor)
        },
        HelixCommandItem(
            "commit",
            listOf("git-commit", "git_commit"),
            "Open Git commit dialog or tool window (CheckinProject)",
        ) { editor ->
            HelixActionDelegate.executeAction("CheckinProject", editor)
        },
        HelixCommandItem(
            "push",
            listOf("git-push", "git_push"),
            "Push commits to remote repository (Vcs.Push)",
        ) { editor ->
            HelixActionDelegate.executeAction("Vcs.Push", editor)
        },
        HelixCommandItem(
            "pull",
            listOf("git-pull", "git_pull", "update-project"),
            "Update project / pull from remote (Vcs.UpdateProject)",
        ) { editor ->
            HelixActionDelegate.executeAction("Vcs.UpdateProject", editor)
        },
        HelixCommandItem(
            "vcs-log",
            listOf("git-log", "git_log"),
            "Show VCS / Git log (Vcs.Show.Log)",
        ) { editor ->
            HelixActionDelegate.executeAction("Vcs.Show.Log", editor)
        },
        HelixCommandItem(
            "branches",
            listOf("git-branches", "git_branches", "git-branch", "git_branch"),
            "Open Git branches popup (Git.Branches)",
        ) { editor ->
            HelixActionDelegate.executeAction("Git.Branches", editor) ||
                HelixActionDelegate.executeAction("Vcs.Branches", editor)
        },
        HelixCommandItem(
            "file-history",
            listOf("file_history", "history", "git-history"),
            "Show Git/VCS file history (Vcs.ShowTabbedFileHistory)",
        ) { editor ->
            HelixActionDelegate.executeAction("Vcs.ShowTabbedFileHistory", editor) ||
                HelixActionDelegate.executeAction("Vcs.ShowHistory", editor)
        },
        HelixCommandItem(
            "stash",
            listOf("git-stash", "git_stash"),
            "Git stash changes (Git.Stash)",
        ) { editor ->
            HelixActionDelegate.executeAction("Git.Stash", editor)
        },
        HelixCommandItem(
            "unstash",
            listOf("git-unstash", "git_unstash"),
            "Git unstash changes (Git.Unstash)",
        ) { editor ->
            HelixActionDelegate.executeAction("Git.Unstash", editor)
        },
        HelixCommandItem(
            "extract-variable",
            listOf("var", "extract_variable"),
            "Extract selection into variable (space + m v)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("IntroduceVariable", editor)
            }
        },
        HelixCommandItem(
            "extract-method",
            listOf("method", "extract_method"),
            "Extract selection into method / function (space + m m)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("ExtractMethod", editor)
            }
        },
        HelixCommandItem(
            "extract-constant",
            listOf("const", "extract_constant"),
            "Extract selection into constant field (space + m c)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("IntroduceConstant", editor)
            }
        },
        HelixCommandItem(
            "extract-field",
            listOf("field", "extract_field"),
            "Extract expression into class field (space + m f)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("IntroduceField", editor)
            }
        },
        HelixCommandItem(
            "extract-parameter",
            listOf("param", "extract_parameter"),
            "Turn expression into parameter (space + m p)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("IntroduceParameter", editor)
            }
        },
        HelixCommandItem(
            "inline",
            listOf("inline-variable", "inline_variable"),
            "Inline variable, method, or constant (space + m i)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Inline", editor)
            }
        },
        HelixCommandItem(
            "change-signature",
            listOf("cs", "change_signature"),
            "Refactor signature and parameters (space + m s)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("ChangeSignature", editor)
            }
        },
        HelixCommandItem(
            "move",
            listOf("move-element", "move_element"),
            "Move symbol or file (space + m M)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Move", editor)
            }
        },
        HelixCommandItem(
            "override",
            listOf("override-methods", "override_methods"),
            "Override superclass methods (space + m o)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("OverrideMethods", editor)
            }
        },
        HelixCommandItem(
            "implement",
            listOf("implement-methods", "implement_methods"),
            "Implement interface methods (space + m I)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("ImplementMethods", editor)
            }
        },
        HelixCommandItem(
            "surround-with",
            listOf("surround", "surround_with"),
            "Surround selection with template (space + m w)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("SurroundWith", editor)
            }
        },
        HelixCommandItem(
            "safe-delete",
            listOf("safe_delete", "safedelete"),
            "Safely delete unused symbols with usage checking (space + m d)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("SafeDelete", editor)
            }
        },
        HelixCommandItem(
            "pull-up",
            listOf("pull_up", "pullup", "members-pull-up"),
            "Pull members up to superclass or interface (space + m u)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("MembersPullUp", editor)
            }
        },
        HelixCommandItem(
            "push-down",
            listOf("push_down", "pushdown", "push-members-down"),
            "Push members down to subclasses (space + m D)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("PushMembersDown", editor)
            }
        },
        HelixCommandItem(
            "refactor-this",
            listOf("refactor"),
            "Open Refactor This popup menu (space + m ?)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Refactorings.QuickListPopupAction", editor)
            }
        },
        HelixCommandItem(
            "goto-implementation",
            listOf("goto_implementation", "implementation"),
            "Jump to implementation (gi)",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoImplementation", editor)
        },
        HelixCommandItem(
            "goto-type-definition",
            listOf("goto_type_definition", "type-definition", "type_definition"),
            "Jump to type definition (gy)",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoTypeDeclaration", editor)
        },
        HelixCommandItem(
            "goto-reference",
            listOf("goto_reference", "reference", "references"),
            "Find symbol references / usages (gr)",
        ) { editor ->
            HelixActionDelegate.executeAction("FindUsages", editor)
        },
        HelixCommandItem(
            "show-usages",
            listOf("usages-popup", "show_usages"),
            "Show symbol usages in floating popup (ShowUsages)",
        ) { editor ->
            HelixActionDelegate.executeAction("ShowUsages", editor)
        },
        HelixCommandItem(
            "recent-locations",
            listOf("locations", "recent_locations", "recents"),
            "Show recent visited and edited locations popup (RecentLocations)",
        ) { editor ->
            HelixActionDelegate.executeAction("RecentLocations", editor)
        },
        HelixCommandItem(
            "goto-super",
            listOf("goto_super", "super"),
            "Navigate to super method or class (GotoSuperMethod)",
        ) { editor ->
            HelixActionDelegate.executeAction("GotoSuperMethod", editor)
        },
        HelixCommandItem(
            "call-hierarchy",
            listOf("call_hierarchy"),
            "Open Call Hierarchy tool window (CallHierarchy)",
        ) { editor ->
            HelixActionDelegate.executeAction("CallHierarchy", editor)
        },
        HelixCommandItem(
            "type-hierarchy",
            listOf("type_hierarchy", "hierarchy"),
            "Open Type Hierarchy tool window (TypeHierarchy)",
        ) { editor ->
            HelixActionDelegate.executeAction("TypeHierarchy", editor)
        },
        HelixCommandItem(
            "file-structure",
            listOf("file_structure", "structure"),
            "Open file structure outline (FileStructurePopup)",
        ) { editor ->
            HelixActionDelegate.executeAction("FileStructurePopup", editor)
        },
        HelixCommandItem(
            "generate",
            listOf("gen", "generate-code", "generate_code"),
            "Generate constructors, getters, setters, etc. (Generate, space + m g)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Generate", editor)
            }
        },
        HelixCommandItem(
            "replace-in-path",
            listOf("replace_in_path", "replace-in-files"),
            "Find and replace in project files (ReplaceInPath)",
        ) { editor ->
            HelixActionDelegate.executeAction("ReplaceInPath", editor)
        },
    )

    val LIST = buildList {
        addAll(this@HelixBuiltinCommands.BASE_LIST)
        addAll(HelixBuiltinToggleCommands.LIST)
        addAll(HelixTransformCommands.LIST)
        addAll(HelixScratchpadCommands.LIST)
    }
}
