// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.FileEditorManagerListener
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.vfs.VirtualFile
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.motion.HelixFileNavigation
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup

class HelixFileEditorListener : FileEditorManagerListener {

    override fun selectionChanged(event: FileEditorManagerEvent) {
        HelixWhichKeyPopup.hide()

        HelixFileNavigation.recordFileAccess(event.manager.project, event.oldFile, event.newFile)

        (event.oldEditor as? TextEditor)?.editor?.let { oldEditor ->
            if (!oldEditor.isDisposed) {
                HelixJumpToWord.cancel(oldEditor)
                HelixPromptBar.cancelActivePrompt(oldEditor)
            }
        }

        HelixEffectiveSettings.applyBufferline(event.manager.project)

        val newEditor = (event.newEditor as? TextEditor)?.editor ?: return
        handleEditorActivated(newEditor)
    }

    override fun fileOpened(source: FileEditorManager, file: VirtualFile) {
        HelixFileNavigation.recordFileAccess(source.project, null, file)
        HelixEffectiveSettings.applyBufferline(source.project)

        val editor = (source.getSelectedEditor(file) as? TextEditor)?.editor
            ?: source.getEditors(file).filterIsInstance<TextEditor>().firstOrNull()?.editor
            ?: return
        handleEditorActivated(editor)
    }

    override fun fileClosed(source: FileEditorManager, file: VirtualFile) {
        HelixEffectiveSettings.applyBufferline(source.project)
    }

    private fun handleEditorActivated(editor: com.intellij.openapi.editor.Editor) {
        if (!HelixEditorEligibility.isActive(editor)) return

        val state = HelixStateManager.getOrCreate(editor)
        val forceNormalForReadOnly = HelixEditorEligibility.isReadOnly(editor) && state.mode.isInsertable
        val shouldResetToNormal = HelixSettings.instance.resetToNormalOnTabSwitch || forceNormalForReadOnly
        if (shouldResetToNormal && state.mode != HelixMode.NORMAL) {
            HelixActions.enterNormalMode(editor)
        }

        HelixStateManager.updateCursor(editor, state.mode)
        HelixEffectiveSettings.applyAllToEditor(editor)
    }
}
