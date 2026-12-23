// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.find.EditorSearchSession
import com.intellij.ide.DataManager
import com.intellij.ide.KeyboardAwareFocusOwner
import com.intellij.ide.impl.HeadlessDataManager
import com.intellij.injected.editor.EditorWindow
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.UiDataProvider
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.TextRange
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixCaretSnapshot
import jp.titze.intellij.helix.action.HelixRegexActions
import jp.titze.intellij.helix.action.HelixRegexPreviewKind
import jp.titze.intellij.helix.action.HelixRegexSubstitutionEngine
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.editor.HelixTypedActionHandler
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixEscapeMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixPromptCategory
import jp.titze.intellij.helix.ui.HelixPromptHistory
import jp.titze.intellij.helix.ui.HelixPromptHistoryNavigator
import jp.titze.intellij.helix.ui.HelixPromptType
import jp.titze.intellij.helix.ui.HelixRegexPreviewHighlighter
import java.awt.BorderLayout
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.io.File
import java.lang.reflect.Proxy
import javax.swing.JPanel

class HelixSearchAndRegexTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixPromptHistory.clear()
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
    }

    override fun tearDown() {
        HelixPromptHistory.clear()
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
        if (myFixture.editor != null && !myFixture.editor.isDisposed) {
            HelixRegexPreviewHighlighter.clear(myFixture.editor)
            HelixPromptBar.cancelActivePrompt(myFixture.editor)
            EditorSearchSession.get(myFixture.editor)?.close()
        }
        super.tearDown()
    }

    fun testSelectRegexWholeBufferPercentS() {
        val text = "apple banana apple orange apple grape"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        // '%' selects entire buffer
        HelixKeyHandler.handleKey('%', editor)
        editor.selectionModel.selectedText shouldBe text

        // 's' select_regex
        val matched = HelixActions.selectRegex(editor, "apple")
        matched.shouldBeTrue()

        val caretModel = editor.caretModel
        caretModel.caretCount shouldBe 3

        val selectedTexts = caretModel.allCarets.map { it.selectedText }
        selectedTexts shouldBe listOf("apple", "apple", "apple")
    }

    fun testSelectRegexWithSubsequentDelete() {
        val text = "foo alpha bar alpha baz alpha"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('%', editor)
        val matched = HelixActions.selectRegex(editor, "alpha")
        matched.shouldBeTrue()

        editor.caretModel.caretCount shouldBe 3

        // 'd' deletes selection across all carets
        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "foo  bar  baz "
        editor.caretModel.caretCount shouldBe 3
    }

    fun testSelectRegexPartialSelection() {
        val text = "target line 1\ntarget line 2\nignore target line 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        // Select line 1 only with 'x'
        HelixKeyHandler.handleKey('x', editor)
        editor.selectionModel.selectedText shouldBe "target line 1\n"

        // Select "target" inside line 1 selection
        val matched = HelixActions.selectRegex(editor, "target")
        matched.shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe "target"
        editor.caretModel.primaryCaret.selectionStart shouldBe 0
    }

    fun testSelectRegexRegexPattern() {
        val text = "item_100, item_200, item_300, other_400"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('%', editor)
        val matched = HelixActions.selectRegex(editor, """item_\d+""")
        matched.shouldBeTrue()

        val carets = editor.caretModel.allCarets
        carets.size shouldBe 3
        carets.map { it.selectedText } shouldBe listOf("item_100", "item_200", "item_300")
    }

    fun testSelectRegexNoMatchKeepsSelection() {
        val text = "foo bar baz"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('%', editor)
        val matched = HelixActions.selectRegex(editor, "not_found")
        matched.shouldBeFalse()
        editor.caretModel.caretCount shouldBe 1
        editor.selectionModel.selectedText shouldBe text
    }

    fun testCountRegexMatches() {
        val text = "abc 123 abc 456 abc"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('%', editor)
        HelixActions.countRegexMatches(editor, "abc") shouldBe 3
        HelixActions.countRegexMatches(editor, """\d+""") shouldBe 2
        HelixActions.countRegexMatches(editor, "zzz") shouldBe 0
    }

    fun testSplitSelection() {
        val text = "apple,banana,orange,grape"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('%', editor)
        val success = HelixActions.splitSelection(editor, ",")
        success.shouldBeTrue()

        val carets = editor.caretModel.allCarets
        carets.size shouldBe 4
        carets.map { it.selectedText } shouldBe listOf("apple", "banana", "orange", "grape")
    }

    fun testForwardSearchAndNext() {
        val text = "apple orange apple banana apple"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Forward search for "apple"
        val found = HelixActions.search(editor, "apple", backward = false)
        found.shouldBeTrue()
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 5

        // 'n' -> next match
        HelixKeyHandler.handleKey('n', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 13
        caret.selectionEnd shouldBe 18

        // 'n' -> next match
        HelixKeyHandler.handleKey('n', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 26
        caret.selectionEnd shouldBe 31

        // 'n' -> wrap around to first match
        HelixKeyHandler.handleKey('n', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 5

        // 'N' -> reverse direction back to last match
        HelixKeyHandler.handleKey('N', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 26
        caret.selectionEnd shouldBe 31

        // 'n' after 'N' must continue in original forward direction (wrap around to first match)
        HelixKeyHandler.handleKey('n', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 5
    }

    fun testBackwardSearchAndPrev() {
        val text = "apple orange apple banana apple"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(text.length)

        // Backward search for "apple"
        val found = HelixActions.search(editor, "apple", backward = true)
        found.shouldBeTrue()
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 26
        caret.selectionEnd shouldBe 31

        // 'n' repeats in same direction (backward)
        HelixKeyHandler.handleKey('n', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 13
        caret.selectionEnd shouldBe 18

        // 'N' reverses direction (forward)
        HelixKeyHandler.handleKey('N', editor)
        caret.selectedText shouldBe "apple"
        caret.selectionStart shouldBe 26
        caret.selectionEnd shouldBe 31
    }

    fun testSearchWordUnderCursorAsterisk() {
        val text = "hello world hello universe"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(1) // on "hello"

        HelixKeyHandler.handleKey('*', editor)
        // Moves to next occurrence of "hello"
        caret.selectedText shouldBe "hello"
        caret.selectionStart shouldBe 12
        caret.selectionEnd shouldBe 17
    }

    fun testCountDocumentRegexMatches() {
        val text = "foo 123 foo 456 foo"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixActions.countDocumentRegexMatches(editor, "foo") shouldBe 3
        HelixActions.countDocumentRegexMatches(editor, """\d+""") shouldBe 2
        HelixActions.countDocumentRegexMatches(editor, "nonexistent") shouldBe 0
    }

    fun testCaretSnapshotAndRestore() {
        val text = "alpha beta gamma delta"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        // Set primary caret selection
        editor.caretModel.primaryCaret.moveToOffset(5)
        editor.caretModel.primaryCaret.setSelection(0, 5) // "alpha"

        val snapshot = HelixActions.captureCarets(editor)
        snapshot.size shouldBe 1
        snapshot[0].offset shouldBe 5
        snapshot[0].selectionStart shouldBe 0
        snapshot[0].selectionEnd shouldBe 5

        // Move caret elsewhere
        editor.caretModel.primaryCaret.moveToOffset(15)
        editor.caretModel.primaryCaret.removeSelection()
        editor.caretModel.primaryCaret.offset shouldBe 15
        editor.caretModel.primaryCaret.hasSelection().shouldBeFalse()

        // Restore snapshot
        HelixActions.restoreCarets(editor, snapshot)
        editor.caretModel.primaryCaret.offset shouldBe 5
        editor.caretModel.primaryCaret.selectedText shouldBe "alpha"
    }

    fun testCaptureAndRestoreCaretsPreservesBackwardOrientationAndPrimaryCaret() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor

        // Put first caret at end word ("gamma": 11..16) forward, then add primary caret at "alpha" (0..5) backward
        editor.caretModel.primaryCaret.setSelection(11, 16)
        editor.caretModel.primaryCaret.moveToOffset(16)
        val newPrimary = editor.caretModel.addCaret(editor.offsetToVisualPosition(0))!!
        newPrimary.setSelection(5, 0)
        newPrimary.moveToOffset(0)
        editor.caretModel.primaryCaret.offset shouldBe 0

        val snapshot = HelixActions.captureCarets(editor)
        snapshot.size shouldBe 2
        snapshot.first { it.isPrimary }.offset shouldBe 0
        snapshot.first { it.isPrimary }.isForward shouldBe false

        // Reset carets to single caret elsewhere, then restore
        editor.caretModel.removeSecondaryCarets()
        editor.caretModel.primaryCaret.moveToOffset(8)
        editor.caretModel.primaryCaret.removeSelection()

        HelixActions.restoreCarets(editor, snapshot)
        editor.caretModel.caretCount shouldBe 2
        val restoredPrimary = editor.caretModel.primaryCaret
        restoredPrimary.offset shouldBe 0
        restoredPrimary.selectedText shouldBe "alpha"
        restoredPrimary.leadSelectionOffset shouldBe 5
        restoredPrimary.leadSelectionPosition shouldBe editor.offsetToVisualPosition(5)
    }

    fun testIncrementalSearchPreviewAndCancel() {
        val text = "apple banana apple orange apple"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val snapshot = HelixActions.captureCarets(editor)

        // Live preview typing "banana"
        val found = HelixActions.previewSearch(editor, "banana", backward = false, count = 1, baseSnapshot = snapshot)
        found.shouldBeTrue()
        caret.selectedText shouldBe "banana"
        caret.selectionStart shouldBe 6
        caret.selectionEnd shouldBe 12

        // Cancel / revert (simulating Esc)
        HelixActions.restoreCarets(editor, snapshot)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()
    }

    fun testIncrementalSelectRegexPreviewAndCancel() {
        val text = "val a = 123; val b = 456;"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select full line
        caret.setSelection(0, text.length)
        val snapshot = HelixActions.captureCarets(editor)

        // Incremental regex select \d+
        val found = HelixActions.previewSelectRegex(editor, """\d+""", baseSnapshot = snapshot)
        found.shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "123"
        carets[1].selectedText shouldBe "456"

        // Cancel / revert (simulating Esc)
        HelixActions.restoreCarets(editor, snapshot)
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe text
    }

    fun testIncrementalSplitRegexPreviewAndCancel() {
        val text = "foo,bar,baz"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select full text
        caret.setSelection(0, text.length)
        val snapshot = HelixActions.captureCarets(editor)

        // Incremental split on comma
        val found = HelixActions.previewSplitRegex(editor, ",", baseSnapshot = snapshot)
        found.shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "foo"
        carets[1].selectedText shouldBe "bar"
        carets[2].selectedText shouldBe "baz"

        // Cancel / revert (simulating Esc)
        HelixActions.restoreCarets(editor, snapshot)
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe text
    }

    fun testSearchSelectionRaw() {
        myFixture.configureByText("test.txt", "my-var other my-var-extra")
        val editor = myFixture.editor

        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 6) // "my-var" (contains hyphen)
        HelixActions.searchSelection(editor, detectWordBoundaries = false)

        HelixSearchActions.lastSearchPattern shouldBe "\\Qmy-var\\E"
    }

    fun testPromptHistoryRingCapacityAndDeduplication() {
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "foo")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "bar")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "bar") // consecutive duplicate ignored
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "baz")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "foo") // moved to most recent

        val list = HelixPromptHistory.get(HelixPromptCategory.SEARCH)
        list shouldBe listOf("bar", "baz", "foo")

        // Test capacity cap (100)
        repeat(150) { i ->
            HelixPromptHistory.add(HelixPromptCategory.SEARCH, "query-$i")
        }
        val capped = HelixPromptHistory.get(HelixPromptCategory.SEARCH)
        capped.size shouldBe 100
        capped.last() shouldBe "query-149"
    }

    fun testPromptHistoryNavigatorUpDownCycling() {
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "pattern-1")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "pattern-2")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "pattern-3")

        val navigator = HelixPromptHistoryNavigator(HelixPromptCategory.SEARCH)

        // 1st Up: returns newest entry ("pattern-3") and saves current draft
        navigator.onUp("draft-text") shouldBe "pattern-3"

        // 2nd Up: returns older entry ("pattern-2")
        navigator.onUp("pattern-3") shouldBe "pattern-2"

        // 3rd Up: returns oldest entry ("pattern-1")
        navigator.onUp("pattern-2") shouldBe "pattern-1"

        // 4th Up: already at oldest entry, returns null
        navigator.onUp("pattern-1").shouldBeNull()

        // 1st Down: steps forward to "pattern-2"
        navigator.onDown() shouldBe "pattern-2"

        // 2nd Down: steps forward to "pattern-3"
        navigator.onDown() shouldBe "pattern-3"

        // 3rd Down: steps past newest entry, restores initial draft
        navigator.onDown() shouldBe "draft-text"

        // 4th Down: already at draft, returns null
        navigator.onDown().shouldBeNull()
    }

    fun testPromptCategoryIsolation() {
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "mySearch")
        HelixPromptHistory.add(HelixPromptCategory.REGEX, "myRegex")
        HelixPromptHistory.add(HelixPromptCategory.SHELL, "myShell")

        HelixPromptHistory.get(HelixPromptCategory.SEARCH) shouldBe listOf("mySearch")
        HelixPromptHistory.get(HelixPromptCategory.REGEX) shouldBe listOf("myRegex")
        HelixPromptHistory.get(HelixPromptCategory.SHELL) shouldBe listOf("myShell")
    }

    fun testSearchSelectionUpdatesPromptHistory() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        HelixActions.search(editor, "hello")

        val history = HelixPromptHistory.get(HelixPromptCategory.SEARCH)
        history.contains("hello").shouldBeTrue()
    }

    fun testSearchNextInNormalModeJumpsSingleCaret() {
        val text = "alpha beta alpha gamma alpha"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(0)

        HelixActions.search(editor, "alpha")
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.currentCaret.selectedText shouldBe "alpha"
        editor.caretModel.currentCaret.selectionStart shouldBe 0

        HelixSearchActions.searchNext(editor)
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.currentCaret.selectedText shouldBe "alpha"
        editor.caretModel.currentCaret.selectionStart shouldBe 11

        HelixSearchActions.searchNext(editor)
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.currentCaret.selectedText shouldBe "alpha"
        editor.caretModel.currentCaret.selectionStart shouldBe 23
    }

    fun testSearchNextInSelectModeExtendsSelections() {
        myFixture.configureByText("test.txt", "apple orange apple banana apple")
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(0)

        // Initial search in Normal mode
        HelixActions.search(editor, "apple")
        editor.caretModel.caretCount shouldBe 1

        // Switch to Select mode
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        // In select mode, searchNext should add the next match as an additional caret
        HelixSearchActions.searchNext(editor)
        editor.caretModel.caretCount shouldBe 2
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("apple", "apple")

        // Once more
        HelixSearchActions.searchNext(editor)
        editor.caretModel.caretCount shouldBe 3
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("apple", "apple", "apple")
    }

    fun testSearchPrevInSelectModeExtendsSelections() {
        myFixture.configureByText("test.txt", "item1 item2 item1 item3 item1")
        val editor = myFixture.editor
        // Start near the end
        editor.caretModel.moveToOffset(28)

        HelixActions.search(editor, "item1")
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixSearchActions.searchPrev(editor)
        editor.caretModel.caretCount shouldBe 2
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("item1", "item1")
    }

    fun testPromptBarCtrlCCancelsPromptWithoutCommenting() {
        myFixture.configureByText("test.txt", "line of code")
        val editor = myFixture.editor

        var executedAction: String? = null
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedAction = actionId
            true
        }
        try {
            val bar = HelixPromptBar.getOrCreate(editor)
            bar.show(HelixPromptType.SEARCH)
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val ctrlC = KeyEvent(
                bar,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_C,
                'c',
            )

            val handled = dispatcher.dispatch(ctrlC)
            handled.shouldBeTrue()
            ctrlC.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            executedAction.shouldBeNull()
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testPromptBarEscapeCancelsPrompt() {
        myFixture.configureByText("test.txt", "line of code")
        val editor = myFixture.editor

        val bar = HelixPromptBar.getOrCreate(editor)
        bar.show(HelixPromptType.SEARCH)
        HelixPromptBar.isPromptActive(editor).shouldBeTrue()

        val dispatcher = HelixEventDispatcher()
        val escapeEvent = KeyEvent(
            bar,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )

        val handled = dispatcher.dispatch(escapeEvent)
        handled.shouldBeTrue()
        escapeEvent.isConsumed.shouldBeTrue()
        HelixPromptBar.isPromptActive(editor).shouldBeFalse()
    }

    fun testPromptBarRegularKeyPassesThroughDispatcher() {
        myFixture.configureByText("test.txt", "line of code")
        val editor = myFixture.editor

        val bar = HelixPromptBar.getOrCreate(editor)
        bar.show(HelixPromptType.SEARCH)
        try {
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val typeA = KeyEvent(
                bar,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_A,
                'a',
            )

            val handled = dispatcher.dispatch(typeA)
            handled.shouldBeFalse()
            typeA.isConsumed.shouldBeFalse()
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()
        } finally {
            bar.cancelAndClose()
        }
    }

    fun testPromptBarCtrlCWithEditorFocusCancelsPromptWithoutCommenting() {
        myFixture.configureByText("test.txt", "line of code")
        val editor = myFixture.editor

        var executedAction: String? = null
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedAction = actionId
            true
        }
        try {
            val bar = HelixPromptBar.getOrCreate(editor)
            bar.show(HelixPromptType.SEARCH)
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val ctrlC = KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_C,
                'c',
            )

            val handled = dispatcher.dispatch(ctrlC)
            handled.shouldBeTrue()
            ctrlC.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            executedAction.shouldBeNull()
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testPromptBarCtrlCInSelectModeCancelsPrompt() {
        myFixture.configureByText("test.txt", "line of code")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        var executedAction: String? = null
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedAction = actionId
            true
        }
        try {
            val bar = HelixPromptBar.getOrCreate(editor)
            bar.show(HelixPromptType.SEARCH)
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val ctrlC = KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_C,
                'c',
            )

            val handled = dispatcher.dispatch(ctrlC)
            handled.shouldBeTrue()
            ctrlC.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            executedAction.shouldBeNull()
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testPromptBarEnterWithEditorFocusCommitsSearchInsteadOfCustomRetBinding() {
        val tempFile = File.createTempFile("helix-test-ret-search", ".toml")
        try {
            tempFile.writeText(
                """
                [keys.normal]
                ret = ["goto_word"]
                """.trimIndent(),
            )
            myFixture.configureByText("test.txt", "alpha beta gamma")
            val editor = myFixture.editor
            HelixKeymapManager.resetToDefaults()
            HelixConfigLoader.loadConfig(tempFile).errors shouldBe emptyList()
            val bar = HelixPromptBar.getOrCreate(editor)
            bar.show(HelixPromptType.SEARCH)
            bar.inputField.text = "beta"
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val enterEvent = KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ENTER,
                '\n',
            )

            val handled = dispatcher.dispatch(enterEvent)
            handled.shouldBeTrue()
            enterEvent.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            HelixActions.lastSearchPattern shouldBe "beta"
            HelixJumpToWord.isActive(editor).shouldBeFalse()
            HelixEventDispatcher.consumeEnterKeyTyped('\n').shouldBeTrue()
        } finally {
            myFixture.editor?.let { HelixJumpToWord.cancel(it) }
            HelixKeymapManager.resetToDefaults()
            HelixEffectiveSettings.clearAllOverrides()
            tempFile.delete()
        }
    }

    fun testPromptBarEnterInsideInputFieldDoesNotTriggerCustomRetBinding() {
        val tempFile = File.createTempFile("helix-test-ret-search-field", ".toml")
        try {
            tempFile.writeText(
                """
                [keys.normal]
                ret = ["goto_word"]
                """.trimIndent(),
            )
            myFixture.configureByText("test.txt", "alpha beta gamma")
            val editor = myFixture.editor
            HelixKeymapManager.resetToDefaults()
            HelixConfigLoader.loadConfig(tempFile).errors shouldBe emptyList()
            val bar = HelixPromptBar.getOrCreate(editor)
            bar.show(HelixPromptType.SEARCH)
            bar.inputField.text = "gamma"
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val enterEvent = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ENTER,
                '\n',
            )

            // Input field key events pass through dispatcher to the field's KeyListener
            dispatcher.dispatch(enterEvent).shouldBeFalse()
            bar.inputField.keyListeners.forEach { it.keyPressed(enterEvent) }

            enterEvent.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            HelixActions.lastSearchPattern shouldBe "gamma"
            HelixJumpToWord.isActive(editor).shouldBeFalse()

            // A trailing KEY_TYPED '\n' after refocusing the editor must not trigger ret = ["goto_word"]
            val typedHandler = HelixTypedActionHandler(null)
            typedHandler.execute(editor, '\n', DataManager.getInstance().getDataContext(editor.contentComponent))
            HelixJumpToWord.isActive(editor).shouldBeFalse()
        } finally {
            myFixture.editor?.let { HelixJumpToWord.cancel(it) }
            HelixKeymapManager.resetToDefaults()
            HelixEffectiveSettings.clearAllOverrides()
            tempFile.delete()
        }
    }

    fun testSelectRegexInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "one two three")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, 13)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.selectRegex(editor, "\\w+")
        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.caretCount shouldBe 3
    }

    fun testSplitRegexInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "one two three")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, 13)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.splitSelection(editor, "\\s+")
        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.caretCount shouldBe 3
    }

    fun testFilterSelectionsInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "one two three")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, 13)
        HelixActions.selectRegex(editor, "\\w+")
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.filterSelections(editor, "t", keepMatching = true)
        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.caretCount shouldBe 2
    }

    fun testCountDocumentRegexMatchesBoundsAtMaxCount() {
        // Document with 1,500 occurrences
        val text = "foo bar ".repeat(1500)
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        val defaultCount = HelixActions.countDocumentRegexMatches(editor, "foo")
        defaultCount shouldBe HelixRegexActions.MAX_MATCH_COUNT
        defaultCount shouldBe 1000

        val customCount = HelixActions.countDocumentRegexMatches(editor, "foo", maxCount = 42)
        customCount shouldBe 42
    }

    fun testCountRegexMatchesInSnapshotBoundsAtMaxCount() {
        val text = "target ".repeat(1500)
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.selectionModel.setSelection(0, text.length)
        val snapshot = HelixActions.captureCarets(editor)

        val defaultCount = HelixActions.countRegexMatchesInSnapshot(editor, "target", snapshot)
        defaultCount shouldBe HelixRegexActions.MAX_MATCH_COUNT

        val customCount = HelixActions.countRegexMatchesInSnapshot(editor, "target", snapshot, maxCount = 25)
        customCount shouldBe 25
    }

    fun testCountFilterSelectionsMatchesBoundsAtMaxCount() {
        val text = "item ".repeat(1500)
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val snapshot = (0 until 1500).map { i ->
            val start = i * 5
            HelixCaretSnapshot(start, start, start + 4)
        }

        val defaultCount = HelixActions.countFilterSelectionsMatches(editor, "item", keepMatching = true, snapshot)
        defaultCount shouldBe HelixRegexActions.MAX_MATCH_COUNT

        val customCount = HelixActions.countFilterSelectionsMatches(
            editor,
            "item",
            keepMatching = true,
            snapshot,
            maxCount = 10,
        )
        customCount shouldBe 10
    }

    fun testCtrlFSearchBarEscapeAndNavigationPassThroughDispatcher() {
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        val session = EditorSearchSession.start(editor, project)
        val searchField = session.component.searchTextComponent

        val dispatcher = HelixEventDispatcher()
        val escEvent = KeyEvent(
            searchField,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent).shouldBeFalse()
        escEvent.isConsumed.shouldBeFalse()

        val leftEvent = KeyEvent(
            searchField,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_LEFT,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(leftEvent).shouldBeFalse()
        leftEvent.isConsumed.shouldBeFalse()

        val ctrlFEvent = KeyEvent(
            searchField,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            InputEvent.CTRL_DOWN_MASK,
            KeyEvent.VK_F,
            'f',
        )
        dispatcher.dispatch(ctrlFEvent).shouldBeFalse()
        ctrlFEvent.isConsumed.shouldBeFalse()

        val altCEvent = KeyEvent(
            searchField,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_C,
            'c',
        )
        dispatcher.dispatch(altCEvent).shouldBeFalse()
        altCEvent.isConsumed.shouldBeFalse()
        EditorSearchSession.get(editor).shouldNotBeNull()
    }

    fun testCtrlFSearchBarEscapePassesThroughInInsertMode() {
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)
        val session = EditorSearchSession.start(editor, project)
        val searchField = session.component.searchTextComponent

        val dispatcher = HelixEventDispatcher()
        val escEvent = KeyEvent(
            searchField,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent).shouldBeFalse()
        escEvent.isConsumed.shouldBeFalse()
        state.mode shouldBe HelixMode.INSERT
        EditorSearchSession.get(editor).shouldNotBeNull()
    }

    fun testEscapeClosesEditorSearchSessionPreservingSelectionInHelixStandard() {
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        EditorSearchSession.start(editor, project)
        editor.selectionModel.setSelection(0, 5)
        EditorSearchSession.get(editor).shouldNotBeNull()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        EditorSearchSession.get(editor).shouldBeNull()
        editor.headerComponent.shouldBeNull()
        editor.selectionModel.selectedText shouldBe "alpha"
    }

    fun testEscapeInEditorClosesActiveEditorSearchSessionInNormalMode() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        EditorSearchSession.start(editor, project)
        editor.selectionModel.setSelection(0, 5)
        EditorSearchSession.get(editor).shouldNotBeNull()

        val dispatcher = HelixEventDispatcher()
        val escEvent = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent).shouldBeTrue()
        escEvent.isConsumed.shouldBeTrue()
        EditorSearchSession.get(editor).shouldBeNull()
        editor.headerComponent.shouldBeNull()
        editor.selectionModel.hasSelection().shouldBeFalse()
    }

    fun testEscapeInEditorExitsInsertAndMultiCaretBeforeClosingEditorSearchSession() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Insert mode exits to Normal mode first, then closes Ctrl+F search on next Escape
        EditorSearchSession.start(editor, project)
        state.setMode(HelixMode.INSERT)
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        state.mode shouldBe HelixMode.NORMAL
        EditorSearchSession.get(editor).shouldNotBeNull()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        EditorSearchSession.get(editor).shouldBeNull()

        // Multi-caret reduces carets first, then closes Ctrl+F search on next Escape
        EditorSearchSession.start(editor, project)
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(6), false).shouldNotBeNull()
        editor.caretModel.caretCount shouldBe 2

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        EditorSearchSession.get(editor).shouldNotBeNull()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        EditorSearchSession.get(editor).shouldBeNull()
    }

    fun testPromptBarHidesHostEditorFromDataContext() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor
        val editorComponent = editor.component
        val previousParent = editorComponent.parent

        val headlessDataManager = DataManager.getInstance() as HeadlessDataManager
        HeadlessDataManager.fallbackToProductionDataManager(testRootDisposable)
        headlessDataManager.setTestDataProvider(null, testRootDisposable)

        val textEditorWrapper = object : JPanel(BorderLayout()), UiDataProvider {
            override fun uiDataSnapshot(sink: DataSink) {
                sink[CommonDataKeys.EDITOR] = editor
                sink[CommonDataKeys.HOST_EDITOR] = editor
                sink[CommonDataKeys.CARET] = editor.caretModel.currentCaret
            }
        }
        textEditorWrapper.add(editorComponent, BorderLayout.CENTER)
        val bar = HelixPromptBar.getOrCreate(editor)
        bar.show(HelixPromptType.SEARCH)

        try {
            val wrapperContext = DataManager.getInstance().getDataContext(textEditorWrapper)
            wrapperContext.getData(CommonDataKeys.EDITOR) shouldBe editor

            val promptContext = DataManager.getInstance().getDataContext(bar.inputField)
            promptContext.getData(CommonDataKeys.EDITOR).shouldBeNull()
            promptContext.getData(CommonDataKeys.EDITOR_EVEN_IF_INACTIVE).shouldBeNull()
            promptContext.getData(CommonDataKeys.HOST_EDITOR).shouldBeNull()
            promptContext.getData(CommonDataKeys.CARET).shouldBeNull()
        } finally {
            bar.cancelAndClose()
            textEditorWrapper.remove(editorComponent)
            if (previousParent != null) {
                previousParent.add(editorComponent)
            }
        }
    }

    fun testPromptBarInputFieldSkipsIdeKeyDispatcherForNavigationAndHistoryKeys() {
        myFixture.configureByText("test.txt", "alpha beta")
        val editor = myFixture.editor
        val bar = HelixPromptBar.getOrCreate(editor)
        bar.show(HelixPromptType.SEARCH)

        try {
            val focusOwner = bar.inputField as? KeyboardAwareFocusOwner
            focusOwner.shouldNotBeNull()

            val navKeys = listOf(
                KeyEvent.VK_LEFT,
                KeyEvent.VK_RIGHT,
                KeyEvent.VK_UP,
                KeyEvent.VK_DOWN,
                KeyEvent.VK_HOME,
                KeyEvent.VK_END,
                KeyEvent.VK_ENTER,
                KeyEvent.VK_BACK_SPACE,
                KeyEvent.VK_DELETE,
                KeyEvent.VK_ESCAPE,
            )
            for (code in navKeys) {
                val event = KeyEvent(bar.inputField, KeyEvent.KEY_PRESSED, 0L, 0, code, KeyEvent.CHAR_UNDEFINED)
                focusOwner.skipKeyEventDispatcher(event).shouldBeTrue()
            }

            val ctrlP = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                0L,
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_P,
                'p',
            )
            val ctrlN = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                0L,
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_N,
                'n',
            )
            val ctrlC = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                0L,
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_C,
                'c',
            )
            val ctrlBracket = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                0L,
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_OPEN_BRACKET,
                '[',
            )
            focusOwner.skipKeyEventDispatcher(ctrlP).shouldBeTrue()
            focusOwner.skipKeyEventDispatcher(ctrlN).shouldBeTrue()
            focusOwner.skipKeyEventDispatcher(ctrlC).shouldBeTrue()
            focusOwner.skipKeyEventDispatcher(ctrlBracket).shouldBeTrue()

            val cmdW = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                0L,
                InputEvent.META_DOWN_MASK,
                KeyEvent.VK_W,
                'w',
            )
            val plainA = KeyEvent(bar.inputField, KeyEvent.KEY_PRESSED, 0L, 0, KeyEvent.VK_A, 'a')
            focusOwner.skipKeyEventDispatcher(cmdW).shouldBeFalse()
            focusOwner.skipKeyEventDispatcher(plainA).shouldBeFalse()
        } finally {
            bar.cancelAndClose()
        }
    }

    fun testPromptBarArrowHistoryAndEnterWorkOnInputField() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "alpha")
        HelixPromptHistory.add(HelixPromptCategory.SEARCH, "beta")

        val bar = HelixPromptBar.getOrCreate(editor)
        bar.show(HelixPromptType.SEARCH)

        try {
            bar.inputField.text = "gam"

            val upEvent = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_UP,
                KeyEvent.CHAR_UNDEFINED,
            )
            bar.inputField.keyListeners.forEach { it.keyPressed(upEvent) }
            upEvent.isConsumed.shouldBeTrue()
            bar.inputField.text shouldBe "beta"

            val downEvent = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_DOWN,
                KeyEvent.CHAR_UNDEFINED,
            )
            bar.inputField.keyListeners.forEach { it.keyPressed(downEvent) }
            downEvent.isConsumed.shouldBeTrue()
            bar.inputField.text shouldBe "gam"

            val enterEvent = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ENTER,
                '\n',
            )
            bar.inputField.keyListeners.forEach { it.keyPressed(enterEvent) }
            enterEvent.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
            HelixActions.lastSearchPattern shouldBe "gam"
        } finally {
            bar.cancelAndClose()
        }
    }

    fun testPromptBarResolvesHostEditorForInjectedEditorWindow() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val hostEditor = myFixture.editor
        val mockInjectedEditor = Proxy.newProxyInstance(
            EditorWindow::class.java.classLoader,
            arrayOf(EditorWindow::class.java, Editor::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getDelegate" -> hostEditor

                "isDisposed" -> hostEditor.isDisposed

                "getUserData" -> null

                "putUserData" -> null

                else -> {
                    val target = try {
                        hostEditor.javaClass.getMethod(method.name, *(method.parameterTypes ?: emptyArray()))
                    } catch (_: NoSuchMethodException) {
                        null
                    }
                    target?.invoke(hostEditor, *(args ?: emptyArray()))
                }
            }
        } as EditorWindow

        val bar = HelixPromptBar.getOrCreate(mockInjectedEditor)
        bar.show(HelixPromptType.SEARCH)

        try {
            HelixPromptBar.isPromptActive(hostEditor).shouldBeTrue()
            HelixPromptBar.isPromptActive(mockInjectedEditor).shouldBeTrue()
            HelixPromptBar.isPromptComponent(hostEditor, bar.inputField).shouldBeTrue()

            val dispatcher = HelixEventDispatcher()
            val escapeEvent = KeyEvent(
                bar.inputField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ESCAPE,
                KeyEvent.CHAR_UNDEFINED,
            )
            dispatcher.dispatch(escapeEvent).shouldBeTrue()
            escapeEvent.isConsumed.shouldBeTrue()
            HelixPromptBar.isPromptActive(hostEditor).shouldBeFalse()
        } finally {
            HelixPromptBar.cancelActivePrompt(hostEditor)
        }
    }

    fun testComputeRegexPreviewModesInvalidAndCap() {
        val text = "alpha 123 beta 456"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.selectionModel.setSelection(0, text.length)
        val snapshot = HelixActions.captureCarets(editor)

        val selectRes = HelixRegexActions.computeRegexPreview(editor, """\d+""", HelixRegexPreviewKind.SELECT, snapshot)
        selectRes.isValidRegex.shouldBeTrue()
        selectRes.matchCount shouldBe 2
        selectRes.keepRanges shouldBe listOf(TextRange(6, 9), TextRange(15, 18))
        selectRes.secondaryRanges shouldBe emptyList()

        val splitText = "one,two,,three"
        myFixture.configureByText("split.txt", splitText)
        val splitEd = myFixture.editor
        splitEd.selectionModel.setSelection(0, splitText.length)
        val splitSnap = HelixActions.captureCarets(splitEd)
        val splitRes = HelixRegexActions.computeRegexPreview(splitEd, ",", HelixRegexPreviewKind.SPLIT, splitSnap)
        splitRes.isValidRegex.shouldBeTrue()
        splitRes.matchCount shouldBe 3
        splitRes.keepRanges.map { splitEd.document.getText(it) } shouldBe listOf("one", "two", "three")
        splitRes.secondaryRanges.map { splitEd.document.getText(it) } shouldBe listOf(",", ",", ",")

        val zeroMatchSplit = HelixRegexActions.computeRegexPreview(
            splitEd,
            "MISSING",
            HelixRegexPreviewKind.SPLIT,
            splitSnap,
        )
        zeroMatchSplit.isValidRegex.shouldBeTrue()
        zeroMatchSplit.matchCount shouldBe 0
        zeroMatchSplit.keepRanges shouldBe emptyList()
        zeroMatchSplit.secondaryRanges shouldBe emptyList()

        val zeroWidthSplit = HelixRegexActions.computeRegexPreview(
            splitEd,
            "(?<=,)",
            HelixRegexPreviewKind.SPLIT,
            splitSnap,
        )
        zeroWidthSplit.isValidRegex.shouldBeTrue()
        zeroWidthSplit.matchCount shouldBe 3
        zeroWidthSplit.secondaryRanges.all { it.startOffset == it.endOffset }.shouldBeTrue()

        val invalidRes = HelixRegexActions.computeRegexPreview(
            splitEd,
            "(",
            HelixRegexPreviewKind.SELECT,
            splitSnap,
        )
        invalidRes.isValidRegex.shouldBeFalse()
        invalidRes.matchCount shouldBe 0
        invalidRes.keepRanges shouldBe emptyList()
        invalidRes.secondaryRanges shouldBe emptyList()

        val filterText = "alpha_1 beta_2 alpha_3"
        myFixture.configureByText("filter.txt", filterText)
        val filterEd = myFixture.editor
        val filterSnap = listOf(
            HelixCaretSnapshot(7, 0, 7),
            HelixCaretSnapshot(14, 8, 14),
            HelixCaretSnapshot(22, 15, 22),
        )
        val keepRes = HelixRegexActions.computeRegexPreview(
            filterEd,
            "alpha",
            HelixRegexPreviewKind.KEEP,
            filterSnap,
        )
        keepRes.matchCount shouldBe 2
        keepRes.keepRanges.map { filterEd.document.getText(it) } shouldBe listOf("alpha_1", "alpha_3")
        keepRes.secondaryRanges.map { filterEd.document.getText(it) } shouldBe listOf("beta_2")

        val removeRes = HelixRegexActions.computeRegexPreview(
            filterEd,
            "alpha",
            HelixRegexPreviewKind.REMOVE,
            filterSnap,
        )
        removeRes.matchCount shouldBe 1
        removeRes.keepRanges.map { filterEd.document.getText(it) } shouldBe listOf("beta_2")
        removeRes.secondaryRanges.map { filterEd.document.getText(it) } shouldBe listOf("alpha_1", "alpha_3")

        val hugeText = "x ".repeat(1500)
        myFixture.configureByText("cap.txt", hugeText)
        val capEd = myFixture.editor
        capEd.selectionModel.setSelection(0, hugeText.length)
        val capSnap = HelixActions.captureCarets(capEd)
        val capRes = HelixRegexActions.computeRegexPreview(capEd, "x", HelixRegexPreviewKind.SELECT, capSnap)
        capRes.matchCount shouldBe HelixRegexActions.MAX_MATCH_COUNT
        capRes.keepRanges.size shouldBe HelixRegexActions.MAX_MATCH_COUNT
    }

    fun testPromptBarLiveSelectAndSplitPreviewPreservesBaseCaretsAndCleansUp() {
        val text = "foo 10 bar 20 baz"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.selectionModel.setSelection(0, text.length)
        val bar = HelixPromptBar.getOrCreate(editor)

        try {
            bar.show(HelixPromptType.SELECT)
            bar.inputField.text = """\d+"""
            editor.caretModel.caretCount shouldBe 1
            editor.selectionModel.selectedText shouldBe text
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            val selRanges = HelixRegexPreviewHighlighter.getActiveHighlighters(editor)
                .map { TextRange(it.startOffset, it.endOffset) }
            selRanges shouldBe listOf(TextRange(4, 6), TextRange(11, 13))

            bar.inputField.text = "["
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 1

            bar.inputField.text = """\d+"""
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            bar.cancelAndClose()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 1
            editor.selectionModel.selectedText shouldBe text

            bar.show(HelixPromptType.SELECT)
            bar.inputField.text = """\d+"""
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            bar.commitAndClose()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 2
            editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("10", "20")

            val csv = "a,b,c"
            myFixture.configureByText("csv.txt", csv)
            val csvEditor = myFixture.editor
            csvEditor.selectionModel.setSelection(0, csv.length)
            val csvBar = HelixPromptBar.getOrCreate(csvEditor)
            try {
                csvBar.show(HelixPromptType.SPLIT)
                csvBar.inputField.text = ","
                csvEditor.caretModel.caretCount shouldBe 1
                csvEditor.selectionModel.selectedText shouldBe csv
                HelixRegexPreviewHighlighter.getActiveHighlighters(csvEditor).size shouldBe 5

                csvBar.inputField.text = ""
                HelixRegexPreviewHighlighter.hasActiveHighlighters(csvEditor).shouldBeFalse()

                csvBar.inputField.text = ","
                csvBar.commitAndClose()
                HelixRegexPreviewHighlighter.hasActiveHighlighters(csvEditor).shouldBeFalse()
                csvEditor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("a", "b", "c")
            } finally {
                HelixRegexPreviewHighlighter.clear(csvEditor)
                csvBar.cancelAndClose()
            }
        } finally {
            HelixRegexPreviewHighlighter.clear(editor)
            bar.cancelAndClose()
        }
    }

    fun testPromptBarLiveKeepAndRemovePreviewAndZeroWidthSplit() {
        myFixture.configureByText("test.txt", "keep_me drop_me")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, 7)
        val second = editor.caretModel.addCaret(editor.offsetToVisualPosition(15))!!
        second.setSelection(8, 15)
        val bar = HelixPromptBar.getOrCreate(editor)

        try {
            bar.show(HelixPromptType.KEEP)
            bar.inputField.text = "keep"
            editor.caretModel.caretCount shouldBe 2
            HelixRegexPreviewHighlighter.getActiveHighlighters(editor).size shouldBe 2

            bar.commitAndClose()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 1
            editor.caretModel.primaryCaret.selectedText shouldBe "keep_me"

            editor.caretModel.primaryCaret.setSelection(0, 7)
            val added = editor.caretModel.addCaret(editor.offsetToVisualPosition(15))!!
            added.setSelection(8, 15)

            bar.show(HelixPromptType.REMOVE)
            bar.inputField.text = "drop"
            editor.caretModel.caretCount shouldBe 2
            HelixRegexPreviewHighlighter.getActiveHighlighters(editor).size shouldBe 2
            bar.commitAndClose()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 1
            editor.caretModel.primaryCaret.selectedText shouldBe "keep_me"

            editor.caretModel.removeSecondaryCarets()
            editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)
            bar.show(HelixPromptType.SPLIT)
            bar.inputField.text = "(?= )"
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            bar.cancelAndClose()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
        } finally {
            HelixRegexPreviewHighlighter.clear(editor)
            bar.cancelAndClose()
        }
    }

    fun testPromptBarCtrlRInsertsSearchBufferAndDefaultRegisters() {
        myFixture.configureByText("hello.kt", "alpha needle gamma")
        val editor = myFixture.editor
        val prevSearch = HelixSearchActions.lastSearchPattern
        HelixRegisterManager.clear()
        HelixSearchActions.lastSearchPattern = "needle"
        HelixRegisterManager.set('"', HelixRegisterEntry("line1\nline2\n"))

        val bar = HelixPromptBar.getOrCreate(editor)
        try {
            bar.show(HelixPromptType.SEARCH)
            val field = bar.inputField
            val aware = field as KeyboardAwareFocusOwner
            val ctrlR = KeyEvent(
                field,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_R,
                '\u0012',
            )
            aware.skipKeyEventDispatcher(ctrlR).shouldBeTrue()
            field.keyListeners.forEach { it.keyPressed(ctrlR) }
            bar.isRegisterPromptPending.shouldBeTrue()
            bar.statusText shouldBe "reg?"

            // '/' register
            val slashPressed = KeyEvent(
                field,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_SLASH,
                '/',
            )
            val slashTyped = KeyEvent(
                field,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_UNDEFINED,
                '/',
            )
            field.keyListeners.forEach { it.keyPressed(slashPressed) }
            field.keyListeners.forEach { it.keyTyped(slashTyped) }
            bar.isRegisterPromptPending.shouldBeFalse()
            field.text shouldBe "needle"

            // Shift modifier alone must not disarm C-r before '"' register
            field.text = ""
            field.keyListeners.forEach { it.keyPressed(ctrlR) }
            val shiftPressed = KeyEvent(
                field,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_SHIFT,
                KeyEvent.CHAR_UNDEFINED,
            )
            field.keyListeners.forEach { it.keyPressed(shiftPressed) }
            bar.isRegisterPromptPending.shouldBeTrue()

            val quoteTyped = KeyEvent(
                field,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_UNDEFINED,
                '"',
            )
            field.keyListeners.forEach { it.keyTyped(quoteTyped) }
            bar.isRegisterPromptPending.shouldBeFalse()
            field.text shouldBe "line1 line2"

            // '%' register (current buffer name)
            field.text = ""
            field.keyListeners.forEach { it.keyPressed(ctrlR) }
            val pctTyped = KeyEvent(
                field,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_UNDEFINED,
                '%',
            )
            field.keyListeners.forEach { it.keyTyped(pctTyped) }
            field.text shouldBe "hello.kt"

            // Escape while armed disarms C-r first without closing prompt; second Escape closes prompt
            field.keyListeners.forEach { it.keyPressed(ctrlR) }
            bar.isRegisterPromptPending.shouldBeTrue()
            val dispatcher = HelixEventDispatcher()
            val esc = KeyEvent(
                bar,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ESCAPE,
                KeyEvent.CHAR_UNDEFINED,
            )
            dispatcher.dispatch(esc).shouldBeTrue()
            bar.isRegisterPromptPending.shouldBeFalse()
            HelixPromptBar.isPromptActive(editor).shouldBeTrue()
            field.text shouldBe "hello.kt"

            val esc2 = KeyEvent(
                bar,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ESCAPE,
                KeyEvent.CHAR_UNDEFINED,
            )
            dispatcher.dispatch(esc2).shouldBeTrue()
            HelixPromptBar.isPromptActive(editor).shouldBeFalse()
        } finally {
            HelixSearchActions.lastSearchPattern = prevSearch
            HelixRegisterManager.clear()
            HelixRegexPreviewHighlighter.clear(editor)
            bar.cancelAndClose()
        }
    }

    fun testSubstitutionGatedWhenVimCompatDisabled() {
        myFixture.configureByText("sub_gated.txt", "foo foo\nbar baz\n")
        val editor = myFixture.editor
        val doc = editor.document
        val prev = HelixSettings.instance.vimCompatCommands
        try {
            HelixSettings.instance.vimCompatCommands = false
            HelixCommands.execute("%s/foo/qux/g", editor)
            doc.text shouldBe "foo foo\nbar baz\n"
            HelixCommands.execute("s/foo/qux/g", editor)
            doc.text shouldBe "foo foo\nbar baz\n"
        } finally {
            HelixSettings.instance.vimCompatCommands = prev
            HelixRegexPreviewHighlighter.clear(editor)
        }
    }

    fun testSubstitutionCaptureGroupsFlagsAndPreview() {
        myFixture.configureByText("sub_capture.txt", "foo bar foo\nFoo baz\npath/to/file\n")
        val editor = myFixture.editor
        val doc = editor.document
        val prev = HelixSettings.instance.vimCompatCommands
        try {
            HelixSettings.instance.vimCompatCommands = true

            // First match only on current line without g flag
            editor.caretModel.moveToOffset(0)
            HelixCommands.execute("s/foo/ONE/", editor)
            doc.text shouldBe "ONE bar foo\nFoo baz\npath/to/file\n"

            // Global replacement on current line
            HelixCommands.execute("s/foo/TWO/g", editor)
            doc.text shouldBe "ONE bar TWO\nFoo baz\npath/to/file\n"

            // Capture group with $1, \1, & and alternate delimiter #
            HelixCommands.execute("%s#\\b(ONE|TWO)\\b#[$1|\\1|&]#g", editor)
            doc.text shouldBe "[ONE|ONE|ONE] bar [TWO|TWO|TWO]\nFoo baz\npath/to/file\n"

            // Case-insensitive flag i
            HelixCommands.execute("%s/foo/HIT/gi", editor)
            doc.text shouldBe "[ONE|ONE|ONE] bar [TWO|TWO|TWO]\nHIT baz\npath/to/file\n"

            // Escaped delimiter \/
            HelixCommands.execute("%s/path\\/to\\/file/a\\/b/g", editor)
            doc.text shouldBe "[ONE|ONE|ONE] bar [TWO|TWO|TWO]\nHIT baz\na/b\n"

            // Invalid regex safety (no exception, no mutation)
            val beforeInvalid = doc.text
            val invalidSub = HelixRegexSubstitutionEngine.parse("%s/([unclosed/x/g").shouldNotBeNull()
            val invalidPreview = HelixRegexSubstitutionEngine.computePreview(editor, invalidSub)
            invalidPreview.isValidRegex.shouldBeFalse()
            HelixCommands.execute("%s/([unclosed/x/g", editor)
            doc.text shouldBe beforeInvalid

            // Live preview highlight lifecycle
            val previewSub = HelixRegexSubstitutionEngine.parse("%s/baz/QUX/g", allowIncomplete = true)
                .shouldNotBeNull()
            val preview = HelixRegexSubstitutionEngine.computePreview(editor, previewSub)
            preview.isValidRegex.shouldBeTrue()
            preview.matchCount shouldBe 1
            HelixRegexPreviewHighlighter.update(editor, preview)
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            HelixRegexPreviewHighlighter.clear(editor)
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
        } finally {
            HelixSettings.instance.vimCompatCommands = prev
            HelixRegexPreviewHighlighter.clear(editor)
        }
    }

    fun testSubstitutionMultiCaretScopedSelection() {
        myFixture.configureByText("sub_multi.txt", "cat dog\ncat bird\ncat fish\n")
        val editor = myFixture.editor
        val doc = editor.document
        val prev = HelixSettings.instance.vimCompatCommands
        try {
            HelixSettings.instance.vimCompatCommands = true
            val line1Start = doc.getLineStartOffset(0)
            val line1End = doc.getLineEndOffset(0)
            val line3Start = doc.getLineStartOffset(2)
            val line3End = doc.getLineEndOffset(2)
            editor.caretModel.setCaretsAndSelections(
                listOf(
                    com.intellij.openapi.editor.CaretState(
                        editor.offsetToLogicalPosition(line1End),
                        editor.offsetToLogicalPosition(line1Start),
                        editor.offsetToLogicalPosition(line1End),
                    ),
                    com.intellij.openapi.editor.CaretState(
                        editor.offsetToLogicalPosition(line3End),
                        editor.offsetToLogicalPosition(line3Start),
                        editor.offsetToLogicalPosition(line3End),
                    ),
                ),
            )

            HelixCommands.execute("s/cat/fox/g", editor)
            doc.text shouldBe "fox dog\ncat bird\nfox fish\n"
        } finally {
            HelixSettings.instance.vimCompatCommands = prev
            HelixRegexPreviewHighlighter.clear(editor)
        }
    }
}
