// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.find.EditorSearchSession
import com.intellij.find.SearchReplaceComponent
import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyStroke
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixKeymapResult
import jp.titze.intellij.helix.macro.HelixMacroRecorder
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixEscapeMode
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup

object HelixEscapeHandler {

    private val ESC_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("esc") }

    fun handleEscape(editor: Editor): Boolean = HelixReadAction.runWriteIntent {
        if (HelixJumpToWord.cancel(editor)) {
            return@runWriteIntent true
        }

        val state = HelixStateManager.getOrCreate(editor)

        if (HelixWhichKeyPopup.cancelActive()) {
            HelixToolWindowSwitcher.clearActiveTargets()
            HelixMacroRecorder.recordEscape()
            return@runWriteIntent true
        }
        if (HelixPromptBar.cancelActivePrompt(editor)) {
            return@runWriteIntent true
        }

        if (state.pendingSequence.isNotEmpty() || state.hasCount || state.selectedRegister != null) {
            if (state.pendingSequence == HelixToolWindowSwitcher.EDITOR_PREFIX) {
                HelixToolWindowSwitcher.clearActiveTargets()
            }
            state.clearPendingSequence()
            state.clearCount()
            state.clearSelectedRegister()
            HelixMacroRecorder.recordEscape()
            return@runWriteIntent true
        }

        val customBinding = HelixKeymapManager.resolve(state.mode, listOf(ESC_STROKE), editor.project)
        if (customBinding is HelixKeymapResult.Leaf) {
            if (state.mode == HelixMode.NORMAL && closeActiveEditorSearch(editor)) {
                HelixMacroRecorder.recordEscape()
                return@runWriteIntent true
            }
            HelixCommandRegistry.execute(customBinding.command, editor)
            HelixMacroRecorder.recordEscape()
            return@runWriteIntent true
        }

        when (state.mode) {
            HelixMode.INSERT -> {
                HelixActions.enterNormalMode(editor)
                HelixMotions.collapseSelection(editor)
            }

            HelixMode.SELECT -> {
                HelixActions.enterNormalMode(editor)
            }

            HelixMode.NORMAL -> handleNormalEscape(editor)
        }
        HelixMacroRecorder.recordEscape()
        true
    }

    private fun handleNormalEscape(editor: Editor) {
        when (HelixEffectiveSettings.getEffectiveEscapeMode(editor.project)) {
            HelixEscapeMode.HELIX_STANDARD -> {
                closeActiveEditorSearch(editor)
            }

            HelixEscapeMode.PROGRESSIVE -> handleProgressiveNormalEscape(editor)

            HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY -> {
                closeActiveEditorSearch(editor)
                HelixMotions.collapseSelection(editor)
                if (editor.caretModel.caretCount > 1) {
                    HelixMotions.keepOnlyPrimaryCaret(editor)
                }
            }
        }
    }

    private fun handleProgressiveNormalEscape(editor: Editor) {
        if (editor.caretModel.caretCount == 1 && closeActiveEditorSearch(editor)) {
            HelixMotions.collapseSelection(editor)
            return
        }
        val hasSelection = editor.caretModel.allCarets.any { it.hasSelection() }
        if (hasSelection) {
            HelixMotions.collapseSelection(editor)
        } else if (editor.caretModel.caretCount > 1) {
            HelixMotions.keepOnlyPrimaryCaret(editor)
        } else {
            HelixMotions.collapseSelection(editor)
        }
    }

    private fun closeActiveEditorSearch(editor: Editor): Boolean {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val headerSearch = (hostEditor.headerComponent as? SearchReplaceComponent)?.searchSession
        val session = EditorSearchSession.get(hostEditor) ?: headerSearch ?: return false
        session.close()
        return true
    }
}
