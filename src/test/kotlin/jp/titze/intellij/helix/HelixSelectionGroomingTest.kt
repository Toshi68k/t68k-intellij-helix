// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.editor.CaretState
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.settings.HelixSearchUiMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixPromptType
import jp.titze.intellij.helix.ui.HelixSelectRegexPopup

class HelixSelectionGroomingTest : BasePlatformTestCase() {

    override fun tearDown() {
        HelixPromptBar.lastShownType = null
        HelixSelectRegexPopup.lastShownMode = null
        HelixSelectRegexPopup.cancelActive()
        super.tearDown()
    }

    fun testTrimSelectionsKeyHandler() {
        myFixture.configureByText("test.txt", "   hello   \n  world  \n   pure   ")
        val editor = myFixture.editor

        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(11),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(11),
            ),
            CaretState(
                editor.offsetToLogicalPosition(21),
                editor.offsetToLogicalPosition(12),
                editor.offsetToLogicalPosition(21),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 2

        HelixKeyHandler.handleKey('_', editor)

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets[0].selectedText shouldBe "hello"
        carets[0].selectionStart shouldBe 3
        carets[0].selectionEnd shouldBe 8

        carets[1].selectedText shouldBe "world"
        carets[1].selectionStart shouldBe 14
        carets[1].selectionEnd shouldBe 19
    }

    fun testTrimWhitespaceOnlySelectionCollapses() {
        myFixture.configureByText("test.txt", "abc   def")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6)
        caret.setSelection(3, 6)
        caret.hasSelection().shouldBeTrue()

