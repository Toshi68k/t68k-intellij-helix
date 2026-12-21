// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.keymap

import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.harpoon.HelixHarpoonService
import jp.titze.intellij.helix.settings.HelixBufferPickerMode
import jp.titze.intellij.helix.settings.HelixDiagnosticsPickerMode
import jp.titze.intellij.helix.settings.HelixGlobalSearchPickerMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.ui.HelixBufferPickerPopup
import jp.titze.intellij.helix.ui.HelixDiagnosticsPickerPopup
import jp.titze.intellij.helix.ui.HelixDirectoryFilePickerPopup
import jp.titze.intellij.helix.ui.HelixGlobalSearchPopup
import jp.titze.intellij.helix.ui.HelixJumplistPopup
import jp.titze.intellij.helix.ui.HelixUndotreePopup
import jp.titze.intellij.helix.ui.HelixYankHistoryPopup

internal object HelixSpaceKeymap {

    var lastPickerChar: Char? = null

    fun handle(ch: Char, editor: Editor): Boolean {
        if (ch in listOf('f', 'F', 'b', '/', 'j', 's', 'S', 'd', 'D', 'g', '?', '"')) {
            lastPickerChar = ch
        }

        return when (ch) {
            'f' -> {
                HelixKeyHandler.recordJump(editor)
                HelixActionDelegate.executeAction(
                    "GotoFile",
                    editor,
                ) || HelixActionDelegate.executeAction("SearchEverywhere", editor)
            }

            'F' -> {
                HelixKeyHandler.recordJump(editor)
                HelixDirectoryFilePickerPopup.show(editor)
                true
            }

            'b' -> openBufferPicker(editor)

            'B' -> {
                HelixKeyHandler.recordJump(editor)
                HelixActionDelegate.executeAction("RecentLocations", editor)
            }

            '/' -> openGlobalSearchPicker(editor)

            'j' -> {
                HelixJumplistPopup.show(editor)
                true
            }

            'U' -> {
                HelixUndotreePopup.show(editor)
                true
            }

            's' -> {
                HelixKeyHandler.recordJump(editor)
                HelixActionDelegate.executeAction("FileStructurePopup", editor)
            }

            'S' -> {
                HelixKeyHandler.recordJump(editor)
                HelixActionDelegate.executeAction("GotoSymbol", editor)
            }

            'd' -> openDiagnosticsPicker(editor)

            'D' -> HelixActionDelegate.executeAction("ActivateProblemsViewToolWindow", editor)

            'e' -> HelixActionDelegate.executeAction("ActivateProjectToolWindow", editor)

            'E', '.' -> HelixActionDelegate.executeAction("SelectInProjectView", editor)

            'g' -> {
                HelixActionDelegate.executeAction("ActivateVersionControlToolWindow", editor) ||
                    HelixActionDelegate.executeAction("Vcs.Show.Local.Changes", editor)
            }

            'c' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                val res = HelixActionDelegate.executeAction("CommentByLineComment", editor)
                val state = HelixStateManager.getOrCreate(editor)
                if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
                res
            }

            'C' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                val res = HelixActionDelegate.executeAction("CommentByBlockComment", editor)
                val state = HelixStateManager.getOrCreate(editor)
                if (state.mode == HelixMode.SELECT) state.setMode(HelixMode.NORMAL)
                res
            }

            'h' -> {
                HelixActionDelegate.executeAction("HighlightUsagesInFile", editor) ||
                    HelixActionDelegate.executeAction("FindUsages", editor)
            }

            '\'' -> {
                val picker = lastPickerChar ?: 'b'
                handle(picker, editor)
            }

            '"' -> {
                HelixYankHistoryPopup.show(editor)
                true
            }

            'a' -> HelixActionDelegate.executeAction("ShowIntentionActions", editor)

            'r' -> {
                if (!HelixEditorEligibility.ensureWritable(editor)) return true
                HelixActionDelegate.executeAction("RenameElement", editor)
            }

            'm' -> {
                val state = HelixStateManager.getOrCreate(editor)
                state.setPendingSequence(" m")
                jp.titze.intellij.helix.ui.HelixWhichKeyPopup.show(editor, " m")
                true
            }

            't' -> {
                val state = HelixStateManager.getOrCreate(editor)
                state.setPendingSequence(" t")
                jp.titze.intellij.helix.ui.HelixWhichKeyPopup.show(editor, " t")
                true
            }

            'v' -> {
                val state = HelixStateManager.getOrCreate(editor)
                state.setPendingSequence(" v")
                jp.titze.intellij.helix.ui.HelixWhichKeyPopup.show(editor, " v")
                true
            }

            'w' -> {
                HelixKeyHandler.startWindowChord(editor)
                true
            }

            'W' -> HelixToolWindowSwitcher.startFromEditor(editor)

            'y', 'Y', 'p', 'P', 'R' -> handleClipboard(ch, editor)

            'k' -> HelixActionDelegate.executeAction("QuickJavaDoc", editor)

            '?' -> HelixActionDelegate.executeAction("GotoAction", editor)

            in '1'..'5' -> {
                val project = editor.project ?: return false
                HelixHarpoonService.getInstance(project).jumpToSlot(ch - '1', editor)
            }

            'H' -> {
                val state = HelixStateManager.getOrCreate(editor)
                state.setPendingSequence(" H")
                jp.titze.intellij.helix.ui.HelixWhichKeyPopup.show(editor, " H")
                true
            }

            else -> false
        }
    }

    private fun handleClipboard(ch: Char, editor: Editor): Boolean = when (ch) {
        'y' -> {
            HelixActions.yankSelection(editor, register = '+')
            true
        }

        'Y' -> {
            HelixActions.yankMainSelection(editor, register = '+')
            true
        }

        'p' -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.paste(editor, after = true, register = '+')
            }
            true
        }

        'P' -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.paste(editor, after = false, register = '+')
            }
            true
        }

        'R' -> {
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.replaceWithClipboard(editor, register = '+')
            }
            true
        }

        else -> false
    }

    private fun openBufferPicker(editor: Editor): Boolean {
        HelixKeyHandler.recordJump(editor)
        return if (HelixSettings.instance.bufferPickerMode == HelixBufferPickerMode.HELIX_NATIVE) {
            HelixBufferPickerPopup.show(editor)
            true
        } else {
            HelixActionDelegate.executeAction("RecentFiles", editor)
        }
    }

    private fun openDiagnosticsPicker(editor: Editor): Boolean =
        if (HelixSettings.instance.diagnosticsPickerMode == HelixDiagnosticsPickerMode.HELIX_NATIVE) {
            HelixDiagnosticsPickerPopup.show(editor)
            true
        } else {
            HelixActionDelegate.executeAction("ShowErrorDescription", editor)
        }

    private fun openGlobalSearchPicker(editor: Editor): Boolean {
        HelixKeyHandler.recordJump(editor)
        return if (HelixSettings.instance.globalSearchPickerMode == HelixGlobalSearchPickerMode.HELIX_NATIVE) {
            HelixGlobalSearchPopup.show(editor)
            true
        } else {
            HelixActionDelegate.executeAction("FindInPath", editor)
        }
    }
}
