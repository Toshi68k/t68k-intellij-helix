// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.State
import com.intellij.openapi.editor.CaretState
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.register.HelixYankHistoryService
import jp.titze.intellij.helix.register.HelixYankHistoryState
import jp.titze.intellij.helix.register.HelixYankSecretFilter
import jp.titze.intellij.helix.register.HelixYankSourceKind
import jp.titze.intellij.helix.register.YankHistoryEntryState
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixVisualFeedback
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

class HelixRegistersTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        resetTestState()
    }

    override fun tearDown() {
        resetTestState()
        super.tearDown()
    }

    private fun resetTestState() {
        HelixReadAction.writingAllowedOverride = null
        HelixRegisterManager.clear()
        HelixVisualFeedback.clearAll()
        HelixSearchActions.lastSearchPattern = null
        HelixInsertTracker.reset()
        HelixKeymapManager.resetToDefaults()
        val settings = HelixSettings.instance
        settings.ctrlKeyOverrides = emptyMap()
        settings.yankHistoryMaxEntries = HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES
        settings.yankHistoryIncludeDeletes = false
        settings.yankHistoryPersistToDisk = false
        settings.yankHistorySkipSecrets = true
        settings.pasteCycleEnabled = true
    }

    private fun getClipboardText(): String? {
        val transferable = CopyPasteManager.getInstance().contents ?: return null
        return if (transferable.isDataFlavorSupported(DataFlavor.stringFlavor)) {
            transferable.getTransferData(DataFlavor.stringFlavor) as? String
        } else {
            null
        }
    }

    private fun setClipboardText(text: String) {
        CopyPasteManager.getInstance().setContents(StringSelection(text))
    }

    fun testBlackHoleRegisterDeleteDoesNotOverwriteClipboardOrRegisters() {
        myFixture.configureByText("test.txt", "delete me now")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        setClipboardText("important clipboard content")
        caret.setSelection(0, 10) // "delete me "

        // Type "_d
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('_', editor)
        HelixKeyHandler.handleKey('d', editor)

        editor.document.text shouldBe "now"
        getClipboardText() shouldBe "important clipboard content"
        HelixRegisterManager.defaultRegister.shouldBeNull()
    }

    fun testBlackHoleRegisterChangeDoesNotOverwriteClipboardAndEntersInsert() {
        myFixture.configureByText("test.txt", "change me now")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        setClipboardText("safe content")
        caret.setSelection(0, 10) // "change me "

        // Type "_c
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('_', editor)
        HelixKeyHandler.handleKey('c', editor)

        editor.document.text shouldBe "now"
        state.mode shouldBe HelixMode.INSERT
        getClipboardText() shouldBe "safe content"
        HelixRegisterManager.defaultRegister.shouldBeNull()
    }

    fun testBlackHoleRegisterPasteDoesNothing() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(5)

        // Type "_p
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('_', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "hello"
    }

    fun testNamedRegistersYankAndPaste() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Yank "alpha" into register 'a'
        caret.setSelection(0, 5)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('y', editor)

        // Yank "beta" into register 'b'
        caret.setSelection(6, 10)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('b', editor)
        HelixKeyHandler.handleKey('y', editor)

        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)

        // Paste register 'a'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('p', editor)

        // Paste register 'b'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('b', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "alpha beta gammaalphabeta"
    }

    fun testNamedRegisterUppercaseAppends() {
        myFixture.configureByText("test.txt", "first second")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Yank "first" into register 'a'
        caret.setSelection(0, 5)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('y', editor)

        // Append "second" to register 'a' with 'A'
        caret.setSelection(6, 12)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('A', editor)
        HelixKeyHandler.handleKey('y', editor)

        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)

        // Paste register 'a'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "first second\nfirst\nsecond"
    }

    fun testSystemClipboardRegistersPlusAndStar() {
        myFixture.configureByText("test.txt", "system text end")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.setSelection(0, 11) // "system text"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('+', editor)
        HelixKeyHandler.handleKey('y', editor)

        getClipboardText() shouldBe "system text"

        setClipboardText("external injection")
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)

        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('+', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "system text endexternal injection"
    }

    fun testNumberedYankAndDeleteRegisters() {
        myFixture.configureByText("test.txt", "yanked_line\ndeleted_line\nlast_line")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Yank line 1
        caret.setSelection(0, 12) // "yanked_line\n"
        HelixKeyHandler.handleKey('y', editor)

        // Delete line 2
        caret.setSelection(12, 25) // "deleted_line\n"
        HelixKeyHandler.handleKey('d', editor)

        // Register '0' should be yanked_line
        HelixRegisterManager.get('0')?.text shouldBe "yanked_line\n"
        // Register '1' should be deleted_line
        HelixRegisterManager.get('1')?.text shouldBe "deleted_line\n"

        // Paste from register '0'
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text.contains("yanked_line").shouldBeTrue()
    }

    fun testSearchAndBufferRegisters() {
        myFixture.configureByText("sample.txt", "base ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(editor.document.textLength)

        HelixSearchActions.lastSearchPattern = "target_word"

        // Paste search register "/"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('/', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "base target_word"

        // Paste buffer register "%"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('%', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "base target_wordsample.txt"
    }

    fun testWhichKeyShowsRegistersOnQuote() {
        myFixture.configureByText("test.txt", "text")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('"', editor)
        state.pendingSequence shouldBe "\""
        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("\"")
        menu?.first shouldBe "REGISTERS"
        menu?.second?.any { it.key == "_" }?.shouldBeTrue()

        HelixKeyHandler.handleKey('_', editor)
        state.pendingSequence shouldBe ""
        state.selectedRegister shouldBe '_'
    }

    fun testEscapeClearsSelectedRegister() {
        myFixture.configureByText("test.txt", "text")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        state.selectedRegister shouldBe 'a'

        HelixEscapeHandler.handleEscape(editor)
        state.selectedRegister.shouldBeNull()
    }

    fun testMultiCaretPieceWisePasteCharacterwise() {
        myFixture.configureByText("test.txt", "apple\nbanana\ncherry")
        val editor = myFixture.editor
        val sourceStates = listOf(
            CaretState(
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(12),
            ),
            CaretState(
                editor.offsetToLogicalPosition(13),
                editor.offsetToLogicalPosition(13),
                editor.offsetToLogicalPosition(19),
            ),
        )
        editor.caretModel.setCaretsAndSelections(sourceStates)
        editor.caretModel.caretCount shouldBe 3

        // Yank selections into register 'a'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('y', editor)

        // Set up target buffer with 3 lines
        myFixture.configureByText("test.txt", "1: \n2: \n3: ")
        val targetEditor = myFixture.editor
        val targetStates = listOf(
            CaretState(targetEditor.offsetToLogicalPosition(3), null, null),
            CaretState(targetEditor.offsetToLogicalPosition(7), null, null),
            CaretState(targetEditor.offsetToLogicalPosition(11), null, null),
        )
        targetEditor.caretModel.setCaretsAndSelections(targetStates)
        targetEditor.caretModel.caretCount shouldBe 3

        // Paste register 'a' after caret
        HelixKeyHandler.handleKey('"', targetEditor)
        HelixKeyHandler.handleKey('a', targetEditor)
        HelixKeyHandler.handleKey('p', targetEditor)

        targetEditor.document.text shouldBe "1: apple\n2: banana\n3: cherry"
    }

    fun testMultiCaretPieceWiseReplace() {
        myFixture.configureByText("test.txt", "foo bar")
        val editor = myFixture.editor
        val sourceStates = listOf(
            CaretState(
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(3),
            ),
            CaretState(
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(7),
            ),
        )
        editor.caretModel.setCaretsAndSelections(sourceStates)
        editor.caretModel.caretCount shouldBe 2

        // Yank into default register
        HelixKeyHandler.handleKey('y', editor)

        // Select target tokens "AAA" and "BBB"
        myFixture.configureByText("test.txt", "AAA BBB")
        val targetEditor = myFixture.editor
        val targetStates = listOf(
            CaretState(
                targetEditor.offsetToLogicalPosition(0),
                targetEditor.offsetToLogicalPosition(0),
                targetEditor.offsetToLogicalPosition(3),
            ),
            CaretState(
                targetEditor.offsetToLogicalPosition(4),
                targetEditor.offsetToLogicalPosition(4),
                targetEditor.offsetToLogicalPosition(7),
            ),
        )
        targetEditor.caretModel.setCaretsAndSelections(targetStates)
        targetEditor.caretModel.caretCount shouldBe 2

        // Replace with register text (R)
        HelixKeyHandler.handleKey('R', targetEditor)

        targetEditor.document.text shouldBe "foo bar"
    }

    fun testMultiPiecePasteWithSingleCaretPastesFirstPiece() {
        myFixture.configureByText("test.txt", "first\nsecond")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(12),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 2

        // Yank 2 pieces ("first", "second")
        HelixKeyHandler.handleKey('y', editor)

        // Target has single caret -> stock Helix pastes only the first piece
        myFixture.configureByText("test.txt", "result: ")
        val targetEditor = myFixture.editor
        targetEditor.caretModel.primaryCaret.moveToOffset(8)

        HelixKeyHandler.handleKey('p', targetEditor)
        targetEditor.document.text shouldBe "result: first"
    }

    fun testSelectionIndexRegisterHashNormalMode() {
        myFixture.configureByText("test.txt", "item \nitem \nitem ")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(editor.offsetToLogicalPosition(5), null, null),
            CaretState(editor.offsetToLogicalPosition(11), null, null),
            CaretState(editor.offsetToLogicalPosition(17), null, null),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        // Paste register '#' after caret ("#p)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('#', editor)
        HelixKeyHandler.handleKey('p', editor)

        editor.document.text shouldBe "item 0\nitem 1\nitem 2"
    }

    fun testSelectionIndexRegisterHashInsertMode() {
        myFixture.configureByText("test.txt", "id: \nid: \nid: ")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(editor.offsetToLogicalPosition(4), null, null),
            CaretState(editor.offsetToLogicalPosition(9), null, null),
            CaretState(editor.offsetToLogicalPosition(14), null, null),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        // Enter insert mode
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)

        // Trigger C-r, then '#'
        HelixKeyHandler.handleKey('\u0012', editor) // Ctrl+r
        HelixKeyHandler.handleKey('#', editor)

        editor.document.text shouldBe "id: 0\nid: 1\nid: 2"
    }

    fun testSelectionIndexRegisterHashIsReadOnly() {
        myFixture.configureByText("test.txt", "custom")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, 6)

        // Attempt to yank into '#'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('#', editor)
        HelixKeyHandler.handleKey('y', editor)

        editor.caretModel.primaryCaret.removeSelection()
        editor.caretModel.primaryCaret.moveToOffset(6)

        // Paste register '#'
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('#', editor)
        HelixKeyHandler.handleKey('p', editor)

        // Should still produce index "0", not "custom"
        editor.document.text shouldBe "custom0"
    }

    fun testWhichKeyShowsHashRegister() {
        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("\"")
        menu?.first shouldBe "REGISTERS"
        menu?.second?.any { it.key == "#" && it.label == "Selection index" }?.shouldBeTrue()
    }

    fun testGetAllRegistersIncludesStandardRegisters() {
        myFixture.configureByText("sample.txt", "hello world")
        val editor = myFixture.editor

        // Populate a named register and a delete register
        HelixRegisterManager.set('a', jp.titze.intellij.helix.register.HelixRegisterEntry("named_content"))
        HelixRegisterManager.recordDelete("deleted_line\n", isLinewise = true, pieces = emptyList())

        val registers = HelixRegisterManager.getAllRegisters(editor)
        val symbols = registers.map { it.register }

        symbols.contains('"').shouldBeTrue()
        symbols.contains('0').shouldBeTrue()
        symbols.contains('1').shouldBeTrue()
        symbols.contains('a').shouldBeTrue()
        symbols.contains('+').shouldBeTrue()
        symbols.contains('%').shouldBeTrue()
        symbols.contains('#').shouldBeTrue()
        symbols.contains('_').shouldBeTrue()

        val aItem = registers.first { it.register == 'a' }
        aItem.description shouldBe "Named 'a'"
        aItem.entry?.text shouldBe "named_content"
        aItem.previewText shouldBe "named_content"

        val bufferItem = registers.first { it.register == '%' }
        bufferItem.entry?.text shouldBe "sample.txt"
    }

    fun testRegisterItemFilteringAndTagText() {
        val item1 = jp.titze.intellij.helix.register.HelixRegisterItem(
            register = 'x',
            description = "Named 'x'",
            entry = jp.titze.intellij.helix.register.HelixRegisterEntry(
                text = "line 1\nline 2",
                isLinewise = true,
            ),
        )
        item1.matches("named").shouldBeTrue()
        item1.matches("x").shouldBeTrue()
        item1.matches("line 2").shouldBeTrue()
        item1.matches("nonexistent").shouldBeFalse()
        item1.previewText shouldBe "line 1⏎ line 2"
        item1.tagText shouldBe "[linewise]"

        val multiItem = jp.titze.intellij.helix.register.HelixRegisterItem(
            register = 'm',
            description = "Multi Piece",
            entry = jp.titze.intellij.helix.register.HelixRegisterEntry(
                text = "p1\np2\np3",
                pieces = listOf("p1", "p2", "p3"),
            ),
        )
        multiItem.tagText shouldBe "[3 pieces]"
    }

    fun testLastInsertRegisterDot() {
        myFixture.configureByText("insert.txt", "")
        val editor = myFixture.editor

        HelixInsertTracker.reset()
        HelixInsertTracker.startInsert()
        HelixInsertTracker.recordText("inserted_value")
        HelixInsertTracker.finishInsert()

        val dotEntry = HelixRegisterManager.get('.')
        dotEntry?.text shouldBe "inserted_value"

        val allRegs = HelixRegisterManager.getAllRegisters(editor)
        val dotItem = allRegs.firstOrNull { it.register == '.' }
        dotItem?.entry?.text shouldBe "inserted_value"
        dotItem?.description shouldBe "Last Insert"
    }

    fun testRegistersCommandExecution() {
        myFixture.configureByText("cmd.txt", "abc")
        val editor = myFixture.editor

        val commands = jp.titze.intellij.helix.command.HelixCommands.COMMANDS
        commands.any { it.name == "registers" && it.aliases.contains("reg") }.shouldBeTrue()

        // Execute :reg and :registers in headless test (safely returns without throwing)
        jp.titze.intellij.helix.command.HelixCommands.execute("reg", editor)
        jp.titze.intellij.helix.command.HelixCommands.execute("registers", editor)
        HelixActions.showRegistersPicker(editor)
    }

    fun testRegistersPickerPasteAction() {
        myFixture.configureByText("test.txt", "target: ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(8)

        HelixRegisterManager.set('v', jp.titze.intellij.helix.register.HelixRegisterEntry("value"))
        val item = HelixRegisterManager.getAllRegisters(editor).first { it.register == 'v' }

        jp.titze.intellij.helix.action.HelixRegisterActions.paste(editor, after = true, register = item.register)
        editor.document.text shouldBe "target: value"
    }

    fun testYankVisualFeedbackSingleSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 5)

        HelixKeyHandler.handleKey('y', editor)

        HelixVisualFeedback.hasActiveFlash(editor).shouldBeTrue()
        val highlighters = HelixVisualFeedback.getActiveHighlighters(editor)
        highlighters.size shouldBe 1
        highlighters[0].startOffset shouldBe 0
        highlighters[0].endOffset shouldBe 5

        HelixVisualFeedback.clearFlash(editor)
        HelixVisualFeedback.hasActiveFlash(editor).shouldBeFalse()
    }

    fun testYankVisualFeedbackMultiCaret() {
        myFixture.configureByText("test.txt", "line1\nline2\nline3")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0)
        caretModel.primaryCaret.setSelection(0, 5)
        val caret2 = caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
        caret2?.setSelection(6, 11)

        caretModel.caretCount shouldBe 2

        HelixKeyHandler.handleKey('y', editor)

        HelixVisualFeedback.hasActiveFlash(editor).shouldBeTrue()
        val highlighters = HelixVisualFeedback.getActiveHighlighters(editor)
        highlighters.size shouldBe 2

        HelixVisualFeedback.clearFlash(editor)
        HelixVisualFeedback.hasActiveFlash(editor).shouldBeFalse()
    }

    fun testSpaceYankToClipboardMultipleSelections() {
        myFixture.configureByText("test.txt", "alpha\nbeta\ngamma")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0)
        caretModel.primaryCaret.setSelection(0, 5) // "alpha"
        val caret2 = caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
        caret2?.setSelection(6, 10) // "beta"

        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('y', editor)

        getClipboardText() shouldBe "alpha\nbeta"
    }

    fun testSpaceYankMainSelectionToClipboardOnlyYanksPrimarySelection() {
        myFixture.configureByText("test.txt", "alpha\nbeta\ngamma")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0)
        caretModel.primaryCaret.setSelection(0, 5) // "alpha"
        val caret2 = caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
        caret2?.setSelection(6, 10) // "beta"

        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('Y', editor)

        getClipboardText() shouldBe "alpha"
    }

    fun testClipboardYankCommands() {
        myFixture.configureByText("test.txt", "first\nsecond")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0)
        caretModel.primaryCaret.setSelection(0, 5) // "first"
        val caret2 = caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
        caret2?.setSelection(6, 12) // "second"

        jp.titze.intellij.helix.command.HelixCommands.execute("yank-to-clipboard", editor)
        getClipboardText() shouldBe "first\nsecond"

        jp.titze.intellij.helix.command.HelixCommands.execute("yank-main-selection-to-clipboard", editor)
        getClipboardText() shouldBe "first"
    }

    fun testClearRegisterSpecificAndAll() {
        HelixRegisterManager.set('a', jp.titze.intellij.helix.register.HelixRegisterEntry("regA"))
        HelixRegisterManager.set('b', jp.titze.intellij.helix.register.HelixRegisterEntry("regB"))
        HelixRegisterManager.recordYank("defaultVal", isLinewise = false, pieces = listOf("defaultVal"))

        HelixRegisterManager.get('a')?.text shouldBe "regA"
        HelixRegisterManager.get('b')?.text shouldBe "regB"
        HelixRegisterManager.defaultRegister?.text shouldBe "defaultVal"

        // Clear specific register 'a'
        HelixRegisterManager.clear('a')
        HelixRegisterManager.get('a').shouldBeNull()
        HelixRegisterManager.get('b')?.text shouldBe "regB"
        HelixRegisterManager.defaultRegister?.text shouldBe "defaultVal"

        // Clear default register '"'
        HelixRegisterManager.clear('"')
        HelixRegisterManager.defaultRegister.shouldBeNull()
        HelixRegisterManager.get('b')?.text shouldBe "regB"

        // Clear all
        HelixRegisterManager.clear()
        HelixRegisterManager.get('b').shouldBeNull()
    }

    fun testClearRegisterCommandExecution() {
        myFixture.configureByText("test.txt", "content")
        val editor = myFixture.editor

        HelixRegisterManager.set('x', jp.titze.intellij.helix.register.HelixRegisterEntry("xVal"))
        HelixRegisterManager.set('y', jp.titze.intellij.helix.register.HelixRegisterEntry("yVal"))

        // Command with argument: :clear-register x
        jp.titze.intellij.helix.command.HelixCommands.execute("clear-register x", editor)
        HelixRegisterManager.get('x').shouldBeNull()
        HelixRegisterManager.get('y')?.text shouldBe "yVal"

        // Command without argument: :clear-register clears all
        jp.titze.intellij.helix.command.HelixCommands.execute("clear-register", editor)
        HelixRegisterManager.get('y').shouldBeNull()
    }

    fun testWhichKeyLivePreviewShowsPopulatedRegistersAndSnippets() {
        myFixture.configureByText("test.kt", "fun example() {\n    val name = 123\n}")
        val editor = myFixture.editor

        HelixRegisterManager.recordYank("val x = 1\n", isLinewise = true, pieces = listOf("val x = 1\n"))
        HelixRegisterManager.set('a', jp.titze.intellij.helix.register.HelixRegisterEntry("customNamedA"))
        HelixRegisterManager.recordDelete("deleted_line\n", isLinewise = true, pieces = listOf("deleted_line\n"))
        HelixSearchActions.lastSearchPattern = "findMe"
        HelixInsertTracker.startInsert()
        HelixInsertTracker.recordText("insertedVal")
        HelixInsertTracker.finishInsert()

        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("\"", HelixMode.NORMAL, editor)
        menu?.first shouldBe "REGISTERS"
        val items = menu?.second ?: emptyList()

        val defaultItem = items.firstOrNull { it.key == "\"" }
        defaultItem?.snippet shouldBe "[L] deleted_line"

        val yankItem = items.firstOrNull { it.key == "0" }
        yankItem?.snippet shouldBe "[L] val x = 1"

        val delItem = items.firstOrNull { it.key == "1" }
        delItem?.snippet shouldBe "[L] deleted_line"

        val namedItem = items.firstOrNull { it.key == "a" }
        namedItem?.label shouldBe "Named 'a'"
        namedItem?.snippet shouldBe "customNamedA"

        val searchItem = items.firstOrNull { it.key == "/" }
        searchItem?.snippet shouldBe "findMe"

        val bufferItem = items.firstOrNull { it.key == "%" }
        bufferItem?.snippet shouldBe "test.kt"

        val insertItem = items.firstOrNull { it.key == "." }
        insertItem?.snippet shouldBe "insertedVal"

        val hashItem = items.firstOrNull { it.key == "#" }
        hashItem?.snippet shouldBe "1 sel"

        val blackHoleItem = items.firstOrNull { it.key == "_" }
        blackHoleItem?.snippet shouldBe "(discard)"

        // Range placeholder "a-z" should not be shown when named register 'a' is populated
        items.any { it.key == "a-z" }.shouldBeFalse()
    }

    fun testWhichKeyLivePreviewSnippetTruncationAndMultiSelection() {
        myFixture.configureByText("test.txt", "content")
        val editor = myFixture.editor

        val longText = "this is an extremely long string that definitely exceeds thirty-six characters\n"
        HelixRegisterManager.recordYank(longText, isLinewise = true, pieces = listOf(longText))
        HelixRegisterManager.set(
            'm',
            jp.titze.intellij.helix.register.HelixRegisterEntry(
                text = "first\nsecond\nthird",
                isLinewise = false,
                pieces = listOf("first", "second", "third"),
            ),
        )
        HelixRegisterManager.set('w', jp.titze.intellij.helix.register.HelixRegisterEntry("   \n   "))

        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("\"", HelixMode.NORMAL, editor)
        val items = menu?.second ?: emptyList()

        val yankItem = items.first { it.key == "0" }
        yankItem.snippet?.endsWith("…")?.shouldBeTrue()
        yankItem.snippet?.startsWith("[L] ")?.shouldBeTrue()

        val multiItem = items.first { it.key == "m" }
        multiItem.snippet?.startsWith("[3 sel] ")?.shouldBeTrue()

        val whitespaceItem = items.first { it.key == "w" }
        whitespaceItem.snippet shouldBe "(whitespace)"
    }

    fun testWhichKeyLivePreviewInsertModeRegisterChord() {
        myFixture.configureByText("buffer.txt", "hello")
        val editor = myFixture.editor

        HelixRegisterManager.set('k', jp.titze.intellij.helix.register.HelixRegisterEntry("keepMe"))
        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("C-r", HelixMode.INSERT, editor)
        menu?.first shouldBe "INSERT REGISTER"
        val items = menu?.second ?: emptyList()
        items.firstOrNull { it.key == "k" }?.snippet shouldBe "keepMe"
    }

    fun testWhichKeyEmptyStatePlaceholders() {
        myFixture.configureByText("empty.txt", "abc")
        val editor = myFixture.editor

        val menu = jp.titze.intellij.helix.ui.HelixWhichKeyMenus.getMenu("\"", HelixMode.NORMAL, editor)
        val items = menu?.second ?: emptyList()

        items.firstOrNull { it.key == "1-9" }?.snippet shouldBe "(empty)"
        items.firstOrNull { it.key == "a-z" }?.snippet shouldBe "(empty)"
    }

    fun testStandardPasteAndReplaceRepeatLastPieceLikeStockHelix() {
        myFixture.configureByText("test.txt", "foo\nbar\n\n1:\n2:\n3:\n4:")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        // Select "foo" with e, copy caret down to "bar" with C, and yank with y
        caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('e', editor)
        HelixKeyHandler.handleKey('C', editor)
        caretModel.caretCount shouldBe 2
        HelixKeyHandler.handleKey('y', editor)

        // Move to ':' after "1", spawn 3 more carets with C (total 4), and paste with p
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(11) // ':' in "1:"
        HelixKeyHandler.handleKey('C', editor)
        HelixKeyHandler.handleKey('C', editor)
        HelixKeyHandler.handleKey('C', editor)
        caretModel.caretCount shouldBe 4

        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "foo\nbar\n\n1:foo\n2:bar\n3:bar\n4:bar"
    }

    fun testStandardPasteBeforeAndReplaceRepeatLastPieceAndFewerCaretsUsePrefix() {
        myFixture.configureByText("test.txt", "1\n2\n3\n4")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.recordYank(
            text = "foo\nbar",
            isLinewise = false,
            pieces = listOf("foo", "bar"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(0), null, null),
                CaretState(editor.offsetToLogicalPosition(2), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
                CaretState(editor.offsetToLogicalPosition(6), null, null),
            ),
        )

        HelixKeyHandler.handleKey('P', editor)
        editor.document.text shouldBe "foo1\nbar2\nbar3\nbar4"

        myFixture.configureByText("replace.txt", "x x x x")
        val replaceEditor = myFixture.editor
        replaceEditor.caretModel.setCaretsAndSelections(
            listOf(
                CaretState(
                    replaceEditor.offsetToLogicalPosition(0),
                    replaceEditor.offsetToLogicalPosition(0),
                    replaceEditor.offsetToLogicalPosition(1),
                ),
                CaretState(
                    replaceEditor.offsetToLogicalPosition(2),
                    replaceEditor.offsetToLogicalPosition(2),
                    replaceEditor.offsetToLogicalPosition(3),
                ),
                CaretState(
                    replaceEditor.offsetToLogicalPosition(4),
                    replaceEditor.offsetToLogicalPosition(4),
                    replaceEditor.offsetToLogicalPosition(5),
                ),
                CaretState(
                    replaceEditor.offsetToLogicalPosition(6),
                    replaceEditor.offsetToLogicalPosition(6),
                    replaceEditor.offsetToLogicalPosition(7),
                ),
            ),
        )
        HelixKeyHandler.handleKey('R', replaceEditor)
        replaceEditor.document.text shouldBe "foo bar bar bar"

        // Fewer carets than pieces uses the prefix of yanked pieces
        HelixRegisterManager.recordYank(
            text = "first\nsecond\nthird",
            isLinewise = false,
            pieces = listOf("first", "second", "third"),
        )
        myFixture.configureByText("fewer.txt", "a:\nb:")
        val fewerEditor = myFixture.editor
        fewerEditor.caretModel.setCaretsAndSelections(
            listOf(
                CaretState(fewerEditor.offsetToLogicalPosition(1), null, null),
                CaretState(fewerEditor.offsetToLogicalPosition(4), null, null),
            ),
        )
        HelixKeyHandler.handleKey('p', fewerEditor)
        fewerEditor.document.text shouldBe "a:first\nb:second"
    }

    fun testPasteCycleAfterDistributesPiecesAcrossMoreCarets() {
        myFixture.configureByText("test.txt", "a:\nb:\nc:\nd:")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.recordYank(
            text = "true\nfalse",
            isLinewise = false,
            pieces = listOf("true", "false"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(1), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
                CaretState(editor.offsetToLogicalPosition(7), null, null),
                CaretState(editor.offsetToLogicalPosition(10), null, null),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("paste-cycle", editor)
        editor.document.text shouldBe "a:true\nb:false\nc:true\nd:false"
    }

    fun testPasteCycleBeforeDistributesPiecesBeforeCarets() {
        myFixture.configureByText("test.txt", "1\n2\n3\n4")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.recordYank(
            text = "A:\nB:",
            isLinewise = false,
            pieces = listOf("A:", "B:"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(0), null, null),
                CaretState(editor.offsetToLogicalPosition(2), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
                CaretState(editor.offsetToLogicalPosition(6), null, null),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("paste-cycle-before", editor)
        editor.document.text shouldBe "A:1\nB:2\nA:3\nB:4"
    }

    fun testReplaceCycleReplacesSelectionsWithCyclingPieces() {
        myFixture.configureByText("test.txt", "x x x x")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.recordYank(
            text = "one\ntwo",
            isLinewise = false,
            pieces = listOf("one", "two"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(
                    editor.offsetToLogicalPosition(0),
                    editor.offsetToLogicalPosition(0),
                    editor.offsetToLogicalPosition(1),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(2),
                    editor.offsetToLogicalPosition(2),
                    editor.offsetToLogicalPosition(3),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(4),
                    editor.offsetToLogicalPosition(4),
                    editor.offsetToLogicalPosition(5),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(6),
                    editor.offsetToLogicalPosition(6),
                    editor.offsetToLogicalPosition(7),
                ),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("replace-cycle", editor)
        editor.document.text shouldBe "one two one two"
    }

    fun testPasteCycleWithFewerCaretsThanPiecesUsesPrefixOfPieces() {
        myFixture.configureByText("test.txt", "a:\nb:")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.recordYank(
            text = "first\nsecond\nthird",
            isLinewise = false,
            pieces = listOf("first", "second", "third"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(1), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("paste-cycle", editor)
        editor.document.text shouldBe "a:first\nb:second"
    }

    fun testPasteAndReplaceCycleAcceptRegisterArgumentAndKeymapRegistrySelectedRegister() {
        myFixture.configureByText("test.txt", "x x x x")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixRegisterManager.set(
            'a',
            jp.titze.intellij.helix.register.HelixRegisterEntry(
                text = "alpha\nbeta",
                pieces = listOf("alpha", "beta"),
            ),
        )
        HelixRegisterManager.recordYank(
            text = "default",
            isLinewise = false,
            pieces = listOf("default"),
        )

        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(
                    editor.offsetToLogicalPosition(0),
                    editor.offsetToLogicalPosition(0),
                    editor.offsetToLogicalPosition(1),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(2),
                    editor.offsetToLogicalPosition(2),
                    editor.offsetToLogicalPosition(3),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(4),
                    editor.offsetToLogicalPosition(4),
                    editor.offsetToLogicalPosition(5),
                ),
                CaretState(
                    editor.offsetToLogicalPosition(6),
                    editor.offsetToLogicalPosition(6),
                    editor.offsetToLogicalPosition(7),
                ),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("replace-cycle \"a", editor)
        editor.document.text shouldBe "alpha beta alpha beta"

        // Verify keymap binding via HelixCommandRegistry honors selectedRegister ("a)
        HelixRegisterManager.set(
            'b',
            jp.titze.intellij.helix.register.HelixRegisterEntry(
                text = "1\n2",
                pieces = listOf("1", "2"),
            ),
        )
        HelixStateManager.getOrCreate(editor).setSelectedRegister('b')
        jp.titze.intellij.helix.keymap.HelixCommandRegistry.execute("replace_cycle_with_yanked", editor)
        editor.document.text shouldBe "1 2 1 2"
    }

    fun testPasteCycleSinglePieceOrClipboardFallsBackToFullText() {
        myFixture.configureByText("test.txt", "a:\nb:")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        setClipboardText("one\ntwo")
        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(1), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
            ),
        )

        jp.titze.intellij.helix.command.HelixCommands.execute("paste-cycle +", editor)
        editor.document.text shouldBe "a:\none\ntwo\nb:\none\ntwo"
    }

    fun testAtMacroRegisterPasteInsertClearAndList() {
        myFixture.configureByText("test.txt", "prefix ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(editor.document.textLength)

        HelixRegisterManager.recordMacro('@', "@dw")
        HelixRegisterManager.get('@')?.text shouldBe "@dw"
        HelixRegisterManager.get('@')?.isMacro shouldBe true

        // Paste via "@p in Normal mode
        HelixKeyHandler.handleKey('"', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('@', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('p', editor).shouldBeTrue()
        editor.document.text shouldBe "prefix @dw"

        // Paste via C-r @ in Insert mode
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.INSERT)
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)
        HelixKeyHandler.handleKey('\u0012', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('@', editor).shouldBeTrue()
        editor.document.text shouldBe "prefix @dw@dw"

        // Appears in getAllRegisters with [macro] tag
        val atItem = HelixRegisterManager.getAllRegisters(editor).firstOrNull { it.register == '@' }
        atItem?.description shouldBe "Default Macro"
        atItem?.tagText shouldBe "[macro]"

        // :clear-register @ clears only @
        HelixRegisterManager.set('a', jp.titze.intellij.helix.register.HelixRegisterEntry("keepA"))
        jp.titze.intellij.helix.command.HelixCommands.execute("clear-register @", editor)
        HelixRegisterManager.get('@').shouldBeNull()
        HelixRegisterManager.getMacro('@').shouldBeNull()
        HelixRegisterManager.get('a')?.text shouldBe "keepA"
    }

    fun testYankHistoryRecordsDeduplicatesAndPreservesMultiCaretPieces() {
        myFixture.configureByText("notes.kt", "one two three\nfour five six")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val history = HelixYankHistoryService.instance

        // 1. Single-caret yank records text, source file, and promotes duplicates to top
        caretModel.primaryCaret.setSelection(0, 3) // "one"
        HelixKeyHandler.handleKey('y', editor)
        caretModel.primaryCaret.setSelection(4, 7) // "two"
        HelixKeyHandler.handleKey('y', editor)
        history.getEntries().map { it.text } shouldBe listOf("two", "one")
        history.getEntry(0)?.sourceFileName shouldBe "notes.kt"
        history.getEntry(0)?.sourceKind shouldBe HelixYankSourceKind.YANK

        // Re-yanking "one" deduplicates and moves it back to index 0
        caretModel.primaryCaret.setSelection(0, 3)
        HelixKeyHandler.handleKey('y', editor)
        history.getEntries().map { it.text } shouldBe listOf("one", "two")

        // 2. Multi-caret yank preserves pieces list
        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(
                    editor.offsetToLogicalPosition(14),
                    editor.offsetToLogicalPosition(14),
                    editor.offsetToLogicalPosition(18),
                ), // "four"
                CaretState(
                    editor.offsetToLogicalPosition(19),
                    editor.offsetToLogicalPosition(19),
                    editor.offsetToLogicalPosition(23),
                ), // "five"
            ),
        )
        HelixKeyHandler.handleKey('y', editor)
        val top = history.getEntry(0)!!
        top.normalizedPieces shouldBe listOf("four", "five")
        top.tagText shouldBe "[2 sel]"
    }

    fun testYankHistoryIncludeDeletesSettingAndBlackHoleExclusion() {
        myFixture.configureByText("sample.txt", "alpha beta gamma")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val history = HelixYankHistoryService.instance
        val settings = HelixSettings.instance

        // Deletes are excluded by default
        settings.yankHistoryIncludeDeletes = false
        caret.setSelection(0, 6) // "alpha "
        HelixKeyHandler.handleKey('d', editor)
        history.isEmpty().shouldBeTrue()

        // Enabling yankHistoryIncludeDeletes records regular deletes with DELETE badge
        settings.yankHistoryIncludeDeletes = true
        caret.setSelection(0, 5) // "beta "
        HelixKeyHandler.handleKey('d', editor)
        history.size() shouldBe 1
        history.getEntry(0)?.text shouldBe "beta "
        history.getEntry(0)?.sourceKind shouldBe HelixYankSourceKind.DELETE
        history.getEntry(0)?.tagText shouldBe "[del]"

        // Black-hole register ("_d) never pollutes yank history even when includeDeletes is true
        caret.setSelection(0, 5) // "gamma"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('_', editor)
        HelixKeyHandler.handleKey('d', editor)
        history.size() shouldBe 1
    }

    fun testYankHistoryCapacityTrimmingAndXmlPersistence() {
        val settings = HelixSettings.instance
        settings.yankHistoryMaxEntries = 10
        settings.yankHistoryPersistToDisk = true
        val service = HelixYankHistoryService.instance

        for (i in 1..15) {
            service.record(
                text = "entry-$i",
                isLinewise = (i % 2 == 0),
                pieces = listOf("p1-$i", "p2-$i"),
                sourceFileName = "f$i.kt",
                timestamp = 1000L + i,
            )
        }
        service.size() shouldBe 10
        service.getEntry(0)?.text shouldBe "entry-15"
        service.getEntry(9)?.text shouldBe "entry-6"

        val savedState = service.state
        service.clear()
        service.isEmpty().shouldBeTrue()

        service.loadState(savedState)
        service.size() shouldBe 10
        service.getEntry(0)?.text shouldBe "entry-15"
        service.getEntry(0)?.isLinewise shouldBe false
        service.getEntry(0)?.normalizedPieces shouldBe listOf("p1-15", "p2-15")
        service.getEntry(0)?.sourceFileName shouldBe "f15.kt"
        service.getEntry(1)?.isLinewise shouldBe true
    }

    fun testPasteFromHistoryAfterBeforeReplaceAndMultiCaret() {
        myFixture.configureByText("test.txt", "A B")
        val editor = myFixture.editor
        val service = HelixYankHistoryService.instance
        service.record(text = "old", isLinewise = false)
        service.record(text = "X\nY", isLinewise = false, pieces = listOf("X", "Y"))

        // Replace single character at caret with history entry #1 ("old")
        editor.caretModel.primaryCaret.setSelection(0, 1)
        HelixActions.pasteFromHistory(editor, historyIndex = 1, isReplace = true).shouldBeTrue()
        editor.document.text shouldBe "old B"

        // Multi-caret paste after using history entry #0 (["X", "Y"])
        editor.caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(2), null, null),
                CaretState(editor.offsetToLogicalPosition(4), null, null),
            ),
        )
        HelixActions.pasteFromHistory(editor, historyIndex = 0, after = true, isReplace = false).shouldBeTrue()
        editor.document.text shouldBe "oldX BY"

        // Paste before at index 0 with older entry #1 ("old")
        editor.caretModel.removeSecondaryCarets()
        editor.caretModel.primaryCaret.removeSelection()
        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixActions.pasteFromHistory(editor, historyIndex = 1, after = false, isReplace = false).shouldBeTrue()
        editor.document.text shouldBe "oldoldX BY"
    }

    fun testPostPasteCyclingWithCtrlPAndCtrlN() {
        myFixture.configureByText("cycle.txt", "alpha beta gamma\ntarget")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.setSelection(0, 5) // "alpha"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(6, 10) // "beta"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(11, 16) // "gamma"
        HelixKeyHandler.handleKey('y', editor)

        // Paste after at "target" (caret at 't' -> offset 17)
        caret.removeSelection()
        caret.moveToOffset(17)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "alpha beta gamma\ntgammaarget"
        caret.selectedText shouldBe "gamma"
        caret.offset shouldBe 23

        // Ctrl-p cycles older: "gamma" -> "beta" -> "alpha" -> wraps to "gamma"
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\ntbetaarget"
        caret.selectedText shouldBe "beta"
        caret.offset shouldBe 22

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\ntalphaarget"
        caret.selectedText shouldBe "alpha"
        caret.offset shouldBe 23

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\ntgammaarget"

        // Ctrl-n cycles newer: "gamma" -> "alpha"
        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\ntalphaarget"

        // Works for Replace (R) too
        caret.setSelection(17, editor.document.textLength)
        HelixKeyHandler.handleKey('R', editor)
        editor.document.text shouldBe "alpha beta gamma\ngamma"
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\nbeta"
    }

    fun testPostPasteCyclingLinewiseEofAndMultiCaretRoundTrip() {
        myFixture.configureByText("eof.txt", "line1\nline2")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val service = HelixYankHistoryService.instance

        // History index 0 = linewise "LINE_TWO\n", index 1 = charwise "mid", index 2 = multi-caret ["A", "B"]
        service.record(text = "A\nB", isLinewise = false, pieces = listOf("A", "B"))
        service.record(text = "mid", isLinewise = false)
        service.record(text = "LINE_TWO\n", isLinewise = true, pieces = listOf("LINE_TWO\n"))
        HelixRegisterManager.set(
            '0',
            jp.titze.intellij.helix.register.HelixRegisterEntry("LINE_TWO\n", isLinewise = true),
        )

        // Paste linewise at EOF line without trailing newline
        caretModel.primaryCaret.moveToOffset(7) // on "line2"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "line1\nline2\nLINE_TWO"
        caretModel.primaryCaret.selectedText shouldBe "LINE_TWO"
        caretModel.primaryCaret.offset shouldBe editor.document.textLength

        // Cycle to charwise "mid" and back to linewise "LINE_TWO" cleanly round-trips EOF newline
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "line1\nline2mid"
        caretModel.primaryCaret.selectedText shouldBe "mid"
        caretModel.primaryCaret.offset shouldBe editor.document.textLength
        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue()
        editor.document.text shouldBe "line1\nline2\nLINE_TWO"
        caretModel.primaryCaret.selectedText shouldBe "LINE_TWO"
        caretModel.primaryCaret.offset shouldBe editor.document.textLength

        // Multi-caret paste before & cycle across pieces
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.setText("1: 2:")
        }
        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(2), null, null),
                CaretState(editor.offsetToLogicalPosition(5), null, null),
            ),
        )
        HelixActions.pasteFromHistory(editor, historyIndex = 2, after = false, isReplace = false).shouldBeTrue()
        editor.document.text shouldBe "1:A 2:B"

        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // newer -> "mid" on both carets
        editor.document.text shouldBe "1:mid 2:mid"

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // older -> back to ["A", "B"]
        editor.document.text shouldBe "1:A 2:B"
    }

    fun testPasteSessionInvalidationOnMoveEditModeChangeAndNonCycleCommands() {
        myFixture.configureByText("inv.txt", "first second ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        caret.setSelection(0, 5) // "first"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(6, 12) // "second"
        HelixKeyHandler.handleKey('y', editor)

        // 1. Moving caret invalidates pasteSession
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)
        HelixKeyHandler.handleKey('p', editor)
        (state.pasteSession != null).shouldBeTrue()
        HelixKeyHandler.handleKey('h', editor)
        state.pasteSession.shouldBeNull()
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeFalse()

        // 2. Non-moving command (yank without caret move) invalidates pasteSession
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('p', editor)
        (state.pasteSession != null).shouldBeTrue()
        HelixKeyHandler.handleKey('y', editor)
        state.pasteSession.shouldBeNull()

        // 3. Entering Insert mode invalidates pasteSession
        HelixKeyHandler.handleKey('p', editor)
        (state.pasteSession != null).shouldBeTrue()
        HelixKeyHandler.handleKey('i', editor)
        state.pasteSession.shouldBeNull()
        HelixEscapeHandler.handleEscape(editor)

        // 4. External document edit invalidates pasteSession
        HelixKeyHandler.handleKey('p', editor)
        (state.pasteSession != null).shouldBeTrue()
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.insertString(0, "!")
        }
        state.pasteSession.shouldBeNull()

        // 5. Disabled pasteCycleEnabled prevents creating or cycling pasteSession
        HelixSettings.instance.pasteCycleEnabled = false
        HelixKeyHandler.handleKey('p', editor)
        state.pasteSession.shouldBeNull()
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeFalse()
    }

    fun testPostPasteCyclingDefersWriteWhenOutsideWriteSafeTransaction() {
        myFixture.configureByText("tx.txt", "first second ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.setSelection(0, 5) // "first"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(6, 12) // "second"
        HelixKeyHandler.handleKey('y', editor)

        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength - 1) // space at end
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "first second second"

        // Simulate IdeEventQueue preprocessor context where TransactionGuard.isWritingAllowed is false
        HelixReadAction.writingAllowedOverride = { false }
        try {
            dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
            // Write should be deferred until EDT flush rather than mutating in the write-unsafe context
            editor.document.text shouldBe "first second second"

            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
            editor.document.text shouldBe "first second first"

            dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue()
            PlatformTestUtil.dispatchAllInvocationEventsInIdeEventQueue()
            editor.document.text shouldBe "first second second"
        } finally {
            HelixReadAction.writingAllowedOverride = null
        }
    }

    fun testYankHistoryExcludesSensitiveFilesWhilePreservingRegisters() {
        val history = HelixYankHistoryService.instance

        // Sensitive files should still copy into '"' and '"0' for immediate pasting, but skip the history ring
        myFixture.configureByText(".env", "DB_HOST=localhost")
        val envEditor = myFixture.editor
        envEditor.caretModel.primaryCaret.setSelection(0, envEditor.document.textLength)
        HelixKeyHandler.handleKey('y', envEditor)

        HelixRegisterManager.get('0')?.text shouldBe "DB_HOST=localhost\n"
        history.isEmpty().shouldBeTrue()

        for (file in listOf(".env.production", "server.key", "id_rsa", "secrets.json", "credentials.yml")) {
            HelixYankSecretFilter.isSensitiveFile(file).shouldBeTrue()
            history.record(text = "plain-value-$file", sourceFileName = file)
        }
        history.isEmpty().shouldBeTrue()

        // Safe templates, public keys, and normal source files remain recorded
        for (safeFile in listOf(".env.example", "id_rsa.pub", "SecretService.kt")) {
            HelixYankSecretFilter.isSensitiveFile(safeFile).shouldBeFalse()
            history.record(text = "safe-value-$safeFile", sourceFileName = safeFile)
        }
        history.size() shouldBe 3

        // Disabling the filter allows recording from .env as well
        HelixSettings.instance.yankHistorySkipSecrets = false
        HelixKeyHandler.handleKey('y', envEditor)
        history.size() shouldBe 4
        history.getEntry(0)?.text shouldBe "DB_HOST=localhost\n"
    }

    fun testYankHistoryExcludesSecretPatternsAndAllowsSafeCode() {
        val history = HelixYankHistoryService.instance

        val pemKey = "-----BEGIN RSA PRIVATE " + "KEY-----\nMIIEpAIBAAKCAQEA..."
        val ghToken = "ghp_" + "a1b2c3d4e5f6g7h8i9j0k1l2"
        val awsKey = "AKIA" + "1234567890ABCDEF"
        val slackToken = "xoxb-" + "1234567890-abcdef"
        val stripeKey = "sk_live_" + "1234567890abcdefgh"
        val dbUri = "postgres://admin:S3cr3tP4ss!@db.internal:5432/app"
        val apiAssign = "API_KEY=realSecretValue123"
        val jsonAssign = "\"client_secret\": \"prodSecret999\""

        for (secret in listOf(pemKey, ghToken, awsKey, slackToken, stripeKey, dbUri, apiAssign, jsonAssign)) {
            HelixYankSecretFilter.containsSecretPattern(secret).shouldBeTrue()
            history.record(text = secret, sourceFileName = "notes.txt")
        }
        history.isEmpty().shouldBeTrue()

        // Normal code, type signatures, and placeholder literals should not trigger false positives
        val safeSamples = listOf(
            "val passwordValidator = checkPassword(input)",
            "val password: String? = null",
            "API_KEY=changeme",
            "password = <password>",
            $$"token = ${API_TOKEN}",
            "password = \"********\"",
        )
        for (safe in safeSamples) {
            HelixYankSecretFilter.containsSecretPattern(safe).shouldBeFalse()
            history.record(text = safe, sourceFileName = "Config.kt")
        }
        history.size() shouldBe safeSamples.size
    }

    fun testYankHistoryPersistToDiskOptionRoamingDisabledAndSizeCap() {
        val stateAnnotation = HelixYankHistoryService::class.java.getAnnotation(State::class.java)
        stateAnnotation.storages.single().roamingType shouldBe RoamingType.DISABLED

        val service = HelixYankHistoryService.instance
        val settings = HelixSettings.instance
        settings.yankHistoryPersistToDisk.shouldBeFalse()

        // Oversized yank (> 64 KB) still populates '"0' register, but is skipped from history
        val oversized = "x".repeat(HelixYankSecretFilter.MAX_ENTRY_CHARS + 1)
        HelixRegisterManager.recordYank(
            text = oversized,
            isLinewise = false,
            pieces = listOf(oversized),
            fileName = "generated.txt",
        )
        HelixRegisterManager.get('0')?.text?.length shouldBe oversized.length
        service.isEmpty().shouldBeTrue()

        // Default session-only mode keeps in-memory ring & Ctrl-p cycling working while persisting empty XML state
        myFixture.configureByText("session.txt", "one two ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 3)
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(4, 7)
        HelixKeyHandler.handleKey('y', editor)

        service.getEntries().map { it.text }.take(2) shouldBe listOf("two", "one")
        service.state.entries.isEmpty().shouldBeTrue()

        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength - 1)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "one two two"
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "one two one"

        // Legacy persisted XML is ignored while yankHistoryPersistToDisk is false
        val legacyState = HelixYankHistoryState().apply {
            entries.add(
                YankHistoryEntryState().apply {
                    text = "safe-entry"
                    sourceFileName = "Main.kt"
                },
            )
            entries.add(
                YankHistoryEntryState().apply {
                    text = "API_KEY=legacySecret999"
                    sourceFileName = "app.env"
                },
            )
            entries.add(
                YankHistoryEntryState().apply {
                    text = "from-env"
                    sourceFileName = ".env"
                },
            )
            entries.add(
                YankHistoryEntryState().apply {
                    text = oversized
                    sourceFileName = "big.txt"
                },
            )
        }
        service.loadState(legacyState)
        service.isEmpty().shouldBeTrue()

        // When user opts in to local disk persistence, legacy secrets/oversized entries are still filtered out
        settings.yankHistoryPersistToDisk = true
        service.loadState(legacyState)
        service.getEntries().map { it.text } shouldBe listOf("safe-entry")
        service.state.entries.map { it.text } shouldBe listOf("safe-entry")
    }

    fun testMixedLinewiseAndCharwisePostPasteCycling() {
        myFixture.configureByText("mixed.txt", "line1\nline2")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val service = HelixYankHistoryService.instance

        // Ring: 0 = linewise "LINE_A\n", 1 = charwise "mid", 2 = linewise "LINE_B\n"
        service.record(text = "LINE_B\n", isLinewise = true, pieces = listOf("LINE_B\n"))
        service.record(text = "mid", isLinewise = false, pieces = listOf("mid"))
        service.record(text = "LINE_A\n", isLinewise = true, pieces = listOf("LINE_A\n"))
        HelixRegisterManager.set(
            '0',
            jp.titze.intellij.helix.register.HelixRegisterEntry("LINE_A\n", isLinewise = true),
        )

        // 1. Middle-of-file linewise paste -> charwise keeps trailing newline so line2 is not glued onto "mid"
        caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "line1\nLINE_A\nline2"
        caretModel.primaryCaret.selectedText shouldBe "LINE_A\n"
        caretModel.primaryCaret.offset shouldBe editor.document.getLineStartOffset(2)

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // -> "mid"
        editor.document.text shouldBe "line1\nmid\nline2"
        caretModel.primaryCaret.selectedText shouldBe "mid\n"
        caretModel.primaryCaret.offset shouldBe editor.document.getLineStartOffset(2)

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // -> "LINE_B"
        editor.document.text shouldBe "line1\nLINE_B\nline2"
        caretModel.primaryCaret.selectedText shouldBe "LINE_B\n"
        caretModel.primaryCaret.offset shouldBe editor.document.getLineStartOffset(2)

        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // -> "mid"
        editor.document.text shouldBe "line1\nmid\nline2"

        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // -> "LINE_A"
        editor.document.text shouldBe "line1\nLINE_A\nline2"

        // 2. Initial charwise paste -> linewise relocates to its own line -> charwise restores inline slot
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.setText("alpha\nbeta")
        }
        HelixRegisterManager.set(
            '0',
            jp.titze.intellij.helix.register.HelixRegisterEntry("mid", isLinewise = false),
        )
        caretModel.primaryCaret.moveToOffset(0) // on 'a' of "alpha"
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "amidlpha\nbeta"

        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // newer -> "LINE_A" (linewise)
        editor.document.text shouldBe "alpha\nLINE_A\nbeta"

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // older -> "mid" (restores inline slot)
        editor.document.text shouldBe "amidlpha\nbeta"

        // 3. Multi-caret charwise -> linewise -> charwise round-trip preserves exact offsets
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            editor.document.setText("x1\ny1")
        }
        caretModel.setCaretsAndSelections(
            listOf(
                CaretState(editor.offsetToLogicalPosition(0), null, null),
                CaretState(editor.offsetToLogicalPosition(3), null, null),
            ),
        )
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "xmid1\nymid1"

        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // -> "LINE_A" on both lines
        editor.document.text shouldBe "x1\nLINE_A\ny1\nLINE_A"

        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // -> back to inline "mid"
        editor.document.text shouldBe "xmid1\nymid1"
    }

    fun testPasteCycleRespectsCustomCtrlBindings() {
        myFixture.configureByText("custom.txt", "first second\ntarget ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.setSelection(0, 5) // "first"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(6, 12) // "second"
        HelixKeyHandler.handleKey('y', editor)

        // Bind C-p in normal mode to move_line_up; post-paste cycling must not hijack it
        HelixKeymapManager.bind(HelixMode.NORMAL, "C-p", "move_line_up", "Custom up")
        HelixKeymapManager.bind(HelixMode.NORMAL, "C-n", "paste_history_next", "Explicit next")

        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength - 1) // space at end of line 2
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "first second\ntarget second"

        // C-n is explicitly bound to paste_history_next, so it still cycles
        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue()
        editor.document.text shouldBe "first second\ntarget first"

        // C-p is customized to move_line_up, so it executes move_line_up instead of cycling paste
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "first second\ntarget first"
        editor.caretModel.primaryCaret.logicalPosition.line shouldBe 0
    }

    fun testPasteAndCycleMergeIntoSingleUndoStep() {
        myFixture.configureByText("undo.txt", "alpha beta gamma\nout ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val fileEditor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(myFixture.file.virtualFile)
        val undoManager = com.intellij.openapi.command.undo.UndoManager.getInstance(project)

        caret.setSelection(0, 5) // "alpha"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(6, 10) // "beta"
        HelixKeyHandler.handleKey('y', editor)
        caret.setSelection(11, 16) // "gamma"
        HelixKeyHandler.handleKey('y', editor)

        // 1. p + Ctrl-p + Ctrl-p merges into a single undoable step
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength - 1)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "alpha beta gamma\nout gamma"
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue()
        editor.document.text shouldBe "alpha beta gamma\nout alpha"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "alpha beta gamma\nout "

        undoManager.redo(fileEditor)
        editor.document.text shouldBe "alpha beta gamma\nout alpha"

        // 2. Replace R + Ctrl-p also merges into a single undoable step
        caret.setSelection(0, 5) // "alpha"
        HelixKeyHandler.handleKey('R', editor) // replaces with "0 ("gamma")
        editor.document.text shouldBe "gamma beta gamma\nout alpha"
        dispatchCtrlKey(editor, KeyEvent.VK_P).shouldBeTrue() // -> "beta"
        editor.document.text shouldBe "beta beta gamma\nout alpha"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe "alpha beta gamma\nout alpha"

        // 3. Mixed charwise -> linewise cycle also merges into one undo step
        caret.removeSelection()
        caret.setSelection(6, 10) // "beta"
        HelixKeyHandler.handleKey('y', editor)
        HelixYankHistoryService.instance.record(text = "LINE_X\n", isLinewise = true, pieces = listOf("LINE_X\n"))
        caret.removeSelection()
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('p', editor) // charwise "beta" -> "abetalpha beta gamma\nout alpha"
        editor.document.text shouldBe "abetalpha beta gamma\nout alpha"
        dispatchCtrlKey(editor, KeyEvent.VK_N).shouldBeTrue() // wraps to newest: linewise "LINE_X\n"
        editor.document.text shouldBe "alpha beta gamma\nLINE_X\nout alpha"
        undoManager.undo(fileEditor)
        editor.document.text shouldBe "alpha beta gamma\nout alpha"

        // 4. Separate p sessions remain separate undo steps
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength - 1)
        HelixKeyHandler.handleKey('p', editor)
        val afterFirstPaste = "alpha beta gamma\nout alphabeta"
        editor.document.text shouldBe afterFirstPaste
        HelixStateManager.getOrCreate(editor).clearPasteSession()
        caret.moveToOffset(editor.document.textLength - 1)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "alpha beta gamma\nout alphabetabeta"

        undoManager.undo(fileEditor)
        editor.document.text shouldBe afterFirstPaste
    }

    fun testYankOnEmptyLastLineAtEofAndEmptyPaste() {
        myFixture.configureByText("eof_yank.txt", "abc\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Yank "abc" first so the register is populated
        caret.setSelection(0, 3)
        HelixKeyHandler.handleKey('y', editor)
        HelixRegisterManager.get('"', editor)?.text shouldBe "abc"

        // Move to empty trailing line at EOF (offset 4) and yank
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)
        HelixKeyHandler.handleKey('y', editor)

        val entry = HelixRegisterManager.get('"', editor)
        entry?.text shouldBe ""
        entry?.isLinewise shouldBe false
        HelixRegisterManager.get('0', editor)?.text shouldBe ""

        // Pasting after ('p') on a non-empty line moves one character right without inserting text
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "abc\n"
        caret.offset shouldBe 1

        // Pasting at line end clamps to lineEnd
        caret.moveToOffset(3)
        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "abc\n"
        caret.offset shouldBe 3
    }

    fun testYankFlashLineRangeExcludesNextLineOnFullLineSelection() {
        myFixture.configureByText("flash_lines.txt", "first line\nsecond line\n\nthird line\n")
        val doc = myFixture.editor.document

        // Full line 0 ("first line\n", 0..11) should flash only line 0
        HelixVisualFeedback.computeFlashLineRange(doc, 0, doc.getLineStartOffset(1)) shouldBe (0..0)

        // Multi-line selection (lines 0..1) should flash only lines 0..1
        HelixVisualFeedback.computeFlashLineRange(doc, 0, doc.getLineStartOffset(2)) shouldBe (0..1)

        // Empty line with trailing newline (line 2, "\n") should flash only line 2
        val line2Start = doc.getLineStartOffset(2)
        val line3Start = doc.getLineStartOffset(3)
        HelixVisualFeedback.computeFlashLineRange(doc, line2Start, line3Start) shouldBe (2..2)
    }

    private fun dispatchCtrlKey(editor: com.intellij.openapi.editor.Editor, keyCode: Int): Boolean {
        val dispatcher = HelixEventDispatcher()
        val event = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            InputEvent.CTRL_DOWN_MASK,
            keyCode,
            KeyEvent.CHAR_UNDEFINED,
        )
        return dispatcher.dispatch(event)
    }
}
