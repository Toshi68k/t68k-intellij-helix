// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.FileEditorManagerEvent
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixFileEditorListener
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

@Suppress("DEPRECATION")
class HelixTabSwitchModeTest : BasePlatformTestCase() {

    override fun tearDown() {
        HelixSettings.instance.resetToNormalOnTabSwitch = true
        super.tearDown()
    }

    fun testTabSwitchResetsInsertToNormalWhenEnabled() {
        HelixSettings.instance.resetToNormalOnTabSwitch = true

        val file1 = myFixture.configureByText("file1.txt", "content 1")
        val editor1 = myFixture.editor
        val textEditor1 = FileEditorManager.getInstance(project).getSelectedEditor(file1.virtualFile) as TextEditor

        HelixActions.enterInsert(editor1)
        HelixStateManager.getOrCreate(editor1).mode shouldBe HelixMode.INSERT

        val listener = HelixFileEditorListener()
        val event = FileEditorManagerEvent(
            FileEditorManager.getInstance(project),
            null,
            null,
            null,
            file1.virtualFile,
            textEditor1,
            null,
        )

        listener.selectionChanged(event)

        val state = HelixStateManager.getOrCreate(editor1)
        state.mode shouldBe HelixMode.NORMAL
        editor1.settings.isBlockCursor.shouldBeTrue()
    }

    fun testTabSwitchPreservesInsertWhenDisabled() {
        HelixSettings.instance.resetToNormalOnTabSwitch = false

        val file1 = myFixture.configureByText("file2.txt", "content 2")
        val editor1 = myFixture.editor
        val textEditor1 = FileEditorManager.getInstance(project).getSelectedEditor(file1.virtualFile) as TextEditor

        HelixActions.enterInsert(editor1)
        HelixStateManager.getOrCreate(editor1).mode shouldBe HelixMode.INSERT

        val listener = HelixFileEditorListener()
        val event = FileEditorManagerEvent(
            FileEditorManager.getInstance(project),
            null,
            null,
            null,
            file1.virtualFile,
            textEditor1,
            null,
        )

        listener.selectionChanged(event)

        val state = HelixStateManager.getOrCreate(editor1)
        state.mode shouldBe HelixMode.INSERT
    }

    fun testFileOpenedResetsToNormal() {
        HelixSettings.instance.resetToNormalOnTabSwitch = true

        val file = myFixture.configureByText("file3.txt", "content 3")
        val editor = myFixture.editor
        HelixActions.enterInsert(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT

        val listener = HelixFileEditorListener()
        listener.fileOpened(FileEditorManager.getInstance(project), file.virtualFile)

        val state = HelixStateManager.getOrCreate(editor)
        state.mode shouldBe HelixMode.NORMAL
        editor.settings.isBlockCursor.shouldBeTrue()
    }

    fun testBufferlineMultipleSyncsOnOpenAndClose() {
        val ui = com.intellij.ide.ui.UISettings.getInstance()
        val originalPlacement = ui.editorTabPlacement
        try {
            ui.editorTabPlacement = javax.swing.SwingConstants.TOP
            val fem = FileEditorManager.getInstance(project)
            val file1 = myFixture.configureByText("tab1.txt", "first")
            jp.titze.intellij.helix.settings.HelixEffectiveSettings.setSessionOption("bufferline", "multiple")

            val listener = HelixFileEditorListener()
            listener.fileOpened(fem, file1.virtualFile)
            ui.editorTabPlacement shouldBe com.intellij.ide.ui.UISettings.TABS_NONE

            val file2 = myFixture.configureByText("tab2.txt", "second")
            listener.fileOpened(fem, file2.virtualFile)
            ui.editorTabPlacement shouldBe javax.swing.SwingConstants.TOP

            fem.closeFile(file2.virtualFile)
            listener.fileClosed(fem, file2.virtualFile)
            ui.editorTabPlacement shouldBe com.intellij.ide.ui.UISettings.TABS_NONE
        } finally {
            jp.titze.intellij.helix.settings.HelixEffectiveSettings.clearAllOverrides()
            ui.editorTabPlacement = originalPlacement
        }
    }
}
