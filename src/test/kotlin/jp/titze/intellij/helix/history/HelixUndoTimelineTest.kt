// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.history

import com.intellij.openapi.command.undo.UndoManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.command.HelixCommandPopup
import jp.titze.intellij.helix.keymap.HelixDefaultKeymap
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixSpaceKeymap
import jp.titze.intellij.helix.ui.HelixUndotreePopup
import jp.titze.intellij.helix.ui.HelixWhichKeyMenus

class HelixUndoTimelineTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixUndoTimelineService.revisionProvider = null
        HelixUndoTimelineService.forceLocalHistoryInTest = false
        HelixTimeUndoService.clearTrackedTimestamps()
        HelixUndotreePopup.cancelActive()
        HelixKeymapManager.resetToDefaults()
    }

    override fun tearDown() {
        HelixUndoTimelineService.revisionProvider = null
        HelixUndoTimelineService.forceLocalHistoryInTest = false
        HelixTimeUndoService.clearTrackedTimestamps()
        HelixUndotreePopup.cancelActive()
        HelixActionDelegate.actionExecutor = null
        HelixKeymapManager.resetToDefaults()
        super.tearDown()
    }

    fun testDurationAndStepParsing() {
        HelixTimeUndoService.parseTarget("3") shouldBe TimeUndoTarget.Steps(3)
        HelixTimeUndoService.parseTarget("30s") shouldBe TimeUndoTarget.Duration(30_000L)
        HelixTimeUndoService.parseTarget("5m") shouldBe TimeUndoTarget.Duration(5 * 60_000L)
        HelixTimeUndoService.parseTarget("2h") shouldBe TimeUndoTarget.Duration(2 * 3_600_000L)
        HelixTimeUndoService.parseTarget("1d") shouldBe TimeUndoTarget.Duration(86_400_000L)
        HelixTimeUndoService.parseTarget("1h30m") shouldBe TimeUndoTarget.Duration(90 * 60_000L)
        HelixTimeUndoService.parseTarget("0") shouldBe null
        HelixTimeUndoService.parseTarget("-5m") shouldBe null
        HelixTimeUndoService.parseTarget("abc") shouldBe null
        HelixTimeUndoService.parseTarget("") shouldBe null
    }

    fun testComputeDiffProducesHunksAndContext() {
        val oldText = "line1\nline2\nline3\nline4\nline5"
        val newText = "line1\nline2\nline3_modified\nline4\nline5"

        val diff = HelixUndoTimelineService.computeDiff(oldText, newText, contextLines = 1)
        diff.any { it.kind == DiffLineKind.HUNK_HEADER } shouldBe true
        diff.any { it.kind == DiffLineKind.REMOVED && it.text == "line3" } shouldBe true
        diff.any { it.kind == DiffLineKind.ADDED && it.text == "line3_modified" } shouldBe true
        diff.any { it.kind == DiffLineKind.CONTEXT && it.text == "line2" } shouldBe true

        HelixUndoTimelineService.computeDiff(oldText, oldText).shouldBeEmpty()
    }

    fun testUndotreePopupWalksRevisionsAndTogglesDiffMode() {
        myFixture.configureByText("Sample.kt", "val x = 3\nval y = 4\n")
        val editor = myFixture.editor
        val now = 1_700_000_000_000L
        HelixUndoTimelineService.revisionProvider = {
            listOf(
                HelixRevisionEntry(0, now, RevisionSource.CURRENT, "Current Buffer", "val x = 3\nval y = 4\n", true),
                HelixRevisionEntry(1, now - 60_000L, RevisionSource.LOCAL_HISTORY, "Edit y", "val x = 3\nval y = 2\n"),
                HelixRevisionEntry(2, now - 300_000L, RevisionSource.LOCAL_HISTORY, "Edit x", "val x = 1\nval y = 2\n"),
            )
        }

        HelixSpaceKeymap.handle('U', editor) shouldBe true
        HelixUndotreePopup.isShowing() shouldBe true
        HelixUndotreePopup.currentItemsInTest shouldHaveSize 3
        HelixUndotreePopup.selectedIndexInTest shouldBe 1

        val (headerCurrent, diffCurrent) = HelixUndotreePopup.computePreviewDiff(
            HelixUndotreePopup.currentItemsInTest,
            HelixUndotreePopup.selectedIndexInTest,
            HelixUndotreePopup.diffModeInTest,
        )
        headerCurrent shouldContain "Current"
        diffCurrent.any { it.kind == DiffLineKind.REMOVED && it.text == "val y = 4" } shouldBe true
        diffCurrent.any { it.kind == DiffLineKind.ADDED && it.text == "val y = 2" } shouldBe true

        HelixUndotreePopup.stepSelectionInTest(1) shouldBe 2
        HelixUndotreePopup.toggleDiffModeInTest() shouldBe DiffMode.VS_PARENT

        val (headerParent, diffParent) = HelixUndotreePopup.computePreviewDiff(
            HelixUndotreePopup.currentItemsInTest,
            1,
            HelixUndotreePopup.diffModeInTest,
        )
        headerParent shouldContain "#2"
        diffParent.any { it.kind == DiffLineKind.REMOVED && it.text == "val x = 1" } shouldBe true
        diffParent.any { it.kind == DiffLineKind.ADDED && it.text == "val x = 3" } shouldBe true
    }

    fun testRestoreRevisionIsAtomicAndUndoable() {
        myFixture.configureByText("Restore.kt", "current text")
        val editor = myFixture.editor
        val entry = HelixRevisionEntry(
            index = 1,
            timestampMs = System.currentTimeMillis() - 120_000L,
            source = RevisionSource.LOCAL_HISTORY,
            label = "Older",
            content = "older text",
        )

        HelixUndoTimelineService.restoreRevision(editor, entry) shouldBe true
        editor.document.text shouldBe "older text"

        val undoManager = UndoManager.getInstance(project)
        val fileEditor = HelixUndoTimelineService.findSelectedFileEditor(project, myFixture.file.virtualFile, editor)!!
        undoManager.isUndoAvailable(fileEditor) shouldBe true
        undoManager.undo(fileEditor)
        editor.document.text shouldBe "current text"
    }

    fun testEarlierAndLaterWithTimeAndStepArguments() {
        myFixture.configureByText("Timeline.kt", "v3")
        val editor = myFixture.editor
        val baseTime = 1_700_000_000_000L
        HelixUndoTimelineService.revisionProvider = {
            listOf(
                HelixRevisionEntry(0, baseTime, RevisionSource.CURRENT, "Current", editor.document.text, true),
                HelixRevisionEntry(1, baseTime - 60_000L, RevisionSource.LOCAL_HISTORY, "1m ago", "v2"),
                HelixRevisionEntry(2, baseTime - 300_000L, RevisionSource.LOCAL_HISTORY, "5m ago", "v1"),
            )
        }

        HelixTimeUndoService.executeEarlier(editor, "5m", nowMs = baseTime) shouldBe true
        editor.document.text shouldBe "v1"

        HelixTimeUndoService.executeLater(editor, "4m", nowMs = baseTime) shouldBe true
        editor.document.text shouldBe "v2"

        val executed = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            executed.add(id)
            true
        }
        HelixCommandPopup.executeCommand("earlier 2", editor)
        executed shouldHaveSize 2
        executed.all { it == $$"$Undo" } shouldBe true

        executed.clear()
        HelixCommandPopup.executeCommand("later 3", editor)
        executed shouldHaveSize 3
        executed.all { it == $$"$Redo" } shouldBe true
    }

    fun testEarlierDurationFallsBackToUndoManager() {
        myFixture.configureByText("UndoFallback.kt", "")
        val editor = myFixture.editor
        jp.titze.intellij.helix.action.HelixActions.enterInsert(editor)
        myFixture.type("edited")
        jp.titze.intellij.helix.action.HelixActions.commitUndoCheckpoint(editor)
        editor.document.text shouldBe "edited"

        HelixUndoTimelineService.revisionProvider = { emptyList() }
        HelixTimeUndoService.executeEarlier(editor, "5m") shouldBe true
        editor.document.text shouldBe ""

        val fileEditor = HelixUndoTimelineService.findSelectedFileEditor(project, myFixture.file.virtualFile, editor)!!
        val undoManager = UndoManager.getInstance(project)
        require(undoManager.isRedoAvailable(fileEditor)) {
            "Expected redo to be available after executeEarlier; doc='${editor.document.text}'"
        }

        HelixTimeUndoService.executeLater(editor, "5m") shouldBe true
        editor.document.text shouldBe "edited"
    }

    fun testSpaceUBindingAndWhichKeyRegistration() {
        val defaultTrie = HelixDefaultKeymap.buildDefaultTrie(jp.titze.intellij.helix.state.HelixMode.NORMAL)
        val result = defaultTrie.resolve(
            listOf(
                jp.titze.intellij.helix.keymap.HelixKeyStroke.fromString("space"),
                jp.titze.intellij.helix.keymap.HelixKeyStroke.fromString("U"),
            ),
        )
        val leaf = result as jp.titze.intellij.helix.keymap.HelixKeymapResult.Leaf
        leaf.command shouldBe "undotree"

        val (_, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: error("Space menu missing")
        spaceItems.any { it.key == "U" && it.helixCommand == "undotree" } shouldBe true
    }

    fun testCollectRevisionsWithLocalHistoryEnabled() {
        val file = myFixture.addFileToProject("HistorySample.kt", "val v = 1\n")
        myFixture.openFileInEditor(file.virtualFile)
        val editor = myFixture.editor

        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.setText("val v = 2\n")
        }
        com.intellij.openapi.fileEditor.FileDocumentManager.getInstance().saveAllDocuments()
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.setText("val v = 3\n")
        }

        HelixUndoTimelineService.forceLocalHistoryInTest = true
        val revisions = HelixUndoTimelineService.collectRevisions(editor)
        revisions.first().isCurrent shouldBe true
        revisions.first().content shouldBe "val v = 3\n"

        val localHistoryRevisions = revisions.filter { it.source == RevisionSource.LOCAL_HISTORY }
        if (localHistoryRevisions.isNotEmpty()) {
            val diff = HelixUndoTimelineService.computeDiff(
                revisions.first().content!!,
                localHistoryRevisions.first().content!!,
            )
            diff.isNotEmpty() shouldBe true
        }
    }
}
