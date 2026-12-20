// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ex.EditorSettingsExternalizable
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixFileOperations
import jp.titze.intellij.helix.action.HelixReflowActions
import jp.titze.intellij.helix.action.HelixRegexSubstitutionEngine
import jp.titze.intellij.helix.action.HelixScratchpadActions
import jp.titze.intellij.helix.action.HelixShellActions
import jp.titze.intellij.helix.action.HelixSplitActions
import jp.titze.intellij.helix.action.HelixVisualToggleActions
import jp.titze.intellij.helix.action.ScratchpadSplitDirection
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.config.HelixEditorOptions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.history.HelixTimeUndoService
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.motion.HelixFileNavigation
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixBufferPickerMode
import jp.titze.intellij.helix.settings.HelixDiagnosticsPickerMode
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixLineNumberMode
import jp.titze.intellij.helix.settings.HelixScratchSplitMode
import jp.titze.intellij.helix.settings.HelixSearchUiMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.ui.HelixBufferPickerPopup
import jp.titze.intellij.helix.ui.HelixDiagnosticsPickerPopup
import jp.titze.intellij.helix.ui.HelixJumplistPopup
import jp.titze.intellij.helix.ui.HelixSearchManager
import java.io.File

data class HelixCommandItem(
    val name: String,
    val aliases: List<String>,
    val description: String,
    val action: (Editor) -> Unit,
) {
    val nameLower: String = name.lowercase()
    val aliasesLower: List<String> = aliases.map { it.lowercase() }
    val descriptionLower: String = description.lowercase()
    val nameWords: List<String> = nameLower.split('-', '_')
    val aliasWords: List<List<String>> = aliasesLower.map { it.split('-', '_') }
    val descriptionWords: List<String> = descriptionLower
        .split(' ', '(', ')', '/', ',', '.')
        .filter { it.isNotEmpty() }

    fun matches(query: String): Boolean = matchesNormalized(query.lowercase())

    internal fun matchesNormalized(q: String): Boolean {
        if (q.isEmpty()) return true
        if (nameLower.contains(q)) return true
        if (aliasesLower.any { it.contains(q) }) return true
        if (descriptionLower.contains(q)) return true
        return false
    }

    internal fun matchScoreNormalized(q: String): Int {
        if (q.isEmpty()) return 0
        return scoreExactOrPrefix(q)
            ?: scoreWordMatch(q)
            ?: scoreSubstringMatch(q)
            ?: scoreDescriptionMatch(q)
            ?: Int.MAX_VALUE
    }

    private fun scoreExactOrPrefix(q: String): Int? {
        if (nameLower == q) return SCORE_EXACT_NAME
        if (aliasesLower.contains(q)) return SCORE_EXACT_ALIAS
        if (nameLower.startsWith(q)) return SCORE_PREFIX_NAME + name.length
        val prefixAlias = aliasesLower.firstOrNull { it.startsWith(q) }
        if (prefixAlias != null) return SCORE_PREFIX_ALIAS + prefixAlias.length
        return null
    }

    private fun scoreWordMatch(q: String): Int? {
        if (nameWords.any { it.startsWith(q) }) return SCORE_WORD_NAME + name.length
        val aliasIndex = aliasWords.indexOfFirst { words -> words.any { it.startsWith(q) } }
        if (aliasIndex >= 0) return SCORE_WORD_ALIAS + aliases[aliasIndex].length
        return null
    }

    private fun scoreSubstringMatch(q: String): Int? {
        val nameIndex = nameLower.indexOf(q)
        if (nameIndex >= 0) return SCORE_SUBSTRING_NAME + nameIndex + name.length
        var minIndex: Int? = null
        for (alias in aliasesLower) {
            val idx = alias.indexOf(q)
            if (idx >= 0) {
                minIndex = minOf(minIndex ?: Int.MAX_VALUE, idx)
            }
        }
        if (minIndex != null) return SCORE_SUBSTRING_ALIAS + minIndex
        return null
    }

    private fun scoreDescriptionMatch(q: String): Int? {
        if (descriptionWords.any { it.startsWith(q) }) return SCORE_DESC_WORD
        if (descriptionLower.contains(q)) return SCORE_DESC_SUBSTRING
        return null
    }

    val displayCommand: String
        get() = if (aliases.isNotEmpty()) ":$name (:${aliases.joinToString(", :")})" else ":$name"

    companion object {
        private const val SCORE_EXACT_NAME = 0
        private const val SCORE_EXACT_ALIAS = 10
        private const val SCORE_PREFIX_NAME = 20
        private const val SCORE_PREFIX_ALIAS = 30
        private const val SCORE_WORD_NAME = 40
        private const val SCORE_WORD_ALIAS = 50
        private const val SCORE_SUBSTRING_NAME = 60
        private const val SCORE_SUBSTRING_ALIAS = 70
        private const val SCORE_DESC_WORD = 80
        private const val SCORE_DESC_SUBSTRING = 90
    }
}

object HelixCommands {

    private val VIM_COMPAT_COMMANDS =
        setOf("u", "update", "xit", "exit", "only", "clo", "wmaximize", "diffget", "diffg")

    val COMMANDS = HelixBuiltinCommands.LIST