        HelixActions.trimSelections(editor)

        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 3
    }

    fun testTrimBackwardSelectionPreservesOrientation() {
        myFixture.configureByText("test.txt", "   hello   ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        // Backward: cursor at 0, anchor at 11
        caret.moveToOffset(0)
        caret.setSelection(11, 0)
        (caret.offset < caret.leadSelectionOffset).shouldBeTrue()

        HelixActions.trimSelections(editor)

        caret.selectedText shouldBe "hello"
        caret.selectionStart shouldBe 3
        caret.selectionEnd shouldBe 8
        caret.offset shouldBe 3
        caret.leadSelectionOffset shouldBe 8
    }

    fun testAlignSelectionsKeyHandler() {
        val original = """
            let a = 1;
            let fooBar = 2;
            let z = 3;
        """.trimIndent()
        myFixture.configureByText("test.txt", original)
        val editor = myFixture.editor
        val doc = editor.document

        // Select the '=' on each line
        val states = listOf(0, 1, 2).map { line ->
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            val text = doc.getText(com.intellij.openapi.util.TextRange(lineStart, lineEnd))
            val eqIdx = lineStart + text.indexOf('=')
            CaretState(
                editor.offsetToLogicalPosition(eqIdx + 1),
                editor.offsetToLogicalPosition(eqIdx),
                editor.offsetToLogicalPosition(eqIdx + 1),
            )
        }
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        HelixKeyHandler.handleKey('&', editor)

        val newLines = editor.document.text.lines()
        val eqCols = newLines.map { it.indexOf('=') }
        eqCols[0] shouldBe eqCols[1]
        eqCols[1] shouldBe eqCols[2]
        eqCols[0] shouldBe 11

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets.forEach {
            it.selectedText shouldBe "="
        }
    }

    fun testKeepSelectionsRegex() {
        myFixture.configureByText("test.txt", "apple 123 banana 456")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(9),
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(9),
            ),
            CaretState(
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(16),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        HelixActions.filterSelections(editor, """\d+""", keepMatching = true)

        val carets = editor.caretModel.allCarets
        carets shouldHaveSize 1
        carets[0].selectedText shouldBe "123"
    }

    fun testRemoveSelectionsRegex() {
        myFixture.configureByText("test.txt", "apple 123 banana")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(9),
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(9),
            ),
            CaretState(
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(16),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        HelixActions.filterSelections(editor, """\d+""", keepMatching = false)

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets shouldHaveSize 2
        carets[0].selectedText shouldBe "apple"
        carets[1].selectedText shouldBe "banana"
    }

    fun testEnsureSelectionsForward() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)
        caret.setSelection(5, 0)
        (caret.offset < caret.leadSelectionOffset).shouldBeTrue()

        HelixActions.ensureSelectionsForward(editor)

        caret.offset shouldBe 5
        caret.leadSelectionOffset shouldBe 0
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 5
        (caret.offset >= caret.leadSelectionOffset).shouldBeTrue()
    }

    fun testMergeConsecutiveSelections() {
        myFixture.configureByText("test.txt", "0123456789abcdefgh")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(4),
            ),
            CaretState(
                editor.offsetToLogicalPosition(8),
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(8),
            ),
            CaretState(
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(12),
                editor.offsetToLogicalPosition(16),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 3

        HelixActions.mergeSelections(editor)

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets shouldHaveSize 2
        carets[0].selectionStart shouldBe 0
        carets[0].selectionEnd shouldBe 8
        carets[0].selectedText shouldBe "01234567"

        carets[1].selectionStart shouldBe 12
        carets[1].selectionEnd shouldBe 16
        carets[1].selectedText shouldBe "cdef"
    }

    fun testRotateSelectionsContentsForwardAndBackward() {
        myFixture.configureByText("test.txt", "alpha ... beta ... gamma")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(14),
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(14),
            ),
            CaretState(
                editor.offsetToLogicalPosition(24),
                editor.offsetToLogicalPosition(19),
                editor.offsetToLogicalPosition(24),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)

        // Rotate forward: alpha -> gamma, beta -> alpha, gamma -> beta
        HelixActions.rotateSelectionsContents(editor, forward = true)
        editor.document.text shouldBe "gamma ... alpha ... beta"

        val caretsFwd = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        caretsFwd[0].selectedText shouldBe "gamma"
        caretsFwd[1].selectedText shouldBe "alpha"
        caretsFwd[2].selectedText shouldBe "beta"

        // Rotate backward: returns to original
        HelixActions.rotateSelectionsContents(editor, forward = false)
        editor.document.text shouldBe "alpha ... beta ... gamma"
        val caretsBack = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        caretsBack[0].selectedText shouldBe "alpha"
        caretsBack[1].selectedText shouldBe "beta"
        caretsBack[2].selectedText shouldBe "gamma"
    }

    fun testReverseSelectionsContentsAndCommand() {
        myFixture.configureByText("test.txt", "one ... two ... three")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(3),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(3),
            ),
            CaretState(
                editor.offsetToLogicalPosition(11),
                editor.offsetToLogicalPosition(8),
                editor.offsetToLogicalPosition(11),
            ),
            CaretState(
                editor.offsetToLogicalPosition(21),
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(21),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)

        HelixActions.reverseSelectionsContents(editor)
        editor.document.text shouldBe "three ... two ... one"

        val caretsRev = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        caretsRev[0].selectedText shouldBe "three"
        caretsRev[1].selectedText shouldBe "two"
        caretsRev[2].selectedText shouldBe "one"

        HelixCommands.execute("reverse-selection-contents", editor)
        editor.document.text shouldBe "one ... two ... three"
        val caretsRestored = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        caretsRestored[0].selectedText shouldBe "one"
        caretsRestored[1].selectedText shouldBe "two"
        caretsRestored[2].selectedText shouldBe "three"
    }

    fun testExtendToLineBoundsAndShrinkToLineBounds() {
        val text = "first line\nsecond line\nthird line\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        val caret = editor.caretModel.primaryCaret
        // Place cursor inside "second"
        caret.moveToOffset(14)

        HelixKeyHandler.handleKey('X', editor)
        caret.selectionStart shouldBe 11
        caret.selectionEnd shouldBe 23
        caret.selectedText shouldBe "second line\n"

        HelixMotions.shrinkToLineBounds(editor)
        caret.selectionStart shouldBe 11
        caret.selectionEnd shouldBe 22
        caret.selectedText shouldBe "second line"
    }

    fun testExtendToLineBoundsWithCount() {
        val text = "first line\nsecond line\nthird line\nfourth line\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(14)

        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('X', editor)
        caret.selectionStart shouldBe 11
        caret.selectionEnd shouldBe 34
        caret.selectedText shouldBe "second line\nthird line\n"
    }

    fun testCommandPaletteExecution() {
        myFixture.configureByText("test.txt", "  test  ")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(8)
        caret.setSelection(0, 8)

        HelixCommands.execute("trim-selections", editor)
        caret.selectedText shouldBe "test"

        HelixCommands.execute("extend-to-line-bounds", editor)
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 8
    }

    fun testMergeAllSelections() {
        myFixture.configureByText("test.txt", "alpha beta gamma delta")
        val editor = myFixture.editor

        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(11),
                editor.offsetToLogicalPosition(16),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.caretCount shouldBe 2

        HelixActions.mergeAllSelections(editor)
        editor.caretModel.caretCount shouldBe 1
        val primary = editor.caretModel.primaryCaret
        primary.selectionStart shouldBe 0
        primary.selectionEnd shouldBe 16
    }

    fun testKeyKTriggersKeepSelections() {
        myFixture.configureByText("test.txt", "apple 123 banana")
        val editor = myFixture.editor

        // Default inline prompt mode
        HelixPromptBar.lastShownType = null
        HelixKeyHandler.handleKey('K', editor)
        HelixPromptBar.lastShownType shouldBe HelixPromptType.KEEP

        // Popup UI mode
        val prevMode = HelixSettings.instance.searchUiMode
        try {
            HelixSettings.instance.searchUiMode = HelixSearchUiMode.POPUP
            HelixSelectRegexPopup.lastShownMode = null
            HelixKeyHandler.handleKey('K', editor)
            HelixSelectRegexPopup.lastShownMode shouldBe HelixSelectRegexPopup.Mode.KEEP
        } finally {
            HelixSelectRegexPopup.cancelActive()
            HelixSettings.instance.searchUiMode = prevMode
        }
    }

    fun testKeepSelectionsPaletteCommand() {
        myFixture.configureByText("test.txt", "alpha 123 beta")
        val editor = myFixture.editor

        HelixPromptBar.lastShownType = null
        HelixCommands.execute("keep-selections", editor)
        HelixPromptBar.lastShownType shouldBe HelixPromptType.KEEP
    }

    fun testAlignSelectionsInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "a = 1\nbbb = 2")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(3),
                editor.offsetToLogicalPosition(2),
                editor.offsetToLogicalPosition(3),
            ),
            CaretState(
                editor.offsetToLogicalPosition(11),
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(11),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.alignSelections(editor)
        state.mode shouldBe HelixMode.SELECT
    }

    fun testRotateSelectionsContentsInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "alpha beta")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(10),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.rotateSelectionsContents(editor, forward = true)
        state.mode shouldBe HelixMode.SELECT
        editor.document.text shouldBe "beta alpha"
    }

    fun testSplitSelectionOnNewlinesInSelectModePreservesSelectMode() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixMotions.splitSelectionOnNewlines(editor)
        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.caretCount shouldBe 3
    }

    fun testReverseCommandSwapsMultiCaretSelectionsAndPreservesOrientation() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(6),
                editor.offsetToLogicalPosition(10),
                editor.offsetToLogicalPosition(6),
            ),
            CaretState(
                editor.offsetToLogicalPosition(16),
                editor.offsetToLogicalPosition(11),
                editor.offsetToLogicalPosition(16),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)

        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixCommands.execute("reverse", editor)
        editor.document.text shouldBe "gamma beta alpha"
        state.mode shouldBe HelixMode.SELECT

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets[0].selectedText shouldBe "gamma"
        carets[1].selectedText shouldBe "beta"
        carets[2].selectedText shouldBe "alpha"
        carets[1].offset shouldBe carets[1].selectionStart
    }

    fun testUniqueCommandKeepsFirstCaretPerDistinctTextWithoutMutatingText() {
        myFixture.configureByText("test.txt", "foo bar foo baz bar foo")
        val editor = myFixture.editor as com.intellij.openapi.editor.ex.EditorEx
        val text = editor.document.text

        val offsets = listOf(0 to 3, 4 to 7, 8 to 11, 12 to 15, 16 to 19, 20 to 23)
        val states = offsets.map { (start, end) ->
            CaretState(
                editor.offsetToLogicalPosition(end),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(end),
            )
        }
        editor.caretModel.setCaretsAndSelections(states)

        // Works even in read-only viewers since multi-caret :unique only filters carets
        editor.document.setReadOnly(true)
        try {
            val state = HelixStateManager.getOrCreate(editor)
            state.setMode(HelixMode.SELECT)

            HelixCommands.execute("unique", editor)
            editor.document.text shouldBe text
            state.mode shouldBe HelixMode.SELECT
            editor.caretModel.caretCount shouldBe 3

            val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
            carets.map { it.selectionStart to it.selectionEnd } shouldBe listOf(0 to 3, 4 to 7, 12 to 15)
            carets.map { it.selectedText } shouldBe listOf("foo", "bar", "baz")
        } finally {
            editor.document.setReadOnly(false)
        }
    }

    fun testUniqueLinesCommandDeduplicatesLinesEvenWithMultipleCarets() {
        myFixture.configureByText("test.txt", "dup\nkeep\ndup\nend\n")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineStartOffset(2)))

        HelixCommands.execute("unique-lines", editor)
        doc.text shouldBe "dup\nkeep\nend\n"
    }

    fun testReverseLinesPaletteCommandReversesLinesEvenWithMultipleCarets() {
        val reverseLinesCmd = jp.titze.intellij.helix.command.HelixCommandPopup.COMMANDS
            .firstOrNull { it.name == "reverse-lines" }
        (reverseLinesCmd != null).shouldBeTrue()

        myFixture.configureByText("test.txt", "first alpha\nsecond beta\nthird gamma\n")
        val editor = myFixture.editor
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(5),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(5),
            ),
            CaretState(
                editor.offsetToLogicalPosition(18),
                editor.offsetToLogicalPosition(12),
                editor.offsetToLogicalPosition(18),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)

        HelixCommands.execute("reverse-lines", editor)
        editor.document.text shouldBe "third gamma\nsecond beta\nfirst alpha\n"
    }

    fun testReverseAndUniquePreserveBackwardOrientationAndPrimaryCaretIdentity() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor

        // First caret on "gamma" (11..16, forward); primary caret on "alpha" (0..5, backward)
        editor.caretModel.primaryCaret.setSelection(11, 16)
        editor.caretModel.primaryCaret.moveToOffset(16)
        val firstPrimary = editor.caretModel.addCaret(editor.offsetToVisualPosition(0))!!
        firstPrimary.setSelection(5, 0)
        firstPrimary.moveToOffset(0)
        editor.caretModel.primaryCaret.selectionStart shouldBe 0

        HelixCommands.execute("reverse", editor)
        editor.document.text shouldBe "gamma beta alpha"

        val primaryAfterReverse = editor.caretModel.primaryCaret
        primaryAfterReverse.selectionStart shouldBe 0
        primaryAfterReverse.selectionEnd shouldBe 5
        primaryAfterReverse.offset shouldBe 0
        primaryAfterReverse.leadSelectionOffset shouldBe 5
        primaryAfterReverse.leadSelectionPosition shouldBe editor.offsetToVisualPosition(5)

        // Flip backward primary selection with Alt+; and verify forward orientation
        HelixMotions.flipSelection(editor)
        primaryAfterReverse.leadSelectionOffset shouldBe 0
        primaryAfterReverse.leadSelectionPosition shouldBe editor.offsetToVisualPosition(0)

        // Reset document with duplicate carets where primary caret is at earlier offset
        myFixture.configureByText("uniq.txt", "dup one dup")
        val uniqEditor = myFixture.editor
        uniqEditor.caretModel.primaryCaret.setSelection(4, 7) // "one"
        uniqEditor.caretModel.primaryCaret.moveToOffset(7)
        val dupTail = uniqEditor.caretModel.addCaret(uniqEditor.offsetToVisualPosition(11))!!
        dupTail.setSelection(8, 11) // duplicate "dup"
        dupTail.moveToOffset(11)
        val primaryDupHead = uniqEditor.caretModel.addCaret(uniqEditor.offsetToVisualPosition(0))!!
        primaryDupHead.setSelection(3, 0) // primary "dup" (backward) at offset 0
        primaryDupHead.moveToOffset(0)

        HelixCommands.execute("unique", uniqEditor)
        uniqEditor.caretModel.caretCount shouldBe 2
        val keptPrimary = uniqEditor.caretModel.primaryCaret
        keptPrimary.selectionStart shouldBe 0
        keptPrimary.selectionEnd shouldBe 3
        keptPrimary.offset shouldBe 0
        keptPrimary.leadSelectionOffset shouldBe 3
        keptPrimary.leadSelectionPosition shouldBe uniqEditor.offsetToVisualPosition(3)
    }

    fun testKeepEveryDefaultAndOffsetFiltering() {
        myFixture.configureByText("test.txt", "c0 c1 c2 c3 c4 c5")
        val editor = myFixture.editor
        val offsets = listOf(0 to 2, 3 to 5, 6 to 8, 9 to 11, 12 to 14, 15 to 17)
        val states = offsets.map { (start, end) ->
            CaretState(
                editor.offsetToLogicalPosition(end),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(end),
            )
        }
        editor.caretModel.setCaretsAndSelections(states)

        HelixCommands.execute("keep-every 2", editor)
        val evenCarets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        evenCarets.map { it.selectedText } shouldBe listOf("c0", "c2", "c4")

        // Reset and test odd indices with offset = 1
        editor.caretModel.setCaretsAndSelections(states)
        HelixCommands.execute("keep-every 2 1", editor)
        val oddCarets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        oddCarets.map { it.selectedText } shouldBe listOf("c1", "c3", "c5")

        // Offset >= step starts at offset without wrapping backward to 0
        editor.caretModel.setCaretsAndSelections(states)
        HelixCommands.execute("keep-every 2 2", editor)
        val offsetCarets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        offsetCarets.map { it.selectedText } shouldBe listOf("c2", "c4")
    }

    fun testDropEveryFilteringAndInverseParity() {
        myFixture.configureByText("test.txt", "a0 a1 a2 a3 a4")
        val editor = myFixture.editor
        val offsets = listOf(0 to 2, 3 to 5, 6 to 8, 9 to 11, 12 to 14)
        val states = offsets.map { (start, end) ->
            CaretState(
                editor.offsetToLogicalPosition(end),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(end),
            )
        }
        editor.caretModel.setCaretsAndSelections(states)

        HelixCommands.execute("drop-every 2", editor)
        editor.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText } shouldBe listOf("a1", "a3")

        editor.caretModel.setCaretsAndSelections(states)
        HelixCommands.execute("drop-every 2 1", editor)
        editor.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText } shouldBe
            listOf("a0", "a2", "a4")
    }

    fun testKeepAndDropEverySortDocumentOrderAndPreserveOrientationAndPrimary() {
        myFixture.configureByText("test.txt", "zero  one   two     three")
        val editor = myFixture.editor

        // Add carets out of document order; primary is "one" (6..9, backward), closer to "zero" (0..4) than "three"
        editor.caretModel.primaryCaret.setSelection(20, 25) // "three"
        editor.caretModel.primaryCaret.moveToOffset(25)
        val c0 = editor.caretModel.addCaret(editor.offsetToVisualPosition(4))!!
        c0.setSelection(0, 4) // "zero" (index 0)
        c0.moveToOffset(4)
        val c2 = editor.caretModel.addCaret(editor.offsetToVisualPosition(12))!!
        c2.setSelection(15, 12) // "two" backward (index 2)
        c2.moveToOffset(12)
        val primaryOne = editor.caretModel.addCaret(editor.offsetToVisualPosition(6))!!
        primaryOne.setSelection(9, 6) // "one" backward (index 1, primary)
        primaryOne.moveToOffset(6)

        editor.caretModel.primaryCaret.selectedText shouldBe "one"

        // Drop index 1 ("one") and 3 ("three") via :keep-every 2 -> keeps index 0 ("zero") & 2 ("two")
        // Distance from "one" (offset 6) to "zero" (offset 0) is 6, same as "two" (offset 12); tie breaks to index 0
        HelixCommands.execute("keep-every 2", editor)
        val kept = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        kept.map { it.selectedText } shouldBe listOf("zero", "two")
        kept[1].offset shouldBe 12
        kept[1].leadSelectionOffset shouldBe 15
        editor.caretModel.primaryCaret.selectedText shouldBe "zero"

        // Now test promoting closer right-hand neighbor when primary is closer to it
        myFixture.configureByText("near.txt", "aa          bb cc")
        val nearEd = myFixture.editor
        nearEd.caretModel.primaryCaret.setSelection(0, 2) // "aa" at 0
        nearEd.caretModel.primaryCaret.moveToOffset(2)
        val cc = nearEd.caretModel.addCaret(nearEd.offsetToVisualPosition(17))!!
        cc.setSelection(15, 17) // "cc" at 15
        cc.moveToOffset(17)
        val bbPrimary = nearEd.caretModel.addCaret(nearEd.offsetToVisualPosition(14))!!
        bbPrimary.setSelection(12, 14) // "bb" at 12 (primary; dist to aa=12, dist to cc=3)
        bbPrimary.moveToOffset(14)

        HelixCommands.execute("drop-every 3 1", nearEd) // drops index 1 ("bb")
        nearEd.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText } shouldBe listOf("aa", "cc")
        nearEd.caretModel.primaryCaret.selectedText shouldBe "cc"

        // Surviving primary stays primary
        HelixCommands.execute("keep-every 2 1", nearEd) // keeps index 1 ("cc")
        nearEd.caretModel.caretCount shouldBe 1
        nearEd.caretModel.primaryCaret.selectedText shouldBe "cc"
    }

    fun testKeepAndDropEveryAbortWhenZeroRemainingOrInvalidArgs() {
        myFixture.configureByText("test.txt", "one two")
        val editor = myFixture.editor as com.intellij.openapi.editor.ex.EditorEx
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(3),
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(3),
            ),
            CaretState(
                editor.offsetToLogicalPosition(7),
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(7),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        // All of these must abort cleanly without changing carets or leaving SELECT mode
        HelixActions.dropEveryCaret(editor, "1").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "5 2").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "0").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "-2").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "2 -1").shouldBeFalse()
        HelixActions.keepEveryCaret(editor, "abc").shouldBeFalse()
        HelixActions.dropEveryCaret(editor, "2 1 0").shouldBeFalse()

        editor.caretModel.caretCount shouldBe 2
        state.mode shouldBe HelixMode.SELECT

        // Works in read-only editors and transitions SELECT -> NORMAL on success
        editor.document.setReadOnly(true)
        try {
            HelixActions.keepEveryCaret(editor, "2").shouldBeTrue()
            editor.caretModel.caretCount shouldBe 1
            editor.caretModel.primaryCaret.selectedText shouldBe "one"
            state.mode shouldBe HelixMode.NORMAL
        } finally {
            editor.document.setReadOnly(false)
        }
    }

    fun testKeepAndDropEveryPaletteDiscoveryAndRegistry() {
        val names = jp.titze.intellij.helix.command.HelixCommandPopup.COMMANDS.map { it.name }
        names.contains("keep-every").shouldBeTrue()
        names.contains("drop-every").shouldBeTrue()

        myFixture.configureByText("test.txt", "w0 w1 w2 w3")
        val editor = myFixture.editor
        val offsets = listOf(0 to 2, 3 to 5, 6 to 8, 9 to 11)
        editor.caretModel.setCaretsAndSelections(
            offsets.map { (s, e) ->
                CaretState(
                    editor.offsetToLogicalPosition(e),
                    editor.offsetToLogicalPosition(s),
                    editor.offsetToLogicalPosition(e),
                )
            },
        )

        jp.titze.intellij.helix.keymap.HelixCommandRegistry.execute("keep_every", editor, count = 2).shouldBeTrue()
        editor.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText } shouldBe listOf("w0", "w2")
    }

    fun testTrimSelectionsPreservesSelectMode() {
        myFixture.configureByText("test.txt", "  alpha  ")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.trimSelections(editor)

        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.primaryCaret.selectedText shouldBe "alpha"
    }

    fun testReverseSingleLineSelectionPreservesSelectMode() {
        myFixture.configureByText("test.txt", "abcd")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(4, 0)
        editor.caretModel.primaryCaret.moveToOffset(0)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.reverseSelections(editor)

        state.mode shouldBe HelixMode.SELECT
        editor.document.text shouldBe "dcba"
        editor.caretModel.primaryCaret.selectedText shouldBe "dcba"
        editor.caretModel.primaryCaret.offset shouldBe 0
    }

    fun testMergeSelectionsPreservesPrimaryCaretAndBackwardOrientation() {
        myFixture.configureByText("test.txt", "01234567 89ab")
        val editor = myFixture.editor

        // Put Caret 0 ("0123") LAST so it is the primary caret, all backward
        val states = listOf(
            CaretState(
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(8),
                editor.offsetToLogicalPosition(4),
            ),
            CaretState(
                editor.offsetToLogicalPosition(9),
                editor.offsetToLogicalPosition(13),
                editor.offsetToLogicalPosition(9),
            ),
            CaretState(
                editor.offsetToLogicalPosition(0),
                editor.offsetToLogicalPosition(4),
                editor.offsetToLogicalPosition(0),
            ),
        )
        editor.caretModel.setCaretsAndSelections(states)
        editor.caretModel.primaryCaret.selectedText shouldBe "0123"

        HelixActions.mergeSelections(editor)

        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        carets shouldHaveSize 2
        carets[0].selectedText shouldBe "01234567"
        carets[0].offset shouldBe 0
        carets[0].leadSelectionOffset shouldBe 8
        editor.caretModel.primaryCaret shouldBe carets[0]

        carets[1].selectedText shouldBe "89ab"
        carets[1].offset shouldBe 9
        carets[1].leadSelectionOffset shouldBe 13
    }
}
