// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.keymap.HelixGotoKeymap
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.motion.HelixMotionHistory
import jp.titze.intellij.helix.motion.HelixMotionUtils
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

class HelixMotionsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixRegisterManager.clear()
        HelixMotionHistory.lastMotion = null
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
    }

    override fun tearDown() {
        HelixRegisterManager.clear()
        HelixMotionHistory.lastMotion = null
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        super.tearDown()
    }
    fun testWordMotions() {
        myFixture.configureByText("test.txt", "hello world next")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // In Normal mode, motion 'w' moves to start of "world" and selects "hello "
        HelixMotions.moveNextWordStart(editor)
        caret.offset shouldBe 6
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "hello "

        // In Normal mode, another 'w' selects the next word "world " (anchor resets to 6)
        HelixMotions.moveNextWordStart(editor)
        caret.offset shouldBe 12
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "world "

        // Motion 'b' in Normal mode moves back to start of "world" and selects "world "
        HelixMotions.movePrevWordStart(editor)
        caret.offset shouldBe 6
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "world "

        // In Select mode ('v'), motion 'b' extends selection backwards to start of "hello"
        HelixActions.toggleSelectMode(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
        HelixMotions.movePrevWordStart(editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "hello world "
    }

    fun testCountedWordMotionsAndZeroOffset() {
        myFixture.configureByText("test.txt", "alpha beta gamma")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Normal mode '2w' on same line selects only the 2nd word (matching hx)
        HelixMotions.moveNextWordStart(editor, count = 2)
        caret.offset shouldBe 11
        caret.selectedText shouldBe "beta "

        // Normal mode 'b' at offset 0 with no selection is a no-op (no [0, 1) selection)
        HelixMotions.collapseSelection(editor)
        caret.moveToOffset(0)
        HelixMotions.movePrevWordStart(editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()

        HelixMotions.movePrevBigWordStart(editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()

        // Normal mode '2W' on same line selects only the 2nd WORD
        myFixture.configureByText("bigword.txt", "a.b c.d e.f")
        val bigEditor = myFixture.editor
        val bigCaret = bigEditor.caretModel.primaryCaret
        bigCaret.moveToOffset(0)
        HelixMotions.moveNextBigWordStart(bigEditor, count = 2)
        bigCaret.offset shouldBe 8
        bigCaret.selectedText shouldBe "c.d "

        // Select mode '2w' extends from original anchor
        myFixture.configureByText("select.txt", "alpha beta gamma")
        val selEditor = myFixture.editor
        val selCaret = selEditor.caretModel.primaryCaret
        selCaret.moveToOffset(0)
        HelixActions.toggleSelectMode(selEditor)
        HelixMotions.moveNextWordStart(selEditor, count = 2)
        selCaret.offset shouldBe 11
        selCaret.selectedText shouldBe "alpha beta "
    }

    fun testBigWordMotions() {
        // In WORD motions, punctuation and letters form a single non-whitespace token
        myFixture.configureByText("test.txt", "foo.bar(\"arg\") baz.qux() next")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'W' skips past all non-whitespace in foo.bar("arg") and trailing space to start of baz.qux()
        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 15
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "foo.bar(\"arg\") "

        // Another 'W' moves to start of "next"
        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 25
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "baz.qux() "

        // 'B' in Normal mode moves back to start of baz.qux() and selects it
        HelixMotions.movePrevBigWordStart(editor)
        caret.offset shouldBe 15
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "baz.qux() "

        // Another 'B' moves back to start of foo.bar("arg")
        HelixMotions.movePrevBigWordStart(editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "foo.bar(\"arg\") "

        // 'E' from start of document moves to end of current WORD
        HelixMotions.collapseSelection(editor)
        caret.moveToOffset(0)
        HelixMotions.moveBigWordEnd(editor)
        caret.offset shouldBe 13 // index of ')'
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "foo.bar(\"arg\")"

        // Another 'E' from ')' moves across space to end of next WORD, including leading space
        HelixMotions.moveBigWordEnd(editor)
        caret.offset shouldBe 23 // index of ')'
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe " baz.qux()"

        // Select mode: 'W' extends selection across WORD boundaries
        caret.moveToOffset(0)
        HelixMotions.collapseSelection(editor)
        HelixActions.toggleSelectMode(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 15
        caret.selectedText shouldBe "foo.bar(\"arg\") "

        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 25
        caret.selectedText shouldBe "foo.bar(\"arg\") baz.qux() "
    }

    fun testBigWordMotionAtEndOfLine() {
        myFixture.configureByText("test.txt", "alpha.beta(\"one\")\n    gamma.delta(\"two\")")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'W' at end of line stops before newline
        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 17 // offset of '\n'
        caret.selectedText shouldBe "alpha.beta(\"one\")"

        // Next 'W' crosses newline and selects indentation
        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 22 // start of gamma
        caret.selectedText shouldBe "    "

        // Next 'W' selects gamma.delta("two")
        HelixMotions.moveNextBigWordStart(editor)
        caret.offset shouldBe 40
        caret.selectedText shouldBe "gamma.delta(\"two\")"
    }

    fun testBigWordKeyHandler() {
        myFixture.configureByText("test.txt", "a.b() c.d() e.f()")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Typing 'W' via HelixKeyHandler
        HelixKeyHandler.handleKey('W', editor)
        caret.offset shouldBe 6
        caret.selectedText shouldBe "a.b() "

        // Typing count prefix '2' then 'W'
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('W', editor)
        caret.offset shouldBe 17
        caret.selectedText shouldBe "e.f()"

        // Typing 'B'
        HelixKeyHandler.handleKey('B', editor)
        caret.offset shouldBe 12
        caret.selectedText shouldBe "e.f()"

        // Typing 'E'
        caret.moveToOffset(0)
        HelixMotions.collapseSelection(editor)
        HelixKeyHandler.handleKey('E', editor)
        caret.offset shouldBe 4
        caret.selectedText shouldBe "a.b()"
    }

    fun testWordMotionAtEndOfLine() {
        myFixture.configureByText("test.txt", "hello world\nnext line")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6) // on 'world'

        // On the last word of a line, 'w' selects only up to the line break
        HelixMotions.moveNextWordStart(editor)
        caret.offset shouldBe 11 // on '\n'
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "world"

        // Pressing 'w' again crosses the line break into the next line
        HelixMotions.moveNextWordStart(editor)
        caret.offset shouldBe 17 // on 'l' of "line"
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "next "

        // With trailing whitespace before line break:
        myFixture.configureByText("test2.txt", "first second   \nthird")
        val editor2 = myFixture.editor
        val caret2 = editor2.caretModel.primaryCaret
        caret2.moveToOffset(6) // on 'second'

        HelixMotions.moveNextWordStart(editor2)
        caret2.offset shouldBe 15 // on '\n'
        caret2.selectedText shouldBe "second   "

        // Next line with indentation:
        myFixture.configureByText("test3.txt", "line1\n    line2")
        val editor3 = myFixture.editor
        val caret3 = editor3.caretModel.primaryCaret
        caret3.moveToOffset(0) // on 'line1'

        // First 'w' selects up to '\n'
        HelixMotions.moveNextWordStart(editor3)
        caret3.offset shouldBe 5 // on '\n'
        caret3.selectedText shouldBe "line1"

        // Second 'w' selects indentation
        HelixMotions.moveNextWordStart(editor3)
        caret3.offset shouldBe 10 // on 'l' of "line2"
        caret3.selectedText shouldBe "    "

        // Third 'w' selects "line2"
        HelixMotions.moveNextWordStart(editor3)
        caret3.offset shouldBe 15
        caret3.selectedText shouldBe "line2"

        // CRLF line endings (IntelliJ normalizes \r\n to \n in Document):
        myFixture.configureByText("test4.txt", "hello world\r\nnext")
        val editor4 = myFixture.editor
        val caret4 = editor4.caretModel.primaryCaret
        caret4.moveToOffset(6) // on 'world'

        HelixMotions.moveNextWordStart(editor4)
        caret4.offset shouldBe 11
        caret4.selectedText shouldBe "world"

        HelixMotions.moveNextWordStart(editor4)
        caret4.offset shouldBe 16 // end of "next"
        caret4.selectedText shouldBe "next"

        // Select mode: extends selection across the line break
        myFixture.configureByText("test5.txt", "hello world\nnext line")
        val editor5 = myFixture.editor
        val caret5 = editor5.caretModel.primaryCaret
        caret5.moveToOffset(6) // on 'world'

        HelixActions.toggleSelectMode(editor5)
        HelixMotions.moveNextWordStart(editor5)
        caret5.offset shouldBe 11
        caret5.selectedText shouldBe "world"

        HelixMotions.moveNextWordStart(editor5)
        caret5.offset shouldBe 17
        caret5.selectedText shouldBe "world\nnext "
    }

    fun testLineSelectionMotion() {
        myFixture.configureByText("test.txt", "first line\nsecond line\nthird line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2)

        // First 'x' selects current line including newline, caret at line 0's newline
        HelixMotions.selectLine(editor)
        caret.selectedText shouldBe "first line\n"
        caret.offset shouldBe doc.getLineEndOffset(0)

        // Second 'x' extends selection down to next line, caret at line 1's newline
        HelixMotions.selectLine(editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)
    }

    fun testLineSelectionAfterPartialWordSelection() {
        myFixture.configureByText("test.txt", "first line\nsecond line\nthird line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'w' selects "first "; first 'x' selects current line, second 'x' extends to next line
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "first "

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\n"
        caret.offset shouldBe doc.getLineEndOffset(0)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)

        // Mid-line 'w' selects "line"; first 'x' snaps start to column 0 of current line
        caret.removeSelection()
        caret.moveToOffset(6)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "line"

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\n"
        caret.selectionStart shouldBe 0
        caret.offset shouldBe doc.getLineEndOffset(0)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)
    }

    fun testLineSelectionCountAfterPartialSelection() {
        myFixture.configureByText("test.txt", "first line\nsecond line\nthird line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "first "

        // 2x after partial selection covers current line + 1 additional line (2 lines total)
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)
    }

    fun testLineSelectionAfterPartialMultiLineAndBackwardSelection() {
        myFixture.configureByText("test.txt", "first line\nsecond line\nthird line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret

        // Partial multi-line selection via Select mode 'v' + 'j'
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('v', editor)
        HelixKeyHandler.handleKey('j', editor)
        caret.selectedText shouldBe "rst line\nsec"

        // First 'x' snaps to full bounds of lines 0..1 without advancing to line 2
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\nthird line\n"
        caret.offset shouldBe doc.getLineEndOffset(2)

        // Backward selection via 'b'
        HelixActions.enterNormalMode(editor)
        caret.removeSelection()
        caret.moveToOffset(8) // inside "line"
        HelixKeyHandler.handleKey('b', editor)
        (caret.offset < caret.leadSelectionOffset).shouldBeTrue()

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\n"
        caret.offset shouldBe doc.getLineEndOffset(0)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)
    }

    fun testLineSelectionAfterShrunkLineWithoutNewline() {
        myFixture.configureByText("test.txt", "first line\nsecond line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('x', editor)
        HelixMotions.shrinkToLineBounds(editor)
        caret.selectedText shouldBe "first line"

        // First 'x' re-includes the trailing newline; second 'x' extends to the next line
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\n"
        caret.offset shouldBe doc.getLineEndOffset(0)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineEndOffset(1)
    }

    fun testLineSelectionOnLastLineWithoutTrailingNewline() {
        myFixture.configureByText("test.txt", "first\nsecond")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(doc.getLineStartOffset(1) + 1)

        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "second"
        caret.offset shouldBe doc.getLineEndOffset(1) - 1
    }

    fun testLineSelectionOnEmptyMiddleLineAndExtendInSelectMode() {
        myFixture.configureByText("test.txt", "a\n\nb\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(doc.getLineStartOffset(1))

        // On an empty line containing only '\n', Helix's 1-char cursor already spans the full line bounds,
        // so 'x' immediately extends to include the next line.
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "\nb\n"
        caret.offset shouldBe doc.getLineEndOffset(2)

        // Reset to line 1; 'X' (extend_to_line_bounds) selects only '\n' without advancing.
        // Entering Select mode and pressing 'j' must extend from the empty line start, not drop it.
        HelixActions.enterNormalMode(editor)
        caret.removeSelection()
        caret.moveToOffset(doc.getLineStartOffset(1))
        HelixKeyHandler.handleKey('X', editor)
        caret.selectedText shouldBe "\n"
        caret.offset shouldBe doc.getLineEndOffset(1)

        HelixKeyHandler.handleKey('v', editor)
        HelixKeyHandler.handleKey('j', editor)
        caret.selectedText shouldBe "\nb"
    }

    fun testLineSelectionOnEmptyLineMatchesHelix() {
        myFixture.configureByText("test.txt", "line 1\n\nline 2")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret

        // From line 1, consecutive 'x' presses grow line 1 -> lines 1..2 -> lines 1..3
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\n"
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\n\n"
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\n\nline 2"

        // From empty line 2, a single 'x' selects both the empty line and line 3
        caret.removeSelection()
        caret.moveToOffset(doc.getLineStartOffset(1))
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "\nline 2"

        // Consecutive empty lines: 'x' on the first empty line extends into the second empty line
        myFixture.configureByText("consec.txt", "a\n\n\nb\n")
        val consecEditor = myFixture.editor
        val consecCaret = consecEditor.caretModel.primaryCaret
        consecCaret.moveToOffset(consecEditor.document.getLineStartOffset(1))
        HelixKeyHandler.handleKey('x', consecEditor)
        consecCaret.selectedText shouldBe "\n\n"

        // Single-character non-empty line still selects only itself on first 'x'
        myFixture.configureByText("single.txt", "a\nb\n")
        val singleEditor = myFixture.editor
        val singleCaret = singleEditor.caretModel.primaryCaret
        singleCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('x', singleEditor)
        singleCaret.selectedText shouldBe "a\n"
    }

    fun testFollowUpActionsAfterXOperateOnSelectedLine() {
        myFixture.configureByText("test.txt", "first line\nsecond line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2)

        // x then ; collapses to the end of line 0, not start of line 1
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey(';', editor)
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe doc.getLineEndOffset(0)

        // x then j moves from line 0 to line 1 (not line 2)
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('j', editor)
        doc.getLineNumber(caret.offset) shouldBe 1

        // x then A enters Insert mode at end of line 0 (not line 1)
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('A', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
        caret.offset shouldBe doc.getLineEndOffset(0)

        // Reset to Normal mode, x then I enters Insert mode at start of line 0
        HelixActions.enterNormalMode(editor)
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('x', editor)
        HelixKeyHandler.handleKey('I', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
        caret.offset shouldBe doc.getLineStartOffset(0)
    }

    fun testLineSelectionOnEmptyLastLine() {
        myFixture.configureByText("test.txt", "first line\nsecond line\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        // Move to the empty last line (line 2, offset 23)
        caret.moveToOffset(23)

        // 'x' stays on the empty last line without selecting the previous line's newline
        HelixMotions.selectLine(editor)
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 23

        // 'd' at EOF does nothing
        HelixActions.deleteSelection(editor)
        editor.document.text shouldBe "first line\nsecond line\n"
    }

    fun testDeleteEmptyLastLineWithXDKeyHandler() {
        myFixture.configureByText("test.txt", "line1\nline2\n\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // On line 3 (empty last line at offset 13), 'x' stays at EOF without selection
        caret.moveToOffset(13)
        HelixKeyHandler.handleKey('x', editor)
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 13

        // On line 2 (empty line with trailing newline at offset 12), 'x' then 'd' deletes it
        caret.moveToOffset(12)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "\n"
        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "line1\nline2\n"
    }

    fun testLineSelectionPreservesBackwardOrientationInSelectMode() {
        myFixture.configureByText("test.txt", "first line\nsecond line\nthird line\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // Enter SELECT mode at line 1 and move up to line 0 (creating a backward selection)
        caret.moveToOffset(doc.getLineStartOffset(1) + 3)
        state.setMode(HelixMode.SELECT)
        HelixKeyHandler.handleKey('k', editor)
        caret.hasSelection().shouldBeTrue()
        HelixMotionUtils.isSelectionBackward(caret).shouldBeTrue()

        // 'x' snaps to full lines while preserving backward orientation (caret at line 0 start)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\n"
        caret.offset shouldBe doc.getLineStartOffset(0)
        HelixMotionUtils.isSelectionBackward(caret).shouldBeTrue()

        // Second 'x' extends downward to line 2 while keeping backward orientation
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "first line\nsecond line\nthird line\n"
        caret.offset shouldBe doc.getLineStartOffset(0)
        HelixMotionUtils.isSelectionBackward(caret).shouldBeTrue()
    }

    fun testSelectAllMotion() {
        val text = "first line\nsecond line\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        HelixMotions.selectAll(editor)
        editor.selectionModel.selectedText shouldBe text
    }

    fun test100ggJumpsToLine100() {
        val lines = (1..150).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Type 1, 0, 0, g, g
        HelixKeyHandler.handleKey('1', editor)
        state.count shouldBe 1
        HelixKeyHandler.handleKey('0', editor)
        state.count shouldBe 10
        HelixKeyHandler.handleKey('0', editor)
        state.count shouldBe 100

        HelixKeyHandler.handleKey('g', editor)
        state.pendingSequence shouldBe "g"
        HelixKeyHandler.handleKey('g', editor)
        state.pendingSequence shouldBe ""
        state.count.shouldBeNull()

        val caret = editor.caretModel.primaryCaret
        val currentLineNumber = editor.document.getLineNumber(caret.offset)
        // 0-based line index for line 100 is 99
        currentLineNumber shouldBe 99
        val expectedOffset = editor.document.getLineStartOffset(99)
        caret.offset shouldBe expectedOffset
    }

    fun test100ggWithSpaceJumpsToLine100() {
        val lines = (1..150).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor

        // Type 1, 0, 0, ' ', g, g
        HelixKeyHandler.handleKey('1', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('g', editor)
        HelixKeyHandler.handleKey('g', editor)

        val caret = editor.caretModel.primaryCaret
        editor.document.getLineNumber(caret.offset) shouldBe 99
    }

    fun testCountWithCapitalGJumpsToLine() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('5', editor)
        HelixKeyHandler.handleKey('0', editor)
        HelixKeyHandler.handleKey('G', editor)

        val caret = editor.caretModel.primaryCaret
        editor.document.getLineNumber(caret.offset) shouldBe 49
    }

    fun testCountMotions() {
        val lines = (1..20).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 5j moves down 5 lines
        HelixKeyHandler.handleKey('5', editor)
        HelixKeyHandler.handleKey('j', editor)
        editor.document.getLineNumber(caret.offset) shouldBe 5

        // 3k moves up 3 lines
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('k', editor)
        editor.document.getLineNumber(caret.offset) shouldBe 2
    }

    fun testNormalModeFindTillChar() {
        val initialText = "val total = 100"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('t', editor)
        HelixKeyHandler.handleKey('t', editor)

        // 't' matches 't' in "total" at index 4 -> target offset is 4 (before 't')
        caret.offset shouldBe 4
        caret.selectedText shouldBe "val "
    }

    fun testNormalModeFindToChar() {
        val initialText = "val total = 100"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('f', editor)
        HelixKeyHandler.handleKey('t', editor)

        // 'f' matches 't' at index 4 -> target offset is 5 (inclusive of 't')
        caret.offset shouldBe 5
        caret.selectedText shouldBe "val t"
    }

    fun testSelectModeFindTillCharExtendsSelection() {
        val initialText = "hello world from helix"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Enter SELECT mode
        HelixKeyHandler.handleKey('v', editor)
        // Move word to "world"
        HelixKeyHandler.handleKey('w', editor)
        caret.offset shouldBe 6
        caret.selectedText shouldBe "hello "

        // Till 'h' in "helix" (index 17)
        HelixKeyHandler.handleKey('t', editor)
        HelixKeyHandler.handleKey('h', editor)

        caret.offset shouldBe 17
        caret.selectedText shouldBe "hello world from "
    }

    fun testSelectModeFindTillEnterSelectsLineEnd() {
        val initialText = "first line\nsecond line"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        // Enter SELECT mode
        HelixKeyHandler.handleKey('v', editor)
        // Till Enter (\n)
        HelixKeyHandler.handleKey('t', editor)
        myFixture.type('\n')

        // Target should be index 10 (just before \n)
        caret.offset shouldBe 10
        caret.selectedText shouldBe "first line"
    }

    fun testSelectModeFindToEnterIncludesNewline() {
        val initialText = "first line\nsecond line"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        // Enter SELECT mode
        HelixKeyHandler.handleKey('v', editor)
        // Find to Enter (\n)
        HelixKeyHandler.handleKey('f', editor)
        myFixture.type('\n')

        // Target should be index 11 (after \n)
        caret.offset shouldBe 11
        caret.selectedText shouldBe "first line\n"
    }

    fun testBackwardFindCharMotions() {
        val initialText = "apple banana cherry"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Move to end of "cherry" (offset 19)
        caret.moveToOffset(19)

        // Find backwards to 'b' (index 6)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('b', editor)

        caret.offset shouldBe 6
        caret.selectedText shouldBe "banana cherry"

        // Clear selection and test T (till prev char)
        caret.removeSelection()
        caret.moveToOffset(19)

        HelixKeyHandler.handleKey('T', editor)
        HelixKeyHandler.handleKey('b', editor)

        caret.offset shouldBe 7
        caret.selectedText shouldBe "anana cherry"

        // Test F in Normal mode starting ON a character (index 18 'y') without selection
        caret.removeSelection()
        caret.moveToOffset(18)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 6
        caret.selectedText shouldBe "banana cherry"

        // Test T in Normal mode starting ON a character (index 18 'y') without selection
        caret.removeSelection()
        caret.moveToOffset(18)
        HelixKeyHandler.handleKey('T', editor)
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 7
        caret.selectedText shouldBe "anana cherry"

        // Test F in Select mode starting ON 'y'
        caret.removeSelection()
        caret.moveToOffset(18)
        HelixActions.toggleSelectMode(editor)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 6
        caret.selectedText shouldBe "banana cherry"
        HelixActions.toggleSelectMode(editor)
    }

    fun testFindCharCountPrefix() {
        val initialText = "abc abc abc"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 2nd occurrence of 'b' (at index 5)
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('t', editor)
        HelixKeyHandler.handleKey('b', editor)

        caret.offset shouldBe 5
        caret.selectedText shouldBe "abc a"
    }

    fun testPendingFindCancelledByBackspace() {
        val initialText = "testing find motion"
        myFixture.configureByText("test.txt", initialText)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        jp.titze.intellij.helix.editor.HelixEditorActionHandler.install()

        HelixKeyHandler.handleKey('t', editor)
        state.pendingSequence shouldBe "t"

        myFixture.type('\b')
        state.pendingSequence shouldBe ""
        editor.document.text shouldBe initialText
    }

    fun testPageDownAndPageUpNormalMode() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val pageSize = HelixMotions.getPageSize(editor)

        HelixMotions.pageDown(editor)
        editor.document.getLineNumber(caret.offset) shouldBe pageSize
        caret.hasSelection().shouldBeFalse()

        HelixMotions.pageUp(editor)
        editor.document.getLineNumber(caret.offset) shouldBe 0
        caret.hasSelection().shouldBeFalse()
    }

    fun testHalfPageDownAndHalfPageUpNormalMode() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val halfPage = (HelixMotions.getPageSize(editor) / 2).coerceAtLeast(1)

        HelixMotions.halfPageDown(editor)
        editor.document.getLineNumber(caret.offset) shouldBe halfPage
        caret.hasSelection().shouldBeFalse()

        HelixMotions.halfPageUp(editor)
        editor.document.getLineNumber(caret.offset) shouldBe 0
        caret.hasSelection().shouldBeFalse()
    }

    fun testPageMotionsInSelectModeExtendsSelection() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        val halfPage = (HelixMotions.getPageSize(editor) / 2).coerceAtLeast(1)
        HelixMotions.halfPageDown(editor)

        editor.document.getLineNumber(caret.offset) shouldBe halfPage
        caret.hasSelection().shouldBeTrue()
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe caret.offset + 1
    }

    fun testPageMotionsWithCountPrefix() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val halfPage = (HelixMotions.getPageSize(editor) / 2).coerceAtLeast(1)

        // Type '2' then Ctrl-D ('\u0004')
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('\u0004', editor)

        editor.document.getLineNumber(caret.offset) shouldBe halfPage * 2
    }

    fun testPageMotionsViaActions() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val dataContext = com.intellij.ide.DataManager.getInstance().getDataContext(editor.contentComponent)
        val pageDownAction = jp.titze.intellij.helix.editor.HelixPageDownAction()
        val event = com.intellij.testFramework.TestActionEvent.createTestEvent(pageDownAction, dataContext)

        pageDownAction.update(event)
        event.presentation.isEnabled.shouldBeTrue()

        pageDownAction.actionPerformed(event)
        val pageSize = HelixMotions.getPageSize(editor)
        editor.document.getLineNumber(caret.offset) shouldBe pageSize

        val halfPageUpAction = jp.titze.intellij.helix.editor.HelixHalfPageUpAction()
        val halfUpEvent = com.intellij.testFramework.TestActionEvent.createTestEvent(halfPageUpAction, dataContext)
        halfPageUpAction.actionPerformed(halfUpEvent)
        val halfPage = (pageSize / 2).coerceAtLeast(1)
        editor.document.getLineNumber(caret.offset) shouldBe pageSize - halfPage
    }

    fun testPageMotionsClampedAtDocumentBounds() {
        val lines = (1..10).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // page down when file has only 10 lines (pageSize=25) -> clamps to last line (index 9)
        HelixMotions.pageDown(editor)
        editor.document.getLineNumber(caret.offset) shouldBe 9

        // page up from last line -> clamps to line 0
        HelixMotions.pageUp(editor)
        editor.document.getLineNumber(caret.offset) shouldBe 0
    }

    fun testHelixEventDispatcherCtrlFAndCtrlB() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val dispatcher = HelixEventDispatcher()
        val ctrlF = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_F,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        val handled = dispatcher.dispatch(ctrlF)
        handled.shouldBeTrue()
        ctrlF.isConsumed.shouldBeTrue()

        val pageSize = HelixMotions.getPageSize(editor)
        editor.document.getLineNumber(caret.offset) shouldBe pageSize

        val ctrlB = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_B,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        val handledB = dispatcher.dispatch(ctrlB)
        handledB.shouldBeTrue()
        ctrlB.isConsumed.shouldBeTrue()
        editor.document.getLineNumber(caret.offset) shouldBe 0
    }

    fun testHelixEventDispatcherCtrlDAndCtrlU() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val dispatcher = HelixEventDispatcher()
        val ctrlD = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_D,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        dispatcher.dispatch(ctrlD).shouldBeTrue()
        ctrlD.isConsumed.shouldBeTrue()

        val halfPage = (HelixMotions.getPageSize(editor) / 2).coerceAtLeast(1)
        editor.document.getLineNumber(caret.offset) shouldBe halfPage

        val ctrlU = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_U,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        dispatcher.dispatch(ctrlU).shouldBeTrue()
        ctrlU.isConsumed.shouldBeTrue()
        editor.document.getLineNumber(caret.offset) shouldBe 0
    }

    fun testHelixEventDispatcherIgnoredInInsertMode() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        HelixActions.enterInsert(editor)

        val dispatcher = HelixEventDispatcher()
        val ctrlF = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_F,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        dispatcher.dispatch(ctrlF).shouldBeFalse()
        ctrlF.isConsumed.shouldBeFalse()
    }

    fun testHelixEventDispatcherWithCount() {
        val lines = (1..100).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.appendCountDigit('2')

        val dispatcher = HelixEventDispatcher()
        val ctrlD = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.CTRL_DOWN_MASK,
            java.awt.event.KeyEvent.VK_D,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )

        dispatcher.dispatch(ctrlD).shouldBeTrue()
        val halfPage = (HelixMotions.getPageSize(editor) / 2).coerceAtLeast(1)
        editor.document.getLineNumber(editor.caretModel.offset) shouldBe halfPage * 2
    }

    fun testMoveFileEndViaGe() {
        val lines = (1..200).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor)
        HelixKeyHandler.handleKey('e', editor)

        caret.offset shouldBe doc.getLineStartOffset(199)
        doc.getLineNumber(caret.offset) shouldBe 199
    }

    fun testMoveFileEndViaGeSelectModeAndTrailingNewline() {
        myFixture.configureByText("test.txt", "first\nsecond\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        caret.moveToOffset(0)
        state.setMode(HelixMode.SELECT)
        HelixKeyHandler.handleKey('g', editor)
        HelixKeyHandler.handleKey('e', editor)

        caret.offset shouldBe doc.getLineStartOffset(2)
        caret.selectedText shouldBe "first\nsecond\n"
    }

    fun testMoveLineStartAndEnd() {
        myFixture.configureByText("test.txt", "   val hello = 42\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(10)

        // Move to start of line (actual first character)
        HelixMotions.moveLineStart(editor)
        caret.offset shouldBe 0

        // Move to first non-whitespace character of line
        HelixMotions.moveLineFirstNonWhitespace(editor)
        caret.offset shouldBe 3

        // Move to end of line (last character before newline)
        HelixMotions.moveLineEnd(editor)
        caret.offset shouldBe 16
    }

    fun testMoveLineEndInSelectModeAndEmptyLine() {
        myFixture.configureByText("test.txt", "hello\n\nworld\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // SELECT mode on non-empty line: selects up to 'o', excluding '\n'
        caret.moveToOffset(1)
        state.setMode(HelixMode.SELECT)
        HelixMotions.moveLineEnd(editor)
        caret.offset shouldBe 4
        caret.selectedText shouldBe "ello"

        // Empty line: stays at lineStart
        state.setMode(HelixMode.NORMAL)
        caret.removeSelection()
        caret.moveToOffset(doc.getLineStartOffset(1))
        HelixMotions.moveLineEnd(editor)
        caret.offset shouldBe doc.getLineStartOffset(1)
    }

    fun testMoveLineStartAndEndMultipleCarets() {
        myFixture.configureByText("test.txt", "   line one\n     line two\n")
        val editor = myFixture.editor
        val doc = editor.document

        // Add a secondary caret on the second line
        editor.caretModel.primaryCaret.moveToOffset(8)
        val secondCaret = editor.caretModel.addCaret(
            editor.offsetToVisualPosition(doc.getLineStartOffset(1) + 7),
            false,
        )
        secondCaret.shouldNotBeNull()

        editor.caretModel.caretCount shouldBe 2

        // Move all carets to line start (actual first character)
        HelixMotions.moveLineStart(editor)
        editor.caretModel.primaryCaret.offset shouldBe 0
        secondCaret.offset shouldBe doc.getLineStartOffset(1)

        // Move all carets to first non-whitespace character
        HelixMotions.moveLineFirstNonWhitespace(editor)
        editor.caretModel.primaryCaret.offset shouldBe 3
        secondCaret.offset shouldBe doc.getLineStartOffset(1) + 5

        // Move all carets to line end (last character before newline)
        HelixMotions.moveLineEnd(editor)
        editor.caretModel.primaryCaret.offset shouldBe doc.getLineEndOffset(0) - 1
        secondCaret.offset shouldBe doc.getLineEndOffset(1) - 1
    }

    fun testKeyHandlerGotoLineStartAndFirstNonWhitespace() {
        myFixture.configureByText("test.txt", "   val hello = 42\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Test gs: move to first non-whitespace
        caret.moveToOffset(10)
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('s', editor).shouldBeTrue()
        caret.offset shouldBe 3

        // Test gh: move to actual line start (first character)
        caret.moveToOffset(10)
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('h', editor).shouldBeTrue()
        caret.offset shouldBe 0
    }

    fun testViewModeTransientCenter() {
        myFixture.configureByText("view_center.txt", (1..50).joinToString("\n") { "line $it" })
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        state.pendingSequence shouldBe "z"

        HelixKeyHandler.handleKey('c', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""
    }

    fun testViewModeTransientTopAndBottom() {
        myFixture.configureByText("view_tb.txt", (1..50).joinToString("\n") { "line $it" })
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('t', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""
    }

    fun testViewModeScrollWithoutMovingCaret() {
        myFixture.configureByText("view_scroll.txt", (1..100).joinToString("\n") { "line $it" })
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val startOffset = editor.document.getLineStartOffset(10)
        caret.moveToOffset(startOffset)

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        caret.offset shouldBe startOffset

        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        caret.offset shouldBe startOffset
    }

    fun testStickyViewModeZ() {
        myFixture.configureByText("view_sticky.txt", (1..50).joinToString("\n") { "line $it" })
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val caret = editor.caretModel.primaryCaret
        val startOffset = editor.document.getLineStartOffset(5)
        caret.moveToOffset(startOffset)

        // Enter sticky view mode
        HelixKeyHandler.handleKey('Z', editor).shouldBeTrue()
        state.pendingSequence shouldBe "Z"

        // Execute multiple view commands while remaining in sticky view mode
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        state.pendingSequence shouldBe "Z"
        caret.offset shouldBe startOffset

        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        state.pendingSequence shouldBe "Z"
        caret.offset shouldBe startOffset

        HelixKeyHandler.handleKey('c', editor).shouldBeTrue()
        state.pendingSequence shouldBe "Z"

        // Press Escape to exit sticky view mode
        jp.titze.intellij.helix.editor.HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        state.pendingSequence shouldBe ""
    }

    fun testRepeatLastMotionFindChar() {
        myFixture.configureByText("test.txt", "alpha beta gamma delta")
        val editor = myFixture.editor

        // 'f' then 'a'
        HelixKeyHandler.handleKey('f', editor)
        HelixKeyHandler.handleKey('a', editor)
        editor.caretModel.primaryCaret.offset shouldBe 5

        // Repeat with Alt-.
        HelixActions.repeatLastMotion(editor, 1)
        editor.caretModel.primaryCaret.offset shouldBe 10

        // Repeat again with count 2
        HelixActions.repeatLastMotion(editor, 2)
        editor.caretModel.primaryCaret.offset shouldBe 16
    }

    fun testRepeatLastMotionFindCharAdjacent() {
        myFixture.configureByText("test.txt", "baab")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'f' then 'a' lands at exclusive end 2 (pointing at second 'a')
        HelixKeyHandler.handleKey('f', editor)
        HelixKeyHandler.handleKey('a', editor)
        caret.offset shouldBe 2
        caret.selectedText shouldBe "ba"

        // Repeat with Alt-. should not skip text[2] ('a')
        HelixActions.repeatLastMotion(editor, 1)
        caret.offset shouldBe 3
        caret.selectedText shouldBe "a"

        // 't' then 'a' lands at 1; Alt-. should advance to 2 rather than stalling at 1
        caret.removeSelection()
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('t', editor)
        HelixKeyHandler.handleKey('a', editor)
        caret.offset shouldBe 1
        caret.selectedText shouldBe "b"

        HelixActions.repeatLastMotion(editor, 1)
        caret.offset shouldBe 2
        caret.selectedText shouldBe "a"
    }

    fun testRepeatLastMotionBackwardFindCharNormalAndSelectMode() {
        myFixture.configureByText("test.txt", "a_b_c")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(4)

        // Normal mode: F _ then Alt-. should keep +1 on anchor (include char at curOffset)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('_', editor)
        caret.offset shouldBe 3
        caret.selectedText shouldBe "_c"

        HelixActions.repeatLastMotion(editor, 1)
        caret.offset shouldBe 1
        caret.selectedText shouldBe "_b_"

        // Normal mode: T _ after an existing selection should also keep +1 on anchor
        caret.removeSelection()
        caret.moveToOffset(5)
        myFixture.configureByText("test2.txt", "a_b_cd")
        val editor2 = myFixture.editor
        val caret2 = editor2.caretModel.primaryCaret
        caret2.moveToOffset(5)
        HelixKeyHandler.handleKey('F', editor2)
        HelixKeyHandler.handleKey('_', editor2)
        caret2.offset shouldBe 3
        caret2.selectedText shouldBe "_cd"

        HelixKeyHandler.handleKey('T', editor2)
        HelixKeyHandler.handleKey('_', editor2)
        caret2.offset shouldBe 2
        caret2.selectedText shouldBe "b_"

        // Select mode: F _ then Alt-. extends backward from original anchor
        caret.removeSelection()
        caret.moveToOffset(4)
        HelixKeyHandler.handleKey('v', editor)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('_', editor)
        caret.offset shouldBe 3
        caret.selectedText shouldBe "_c"

        HelixActions.repeatLastMotion(editor, 1)
        caret.offset shouldBe 1
        caret.selectedText shouldBe "_b_c"
    }

    fun testRepeatLastMotionBracket() {
        myFixture.configureByText("test.txt", "line 1\n\nline 2\n\nline 3")
        val editor = myFixture.editor

        // ']' then 'p' (next paragraph)
        HelixKeyHandler.handleKey(']', editor)
        HelixKeyHandler.handleKey('p', editor)
        editor.caretModel.primaryCaret.offset shouldBe 7

        // Repeat with Alt-.
        HelixActions.repeatLastMotion(editor, 1)
        editor.caretModel.primaryCaret.offset shouldBe 15
    }

    fun testGotoColumnAndWindowMotions() {
        myFixture.configureByText("test.txt", "0123456789\nabcdefghij")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Goto column 5
        HelixGotoKeymap.handle('|', editor, count = 5)
        caret.offset shouldBe 4 // 1-based column 5 is offset 4

        // Goto column 1
        HelixGotoKeymap.handle('|', editor, count = 1)
        caret.offset shouldBe 0

        // Viewport motions
        HelixGotoKeymap.handle('t', editor)
        caret.offset shouldBe 0

        HelixGotoKeymap.handle('b', editor)
        (caret.offset >= 0).shouldBeTrue()
    }

    fun testLineNavigationHelixStandard() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'j' moves down visual line by default in Helix standard
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1

        // 'k' moves up
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 0

        // 'gj' moves down physical document line in Helix standard
        HelixGotoKeymap.handle('j', editor)
        caret.logicalPosition.line shouldBe 1

        // 'gk' moves up physical document line in Helix standard
        HelixGotoKeymap.handle('k', editor)
        caret.logicalPosition.line shouldBe 0

        // Count prefix with 'j'
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 2

        // Count prefix with 'k'
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 0
    }

    fun testLineNavigationVimStandard() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'j' moves down physical document line in Vim standard
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1

        // 'k' moves up physical document line in Vim standard
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 0

        // 'gj' moves down visual line in Vim standard
        HelixGotoKeymap.handle('j', editor)
        caret.logicalPosition.line shouldBe 1

        // 'gk' moves up visual line in Vim standard
        HelixGotoKeymap.handle('k', editor)
        caret.logicalPosition.line shouldBe 0
    }

    fun testLineNavigationPreservesHorizontalColumnAcrossShorterLinesInHelixStandard() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        val text = "// Some long bit of text on this line\n// Some short\n// Some longer bit of text again"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToLogicalPosition(com.intellij.openapi.editor.LogicalPosition(0, 20))
        caret.logicalPosition.line shouldBe 0
        caret.logicalPosition.column shouldBe 20

        // Move down to short line: clamped to line end (col 13)
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13

        // Move down to longer line: restored to column 20
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 2
        caret.logicalPosition.column shouldBe 20

        // Move up to short line: clamped to line end (col 13)
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13

        // Move up to original line: restored to column 20
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 0
        caret.logicalPosition.column shouldBe 20
    }

    fun testLineNavigationPreservesHorizontalColumnAcrossShorterLinesInVimStandard() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        val text = "// Some long bit of text on this line\n// Some short\n// Some longer bit of text again"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToLogicalPosition(com.intellij.openapi.editor.LogicalPosition(0, 20))
        caret.logicalPosition.line shouldBe 0
        caret.logicalPosition.column shouldBe 20

        // Move down to short line: clamped to line end (col 13)
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13

        // Move down to longer line: restored to column 20
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 2
        caret.logicalPosition.column shouldBe 20

        // Move up to short line: clamped to line end (col 13)
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13

        // Move up to original line: restored to column 20
        HelixKeyHandler.handleKey('k', editor)
        caret.logicalPosition.line shouldBe 0
        caret.logicalPosition.column shouldBe 20
    }

    fun testLineNavigationSelectModePreservesHorizontalColumn() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        val text = "// Some long bit of text on this line\n// Some short\n// Some longer bit of text again"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToLogicalPosition(com.intellij.openapi.editor.LogicalPosition(0, 20))
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        // Select down to short line
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13
        caret.hasSelection() shouldBe true

        // Select down to longer line: head extends to column 20
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 2
        caret.logicalPosition.column shouldBe 20
        caret.selectionStart shouldBe 20
    }

    fun testHorizontalMotionResetsStickyColumn() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        val text = "// Some long bit of text on this line\n// Some short\n// Some longer bit of text again"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToLogicalPosition(com.intellij.openapi.editor.LogicalPosition(0, 20))

        // Move down to short line (col 13)
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 1
        caret.logicalPosition.column shouldBe 13

        // Move left: horizontal motion resets target column
        HelixKeyHandler.handleKey('h', editor)
        caret.logicalPosition.column shouldBe 12

        // Move down: should target column 12 on next line, not original 20
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 2
        caret.logicalPosition.column shouldBe 12
    }

    fun testMultiCaretIndependentStickyColumns() {
        HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        val text = "// Some long bit of text on this line\n// Some short\n// Some longer bit of text again"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        val caretModel = editor.caretModel
        val primary = caretModel.primaryCaret
        primary.moveToLogicalPosition(com.intellij.openapi.editor.LogicalPosition(0, 20))
        val second = caretModel.addCaret(com.intellij.openapi.editor.VisualPosition(0, 5))
        assertNotNull(second)

        // Move down to short line: primary clamps to 13, second moves to 5
        HelixKeyHandler.handleKey('j', editor)
        primary.logicalPosition.line shouldBe 1
        primary.logicalPosition.column shouldBe 13
        second!!.logicalPosition.line shouldBe 1
        second.logicalPosition.column shouldBe 5

        // Move down to longer line: primary restores to 20, second stays at 5
        HelixKeyHandler.handleKey('j', editor)
        primary.logicalPosition.line shouldBe 2
        primary.logicalPosition.column shouldBe 20
        second.logicalPosition.line shouldBe 2
        second.logicalPosition.column shouldBe 5
    }

    fun testHelixEventDispatcherArrowKeys() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        val dispatcher = HelixEventDispatcher()

        // Right arrow moves char right
        val rightEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_RIGHT,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(rightEvent).shouldBeTrue()
        caret.offset shouldBe 1

        // Left arrow moves char left
        val leftEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_LEFT,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(leftEvent).shouldBeTrue()
        caret.offset shouldBe 0

        // Down arrow moves down
        val downEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_DOWN,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(downEvent).shouldBeTrue()
        caret.logicalPosition.line shouldBe 1

        // Up arrow moves up
        val upEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_UP,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(upEvent).shouldBeTrue()
        caret.logicalPosition.line shouldBe 0
    }

    fun testHelixEventDispatcherHomeAndEnd() {
        myFixture.configureByText("test.txt", "   hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(5)

        val dispatcher = HelixEventDispatcher()

        // End moves to line end
        val endEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_END,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(endEvent).shouldBeTrue()
        caret.offset shouldBe 13

        // Home moves to line start
        val homeEvent = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_HOME,
            java.awt.event.KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(homeEvent).shouldBeTrue()
        caret.offset shouldBe 0
    }

    fun testHelixEventDispatcherPreservesCountForTypedMotions() {
        val lines = (1..20).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val dispatcher = HelixEventDispatcher()

        // 1. User types '5'
        HelixKeyHandler.handleKey('5', editor)
        state.count shouldBe 5

        // 2. User presses 'j' -> KEY_PRESSED event arrives at dispatcher
        val jPressed = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_J,
            'j',
        )
        // Dispatcher should not consume 'j', and crucially must NOT drain the count!
        dispatcher.dispatch(jPressed).shouldBeFalse()
        state.count shouldBe 5

        // 3. KEY_TYPED arrives and triggers handleKey('j')
        HelixKeyHandler.handleKey('j', editor)
        editor.document.getLineNumber(editor.caretModel.offset) shouldBe 5
        state.count.shouldBeNull()

        // 4. Test count with '3x' through dispatcher
        HelixKeyHandler.handleKey('3', editor)
        state.count shouldBe 3
        val xPressed = java.awt.event.KeyEvent(
            editor.contentComponent,
            java.awt.event.KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            java.awt.event.KeyEvent.VK_X,
            'x',
        )
        dispatcher.dispatch(xPressed).shouldBeFalse()
        state.count shouldBe 3

        HelixKeyHandler.handleKey('x', editor)
        val caret = editor.caretModel.primaryCaret
        caret.selectedText shouldBe "line 6\nline 7\nline 8\n"
        state.count.shouldBeNull()
    }

    fun testSelectLineWithCount3x() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4\nline 5\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 3x selects line 1, line 2, line 3
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\nline 2\nline 3\n"
        caret.offset shouldBe doc.getLineEndOffset(2)

        // 2x extends selection by line 4 and line 5
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('x', editor)
        caret.selectedText shouldBe "line 1\nline 2\nline 3\nline 4\nline 5\n"
        caret.offset shouldBe doc.getLineEndOffset(4)
    }

    fun testExtendToLineBoundsWithCount3X() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4\n")
        val editor = myFixture.editor
        val doc = editor.document
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2)

        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('X', editor)
        caret.selectedText shouldBe "line 1\nline 2\nline 3\n"
        caret.offset shouldBe doc.getLineEndOffset(2)
    }

    fun testWordMotionsWithCounts() {
        myFixture.configureByText("test.txt", "one two three four five six")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 3w moves forward 3 words to start of "four", selecting the 3rd word ("three ")
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.offset shouldBe 14
        caret.selectedText shouldBe "three "

        // 2b moves backward 2 words to start of "two", selecting only the 2nd word ("two ")
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 4
        caret.selectedText shouldBe "two "

        // 3e moves to end of 3rd word forward from "two" (" four", including leading space)
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('e', editor)
        caret.offset shouldBe 17
        caret.selectedText shouldBe " four"
    }

    fun testFindCharMotionsWithCounts() {
        myFixture.configureByText("test.txt", "abc-abc-abc-abc")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 3fc finds 3rd 'c'
        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('f', editor)
        HelixKeyHandler.handleKey('c', editor)
        // 3rd 'c' is at index 10, inclusive selection puts offset at 11
        caret.offset shouldBe 11
        caret.selectedText shouldBe "abc-abc-abc"

        // 2Fa finds 2nd 'a' backward
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('F', editor)
        HelixKeyHandler.handleKey('a', editor)
        // 2nd 'a' backward from offset 11 is at index 4
        caret.offset shouldBe 4
    }

    fun testSelectModeWithMotionCounts() {
        val lines = (1..10).joinToString("\n") { "line $it" }
        myFixture.configureByText("test.txt", lines)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Enter SELECT mode
        HelixKeyHandler.handleKey('v', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        // 4j extends selection down 4 lines
        HelixKeyHandler.handleKey('4', editor)
        HelixKeyHandler.handleKey('j', editor)
        caret.logicalPosition.line shouldBe 4
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "line 1\nline 2\nline 3\nline 4\nl"
    }

    fun testWordEndIncludesLeadingSpaceForYankAndPaste() {
        myFixture.configureByText("test.txt", "fun test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2) // on 'n'

        HelixKeyHandler.handleKey('e', editor)
        caret.offset shouldBe 7
        caret.selectedText shouldBe " test"

        HelixKeyHandler.handleKey('y', editor)
        HelixRegisterManager.get('"', editor)?.text shouldBe " test"

        HelixKeyHandler.handleKey('p', editor)
        editor.document.text shouldBe "fun test test"
    }

    fun testWordEndAndBigWordEndBoundarySemantics() {
        // Multiple spaces from word end or starting directly on whitespace
        myFixture.configureByText("spaces.txt", "fun   test")
        val spacesEditor = myFixture.editor
        val spacesCaret = spacesEditor.caretModel.primaryCaret
        spacesCaret.moveToOffset(2) // on 'n'
        HelixKeyHandler.handleKey('e', spacesEditor)
        spacesCaret.selectedText shouldBe "   test"

        spacesCaret.removeSelection()
        spacesCaret.moveToOffset(3) // on first ' '
        HelixKeyHandler.handleKey('e', spacesEditor)
        spacesCaret.selectedText shouldBe "   test"

        // Punctuation boundary from word end: 'o' -> '.' -> 'bar'
        myFixture.configureByText("punct.txt", "foo.bar")
        val punctEditor = myFixture.editor
        val punctCaret = punctEditor.caretModel.primaryCaret
        punctCaret.moveToOffset(2) // on second 'o'
        HelixKeyHandler.handleKey('e', punctEditor)
        punctCaret.offset shouldBe 3
        punctCaret.selectedText shouldBe "."

        HelixKeyHandler.handleKey('e', punctEditor)
        punctCaret.offset shouldBe 6
        punctCaret.selectedText shouldBe "bar"

        // Trailing spaces before newline and crossing newline
        myFixture.configureByText("eol.txt", "fun   \n  test")
        val eolEditor = myFixture.editor
        val eolCaret = eolEditor.caretModel.primaryCaret
        eolCaret.moveToOffset(2) // on 'n'
        HelixKeyHandler.handleKey('e', eolEditor)
        eolCaret.offset shouldBe 5
        eolCaret.selectedText shouldBe "   "

        HelixKeyHandler.handleKey('e', eolEditor)
        eolCaret.offset shouldBe 12
        eolCaret.selectedText shouldBe "  test"

        // Select mode extends across word ends
        myFixture.configureByText("select.txt", "fun test")
        val selEditor = myFixture.editor
        val selCaret = selEditor.caretModel.primaryCaret
        selCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('v', selEditor)
        HelixKeyHandler.handleKey('e', selEditor)
        selCaret.selectedText shouldBe "fun"
        HelixKeyHandler.handleKey('e', selEditor)
        selCaret.selectedText shouldBe "fun test"
    }

    fun testPrevWordStartAndPrevBigWordStartBoundarySemantics() {
        // Without prior selection, 'b' on word start ('t') excludes 't' and selects "fun "
        myFixture.configureByText("words.txt", "fun test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(4) // on 't'
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 0
        caret.selectedText shouldBe "fun "

        // Without prior selection, 'b' in middle of word ('s') includes 's'
        caret.removeSelection()
        caret.moveToOffset(6) // on 's'
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 4
        caret.selectedText shouldBe "tes"

        // After 'e' (inclusive selection), 'b' selects back to start of word including last char
        caret.removeSelection()
        caret.moveToOffset(0)
        HelixKeyHandler.handleKey('e', editor) // "fun", caret at 2
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 0
        caret.selectedText shouldBe "fun"

        // Punctuation boundary backward from 'b' in "foo.bar" selects "."
        myFixture.configureByText("punct.txt", "foo.bar")
        val punctEditor = myFixture.editor
        val punctCaret = punctEditor.caretModel.primaryCaret
        punctCaret.moveToOffset(4) // on 'b'
        HelixKeyHandler.handleKey('b', punctEditor)
        punctCaret.offset shouldBe 3
        punctCaret.selectedText shouldBe "."

        // Crossing newline backward from 't' in "fun\ntest" excludes '\n' and 't'
        myFixture.configureByText("eol.txt", "fun\ntest")
        val eolEditor = myFixture.editor
        val eolCaret = eolEditor.caretModel.primaryCaret
        eolCaret.moveToOffset(4) // on 't'
        HelixKeyHandler.handleKey('b', eolEditor)
        eolCaret.offset shouldBe 0
        eolCaret.selectedText shouldBe "fun"

        // Big word 'B' from 'b' in "foo.bar baz" excludes 'b' and selects "foo.bar "
        myFixture.configureByText("big.txt", "foo.bar baz")
        val bigEditor = myFixture.editor
        val bigCaret = bigEditor.caretModel.primaryCaret
        bigCaret.moveToOffset(8) // on 'b'
        HelixKeyHandler.handleKey('B', bigEditor)
        bigCaret.offset shouldBe 0
        bigCaret.selectedText shouldBe "foo.bar "
    }

    fun testSelectModeCrossingAnchorPreservesAnchorCharacter() {
        myFixture.configureByText("anchor.txt", "abcde")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Forward -> Backward crossing: 'c' (2) -> 'd' (3) -> 'b' (1)
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('v', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        caret.selectedText shouldBe "cd"
        caret.offset shouldBe 3

        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('h', editor).shouldBeTrue()
        caret.selectedText shouldBe "bc"
        caret.offset shouldBe 1

        // Backward -> Forward crossing back: 'b' (1) -> 'd' (3)
        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        caret.selectedText shouldBe "cd"
        caret.offset shouldBe 3

        // Repeated reversal back to 'b' (1)
        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('h', editor).shouldBeTrue()
        caret.selectedText shouldBe "bc"
        caret.offset shouldBe 1
    }
}