    fun filterCommands(query: String): List<HelixCommandItem> {
        val visibleCommands = if (HelixSettings.instance.vimCompatCommands) {
            COMMANDS
        } else {
            COMMANDS.filterNot { it.name.lowercase() in VIM_COMPAT_COMMANDS }
        }
        val q = query.trim().removePrefix(":")
        if (q.isEmpty()) return visibleCommands
        val qLower = q.lowercase()
        val fullMatches = filterCommandsNormalized(visibleCommands, qLower)
        if (fullMatches.isNotEmpty() || !qLower.contains(' ')) {
            return fullMatches
        }
        val baseToken = qLower.substringBefore(' ')
        if (baseToken.isEmpty()) return visibleCommands
        return filterCommandsNormalized(visibleCommands, baseToken)
    }

    private fun filterCommandsNormalized(commands: List<HelixCommandItem>, qLower: String): List<HelixCommandItem> =
        commands
            .mapNotNull { cmd ->
                if (!cmd.matchesNormalized(qLower)) return@mapNotNull null
                val score = cmd.matchScoreNormalized(qLower)
                if (score != Int.MAX_VALUE) cmd to score else null
            }
            .sortedBy { it.second }
            .map { it.first }

    fun execute(cmd: String, editor: Editor) {
        val cleanCmd = cmd.trim().removePrefix(":")

        val parts = cleanCmd.split(Regex("\\s+"), limit = 2)
        val baseCmd = parts[0].lowercase()
        val arg = if (parts.size > 1) parts[1].trim() else ""

        if (!HelixSettings.instance.vimCompatCommands && baseCmd in VIM_COMPAT_COMMANDS) {
            return
        }

        if (executeSpecialCommand(cleanCmd, baseCmd, arg, editor)) {
            return
        }

        if (executeArgCommand(baseCmd, arg, editor) || executeHarpoonCommand(baseCmd, arg, editor)) {
            return
        }

        val matched = COMMANDS.firstOrNull {
            it.name.equals(cleanCmd, ignoreCase = true) || it.aliases.any { a -> a.equals(cleanCmd, ignoreCase = true) }
        }
        if (matched != null) {
            matched.action(editor)
            return
        }

        val targetLine = cleanCmd.toIntOrNull()
        if (targetLine != null && targetLine > 0) {
            val project = editor.project
            if (project != null) {
                HelixJumpListService.getInstance(project).recordCurrent(editor)
            }
            HelixMotions.moveFileStart(editor, targetLine)
            return
        }

        // Fallbacks for standard Helix commands (and opt-in Vim compatibility aliases)
        executeFallbackCommand(cleanCmd, editor)
    }

    private fun executeArgCommand(baseCmd: String, arg: String, editor: Editor): Boolean {
        when (baseCmd) {
            "sort" -> {
                val (isReverse, isNumeric) = parseSortFlags(arg)
                HelixActions.sortSelections(editor, reverse = isReverse, numeric = isNumeric)
            }

            "rsort", "reverse-sort" -> {
                val (_, isNumeric) = parseSortFlags(arg)
                HelixActions.sortSelections(editor, reverse = true, numeric = isNumeric)
            }

            "sort-lines", "sort_lines" -> {
                val (isReverse, isNumeric) = parseSortFlags(arg)
                HelixActions.sortLines(editor, reverse = isReverse, numeric = isNumeric)
            }

            "seq", "sequence" -> HelixActions.insertSequence(editor, arg)

            "alpha", "alpha-seq", "alpha_seq" -> HelixActions.insertAlphaSequence(editor, arg)

            "uuid", "uuid4" -> HelixActions.insertUuid(editor, arg)

            "terminal" -> HelixActionDelegate.executeAction("ActivateTerminalToolWindow", editor)

            "open", "edit", "e", "file-picker", "file_picker" -> {
                if (arg.isEmpty()) {
                    HelixActionDelegate.executeAction("GotoFile", editor) ||
                        HelixActionDelegate.executeAction("SearchEverywhere", editor)
                } else {
                    openFile(arg, editor)
                }
            }

            "bn", "buffer-next" -> HelixFileNavigation.gotoNextBuffer(editor, arg.toIntOrNull() ?: 1)

            "bp", "buffer-previous" -> HelixFileNavigation.gotoPreviousBuffer(editor, arg.toIntOrNull() ?: 1)

            "n", "new" -> when (arg.lowercase()) {
                "" -> HelixSplitActions.openScratch(editor)
                "buffer", "plain" -> HelixSplitActions.openScratch(editor, "NewScratchBuffer")
                "file" -> HelixSplitActions.openScratch(editor, "NewScratchFile")
                else -> return false
            }

            "scratchpad", "scratch-pad", "pad" -> return executeScratchpadCommand(
                arg,
                editor,
                defaultProjectScoped = false,
            )

            "scratchpad-project",
            "scratchpad_project",
            "project-scratchpad",
            "pad-project",
            -> return executeScratchpadCommand(arg, editor, defaultProjectScoped = true)

            "paste-cycle", "paste_cycle", "paste-cycle-after", "paste_cycle_after" -> {
                HelixActions.pasteCycle(editor, after = true, register = parseRegisterArg(arg))
            }

            "paste-cycle-before", "paste_cycle_before" -> {
                HelixActions.pasteCycle(editor, after = false, register = parseRegisterArg(arg))
            }

            "replace-cycle", "replace_cycle", "replace-cycle-with-yanked", "replace_cycle_with_yanked" -> {
                HelixActions.replaceWithClipboardCycle(editor, register = parseRegisterArg(arg))
            }

            "keep-every", "keep_every" -> HelixActions.keepEveryCaret(editor, arg)

            "drop-every", "drop_every" -> HelixActions.dropEveryCaret(editor, arg)

            "select-semantic-occurrences",
            "select_semantic_occurrences",
            "select-semantic",
            "select_semantic",
            "semantic-occurrences",
            "semantic_occurrences",
            -> HelixActions.selectSemanticOccurrences(editor, arg)

            "w", "write" -> {
                if (arg.isEmpty()) {
                    HelixActionDelegate.executeAction("SaveAll", editor)
                } else {
                    HelixFileOperations.writeToPath(editor, arg, force = false)
                }
            }

            "w!", "write!" -> {
                if (arg.isEmpty()) {
                    HelixActionDelegate.executeAction("SaveAll", editor)
                } else {
                    HelixFileOperations.writeToPath(editor, arg, force = true)
                }
            }

            "mv" -> HelixFileOperations.moveOrRename(editor, arg, force = false)

            "mv!" -> HelixFileOperations.moveOrRename(editor, arg, force = true)

            "rm" -> HelixFileOperations.removeFile(editor, arg, force = false)

            "rm!" -> HelixFileOperations.removeFile(editor, arg, force = true)

            "mkdir" -> HelixFileOperations.makeDirectory(editor, arg)

            "reflow", "reflow-paragraph", "fill-paragraph" -> HelixReflowActions.reflow(editor, arg)

            else -> return false
        }
        return true
    }

