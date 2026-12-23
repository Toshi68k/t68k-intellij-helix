// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixEscapeMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

class HelixEditingActionsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        jp.titze.intellij.helix.keymap.HelixShortcutPolicy.macOverride = true
        HelixSettings.instance.activateInReadOnlyViewers = true
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
        HelixEditorEligibility.onReadOnlyNotice = null
        HelixRegisterManager.clear()
        jp.titze.intellij.helix.motion.HelixMotionHistory.lastMotion = null
        HelixInsertTracker.reset()
    }

    override fun tearDown() {
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        jp.titze.intellij.helix.keymap.HelixShortcutPolicy.macOverride = null
        HelixSettings.instance.activateInReadOnlyViewers = true
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
        HelixEditorEligibility.onReadOnlyNotice = null
        HelixRegisterManager.clear()
        jp.titze.intellij.helix.motion.HelixMotionHistory.lastMotion = null
        HelixInsertTracker.reset()
        super.tearDown()
    }

    fun testInitialModeIsNormal() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.mode shouldBe HelixMode.NORMAL
        editor.settings.isBlockCursor.shouldBeTrue()
    }

    fun testModeTransitions() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixActions.enterInsert(editor)
        state.mode shouldBe HelixMode.INSERT
        editor.settings.isBlockCursor.shouldBeFalse()

        HelixActions.enterNormalMode(editor)
        state.mode shouldBe HelixMode.NORMAL
        editor.settings.isBlockCursor.shouldBeTrue()

        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.SELECT

        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testDeleteAndChangeActions() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // In Select mode, select "hello " and 'd' deletes selection
        HelixActions.toggleSelectMode(editor)
        HelixMotions.moveNextWordStart(editor)
        caret.selectedText shouldBe "hello "

        HelixActions.deleteSelection(editor, enterInsert = false)
        editor.document.text shouldBe "world"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL

        // Select "world" and 'c' (change) deletes and enters Insert mode
        HelixActions.toggleSelectMode(editor)
        HelixMotions.moveWordEnd(editor)
        HelixActions.deleteSelection(editor, enterInsert = true)
        editor.document.text shouldBe ""
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
    }

    fun testKeyHandlerDispatch() {
        myFixture.configureByText("test.txt", "foo bar baz")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Press 'w' in Normal mode
        val handledW = HelixKeyHandler.handleKey('w', editor)
        handledW.shouldBeTrue()
        editor.caretModel.primaryCaret.offset shouldBe 4

        // Press 'g' sets pending sequence
        val handledG = HelixKeyHandler.handleKey('g', editor)
        handledG.shouldBeTrue()
        state.pendingSequence shouldBe "g"

        // Press 'g' completes 'gg'
        val handledG2 = HelixKeyHandler.handleKey('g', editor)
        handledG2.shouldBeTrue()
        state.pendingSequence shouldBe ""
        editor.caretModel.primaryCaret.offset shouldBe 0
    }

    fun testSpaceReplaceWithClipboard() {
        myFixture.configureByText("test.txt", "hello old_world end")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6) // on 'o' in old_world
        caret.setSelection(6, 15) // select "old_world"

        com.intellij.openapi.ide.CopyPasteManager.getInstance().setContents(
            java.awt.datatransfer.StringSelection("new_universe"),
        )

        // Trigger space R
        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('R', editor)

        editor.document.text shouldBe "hello new_universe end"
        caret.selectedText shouldBe "new_universe"
    }

    fun testNormalModeTypingDoesNotEdit() {
        val text = "hello world"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        jp.titze.intellij.helix.editor.HelixTypedActionHandler.install()

        // Type keys in normal mode via fixture (which goes through TypedActionHandler)
        myFixture.type('z')
        myFixture.type('q')
        myFixture.type('1')
        myFixture.type('2')
        editor.document.text shouldBe text
    }

    fun testInsertModeAllowsEditing() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        jp.titze.intellij.helix.editor.HelixTypedActionHandler.install()

        // Press 'i' to enter insert mode
        HelixKeyHandler.handleKey('i', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT

        myFixture.type('!')
        editor.document.text shouldBe "!hello"
    }

    fun testNormalModeBackspaceRemovesCountDigitWithoutEditingText() {
        val text = "some code text"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        HelixKeyHandler.handleKey('1', editor)
        HelixKeyHandler.handleKey('0', editor)
        state.count shouldBe 10

        myFixture.type('\b') // backspace
        state.count shouldBe 1
        editor.document.text shouldBe text

        myFixture.type('\b') // backspace
        state.count.shouldBeNull()
        editor.document.text shouldBe text

        // Another backspace when count is empty should still not delete document text
        myFixture.type('\b')
        editor.document.text shouldBe text
    }

    fun testPasteMultipleLinesCopiedWithXPastesBelowLineAtColumnZero() {
        val initialText = "line 1\nline 2\nline 3\nline 4\nline 5"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Move to line 2 ("line 2")
        caret.moveToOffset(editor.document.getLineStartOffset(1))
        // Select 2 lines with x (line 2 and line 3)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 2\nline 3\n"

        // Yank with y
        HelixKeyHandler.handleKey('y', editor)

        // Now move somewhere in the middle of line 5 ("line 5", say offset at column 3)
        caret.removeSelection()
        val line4Start = editor.document.getLineStartOffset(4) // line 5 (0-indexed line 4)
        caret.moveToOffset(line4Start + 3) // in middle of "line 5"

        // Paste with p
        HelixKeyHandler.handleKey('p', editor)

        val expectedText = "line 1\nline 2\nline 3\nline 4\nline 5\nline 2\nline 3"
        editor.document.text shouldBe expectedText
        // Pasted block should be selected (excluding inserted leading newline separator) with caret at the end
        caret.selectedText shouldBe "line 2\nline 3"
        caret.offset shouldBe editor.document.textLength
    }

    fun testPasteMultipleLinesCopiedWithXPastesBelowMiddleOfFile() {
        val initialText = "alpha\nbeta\ngamma\ndelta"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select line 1 ("alpha") and line 2 ("beta") with x
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "alpha\nbeta\n"
        HelixKeyHandler.handleKey('y', editor)

        // Move to middle of line "gamma" (line index 2, col 3)
        caret.removeSelection()
        val gammaStart = editor.document.getLineStartOffset(2)
        caret.moveToOffset(gammaStart + 3)

        // Press p
        HelixKeyHandler.handleKey('p', editor)

        val expected = "alpha\nbeta\ngamma\nalpha\nbeta\ndelta"
        editor.document.text shouldBe expected
        caret.selectedText shouldBe "alpha\nbeta\n"
        caret.offset shouldBe editor.document.getLineStartOffset(5)
    }

    fun testPasteMultipleLinesBeforeWithP() {
        val initialText = "line 1\nline 2\nline 3"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select line 1 and 2
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('y', editor)

        // Move into middle of line 3 (index 2)
        caret.removeSelection()
        val line3Start = editor.document.getLineStartOffset(2)
        caret.moveToOffset(line3Start + 3)

        // Press P (paste before)
        HelixKeyHandler.handleKey('P', editor)

        val expected = "line 1\nline 2\nline 1\nline 2\nline 3"
        editor.document.text shouldBe expected
        caret.selectedText shouldBe "line 1\nline 2\n"
        caret.offset shouldBe line3Start
    }

    fun testPasteSingleLineCopiedWithXPastesBelowLine() {
        val initialText = "first\nsecond\nthird"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select single line "first" with x
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first\n"
        HelixKeyHandler.handleKey('y', editor)

        // Move to column 3 of "second"
        caret.removeSelection()
        caret.moveToOffset(editor.document.getLineStartOffset(1) + 3)
        HelixKeyHandler.handleKey('p', editor)

        val expected = "first\nsecond\nfirst\nthird"
        editor.document.text shouldBe expected
        caret.selectedText shouldBe "first\n"
        caret.offset shouldBe editor.document.getLineStartOffset(3)
    }

    fun testPasteLinewiseIntoEmptyDocumentSelectsPastedBlockWithCaretAtEnd() {
        myFixture.configureByText("empty.txt", "")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        HelixRegisterManager.recordYank(
            text = "one\ntwo\n",
            isLinewise = true,
            pieces = listOf("one\ntwo\n"),
        )

        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "one\ntwo\n"
        caret.selectedText shouldBe "one\ntwo\n"
        caret.offset shouldBe editor.document.textLength
    }

    fun testSelectAfterPasteDisabledRestoresLegacyBehavior() {
        val settings = HelixSettings.instance
        val previous = settings.selectAfterPaste
        try {
            settings.selectAfterPaste = false
            myFixture.configureByText("legacy.txt", "alpha\nbeta\ngamma")
            val editor = myFixture.editor
            val caret = editor.caretModel.primaryCaret

            // Linewise p in middle of file clears selection and stays at start of first pasted line
            caret.moveToOffset(0)
            HelixKeyHandler.handleKey('x', editor)
            HelixKeyHandler.handleKey('y', editor)
            caret.removeSelection()
            caret.moveToOffset(editor.document.getLineStartOffset(1) + 2)
            HelixKeyHandler.handleKey('p', editor)
            editor.document.text shouldBe "alpha\nbeta\nalpha\ngamma"
            caret.hasSelection() shouldBe false
            caret.offset shouldBe editor.document.getLineStartOffset(2)

            // Characterwise p clears selection and lands at end of pasted text
            caret.setSelection(0, 2) // "al"
            HelixKeyHandler.handleKey('y', editor)
            caret.removeSelection()
            caret.moveToOffset(0)
            HelixKeyHandler.handleKey('p', editor)
            editor.document.text shouldBe "aallpha\nbeta\nalpha\ngamma"
            caret.hasSelection() shouldBe false
            caret.offset shouldBe 3
        } finally {
            settings.selectAfterPaste = previous
        }
    }

    fun testJoinTwoLinesNormalMode() {
        val initialText = "hello\nworld\nnext"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2)

        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe "hello world\nnext"
        caret.offset shouldBe 5
        caret.hasSelection().shouldBeFalse()
    }

    fun testJoinLinesTrimsWhitespaceAndIndentation() {
        val initialText = "val x = 10   \n    + 20"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe "val x = 10 + 20"
        caret.offset shouldBe 10
    }

    fun testJoinLinesWithCount() {
        val initialText = "line 1\nline 2\nline 3\nline 4"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 2J joins current line with next 2 lines (3 lines total)
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe "line 1 line 2 line 3\nline 4"
    }

    fun testJoinLinesWithMultilineSelection() {
        val initialText = "line 1\nline 2\nline 3\nline 4"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Select line 1 and extend to line 2 with x
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\nline 2\n"

        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe "line 1 line 2\nline 3\nline 4"
    }

    fun testJoinLinesOnLastLineDoesNothing() {
        val initialText = "first line\nsecond line"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(editor.document.getLineStartOffset(1))

        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe initialText
    }

    fun testJoinLinesInSelectModeKeepsSelection() {
        val initialText = "hello\nworld\nfoo"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixKeyHandler.handleKey('j', editor)

        HelixKeyHandler.handleKey('J', editor)

        editor.document.text shouldBe "hello world\nfoo"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        caret.selectedText shouldBe "hello world"
    }

    fun testReplaceCharNormalMode() {
        val initialText = "hello world"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6) // on 'w'

        val state = HelixStateManager.getOrCreate(editor)
        HelixKeyHandler.handleKey('r', editor)
        state.pendingSequence shouldBe "r"

        HelixKeyHandler.handleKey('W', editor)
        state.pendingSequence shouldBe ""
        editor.document.text shouldBe "hello World"
        caret.offset shouldBe 6
        caret.hasSelection().shouldBeFalse()
    }

    fun testReplaceCharWithCount() {
        val initialText = "hello world"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('z', editor)

        editor.document.text shouldBe "zzzlo world"
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()
    }

    fun testReplaceCharSelectionPreservesNewlines() {
        val initialText = "abc\ndef\n"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 7) // "abc\ndef"

        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('x', editor)

        editor.document.text shouldBe "xxx\nxxx\n"
        caret.selectedText shouldBe "xxx\nxxx"
        caret.offset shouldBe 0
    }

    fun testReplaceCharWithEnter() {
        val initialText = "hello world"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(5) // space

        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        HelixKeyHandler.handleKey('r', editor)
        HelixStateManager.getOrCreate(editor).pendingSequence shouldBe "r"

        myFixture.type('\n')

        editor.document.text shouldBe "hello\nworld"
        caret.offset shouldBe 5
    }

    fun testReplaceCharMultiCaret() {
        val initialText = "foo bar baz"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0) // 'f'
        editor.caretModel.addCaret(editor.offsetToVisualPosition(4), false) // 'b' in bar
        editor.caretModel.addCaret(editor.offsetToVisualPosition(8), false) // 'b' in baz

        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('X', editor)

        editor.document.text shouldBe "Xoo Xar Xaz"
    }

    fun testPendingReplaceCancelledByBackspace() {
        val initialText = "cancel test"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        HelixKeyHandler.handleKey('r', editor)
        state.pendingSequence shouldBe "r"

        myFixture.type('\b')
        state.pendingSequence shouldBe ""
        editor.document.text shouldBe initialText
    }

    fun testPendingReplaceCancelledByEscape() {
        val initialText = "cancel test"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('r', editor)
        state.pendingSequence shouldBe "r"

        val escapeAction = jp.titze.intellij.helix.editor.HelixEscapeAction()
        val dataContext = com.intellij.ide.DataManager.getInstance().getDataContext(editor.contentComponent)
        val event = com.intellij.testFramework.TestActionEvent.createTestEvent(escapeAction, dataContext)
        escapeAction.actionPerformed(event)

        state.pendingSequence shouldBe ""
        editor.document.text shouldBe initialText
    }

    fun testChangeKeyEntersInsertAndEscapeReturnsToNormal() {
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.mode shouldBe HelixMode.NORMAL

        // Press 'c' to change selection / character
        HelixKeyHandler.handleKey('c', editor)
        state.mode shouldBe HelixMode.INSERT
        editor.document.text shouldBe "ello world"

        // Escape should return to Normal mode
        myFixture.performEditorAction(com.intellij.openapi.actionSystem.IdeActions.ACTION_EDITOR_ESCAPE)
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testEscapeHandlerReturnsToNormalFromInsert() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        HelixEscapeHandler.handleEscape(editor)
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testSingleKeyReplaceWithClipboard() {
        val initialText = "hello old_world end"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6)
        caret.setSelection(6, 15) // select "old_world"

        com.intellij.openapi.ide.CopyPasteManager.getInstance().setContents(
            java.awt.datatransfer.StringSelection("new_universe"),
        )

        HelixKeyHandler.handleKey('R', editor)

        editor.document.text shouldBe "hello new_universe end"
        caret.selectedText shouldBe "new_universe"
    }

    fun testCommitUndoCheckpointBreaksTypingUndoHistory() {
        myFixture.configureByText("test.txt", "")
        val editor = myFixture.editor
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)

        HelixActions.enterInsert(editor)
        myFixture.type("hello ")

        HelixActions.commitUndoCheckpoint(editor)

        myFixture.type("world")
        editor.document.text shouldBe "hello world"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "hello "

        undoManager.undo(fileEditor)
        editor.document.text shouldBe ""
    }

    fun testCtrlSInInsertModeCommitsUndoCheckpointViaEventDispatcher() {
        myFixture.configureByText("test.txt", "")
        val editor = myFixture.editor
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)

        HelixActions.enterInsert(editor)
        myFixture.type("first ")

        val dispatcher = jp.titze.intellij.helix.editor.HelixEventDispatcher()
        val ctrlS = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_S,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(ctrlS).shouldBeTrue()
        ctrlS.isConsumed.shouldBeTrue()

        myFixture.type("second")
        editor.document.text shouldBe "first second"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "first "

        undoManager.undo(fileEditor)
        editor.document.text shouldBe ""
    }

    fun testCtrlSInInsertModeViaKeyHandler() {
        myFixture.configureByText("test.txt", "")
        val editor = myFixture.editor
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)

        HelixActions.enterInsert(editor)
        myFixture.type("part1 ")

        HelixKeyHandler.handleKey('\u0013', editor).shouldBeTrue()

        myFixture.type("part2")
        editor.document.text shouldBe "part1 part2"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "part1 "

        undoManager.undo(fileEditor)
        editor.document.text shouldBe ""
    }

    fun testCommitUndoCheckpointCommandPalette() {
        myFixture.configureByText("test.txt", "")
        val editor = myFixture.editor
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)

        HelixActions.enterInsert(editor)
        myFixture.type("foo ")

        val cmd = HelixCommands.COMMANDS
            .first { it.name == "commit-undo-checkpoint" }
        cmd.action(editor)

        myFixture.type("bar")
        editor.document.text shouldBe "foo bar"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "foo "
    }

    fun testDeleteAndChangeNoYank() {
        myFixture.configureByText("test.txt", "keep_me replace_me")
        val editor = myFixture.editor

        // Yank "keep_me" into default register
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 7)
        HelixActions.yankSelection(editor)
        HelixRegisterManager.defaultRegister?.text shouldBe "keep_me"

        // Select "replace_me" and delete with no-yank
        caret.setSelection(8, 18)
        HelixActions.deleteSelectionNoYank(editor)

        editor.document.text shouldBe "keep_me "
        // Verify default register still holds "keep_me"
        HelixRegisterManager.defaultRegister?.text shouldBe "keep_me"

        // Change no-yank
        caret.moveToOffset(8)
        caret.setSelection(0, 7)
        HelixActions.changeSelectionNoYank(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
        editor.document.text shouldBe " "
        HelixRegisterManager.defaultRegister?.text shouldBe "keep_me"
    }

    fun testRepeatLastInsert() {
        myFixture.configureByText("test.txt", "start end")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Enter insert mode
        state.setMode(HelixMode.INSERT)
        HelixInsertTracker.recordChar('X')
        HelixInsertTracker.recordChar('Y')
        HelixEscapeHandler.handleEscape(editor)

        state.mode shouldBe HelixMode.NORMAL
        HelixInsertTracker.lastInsertedText shouldBe "XY"

        // Move caret and repeat insert via '.'
        editor.caretModel.primaryCaret.moveToOffset(5)
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "startXY end"

        // Repeat with count
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "startXYXYXY end"
    }

    fun testJoinSelectionsSpace() {
        myFixture.configureByText("test.txt", "line1\nline2\nline3")
        val editor = myFixture.editor

        HelixActions.joinLines(editor, count = 1, selectSpace = true)
        editor.document.text shouldBe "line1 line2\nline3"
        val caret = editor.caretModel.primaryCaret
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe " "
        caret.selectionStart shouldBe 5
        caret.selectionEnd shouldBe 6
    }

    private fun dispatchKey(
        editor: com.intellij.openapi.editor.Editor,
        keyCode: Int,
        modifiers: Int = 0,
        keyChar: Char = java.awt.event.KeyEvent.CHAR_UNDEFINED,
    ): Boolean {
        val dispatcher = jp.titze.intellij.helix.editor.HelixEventDispatcher()
        val event = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            modifiers,
            keyCode,
            keyChar,
        )
        val handled = dispatcher.dispatch(event)
        return handled && event.isConsumed
    }

    fun testDeleteWordBackwardCtrlWAndAltBackspace() {
        myFixture.configureByText("test.txt", "val foo = hello_world.test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        // Cursor at end: "val foo = hello_world.test|"
        editor.caretModel.primaryCaret.moveToOffset(editor.document.textLength)

        // Delete "test" via Ctrl-w
        val ctrlWHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_W,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlWHandled.shouldBeTrue()
        editor.document.text shouldBe "val foo = hello_world."
        editor.caretModel.offset shouldBe "val foo = hello_world.".length

        // Delete "." via Alt-Backspace
        val altBsHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_BACK_SPACE,
            java.awt.event.InputEvent.ALT_DOWN_MASK,
        )
        altBsHandled.shouldBeTrue()
        editor.document.text shouldBe "val foo = hello_world"

        // Delete "hello_world" via KeyHandler \u0017 (Ctrl-w)
        HelixKeyHandler.handleKey('\u0017', editor).shouldBeTrue()
        editor.document.text shouldBe "val foo = "

        // Delete " = "
        HelixKeyHandler.handleKey('\u0017', editor).shouldBeTrue()
        editor.document.text shouldBe "val foo "

        // Delete " foo"
        HelixKeyHandler.handleKey('\u0017', editor).shouldBeTrue()
        editor.document.text shouldBe "val "
    }

    fun testDeleteWordBackwardMultiCaret() {
        myFixture.configureByText("test.txt", "apple banana\ncat doggy")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val doc = editor.document
        val line0End = doc.getLineEndOffset(0)
        val line1End = doc.getLineEndOffset(1)

        editor.caretModel.primaryCaret.moveToOffset(line0End)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(line1End), true)

        HelixActions.deleteWordBackward(editor)

        editor.document.text shouldBe "apple \ncat "
    }

    fun testDeleteWordForwardAltDAndAltDelete() {
        myFixture.configureByText("test.txt", "first second.third fourth")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        // Cursor at start: "|first second.third fourth"
        editor.caretModel.primaryCaret.moveToOffset(0)

        // Delete "first" via Alt-d
        val altDHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_D,
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            'd',
        )
        altDHandled.shouldBeTrue()
        editor.document.text shouldBe " second.third fourth"
        editor.caretModel.offset shouldBe 0

        // Delete " second" via Alt-Delete
        val altDelHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_DELETE,
            java.awt.event.InputEvent.ALT_DOWN_MASK,
        )
        altDelHandled.shouldBeTrue()
        editor.document.text shouldBe ".third fourth"

        // Multi-caret delete word forward
        myFixture.configureByText("test.txt", "alpha beta\ngamma delta")
        val editor2 = myFixture.editor
        val state2 = HelixStateManager.getOrCreate(editor2)
        state2.setMode(HelixMode.INSERT)

        editor2.caretModel.primaryCaret.moveToOffset(0)
        val line1Start = editor2.document.getLineStartOffset(1)
        editor2.caretModel.addCaret(editor2.offsetToVisualPosition(line1Start), true)

        HelixActions.deleteWordForward(editor2)
        editor2.document.text shouldBe " beta\n delta"
    }

    fun testKillToLineStartCtrlU() {
        myFixture.configureByText("test.txt", "    val result = 42")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        editor.caretModel.primaryCaret.moveToOffset(15) // after "val result "
        val ctrlUHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_U,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlUHandled.shouldBeTrue()
        editor.document.text shouldBe "= 42"
        editor.caretModel.offset shouldBe 0

        // Test via KeyHandler '\u0015'
        myFixture.configureByText("test.txt", "prefix content")
        val editor2 = myFixture.editor
        val state2 = HelixStateManager.getOrCreate(editor2)
        state2.setMode(HelixMode.INSERT)
        editor2.caretModel.primaryCaret.moveToOffset(7)
        HelixKeyHandler.handleKey('\u0015', editor2).shouldBeTrue()
        editor2.document.text shouldBe "content"
        editor2.caretModel.offset shouldBe 0
    }

    fun testKillToLineEndCtrlK() {
        myFixture.configureByText("test.txt", "first line\nsecond line")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        editor.caretModel.primaryCaret.moveToOffset(5) // after "first"
        val ctrlKHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_K,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlKHandled.shouldBeTrue()
        editor.document.text shouldBe "first\nsecond line"
        editor.caretModel.offset shouldBe 5

        // Cursor at line end deletes newline
        val ctrlKNewline = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_K,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlKNewline.shouldBeTrue()
        editor.document.text shouldBe "firstsecond line"
        editor.caretModel.offset shouldBe 5
    }

    fun testInsertRegisterCtrlR() {
        myFixture.configureByText("test.txt", "start | end")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixRegisterManager.set('a', jp.titze.intellij.helix.register.HelixRegisterEntry("INSERTED_VAL"))

        state.setMode(HelixMode.INSERT)
        editor.caretModel.primaryCaret.moveToOffset(6)

        // Press Ctrl-r
        val ctrlRHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_R,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlRHandled.shouldBeTrue()
        state.pendingSequence shouldBe "C-r"

        // Type register char 'a' via HelixTypedActionHandler
        val typedHandler = jp.titze.intellij.helix.editor.HelixTypedActionHandler(null)
        val dataContext = com.intellij.ide.DataManager.getInstance().getDataContext(editor.contentComponent)
        typedHandler.execute(editor, 'a', dataContext)

        editor.document.text shouldBe "start INSERTED_VAL| end"
        state.pendingSequence shouldBe ""

        // Escape to normal and test repeat insert via '.'
        HelixEscapeHandler.handleEscape(editor)
        state.mode shouldBe HelixMode.NORMAL

        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "INSERTED_VALstart INSERTED_VAL| end"
    }

    fun testInsertModeCompletionCtrlX() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlXHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_X,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlXHandled.shouldBeTrue()
            executedActions shouldBe listOf("CodeCompletion")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testInsertModeSignatureHelpCtrlP() {
        myFixture.configureByText("test.txt", "myFunction(|)")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlPHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_P,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlPHandled.shouldBeTrue()
            executedActions shouldBe listOf("ParameterInfo")

            // Also test direct typed control character '\u0010'
            executedActions.clear()
            val handledTyped = HelixKeyHandler.handleKey('\u0010', editor)
            handledTyped.shouldBeTrue()
            executedActions shouldBe listOf("ParameterInfo")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testInsertModeLineStartCtrlA() {
        myFixture.configureByText("test.txt", "val foo = hello_world.test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlAHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_A,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlAHandled.shouldBeTrue()
            executedActions shouldBe listOf("EditorLineStart")

            executedActions.clear()
            val handledTyped = HelixKeyHandler.handleKey('\u0001', editor)
            handledTyped.shouldBeTrue()
            executedActions shouldBe listOf("EditorLineStart")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testInsertModeLineEndCtrlE() {
        myFixture.configureByText("test.txt", "val foo = hello_world.test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlEHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_E,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlEHandled.shouldBeTrue()
            executedActions shouldBe listOf("EditorLineEnd")

            executedActions.clear()
            val handledTyped = HelixKeyHandler.handleKey('\u0005', editor)
            handledTyped.shouldBeTrue()
            executedActions shouldBe listOf("EditorLineEnd")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testInsertModeDeleteCharBackwardCtrlH() {
        myFixture.configureByText("test.txt", "val foo = hello_world.test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlHHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_H,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlHHandled.shouldBeTrue()
            executedActions shouldBe listOf("EditorBackSpace")

            executedActions.clear()
            val handledTyped = HelixKeyHandler.handleKey('\u0008', editor)
            handledTyped.shouldBeTrue()
            executedActions shouldBe listOf("EditorBackSpace")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testInsertModeDeleteCharForwardCtrlD() {
        myFixture.configureByText("test.txt", "val foo = hello_world.test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            val ctrlDHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_D,
                java.awt.event.InputEvent.CTRL_DOWN_MASK,
            )
            ctrlDHandled.shouldBeTrue()
            executedActions shouldBe listOf("EditorDelete")

            executedActions.clear()
            val handledTyped = HelixKeyHandler.handleKey('\u0004', editor)
            handledTyped.shouldBeTrue()
            executedActions shouldBe listOf("EditorDelete")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testNormalModeCtrlAAndCtrlDRemainIntact() {
        myFixture.configureByText("test.txt", "val count = 41")
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(13)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.NORMAL)

        val ctrlAHandled = dispatchKey(
            editor,
            java.awt.event.KeyEvent.VK_A,
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
        )
        ctrlAHandled.shouldBeTrue()
        editor.document.text shouldBe "val count = 42"
    }

    fun testEarlierAndLaterShortcuts() {
        myFixture.configureByText("test.txt", "sample text")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        val executedActions = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // Alt+u -> earlier / $Undo
            val altUHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_U,
                java.awt.event.InputEvent.ALT_DOWN_MASK,
            )
            altUHandled.shouldBeTrue()
            executedActions shouldBe listOf("\$Undo")

            // Count 3 with Alt+u -> 3x $Undo
            executedActions.clear()
            HelixKeyHandler.handleKey('3', editor)
            state.hasCount.shouldBeTrue()
            dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_U,
                java.awt.event.InputEvent.ALT_DOWN_MASK,
            )
            executedActions shouldBe listOf("\$Undo", "\$Undo", "\$Undo")

            // Alt+Shift+U -> later / $Redo
            executedActions.clear()
            val altShiftUHandled = dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_U,
                java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            )
            altShiftUHandled.shouldBeTrue()
            executedActions shouldBe listOf("\$Redo")

            // Count 2 with Alt+Shift+U -> 2x $Redo
            executedActions.clear()
            HelixKeyHandler.handleKey('2', editor)
            dispatchKey(
                editor,
                java.awt.event.KeyEvent.VK_U,
                java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            )
            executedActions shouldBe listOf("\$Redo", "\$Redo")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }
    }

    fun testLastInsertedTextRegisterPaste() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Type "!!!" in insert mode
        state.setMode(HelixMode.INSERT)
        HelixInsertTracker.recordChar('!')
        HelixInsertTracker.recordChar('!')
        HelixInsertTracker.recordChar('!')
        HelixEscapeHandler.handleEscape(editor)

        HelixInsertTracker.lastInsertedText shouldBe "!!!"

        // Position caret at index 5 (after "hello")
        editor.caretModel.primaryCaret.moveToOffset(5)

        // Select register '.' and paste
        HelixKeyHandler.handleKey('"', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('.', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('p', editor).shouldBeTrue()

        editor.document.text shouldBe "hello !!!world"
    }

    fun testOpenNewLineBelowWithOKeyHandler() {
        myFixture.configureByText("test.txt", "first line\nsecond line")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            editor.caretModel.primaryCaret.moveToOffset(2)
            HelixKeyHandler.handleKey('o', editor)
            state.mode shouldBe HelixMode.INSERT
            editor.document.text shouldBe "first line\n\nsecond line"
            editor.caretModel.primaryCaret.offset shouldBe 11
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testOpenNewLineAboveWithShiftOKeyHandler() {
        myFixture.configureByText("test.txt", "first line\nsecond line")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            val line2Offset = editor.document.getLineStartOffset(1)
            editor.caretModel.primaryCaret.moveToOffset(line2Offset + 2)
            HelixKeyHandler.handleKey('O', editor)
            state.mode shouldBe HelixMode.INSERT
            editor.document.text shouldBe "first line\n\nsecond line"
            editor.caretModel.primaryCaret.offset shouldBe 11
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testOpenNewLineBelowAndAboveWithLineSelection() {
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            // Single-line and multi-line x selections include trailing '\n'; o must still open below the selected lines
            myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4")
            val editor = myFixture.editor
            val state = HelixStateManager.getOrCreate(editor)

            HelixKeyHandler.handleKey('x', editor)
            HelixKeyHandler.handleKey('x', editor)
            editor.caretModel.primaryCaret.selectedText shouldBe "line 1\nline 2\n"

            HelixKeyHandler.handleKey('o', editor)
            state.mode shouldBe HelixMode.INSERT
            editor.document.text shouldBe "line 1\nline 2\n\nline 3\nline 4"
            editor.caretModel.primaryCaret.offset shouldBe 14

            // Reset to Normal mode, select lines 1-2 with 2x, and press O -> opens above line 1
            HelixActions.enterNormalMode(editor)
            myFixture.configureByText("test_above.txt", "line 0\nline 1\nline 2\nline 3")
            val aboveEditor = myFixture.editor
            val aboveState = HelixStateManager.getOrCreate(aboveEditor)
            aboveEditor.caretModel.primaryCaret.moveToOffset(aboveEditor.document.getLineStartOffset(1))
            HelixKeyHandler.handleKey('2', aboveEditor)
            HelixKeyHandler.handleKey('x', aboveEditor)
            aboveEditor.caretModel.primaryCaret.selectedText shouldBe "line 1\nline 2\n"

            HelixKeyHandler.handleKey('O', aboveEditor)
            aboveState.mode shouldBe HelixMode.INSERT
            aboveEditor.document.text shouldBe "line 0\n\nline 1\nline 2\nline 3"
            aboveEditor.caretModel.primaryCaret.offset shouldBe 7
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testOpenNewLineWithForwardAndBackwardPartialMultiLineSelection() {
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            val initial = "alpha\nbeta\ngamma"
            // Forward partial selection from inside alpha into beta (without trailing '\n')
            myFixture.configureByText("forward_o.txt", initial)
            val fwdEditor = myFixture.editor
            fwdEditor.caretModel.primaryCaret.moveToOffset(9) // in "beta"
            fwdEditor.caretModel.primaryCaret.setSelection(2, 9) // "pha\nbet"

            HelixKeyHandler.handleKey('o', fwdEditor)
            HelixStateManager.getOrCreate(fwdEditor).mode shouldBe HelixMode.INSERT
            fwdEditor.document.text shouldBe "alpha\nbeta\n\ngamma"
            fwdEditor.caretModel.primaryCaret.offset shouldBe 11

            // Backward partial selection (caret.offset == selectionStart) with o -> still opens below beta
            myFixture.configureByText("backward_o.txt", initial)
            val bwdBelowEditor = myFixture.editor
            bwdBelowEditor.caretModel.primaryCaret.moveToOffset(2)
            bwdBelowEditor.caretModel.primaryCaret.setSelection(null, 9, null, 2)

            HelixKeyHandler.handleKey('o', bwdBelowEditor)
            HelixStateManager.getOrCreate(bwdBelowEditor).mode shouldBe HelixMode.INSERT
            bwdBelowEditor.document.text shouldBe "alpha\nbeta\n\ngamma"
            bwdBelowEditor.caretModel.primaryCaret.offset shouldBe 11

            // Backward partial selection with O -> opens above alpha
            myFixture.configureByText("backward_O.txt", initial)
            val bwdAboveEditor = myFixture.editor
            bwdAboveEditor.caretModel.primaryCaret.moveToOffset(2)
            bwdAboveEditor.caretModel.primaryCaret.setSelection(null, 9, null, 2)

            HelixKeyHandler.handleKey('O', bwdAboveEditor)
            HelixStateManager.getOrCreate(bwdAboveEditor).mode shouldBe HelixMode.INSERT
            bwdAboveEditor.document.text shouldBe "\nalpha\nbeta\ngamma"
            bwdAboveEditor.caretModel.primaryCaret.offset shouldBe 0
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testOpenNewLineMultiCaretMultiLineBlocksWithAutoIndent() {
        val blockText = """
            class Sample {
                int a = 1;
                int b = 2;

                int c = 3;
                int d = 4;
            }
        """.trimIndent()

        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            // Multi-caret multi-line o (open below each block)
            myFixture.configureByText("SampleBelow.java", blockText)
            val belowEditor = myFixture.editor
            val belowDoc = belowEditor.document
            val belowPrimary = belowEditor.caretModel.primaryCaret
            belowPrimary.moveToOffset(belowDoc.getLineStartOffset(1) + 4)
            val belowSecond = belowEditor.caretModel.addCaret(
                belowEditor.offsetToVisualPosition(belowDoc.getLineStartOffset(4) + 4),
            )
            belowSecond.shouldNotBeNull()

            HelixKeyHandler.handleKey('2', belowEditor)
            HelixKeyHandler.handleKey('x', belowEditor)
            belowEditor.caretModel.caretCount shouldBe 2

            HelixKeyHandler.handleKey('o', belowEditor)
            HelixStateManager.getOrCreate(belowEditor).mode shouldBe HelixMode.INSERT
            belowEditor.caretModel.caretCount shouldBe 2
            belowDoc.text shouldBe """
                class Sample {
                    int a = 1;
                    int b = 2;
                    
                
                    int c = 3;
                    int d = 4;
                    
                }
            """.trimIndent()
            val belowCarets = belowEditor.caretModel.allCarets.sortedBy { it.offset }
            belowCarets[0].offset shouldBe belowDoc.getLineEndOffset(3)
            belowCarets[1].offset shouldBe belowDoc.getLineEndOffset(7)

            // Multi-caret multi-line O (open above each block)
            myFixture.configureByText("SampleAbove.java", blockText)
            val aboveEditor = myFixture.editor
            val aboveDoc = aboveEditor.document
            val abovePrimary = aboveEditor.caretModel.primaryCaret
            abovePrimary.moveToOffset(aboveDoc.getLineStartOffset(1) + 4)
            val aboveSecond = aboveEditor.caretModel.addCaret(
                aboveEditor.offsetToVisualPosition(aboveDoc.getLineStartOffset(4) + 4),
            )
            aboveSecond.shouldNotBeNull()

            HelixKeyHandler.handleKey('2', aboveEditor)
            HelixKeyHandler.handleKey('x', aboveEditor)
            aboveEditor.caretModel.caretCount shouldBe 2

            HelixKeyHandler.handleKey('O', aboveEditor)
            HelixStateManager.getOrCreate(aboveEditor).mode shouldBe HelixMode.INSERT
            aboveEditor.caretModel.caretCount shouldBe 2
            aboveDoc.text shouldBe """
                class Sample {
                    
                    int a = 1;
                    int b = 2;

                    
                    int c = 3;
                    int d = 4;
                }
            """.trimIndent()
            val aboveCarets = aboveEditor.caretModel.allCarets.sortedBy { it.offset }
            aboveCarets[0].offset shouldBe aboveDoc.getLineEndOffset(1)
            aboveCarets[1].offset shouldBe aboveDoc.getLineEndOffset(5)
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testNormalModeEnterCollapsesSelectionWithoutRecursiveException() {
        myFixture.configureByText("test.txt", "line one\nline two\nline three")
        val editor = myFixture.editor
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()
        try {
            editor.caretModel.primaryCaret.moveToOffset(0)
            editor.caretModel.primaryCaret.setSelection(0, 4)
            val secondCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(9), false)
            secondCaret?.setSelection(9, 13)

            myFixture.performEditorAction(com.intellij.openapi.actionSystem.IdeActions.ACTION_EDITOR_ENTER)

            editor.caretModel.allCarets.forEach { it.hasSelection().shouldBeFalse() }
        } finally {
            jp.titze.intellij.helix.editor.HelixEditorActionHandler.uninstall()
        }
    }

    fun testSingleLineIndentAndUnindent() {
        myFixture.configureByText("test.txt", "line one\nline two")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('>', editor)
        editor.document.text shouldBe "    line one\nline two"

        HelixKeyHandler.handleKey('<', editor)
        editor.document.text shouldBe "line one\nline two"
    }

    fun testMultiLineIndentAndUnindentWithLineSelection() {
        myFixture.configureByText("test.txt", "line one\nline two\nline three")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixMotions.selectLine(editor, 2)
        editor.caretModel.primaryCaret.hasSelection().shouldBeTrue()

        HelixKeyHandler.handleKey('>', editor)
        editor.document.text shouldBe "    line one\n    line two\nline three"

        HelixKeyHandler.handleKey('<', editor)
        editor.document.text shouldBe "line one\nline two\nline three"
    }

    fun testIndentAndUnindentWithCount() {
        myFixture.configureByText("test.txt", "line one\nline two")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('>', editor)
        editor.document.text shouldBe "        line one\nline two"

        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('<', editor)
        editor.document.text shouldBe "line one\nline two"
    }

    fun testMultiCaretIndentWithoutSelection() {
        myFixture.configureByText("test.txt", "line one\nline two\nline three")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(editor.document.getLineStartOffset(1))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(editor.document.getLineStartOffset(2)), false)

        HelixKeyHandler.handleKey('>', editor)
        editor.document.text shouldBe "line one\n    line two\n    line three"

        HelixKeyHandler.handleKey('<', editor)
        editor.document.text shouldBe "line one\nline two\nline three"
    }

    fun testSelectModeDeleteReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "world"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
    }

    fun testSelectModeChangeEntersInsertMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        HelixKeyHandler.handleKey('c', editor)
        editor.document.text shouldBe "world"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
    }

    fun testSelectModeYankReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        HelixKeyHandler.handleKey('y', editor)
        editor.document.text shouldBe "hello world"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "
    }

    fun testSelectModeReplaceCharReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('x', editor)
        editor.document.text shouldBe "xxxxxxworld"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        editor.caretModel.primaryCaret.selectedText shouldBe "xxxxxx"
    }

    fun testSelectModeToggleWithVPreservesSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        // Pressing 'v' again exits select mode to normal mode without clearing selection
        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "
        editor.document.text shouldBe "hello world"
    }

    fun testSelectModeEscapePreservesSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        // 1st Escape: exits SELECT to NORMAL mode, selection preserved
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        // 2nd Escape under HELIX_STANDARD: in NORMAL mode, selection still preserved
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        // Under PROGRESSIVE mode, Escape in NORMAL mode collapses selection
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        editor.caretModel.primaryCaret.hasSelection().shouldBeFalse()
    }

    fun testSelectModeCaseChangeReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "hello "

        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "HELLO world"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
        editor.caretModel.primaryCaret.selectedText shouldBe "HELLO "
    }

    fun testSelectModeReplaceWithYankedReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "foo bar")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Yank "foo"
        caret.setSelection(0, 3)
        HelixActions.yankSelection(editor)
        caret.removeSelection()

        // Select "bar" in select mode
        caret.moveToOffset(4)
        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "bar"

        // Replace with yanked text
        HelixKeyHandler.handleKey('R', editor)
        editor.document.text shouldBe "foo foo"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
    }

    fun testEnterInsertWithSelectionMovesCaretToSelectionStart() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "hello "
        caret.offset shouldBe 6

        HelixActions.enterInsert(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 0
    }

    fun testRepeatLastInsertInSelectModeReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "foo bar")
        val editor = myFixture.editor
        HelixInsertTracker.startInsert()
        HelixInsertTracker.recordText("abc")
        HelixInsertTracker.finishInsert()

        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(4)
        HelixKeyHandler.handleKey('v', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "bar"

        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "foo abc"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
    }

    fun testSortLinesNumeric() {
        myFixture.configureByText("test.txt", "item 10\nitem 2\nitem 1\nitem 20")
        val editor = myFixture.editor
        HelixActions.sortLines(editor, reverse = false, numeric = true)
        editor.document.text shouldBe "item 1\nitem 2\nitem 10\nitem 20"
    }

    fun testSortLinesNumericReverse() {
        myFixture.configureByText("test.txt", "item 10\nitem 2\nitem 1\nitem 20")
        val editor = myFixture.editor
        HelixActions.sortLines(editor, reverse = true, numeric = true)
        editor.document.text shouldBe "item 20\nitem 10\nitem 2\nitem 1"
    }

    fun testSortCommandPaletteNumericFlags() {
        myFixture.configureByText("test.txt", "line 100\nline 20\nline 3")
        val editor = myFixture.editor
        HelixCommands.execute("sort -n", editor)
        editor.document.text shouldBe "line 3\nline 20\nline 100"

        HelixCommands.execute("sort -rn", editor)
        editor.document.text shouldBe "line 100\nline 20\nline 3"
    }

    fun testReadOnlyNavigationAndYankWorkInReadOnlyDocumentAndViewer() {
        val sample = "fun foo() {\n    val bar = 1\n}"
        myFixture.configureByText("ro_nav.kt", sample)
        val editor = myFixture.editor as EditorEx

        editor.document.setReadOnly(true)
        try {
            assertReadOnlyNavigationAndYank(editor, sample)
        } finally {
            editor.document.setReadOnly(false)
        }

        editor.isViewer = true
        try {
            assertReadOnlyNavigationAndYank(editor, sample)
        } finally {
            editor.isViewer = false
        }
    }

    fun testReadOnlyBlocksInsertTransitionsMutationsAndCommands() {
        val sample = "alpha beta\ngamma delta"
        myFixture.configureByText("ro_block.txt", sample)
        val editor = myFixture.editor as EditorEx

        HelixInsertTracker.startInsert()
        HelixInsertTracker.recordText("inserted")
        HelixInsertTracker.finishInsert()
        HelixRegisterManager.recordYank("yanked", false, listOf("yanked"))

        editor.document.setReadOnly(true)
        try {
            assertReadOnlyBlocksEdits(editor, sample)
        } finally {
            editor.document.setReadOnly(false)
        }

        editor.isViewer = true
        try {
            assertReadOnlyBlocksEdits(editor, sample)
        } finally {
            editor.isViewer = false
        }
    }

    private fun assertReadOnlyNavigationAndYank(editor: EditorEx, initialText: String) {
        val notices = mutableListOf<String>()
        HelixEditorEligibility.onReadOnlyNotice = { _, msg -> notices.add(msg) }
        val state = HelixStateManager.getOrCreate(editor)
        val caret = editor.caretModel.primaryCaret
        caret.removeSelection()
        caret.moveToOffset(0)
        HelixActions.enterNormalMode(editor)

        // Word forward (w), line down (j), and goto top (gg)
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        caret.offset shouldBe 4
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.document.getLineNumber(caret.offset) shouldBe 1
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        caret.offset shouldBe 0

        // Matching bracket (mm)
        val openBrace = initialText.indexOf('{')
        caret.moveToOffset(openBrace)
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        caret.offset shouldBe initialText.indexOf('}')

        // Select mode + select line (vx) + yank (y)
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('v', editor).shouldBeTrue()
        state.mode shouldBe HelixMode.SELECT
        HelixKeyHandler.handleKey('x', editor).shouldBeTrue()
        caret.selectedText shouldBe "fun foo() {\n"
        HelixKeyHandler.handleKey('y', editor).shouldBeTrue()
        HelixRegisterManager.get('"')?.text shouldBe "fun foo() {\n"
        state.mode shouldBe HelixMode.NORMAL
        notices shouldBe emptyList()
        editor.document.text shouldBe initialText
    }

    private fun assertReadOnlyBlocksEdits(editor: EditorEx, initialText: String) {
        val notices = mutableListOf<String>()
        HelixEditorEligibility.onReadOnlyNotice = { _, msg -> notices.add(msg) }
        val state = HelixStateManager.getOrCreate(editor)
        val caret = editor.caretModel.primaryCaret
        caret.removeSelection()
        caret.moveToOffset(0)
        HelixActions.enterNormalMode(editor)

        fun assertBlocked(actionName: String, block: () -> Unit) {
            notices.clear()
            block()
            editor.document.text shouldBe initialText
            state.mode.isInsertable.shouldBeFalse()
            state.pendingSequence shouldBe ""
            assertTrue("Expected read-only notice for $actionName", notices.isNotEmpty())
            notices.last() shouldBe "Buffer is read-only"
        }

        // Insert transitions
        for (insertKey in listOf('i', 'a', 'I', 'A', 'o', 'O')) {
            assertBlocked("insert key '$insertKey'") {
                HelixKeyHandler.handleKey(insertKey, editor).shouldBeTrue()
            }
            state.mode shouldBe HelixMode.NORMAL
        }

        // Single-key mutations
        for (editKey in listOf('d', 'c', 'p', 'P', 'R', 'J', '~', '`', 'u', '=', '>', '<', '.')) {
            assertBlocked("edit key '$editKey'") {
                HelixKeyHandler.handleKey(editKey, editor).shouldBeTrue()
            }
            state.mode shouldBe HelixMode.NORMAL
        }

        // Count prefix should be cleanly consumed on blocked count-accepting keys
        assertBlocked("count + undo") {
            HelixKeyHandler.handleKey('3', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('u', editor).shouldBeTrue()
        }
        state.count.shouldBeNull()

        // Mutating chords: r<char>, ms(, [<space>, ]<space>, <space>c, <space>p
        assertBlocked("r + x") {
            HelixKeyHandler.handleKey('r', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('x', editor).shouldBeTrue()
        }
        assertBlocked("ms(") {
            HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('s', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('(', editor).shouldBeTrue()
        }
        assertBlocked("[<space>") {
            HelixKeyHandler.handleKey('[', editor).shouldBeTrue()
            HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
        }
        assertBlocked("]<space>") {
            HelixKeyHandler.handleKey(']', editor).shouldBeTrue()
            HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
        }
        assertBlocked("<space>c") {
            HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('c', editor).shouldBeTrue()
        }
        assertBlocked("<space>p") {
            HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('p', editor).shouldBeTrue()
        }

        // Select-mode mutation should also stay non-insertable and leave text untouched
        HelixKeyHandler.handleKey('v', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        assertBlocked("select + d") {
            HelixKeyHandler.handleKey('d', editor).shouldBeTrue()
        }
        HelixActions.enterNormalMode(editor)

        // Command palette & registry commands
        assertBlocked(":format") {
            HelixCommands.execute("format", editor)
        }
        assertBlocked("delete_selection command") {
            HelixCommandRegistry.execute("delete_selection", editor)
        }
    }

    fun testSeqCommandInsertsAndReplacesWithDefaultsStepZeroPaddingAndUndo() {
        // Default 1, 2, 3 insertion at unselected carets
        myFixture.configureByText("test.txt", "item-\nitem-\nitem-")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(doc.getLineEndOffset(0))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(1)))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(2)))

        HelixCommands.execute("seq", editor)
        doc.text shouldBe "item-1\nitem-2\nitem-3"
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("1", "2", "3")

        // Single-step undo restores all carets atomically
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)
        undoManager.undo(fileEditor)
        doc.text shouldBe "item-\nitem-\nitem-"

        // Custom start, step, negative step, and zero-padding replacing existing selections
        myFixture.configureByText("pad.txt", "id=x\nid=y\nid=z")
        val padEditor = myFixture.editor
        val padDoc = padEditor.document
        val state = HelixStateManager.getOrCreate(padEditor)
        state.setMode(HelixMode.SELECT)
        padEditor.caretModel.primaryCaret.setSelection(3, 4)
        padEditor.caretModel.addCaret(padEditor.offsetToVisualPosition(padDoc.getLineStartOffset(1) + 3))
        padEditor.caretModel.allCarets[1].setSelection(
            padDoc.getLineStartOffset(1) + 3,
            padDoc.getLineStartOffset(1) + 4,
        )
        padEditor.caretModel.addCaret(padEditor.offsetToVisualPosition(padDoc.getLineStartOffset(2) + 3))
        padEditor.caretModel.allCarets[2].setSelection(
            padDoc.getLineStartOffset(2) + 3,
            padDoc.getLineStartOffset(2) + 4,
        )

        HelixCommands.execute("seq 05 5", padEditor)
        padDoc.text shouldBe "id=05\nid=10\nid=15"
        state.mode shouldBe HelixMode.NORMAL

        HelixCommands.execute("seq -05 2", padEditor)
        padDoc.text shouldBe "id=-05\nid=-03\nid=-01"

        // Invalid args leave document untouched
        HelixCommands.execute("seq nope", padEditor)
        padDoc.text shouldBe "id=-05\nid=-03\nid=-01"

        // Registry dispatch with default args
        HelixCommandRegistry.execute("seq", padEditor).shouldBeTrue()
        padDoc.text shouldBe "id=1\nid=2\nid=3"
    }

    fun testAlphaCommandSupportsLowerUpperWrapAndCustomStep() {
        myFixture.configureByText("test.txt", "col_\ncol_\ncol_")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(doc.getLineEndOffset(0))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(1)))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(2)))

        HelixCommands.execute("alpha", editor)
        doc.text shouldBe "col_a\ncol_b\ncol_c"

        HelixCommands.execute("alpha A", editor)
        doc.text shouldBe "col_A\ncol_B\ncol_C"

        HelixCommands.execute("alpha y", editor)
        doc.text shouldBe "col_y\ncol_z\ncol_aa"

        HelixCommands.execute("alpha x 2", editor)
        doc.text shouldBe "col_x\ncol_z\ncol_ab"

        // Invalid start leaves document unchanged
        HelixCommands.execute("alpha 123", editor)
        doc.text shouldBe "col_x\ncol_z\ncol_ab"
    }

    fun testAlphaCommandNegativeStepValidatesBoundsWithoutClamping() {
        myFixture.configureByText("alpha_neg.txt", "k\nk\nk\nk")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.setSelection(0, 1)
        for (line in 1..3) {
            val start = doc.getLineStartOffset(line)
            editor.caretModel.addCaret(editor.offsetToVisualPosition(start))
            editor.caretModel.allCarets[line].setSelection(start, start + 1)
        }

        HelixCommands.execute("alpha d -1", editor)
        doc.text shouldBe "d\nc\nb\na"

        HelixCommands.execute("alpha ab -1", editor)
        doc.text shouldBe "ab\naa\nz\ny"

        // Stepping below 'a' must abort without mutating or clamping to 'a'
        HelixCommands.execute("alpha b -1", editor)
        doc.text shouldBe "ab\naa\nz\ny"
    }

    fun testUuidCommandGeneratesUniqueFormattedUuidsPerCaret() {
        myFixture.configureByText("test.txt", "id=\nid=\nid=")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(doc.getLineEndOffset(0))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(1)))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineEndOffset(2)))

        HelixCommands.execute("uuid", editor)
        val defaultLines = doc.text.lines().map { it.removePrefix("id=") }
        val uuidLowerRegex = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
        defaultLines.forEach { assertTrue("Expected UUID v4: $it", uuidLowerRegex.matches(it)) }
        defaultLines.toSet().size shouldBe 3

        HelixCommands.execute("uuid -uc", editor)
        val compactUpperLines = doc.text.lines().map { it.removePrefix("id=") }
        val uuidCompactUpperRegex = Regex("^[0-9A-F]{32}$")
        compactUpperLines.forEach { assertTrue("Expected compact upper UUID: $it", uuidCompactUpperRegex.matches(it)) }
        compactUpperLines.toSet().size shouldBe 3
    }

    fun testUniqueLinesAndSingleCaretReverse() {
        // Whole-buffer line deduplication preserving first occurrence & trailing newline
        myFixture.configureByText("lines.txt", "alpha\nbeta\nalpha\ngamma\nbeta\n")
        val editor = myFixture.editor
        HelixCommands.execute("unique", editor)
        editor.document.text shouldBe "alpha\nbeta\ngamma\n"

        // Reverse buffer lines with single caret and no selection
        HelixCommands.execute("reverse", editor)
        editor.document.text shouldBe "gamma\nbeta\nalpha\n"

        // Reverse selected multi-line subset only
        val doc = editor.document
        val line1Start = doc.getLineStartOffset(1)
        val line2End = doc.getLineEndOffset(2)
        editor.caretModel.primaryCaret.setSelection(line1Start, line2End)
        HelixCommands.execute("reverse", editor)
        doc.text shouldBe "gamma\nalpha\nbeta\n"

        // Reverse single-line selection reverses characters
        editor.caretModel.primaryCaret.setSelection(0, 5)
        HelixCommands.execute("reverse", editor)
        doc.text shouldBe "ammag\nalpha\nbeta\n"
    }

    fun testGeneratorsAndLineTransformsBlockedInReadOnlyDocument() {
        myFixture.configureByText("ro.txt", "b\na\nb\n")
        val editor = myFixture.editor as EditorEx
        editor.document.setReadOnly(true)
        try {
            for (cmd in listOf("seq", "alpha", "uuid", "unique", "unique-lines", "reverse")) {
                HelixCommands.execute(cmd, editor)
                editor.document.text shouldBe "b\na\nb\n"
            }
        } finally {
            editor.document.setReadOnly(false)
        }
    }

    fun testGeneratorsPreservePrimaryCaretIdentityAndBackwardOrientation() {
        myFixture.configureByText("gen_primary.txt", "xx yy zz")
        val editor = myFixture.editor
        // Caret at "zz" (6..8, forward) added first; caret at "xx" (0..2, backward) added last so it is primaryCaret
        editor.caretModel.primaryCaret.setSelection(6, 8)
        editor.caretModel.primaryCaret.moveToOffset(8)
        val midCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(5))!!
        midCaret.setSelection(3, 5)
        midCaret.moveToOffset(5)
        val firstPrimary = editor.caretModel.addCaret(editor.offsetToVisualPosition(0))!!
        firstPrimary.setSelection(2, 0)
        firstPrimary.moveToOffset(0)
        editor.caretModel.primaryCaret.selectionStart shouldBe 0

        HelixCommands.execute("seq 10 1", editor)
        editor.document.text shouldBe "10 11 12"
        val primaryAfterSeq = editor.caretModel.primaryCaret
        primaryAfterSeq.selectionStart shouldBe 0
        primaryAfterSeq.selectionEnd shouldBe 2
        primaryAfterSeq.offset shouldBe 0
        primaryAfterSeq.leadSelectionOffset shouldBe 2
        primaryAfterSeq.leadSelectionPosition shouldBe editor.offsetToVisualPosition(2)

        HelixCommands.execute("alpha a 1", editor)
        editor.document.text shouldBe "a b c"
        val primaryAfterAlpha = editor.caretModel.primaryCaret
        primaryAfterAlpha.selectionStart shouldBe 0
        primaryAfterAlpha.selectionEnd shouldBe 1
        primaryAfterAlpha.offset shouldBe 0
        primaryAfterAlpha.leadSelectionOffset shouldBe 1
        primaryAfterAlpha.leadSelectionPosition shouldBe editor.offsetToVisualPosition(1)

        HelixCommands.execute("uuid -c", editor)
        val primaryAfterUuid = editor.caretModel.primaryCaret
        primaryAfterUuid.selectionStart shouldBe 0
        primaryAfterUuid.selectionEnd shouldBe 32
        primaryAfterUuid.offset shouldBe 0
        primaryAfterUuid.leadSelectionOffset shouldBe 32
        primaryAfterUuid.leadSelectionPosition shouldBe editor.offsetToVisualPosition(32)
    }

    fun testReflowWithTextWidthAndPrefixPreservation() {
        myFixture.configureByText(
            "reflow.txt",
            "alpha beta gamma delta epsilon zeta\n\n// comment one two three four five six",
        )
        val editor = myFixture.editor

        // 1. Without text-width configured, :reflow delegates to FillParagraph
        val delegated = mutableListOf<String>()
        jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { id, _ ->
            delegated.add(id)
            true
        }
        try {
            HelixCommands.execute("reflow", editor)
            delegated shouldBe listOf("FillParagraph")
        } finally {
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
        }

        // 2. With text-width = 20 configured, :reflow wraps current paragraph and preserves comment prefixes
        jp.titze.intellij.helix.config.HelixEditorOptions.setOption("text-width", "20", editor).shouldBeTrue()
        try {
            editor.caretModel.primaryCaret.moveToOffset(0)
            HelixCommands.execute("reflow", editor)
            val lines = editor.document.text.split("\n")
            // First paragraph wrapped to <= 20 chars
            lines[0].length.let { it <= 20 }.shouldBeTrue()
            lines[1].length.let { it <= 20 }.shouldBeTrue()
            lines[0] shouldBe "alpha beta gamma"
            lines[1] shouldBe "delta epsilon zeta"

            // Comment paragraph preserves leading "// " prefix
            val commentStart = editor.document.text.indexOf("// comment")
            editor.caretModel.primaryCaret.moveToOffset(commentStart)
            HelixCommands.execute("reflow", editor)
            val updatedText = editor.document.text
            val commentLines = updatedText.substring(updatedText.indexOf("//")).split("\n")
            commentLines shouldBe listOf(
                "// comment one two",
                "// three four five",
                "// six",
            )

            // 3. Explicit :reflow <width> overrides text-width on selected range
            val pStart = updatedText.indexOf("//")
            editor.caretModel.primaryCaret.setSelection(pStart, updatedText.length)
            HelixCommands.execute("reflow 30", editor)
            val rewrapped = editor.document.text.substring(editor.document.text.indexOf("//")).split("\n")
            rewrapped shouldBe listOf(
                "// comment one two three four",
                "// five six",
            )
        } finally {
            jp.titze.intellij.helix.settings.HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testBufferAccurateInsertTrackingWithBackspaceAndReplacement() {
        myFixture.configureByText("test.txt", "start end")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(5)

        HelixKeyHandler.handleKey('i', editor)
        myFixture.type("helx")
        myFixture.performEditorAction("EditorBackSpace")
        myFixture.type("lo")
        HelixEscapeHandler.handleEscape(editor)

        HelixInsertTracker.lastInsertedText shouldBe "hello"
        editor.document.text shouldBe "starthello end"

        // Simulate completion / live-template replacement within insert span
        HelixKeyHandler.handleKey('i', editor)
        myFixture.type("pri")
        WriteCommandAction.runWriteCommandAction(project) {
            val offset = editor.caretModel.primaryCaret.offset
            editor.document.replaceString(offset - 3, offset, "println()")
            editor.caretModel.primaryCaret.moveToOffset(offset - 3 + "println()".length)
        }
        HelixEscapeHandler.handleEscape(editor)

        HelixInsertTracker.lastInsertedText shouldBe "println()"

        editor.caretModel.primaryCaret.moveToOffset(editor.document.textLength)
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text.endsWith("println()").shouldBeTrue()
    }

    fun testBufferAccurateInsertTrackingWithEnterAndWordDelete() {
        myFixture.configureByText("test.txt", "")
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('i', editor)
        myFixture.type("foo")
        myFixture.performEditorAction("EditorEnter")
        myFixture.type("bar")
        HelixEscapeHandler.handleEscape(editor)

        HelixInsertTracker.lastInsertedText shouldBe "foo\nbar"

        HelixKeyHandler.handleKey('i', editor)
        myFixture.type("one two")
        myFixture.performEditorAction("EditorDeleteToWordStart")
        myFixture.type("three")
        HelixEscapeHandler.handleEscape(editor)

        HelixInsertTracker.lastInsertedText shouldBe "one three"
    }

    fun testBufferAccurateInsertTrackingMultiCaret() {
        myFixture.configureByText("test.txt", "a\nb")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(1)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(3))

        HelixKeyHandler.handleKey('i', editor)
        myFixture.type("Xyz")
        myFixture.performEditorAction("EditorBackSpace")
        HelixEscapeHandler.handleEscape(editor)

        editor.document.text shouldBe "aXy\nbXy"
        HelixInsertTracker.lastInsertedText shouldBe "Xy"
    }

    fun testRepeatLastInsertOpenLineBelowAndAbove() {
        myFixture.configureByText("test.txt", "line1\nline2\nline3")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('o', editor)
        myFixture.type("added")
        HelixEscapeHandler.handleEscape(editor)
        editor.document.text shouldBe "line1\nadded\nline2\nline3"
        HelixInsertTracker.lastInsertedText shouldBe "added"

        // Repeat '.' on line3
        editor.caretModel.primaryCaret.moveToOffset(editor.document.text.indexOf("line3"))
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "line1\nadded\nline2\nline3\nadded"

        // Single undo reverts both opened line and inserted text
        HelixKeyHandler.handleKey('u', editor)
        editor.document.text shouldBe "line1\nadded\nline2\nline3"

        // Test 'O' (open above) + '.'
        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('O', editor)
        myFixture.type("top")
        HelixEscapeHandler.handleEscape(editor)
        editor.document.text shouldBe "top\nline1\nadded\nline2\nline3"

        editor.caretModel.primaryCaret.moveToOffset(editor.document.text.indexOf("line2"))
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "top\nline1\nadded\ntop\nline2\nline3"
    }

    fun testRepeatLastInsertOpenLineMultiCaret() {
        myFixture.configureByText("test.txt", "one\ntwo")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(4))

        HelixKeyHandler.handleKey('o', editor)
        myFixture.type("sub")
        HelixEscapeHandler.handleEscape(editor)
        editor.document.text shouldBe "one\nsub\ntwo\nsub"

        // Re-select "one" and "two" with 2 carets and repeat '.'
        editor.caretModel.removeSecondaryCarets()
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(editor.document.text.indexOf("two")))
        HelixKeyHandler.handleKey('.', editor)
        editor.document.text shouldBe "one\nsub\nsub\ntwo\nsub\nsub"
    }

    fun testPasteWithCount() {
        myFixture.configureByText("test.txt", "ab")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        // Yank 'a'
        HelixKeyHandler.handleKey('y', editor)

        // 3p pastes "aaa" after 'a'
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "aaaab"

        // 2P pastes "aa" before 'b'
        val bOffset = editor.document.text.indexOf('b')
        editor.caretModel.primaryCaret.moveToOffset(bOffset)
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('P', editor)
        editor.document.text shouldBe "aaaaaab"
    }

    fun testPsiSplitAndJoinParameters() {
        val initial = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", initial)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(initial.indexOf("b: String"))

        HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('S', editor).shouldBeTrue()
        val splitText = editor.document.text
        splitText.contains("\n").shouldBeTrue()
        splitText.lines().count { it.isNotBlank() } shouldBe 5
        editor.document.charsSequence[caret.offset] shouldBe 'b'

        HelixKeyHandler.handleKey(' ', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('J', editor).shouldBeTrue()
        editor.document.text shouldBe initial
        editor.document.charsSequence[caret.offset] shouldBe 'b'
    }

    fun testPsiJoinStripsTrailingComma() {
        val multiLine = "val items = listOf(\n    1,\n    2,\n)\n"
        myFixture.configureByText("test.kt", multiLine)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(multiLine.indexOf("1"))

        HelixActions.joinNode(editor).shouldBeTrue()
        editor.document.text shouldBe "val items = listOf(1, 2)\n"
    }

    fun testPsiJoinAbortsOnLineComment() {
        val withComment = "val items = listOf(\n    1, // keep comment\n    2\n)\n"
        myFixture.configureByText("test.kt", withComment)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(withComment.indexOf("1"))

        HelixActions.joinNode(editor).shouldBeFalse()
        editor.document.text shouldBe withComment
    }

    fun testPsiSplitJoinToggleCommand() {
        myFixture.configureByText("test.json", "[1, 2, 3]\n")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(2)

        HelixCommands.execute("psi-split-join", editor)
        editor.document.text.lines().count { it.isNotBlank() } shouldBe 5

        HelixCommands.execute("psi-split-join", editor)
        editor.document.text shouldBe "[1, 2, 3]\n"
    }

    fun testSwapSiblingParametersAndJsonEntries() {
        val ktText = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", ktText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        // Caret on 'S' of "String" inside second parameter
        caret.moveToOffset(ktText.indexOf("String"))

        HelixActions.swapNextSibling(editor).shouldBeTrue()
        editor.document.text shouldBe "fun process(a: Int, c: Boolean, b: String) {}\n"
        editor.document.charsSequence.subSequence(caret.offset, caret.offset + 6).toString() shouldBe "String"

        HelixActions.swapPrevSibling(editor).shouldBeTrue()
        editor.document.text shouldBe ktText
        editor.document.charsSequence.subSequence(caret.offset, caret.offset + 6).toString() shouldBe "String"

        val jsonText = """{"first": 1, "second": 2}"""
        myFixture.configureByText("test.json", jsonText)
        val jsonCaret = myFixture.editor.caretModel.primaryCaret
        jsonCaret.moveToOffset(jsonText.indexOf("second"))

        HelixActions.swapPrevSibling(myFixture.editor).shouldBeTrue()
        myFixture.editor.document.text shouldBe """{"second": 2, "first": 1}"""
        myFixture.editor.document.charsSequence.subSequence(jsonCaret.offset, jsonCaret.offset + 6)
            .toString() shouldBe "second"
    }

    fun testSwapSiblingViaEventDispatcher() {
        val text = "fun process(a: Int, b: String) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(text.indexOf("a: Int"))

        val dispatcher = jp.titze.intellij.helix.editor.HelixEventDispatcher()
        val altShiftN = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            java.awt.event.KeyEvent.VK_N,
            'N',
        )
        dispatcher.dispatch(altShiftN).shouldBeTrue()
        editor.document.text shouldBe "fun process(b: String, a: Int) {}\n"
        editor.document.charsSequence[caret.offset] shouldBe 'a'

        val altShiftP = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            java.awt.event.KeyEvent.VK_P,
            'P',
        )
        dispatcher.dispatch(altShiftP).shouldBeTrue()
        editor.document.text shouldBe text
        editor.document.charsSequence[caret.offset] shouldBe 'a'
    }

    fun testPsiLayoutReadOnlyGuard() {
        val text = "fun process(a: Int, b: String) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        (editor as EditorEx).isViewer = true
        editor.caretModel.primaryCaret.moveToOffset(text.indexOf("a: Int"))

        HelixActions.splitNode(editor).shouldBeFalse()
        HelixActions.joinNode(editor).shouldBeFalse()
        HelixActions.swapNextSibling(editor).shouldBeFalse()
        HelixActions.swapPrevSibling(editor).shouldBeFalse()
        editor.document.text shouldBe text
    }
}