    private fun executeScratchpadCommand(arg: String, editor: Editor, defaultProjectScoped: Boolean): Boolean {
        var projectScoped = defaultProjectScoped
        var appendMode = false
        var split = ScratchpadSplitDirection.NONE
        val tokens = arg.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (token in tokens) {
            when (token) {
                "project", "workspace" -> projectScoped = true
                "global" -> projectScoped = false
                "append", "send" -> appendMode = true
                "vsplit", "vsp" -> split = ScratchpadSplitDirection.VERTICAL
                "hsplit", "sp" -> split = ScratchpadSplitDirection.HORIZONTAL
                else -> return false
            }
        }
        if (appendMode) {
            HelixScratchpadActions.appendSelectionToScratchpad(editor, projectScoped = projectScoped)
        } else {
            HelixScratchpadActions.openOrToggleScratchpad(editor, projectScoped = projectScoped, split = split)
        }
        return true
    }

    private fun parseRegisterArg(arg: String): Char? {
        val trimmed = arg.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.length == 2 && trimmed.startsWith('"')) trimmed[1] else trimmed[0]
    }

    private fun parseSortFlags(arg: String): Pair<Boolean, Boolean> {
        val tokens = arg.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val isReverse = tokens.any { it in listOf("-r", "--reverse", "reverse", "-rn", "-nr") }
        val isNumeric = tokens.any { it in listOf("-n", "--numeric", "numeric", "-rn", "-nr") }
        return Pair(isReverse, isNumeric)
    }

    private fun executeFallbackCommand(cleanCmd: String, editor: Editor) {
        if (executeVcsCommand(cleanCmd, editor)) return
        if (executeRefactorFallbackCommand(cleanCmd, editor)) return
        if (executeLegacySettingFallback(cleanCmd)) return
        if (HelixSettings.instance.vimCompatCommands && executeVimCompatCommand(cleanCmd, editor)) return

        when (cleanCmd) {
            "jumps" -> HelixJumplistPopup.show(editor)

            "reg", "registers" -> jp.titze.intellij.helix.ui.HelixRegistersPopup.show(editor)

            "macro", "macros" -> jp.titze.intellij.helix.ui.HelixMacrosPopup.show(editor)

            "w", "write" -> HelixActionDelegate.executeAction("SaveAll", editor)

            "q", "q!", "quit", "quit!" -> HelixActionDelegate.executeAction("CloseContent", editor)

            "wq", "wq!", "write-quit!", "x" -> {
                HelixActionDelegate.executeAction("SaveAll", editor)
                ApplicationManager.getApplication().invokeLater {
                    HelixActionDelegate.executeAction("CloseContent", editor)
                }
            }

            "yank-join", "yank_join" -> HelixActions.yankJoined(editor)

            "wa" -> HelixActionDelegate.executeAction("SaveAll", editor)

            "qa", "qa!", "quit-all!" -> HelixActionDelegate.executeAction("CloseAllEditors", editor)

            "wqa", "xa", "wqa!", "xa!", "write-quit-all", "write-quit-all!" -> {
                HelixActionDelegate.executeAction("SaveAll", editor)
                ApplicationManager.getApplication().invokeLater {
                    HelixActionDelegate.executeAction("CloseAllEditors", editor)
                }
            }

            "rla", "reload-all", "reload_all" -> HelixFileOperations.reloadAllBuffers(editor)

            "vsp" -> HelixActionDelegate.executeAction("SplitVertically", editor)

            "sp" -> HelixActionDelegate.executeAction("SplitHorizontally", editor)

            "unsplit" -> HelixActionDelegate.executeAction("UnsplitAll", editor)

            "maximize" -> {
                HelixActionDelegate.executeAction("MaximizeEditorInSplit", editor) ||
                    HelixActionDelegate.executeAction("HideAllWindows", editor)
            }

            "close-split", "close" -> {
                HelixActionDelegate.executeAction("Unsplit", editor) ||
                    HelixActionDelegate.executeAction("CloseContent", editor)
            }

            "swap-split", "change-split-orientation" -> {
                HelixActionDelegate.executeAction("ChangeSplitOrientation", editor)
            }

            "format" -> if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("ReformatCode", editor)
            }

            "fold" -> HelixActionDelegate.executeAction("CollapseRegion", editor)

            "unfold" -> HelixActionDelegate.executeAction("ExpandRegion", editor)

            "fold-all", "fold_all" -> HelixActionDelegate.executeAction("CollapseAllRegions", editor)

            "unfold-all", "unfold_all" -> HelixActionDelegate.executeAction("ExpandAllRegions", editor)

            "b", "buffer" -> {
                if (HelixSettings.instance.bufferPickerMode == HelixBufferPickerMode.HELIX_NATIVE) {
                    HelixBufferPickerPopup.show(editor)
                } else {
                    HelixActionDelegate.executeAction("RecentFiles", editor)
                }
            }

            "diagnostics", "diag", "file-diagnostics", "diagnostics-picker" -> {
                HelixDiagnosticsPickerPopup.show(editor)
            }

            "find" -> HelixActionDelegate.executeAction("FindInPath", editor)

            "bc", "bclose", "buffer-close" -> HelixActionDelegate.executeAction("CloseContent", editor)

            "bco", "bcloseother", "buffer-close-others" ->
                HelixActionDelegate.executeAction("CloseAllEditorsButActive", editor)

            "bca", "bcloseall", "buffer-close-all" -> HelixActionDelegate.executeAction("CloseAllEditors", editor)

            "bn", "buffer-next" -> HelixFileNavigation.gotoNextBuffer(editor)

            "bp", "buffer-previous" -> HelixFileNavigation.gotoPreviousBuffer(editor)

            "n", "new" -> HelixSplitActions.openScratch(editor)

            "new-buffer", "new_buffer", "scratch-buffer", "scratch_buffer" -> {
                HelixSplitActions.openScratch(editor, "NewScratchBuffer")
            }

            "file-explorer-buffer", "file_explorer_buffer" -> {
                HelixActionDelegate.executeAction("SelectInProjectView", editor)
            }

            "yank-diagnostic", "yank_diagnostic", "yank-diag", "yank_diag" -> {
                HelixActions.yankDiagnostic(editor)
            }

            "reverse-selection-contents", "reverse_selection_contents" -> {
                HelixActions.reverseSelectionsContents(editor)
            }
        }
    }

    private fun executeLegacySettingFallback(cleanCmd: String): Boolean {
        when (cleanCmd) {
            "set search-ui=inline", "set search-ui=stock" -> {
                HelixSettings.instance.searchUiMode = HelixSearchUiMode.STOCK_HELIX
            }

            "set search-ui=popup" -> {
                HelixSettings.instance.searchUiMode = HelixSearchUiMode.POPUP
            }

            "toggle-search-ui", "search-ui" -> {
                HelixSettings.instance.searchUiMode =
                    if (HelixSettings.instance.searchUiMode == HelixSearchUiMode.STOCK_HELIX) {
                        HelixSearchUiMode.POPUP
                    } else {
                        HelixSearchUiMode.STOCK_HELIX
                    }
            }

            "set line-nav=helix", "set line-nav=stock" -> {
                HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
            }

            "set line-nav=vim", "set line-nav=physical" -> {
                HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
            }

            "toggle-line-nav", "toggle-line-navigation", "line-nav" -> {
                HelixSettings.instance.lineNavigationMode =
                    if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                        HelixLineNavigationMode.VIM_STANDARD
                    } else {
                        HelixLineNavigationMode.HELIX_STANDARD
                    }
            }

            "set scratch-mode=interactive", "set scratch-mode=file" -> {
                HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE
            }

            "set scratch-mode=buffer", "set scratch-mode=plain",
            "set scratch-mode=helix", "set scratch-mode=empty",
            -> {
                HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
            }

            "toggle-scratch-mode", "toggle-scratch", "scratch-mode" -> {
                HelixSettings.instance.scratchSplitMode =
                    if (HelixSettings.instance.scratchSplitMode == HelixScratchSplitMode.INTERACTIVE) {
                        HelixScratchSplitMode.EMPTY_BUFFER
                    } else {
                        HelixScratchSplitMode.INTERACTIVE
                    }
            }

            else -> return false
        }
        return true
    }

    private fun executeVimCompatCommand(cleanCmd: String, editor: Editor): Boolean = when (cleanCmd) {
        "u", "update" -> {
            HelixActionDelegate.executeAction("SaveAll", editor)
            true
        }

        "exit", "xit" -> {
            HelixActionDelegate.executeAction("SaveAll", editor)
            ApplicationManager.getApplication().invokeLater {
                HelixActionDelegate.executeAction("CloseContent", editor)
            }
            true
        }

        "only" -> {
            HelixActionDelegate.executeAction("UnsplitAll", editor)
            true
        }

        "wmaximize" -> {
            HelixActionDelegate.executeAction("MaximizeEditorInSplit", editor) ||
                HelixActionDelegate.executeAction("HideAllWindows", editor)
            true
        }

        "clo" -> {
            HelixActionDelegate.executeAction("Unsplit", editor) ||
                HelixActionDelegate.executeAction("CloseContent", editor)
            true
        }

        else -> false
    }

    private fun executeVcsCommand(cleanCmd: String, editor: Editor): Boolean = when (cleanCmd) {
        "diffget", "diffg" -> {
            if (!HelixSettings.instance.vimCompatCommands) {
                false
            } else {
                if (HelixEditorEligibility.ensureWritable(editor)) {
                    HelixActionDelegate.executeAction("Vcs.RollbackChangedLines", editor)
                }
                true
            }
        }

        "reset-diff-change", "reset_diff_change",
        "rollback-hunk", "rollback_hunk", "revert-hunk", "revert_hunk",
        -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Vcs.RollbackChangedLines", editor)
            }
            true
        }

        "file-history", "file_history", "history", "git-history" -> {
            HelixActionDelegate.executeAction("Vcs.ShowTabbedFileHistory", editor) ||
                HelixActionDelegate.executeAction("Vcs.ShowHistory", editor)
        }

        "stash", "git-stash", "git_stash" -> {
            HelixActionDelegate.executeAction("Git.Stash", editor)
        }

        "unstash", "git-unstash", "git_unstash" -> {
            HelixActionDelegate.executeAction("Git.Unstash", editor)
        }

        else -> false
    }

    private fun executeRefactorFallbackCommand(cleanCmd: String, editor: Editor): Boolean = when (cleanCmd) {
        "cleanup", "clean", "code-cleanup", "reformat-cleanup" -> {
            if (HelixEditorEligibility.ensureWritable(editor) &&
                !HelixActionDelegate.executeAction("ReformatWithCodeCleanup", editor)
            ) {
                HelixActionDelegate.executeAction("ReformatCode", editor)
                HelixActionDelegate.executeAction("OptimizeImports", editor)
            }
            true
        }

        "safe-delete", "safe_delete", "safedelete" -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("SafeDelete", editor)
            }
            true
        }

        "pull-up", "pull_up", "members-pull-up" -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("MembersPullUp", editor)
            }
            true
        }

        "push-down", "push_down", "push-members-down" -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("PushMembersDown", editor)
            }
            true
        }

        "generate", "gen" -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActionDelegate.executeAction("Generate", editor)
            }
            true
        }

        else -> false
    }

    private fun openFile(path: String, editor: Editor) {
        val project = editor.project ?: return
        val resolved = HelixDirectoryManager.resolvePath(
            path,
            HelixDirectoryManager.getCurrentDirectory(editor),
        )
        val targetFile = File(resolved)
        if (!targetFile.exists()) {
            try {
                targetFile.parentFile?.mkdirs()
                targetFile.createNewFile()
            } catch (_: Exception) {
                // Ignore creation failure and let virtual file system handle
            }
        }
        HelixConfigLoader.openIoFileInEditor(project, targetFile)
    }

    private fun executeSpecialCommand(cleanCmd: String, baseCmd: String, arg: String, editor: Editor): Boolean {
        if (cleanCmd.startsWith("!")) {
            val shellCmd = cleanCmd.removePrefix("!").trim()
            if (shellCmd.isEmpty()) {
                HelixSearchManager.startShellInsert(editor)
            } else {
                HelixShellActions.runShellCommand(editor, shellCmd)
            }
            return true
        }
        if (baseCmd == "cd") {
            HelixDirectoryManager.changeDirectory(arg, editor)
            return true
        }
        if (baseCmd == "pwd") {
            HelixDirectoryManager.printWorkingDirectory(editor)
            return true
        }
        if (baseCmd == "clear-register" || baseCmd == "clear_register") {
            val regChar = arg.firstOrNull()
            HelixRegisterManager.clear(regChar)
            return true
        }
        if (baseCmd in listOf("earlier", "undo-earlier") && arg.isNotEmpty()) {
            HelixTimeUndoService.executeEarlier(editor, arg)
            return true
        }
        if (baseCmd in listOf("later", "redo-later") && arg.isNotEmpty()) {
            HelixTimeUndoService.executeLater(editor, arg)
            return true
        }
        if (baseCmd in listOf("set-option", "set") && arg.isNotEmpty()) {
            executeSetOption(arg, editor)
            return true
        }
        if (baseCmd in listOf("get-option", "get") && arg.isNotEmpty()) {
            executeGetOption(arg, editor)
            return true
        }
        if (baseCmd in listOf("toggle-option", "toggle") && arg.isNotEmpty()) {
            executeToggleOption(arg, editor)
            return true
        }
        return executeSubstitutionOrShellCommand(cleanCmd, baseCmd, arg, editor)
    }

    private fun executeSubstitutionOrShellCommand(
        cleanCmd: String,
        baseCmd: String,
        arg: String,
        editor: Editor,
    ): Boolean {
        if (HelixSettings.instance.vimCompatCommands && HelixRegexSubstitutionEngine.isSubstitutionPrefix(cleanCmd)) {
            val sub = HelixRegexSubstitutionEngine.parse(cleanCmd, allowIncomplete = false)
            if (sub != null) {
                HelixRegexSubstitutionEngine.apply(editor, sub)
                return true
            }
        }
        return executeShellCommand(baseCmd, arg, editor)
    }

    private fun executeSetOption(arg: String, editor: Editor): Boolean {
        val (key, value) = parseOptionKeyValue(arg) ?: return false
        return setOptionValue(key, value, editor)
    }

    internal fun formatOptionInfo(key: String, editor: Editor): String {
        val norm = HelixEditorOptions.normalizeKey(key)
        val def = HelixEditorOptions.findDefinition(norm) ?: return "Unknown option: $key"
        val value = HelixEffectiveSettings.getEffectiveValue(def.key, editor.project)
        val source = HelixEffectiveSettings.getEffectiveSourceLabel(def.key, editor.project)
        return "${def.key} = ${value ?: "<unset>"} ($source)"
    }

    private fun executeGetOption(arg: String, editor: Editor) {
        showStatusAndHint(editor, formatOptionInfo(arg.trim(), editor))
    }

    internal fun formatCharacterInfo(editor: Editor): String {
        val doc = editor.document
        val offset = editor.caretModel.primaryCaret.offset
        if (offset < 0 || offset >= doc.textLength) {
            return "EOF"
        }
        val codePoint = Character.codePointAt(doc.charsSequence, offset)
        val charStr = String(Character.toChars(codePoint))
        val displayChar = when (codePoint) {
            '\n'.code -> "\\n"
            '\r'.code -> "\\r"
            '\t'.code -> "\\t"
            else -> if (Character.isISOControl(codePoint)) "\\u%04X".format(codePoint) else charStr
        }
        val utf8Hex = charStr.toByteArray(Charsets.UTF_8).joinToString(" ") { "%02X".format(it) }
        return "'$displayChar' U+%04X (dec %d, UTF-8: %s)".format(codePoint, codePoint, utf8Hex)
    }

    fun showCharacterInfo(editor: Editor) {
        showStatusAndHint(editor, formatCharacterInfo(editor))
    }

    private fun showStatusAndHint(editor: Editor, message: String) {
        HelixDirectoryManager.setStatus(editor, message)
        val app = ApplicationManager.getApplication()
        if (app != null && !app.isUnitTestMode && !editor.isDisposed) {
            HintManager.getInstance().showInformationHint(editor, message)
        }
    }

    private fun setOptionValue(key: String, value: String, editor: Editor): Boolean {
        if (HelixVisualToggleActions.handleSetOption(key, value, editor)) {
            return true
        }
        return executeSettingOption(key, value)
    }

    private fun executeToggleOption(arg: String, editor: Editor): Boolean {
        val trimmed = arg.trim()
        if (trimmed.isEmpty()) return false
        val tokens = trimmed.split(Regex("\\s+"))
        val key = tokens[0]
        val values = tokens.drop(1)
        if (values.isNotEmpty()) {
            return cycleOptionValues(key, values, editor)
        }
        if (HelixVisualToggleActions.handleToggleOption(key, editor)) {
            return true
        }
        return executeSettingToggle(key)
    }

    private fun cycleOptionValues(key: String, values: List<String>, editor: Editor): Boolean {
        val currentIndex = findCurrentOptionValueIndex(key, values, editor)
        val nextIndex = if (currentIndex >= 0) (currentIndex + 1) % values.size else 0
        val nextVal = values[nextIndex]
        return setOptionValue(key, nextVal, editor)
    }

    private fun findCurrentOptionValueIndex(key: String, values: List<String>, editor: Editor): Int {
        val normKey = HelixEditorOptions.normalizeKey(key)
        val def = HelixEditorOptions.findDefinition(normKey)
        if (def != null) {
            val effectiveVal = HelixEffectiveSettings.getEffectiveValue(def.key)
                ?: getEditorFallbackValue(def.key, editor)
            for (i in values.indices) {
                val parsed = def.parse(values[i])
                if (parsed != null && isOptionValueMatch(parsed, effectiveVal)) {
                    return i
                }
            }
        }
        for (i in values.indices) {
            if (isAdHocSettingMatch(normKey, values[i])) {
                return i
            }
        }
        return -1
    }

    private fun isOptionValueMatch(parsed: Any?, currentVal: Any?): Boolean {
        if (currentVal == null) return false
        if (parsed == currentVal) return true
        if (parsed is HelixLineNumberMode && currentVal is HelixLineNumberMode) {
            val parsedHybrid = parsed == HelixLineNumberMode.RELATIVE || parsed == HelixLineNumberMode.HYBRID
            val currentHybrid = currentVal == HelixLineNumberMode.RELATIVE || currentVal == HelixLineNumberMode.HYBRID
            return parsedHybrid && currentHybrid
        }
        return false
    }

    private fun getEditorFallbackValue(canonicalKey: String, editor: Editor): Any? = when (canonicalKey) {
        "soft-wrap.enable" -> editor.settings.isUseSoftWraps
        "whitespace.render" -> editor.settings.isWhitespacesShown
        "breadcrumbs.enable" -> EditorSettingsExternalizable.getInstance().isBreadcrumbsShown
        else -> null
    }

    private fun isAdHocSettingMatch(normKey: String, candidate: String): Boolean = when (normKey) {
        "search-ui", "search-ui.mode", "search.ui" -> {
            val mode = HelixSettings.instance.searchUiMode
            (mode == HelixSearchUiMode.STOCK_HELIX && candidate.lowercase() in listOf("inline", "stock")) ||
                (mode == HelixSearchUiMode.POPUP && candidate.equals("popup", ignoreCase = true))
        }

        "line-nav", "line-navigation", "line-navigation.mode" -> {
            val mode = HelixSettings.instance.lineNavigationMode
            (mode == HelixLineNavigationMode.HELIX_STANDARD && candidate.lowercase() in listOf("helix", "stock")) ||
                (mode == HelixLineNavigationMode.VIM_STANDARD && candidate.lowercase() in listOf("vim", "physical"))
        }

        "scratch-mode", "scratch.mode" -> {
            val mode = HelixSettings.instance.scratchSplitMode
            (mode == HelixScratchSplitMode.INTERACTIVE && candidate.lowercase() in listOf("interactive", "file")) ||
                (
                    mode == HelixScratchSplitMode.EMPTY_BUFFER && candidate.lowercase() in listOf(
                        "buffer",
                        "plain",
                        "helix",
                        "empty",
                    )
                    )
        }

        "buffer-picker", "buffer-picker.mode", "buffer.picker" -> {
            val mode = HelixSettings.instance.bufferPickerMode
            val cand = candidate.lowercase()
            (mode == HelixBufferPickerMode.HELIX_NATIVE && cand in listOf("helix", "native")) ||
                (mode == HelixBufferPickerMode.IDE_RECENT_FILES && cand in listOf("ide", "recent", "recent-files"))
        }

        "diagnostics-picker", "diagnostics-picker.mode", "diagnostics.picker" -> {
            val mode = HelixSettings.instance.diagnosticsPickerMode
            val cand = candidate.lowercase()
            (mode == HelixDiagnosticsPickerMode.HELIX_NATIVE && cand in listOf("helix", "native")) ||
                (mode == HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION && cand in listOf("ide", "tooltip"))
        }

        "vim-compat-commands", "vim-compat", "vim.compat" -> {
            val enabled = HelixSettings.instance.vimCompatCommands
            val cand = candidate.lowercase()
            (enabled && cand in listOf("true", "on", "1")) ||
                (!enabled && cand in listOf("false", "off", "0"))
        }

        else -> false
    }

    private fun parseOptionKeyValue(rawArg: String): Pair<String, String>? {
        val trimmed = rawArg.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.contains('=')) {
            val parts = trimmed.split('=', limit = 2)
            parts[0].trim() to parts[1].trim()
        } else {
            val parts = trimmed.split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) parts[0].trim() to parts[1].trim() else null
        }
    }

    private fun executeSettingOption(key: String, value: String): Boolean {
        val normKey = key.lowercase().replace('_', '-')
        val normVal = value.lowercase()
        return when (normKey) {
            "search-ui", "search-ui.mode", "search.ui" -> {
                when (normVal) {
                    in listOf("inline", "stock") -> {
                        HelixSettings.instance.searchUiMode = HelixSearchUiMode.STOCK_HELIX
                        true
                    }

                    "popup" -> {
                        HelixSettings.instance.searchUiMode = HelixSearchUiMode.POPUP
                        true
                    }

                    else -> false
                }
            }

            "line-nav", "line-navigation", "line-navigation.mode" -> {
                when (normVal) {
                    in listOf("helix", "stock") -> {
                        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
                        true
                    }

                    in listOf("vim", "physical") -> {
                        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
                        true
                    }

                    else -> false
                }
            }

            "scratch-mode", "scratch.mode" -> {
                when (normVal) {
                    in listOf("interactive", "file") -> {
                        HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE
                        true
                    }

                    in listOf("buffer", "plain", "helix", "empty") -> {
                        HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
                        true
                    }

                    else -> false
                }
            }

            "buffer-picker", "buffer-picker.mode", "buffer.picker" -> {
                when (normVal) {
                    in listOf("helix", "native") -> {
                        HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.HELIX_NATIVE
                        true
                    }

                    in listOf("ide", "recent", "recent-files", "recent_files") -> {
                        HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.IDE_RECENT_FILES
                        true
                    }

                    else -> false
                }
            }

            "diagnostics-picker", "diagnostics-picker.mode", "diagnostics.picker" -> {
                when (normVal) {
                    in listOf("helix", "native") -> {
                        HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.HELIX_NATIVE
                        true
                    }

                    in listOf("ide", "tooltip", "error-description", "error_description") -> {
                        HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
                        true
                    }

                    else -> false
                }
            }

            "vim-compat-commands", "vim-compat", "vim.compat" -> {
                when (normVal) {
                    in listOf("true", "on", "1") -> {
                        HelixSettings.instance.vimCompatCommands = true
                        true
                    }

                    in listOf("false", "off", "0") -> {
                        HelixSettings.instance.vimCompatCommands = false
                        true
                    }

                    else -> false
                }
            }

            else -> false
        }
    }

    private fun executeSettingToggle(key: String): Boolean {
        val normKey = key.lowercase().replace('_', '-')
        return when (normKey) {
            "search-ui", "search-ui.mode", "search.ui" -> {
                val current = HelixSettings.instance.searchUiMode
                HelixSettings.instance.searchUiMode = if (current == HelixSearchUiMode.STOCK_HELIX) {
                    HelixSearchUiMode.POPUP
                } else {
                    HelixSearchUiMode.STOCK_HELIX
                }
                true
            }

            "line-nav", "line-navigation", "line-navigation.mode" -> {
                val current = HelixSettings.instance.lineNavigationMode
                HelixSettings.instance.lineNavigationMode = if (current == HelixLineNavigationMode.HELIX_STANDARD) {
                    HelixLineNavigationMode.VIM_STANDARD
                } else {
                    HelixLineNavigationMode.HELIX_STANDARD
                }
                true
            }

            "scratch-mode", "scratch.mode" -> {
                val current = HelixSettings.instance.scratchSplitMode
                HelixSettings.instance.scratchSplitMode = if (current == HelixScratchSplitMode.INTERACTIVE) {
                    HelixScratchSplitMode.EMPTY_BUFFER
                } else {
                    HelixScratchSplitMode.INTERACTIVE
                }
                true
            }

            "buffer-picker", "buffer-picker.mode", "buffer.picker" -> {
                val current = HelixSettings.instance.bufferPickerMode
                HelixSettings.instance.bufferPickerMode = if (current == HelixBufferPickerMode.HELIX_NATIVE) {
                    HelixBufferPickerMode.IDE_RECENT_FILES
                } else {
                    HelixBufferPickerMode.HELIX_NATIVE
                }
                true
            }

            "diagnostics-picker", "diagnostics-picker.mode", "diagnostics.picker" -> {
                val current = HelixSettings.instance.diagnosticsPickerMode
                HelixSettings.instance.diagnosticsPickerMode =
                    if (current == HelixDiagnosticsPickerMode.HELIX_NATIVE) {
                        HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
                    } else {
                        HelixDiagnosticsPickerMode.HELIX_NATIVE
                    }
                true
            }

            "vim-compat-commands", "vim-compat", "vim.compat" -> {
                HelixSettings.instance.vimCompatCommands = !HelixSettings.instance.vimCompatCommands
                true
            }

            else -> false
        }
    }

    private fun executeShellCommand(baseCmd: String, arg: String, editor: Editor): Boolean = when (baseCmd) {
        "pipe", "shell-pipe", "shell_pipe" -> {
            if (arg.isEmpty()) {
                HelixSearchManager.startShellPipe(editor)
            } else {
                HelixShellActions.pipeSelections(editor, arg)
            }
            true
        }

        "pipe-to", "shell-pipe-to", "shell_pipe_to" -> {
            if (arg.isEmpty()) {
                HelixSearchManager.startShellPipeTo(editor)
            } else {
                HelixShellActions.pipeToSelections(editor, arg)
            }
            true
        }

        "insert-output", "insert_output", "shell_insert_output" -> {
            if (arg.isEmpty()) {
                HelixSearchManager.startShellInsert(editor)
            } else {
                HelixShellActions.insertOutput(editor, arg, append = false)
            }
            true
        }

        "append-output", "append_output", "shell_append_output" -> {
            if (arg.isEmpty()) {
                HelixSearchManager.startShellAppend(editor)
            } else {
                HelixShellActions.insertOutput(editor, arg, append = true)
            }
            true
        }

        "keep-pipe", "keep_pipe", "shell_keep_pipe" -> {
            if (arg.isEmpty()) {
                HelixSearchManager.startShellKeepPipe(editor)
            } else {
                HelixShellActions.keepPipeSelections(editor, arg)
            }
            true
        }

        "sh", "run-shell-command", "run_shell_command" -> {
            if (arg.isEmpty()) {
                HelixActionDelegate.executeAction("ActivateTerminalToolWindow", editor)
            } else {
                HelixShellActions.runShellCommand(editor, arg)
            }
            true
        }

        else -> false
    }

    private fun executeHarpoonCommand(baseCmd: String, arg: String, editor: Editor): Boolean {
        if (baseCmd in listOf("harpoon", "pins", "quick-slots")) {
            val slotNum = arg.toIntOrNull()
            if (slotNum != null && slotNum in 1..jp.titze.intellij.helix.harpoon.HelixHarpoonService.SLOT_COUNT) {
                editor.project?.let {
                    jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(it).jumpToSlot(slotNum - 1, editor)
                }
            } else {
                jp.titze.intellij.helix.ui.HelixHarpoonPopup.show(editor)
            }
            return true
        }
        if (baseCmd in listOf("pin", "harpoon-add")) {
            val project = editor.project ?: return true
            val service = jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(project)
            val slotNum = arg.toIntOrNull()
            if (slotNum != null && slotNum in 1..jp.titze.intellij.helix.harpoon.HelixHarpoonService.SLOT_COUNT) {
                service.setSlot(slotNum - 1, editor)
            } else {
                service.pinCurrent(editor)
            }
            return true
        }
        if (baseCmd in listOf("unpin", "harpoon-delete")) {
            val project = editor.project ?: return true
            val service = jp.titze.intellij.helix.harpoon.HelixHarpoonService.getInstance(project)
            val slotNum = arg.toIntOrNull()
            if (slotNum != null && slotNum in 1..jp.titze.intellij.helix.harpoon.HelixHarpoonService.SLOT_COUNT) {
                service.clearSlot(slotNum - 1)
            }
            return true
        }
        return false
    }
}
