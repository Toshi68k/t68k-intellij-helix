// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.editor.CaretVisualAttributes
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixCursorShape
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixEscapeMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixExclusiveBlockCursorHighlighter
import jp.titze.intellij.helix.ui.HelixPrimarySelectionHighlighter
import jp.titze.intellij.helix.ui.HelixWhichKeyMenus
import java.awt.event.KeyEvent

class HelixSelectionTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixRegisterManager.clear()
        HelixKeymapManager.resetToDefaults()
        HelixEffectiveSettings.clearAllOverrides()
        HelixSettings.instance.searchSmartCase = true
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
        HelixSettings.instance.alignBlockCursorOnSelection = true
    }

    override fun tearDown() {
        HelixRegisterManager.clear()
        HelixKeymapManager.resetToDefaults()
        HelixEffectiveSettings.clearAllOverrides()
        HelixSettings.instance.searchSmartCase = true
        HelixSettings.instance.escapeMode = HelixEscapeMode.HELIX_STANDARD
        HelixSettings.instance.alignBlockCursorOnSelection = true
        super.tearDown()
    }

    fun testMultiCaretLineSelection() {
        val text = "line 1\nline 2\nline 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(0)
        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(text.indexOf("line 2")))
        secondary.shouldNotBeNull()

        HelixMotions.selectLine(editor)

        primary.selectedText shouldBe "line 1\n"
        secondary.selectedText shouldBe "line 2\n"
    }

    fun testSurroundAddWithSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Select "world" (offsets 6 to 11)
        caret.setSelection(6, 11)

        val state = HelixStateManager.getOrCreate(editor)
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        state.pendingSequence shouldBe "m"

        HelixKeyHandler.handleKey('s', editor).shouldBeTrue()
        state.pendingSequence shouldBe "ms"

        HelixKeyHandler.handleKey('(', editor).shouldBeTrue()
        state.pendingSequence shouldBe ""

        editor.document.text shouldBe "hello (world)"
        caret.selectedText shouldBe "(world)"
    }

    fun testSurroundAddQuotes() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.setSelection(6, 11)

        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('s', editor)
        HelixKeyHandler.handleKey('"', editor)

        editor.document.text shouldBe "hello \"world\""
        caret.selectedText shouldBe "\"world\""
    }

    fun testSurroundDeleteParentheses() {
        myFixture.configureByText("test.txt", "hello (world) test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(9) // inside "world"

        val state = HelixStateManager.getOrCreate(editor)
        HelixKeyHandler.handleKey('m', editor)
        state.pendingSequence shouldBe "m"

        HelixKeyHandler.handleKey('d', editor)
        state.pendingSequence shouldBe "md"

        HelixKeyHandler.handleKey('(', editor)
        state.pendingSequence shouldBe ""

        editor.document.text shouldBe "hello world test"
    }

    fun testSurroundDeleteQuotes() {
        myFixture.configureByText("test.txt", "val s = \"hello world\"")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(12) // inside "hello world"

        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('d', editor)
        HelixKeyHandler.handleKey('"', editor)

        editor.document.text shouldBe "val s = hello world"
    }

    fun testSurroundDeleteWithAlias() {
        myFixture.configureByText("test.txt", "hello (world) test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(9)

        // 'b' is alias for ()
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('d', editor)
        HelixKeyHandler.handleKey('b', editor)

        editor.document.text shouldBe "hello world test"
    }

    fun testSurroundReplaceParenthesesToBrackets() {
        myFixture.configureByText("test.txt", "hello (world) test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(9)

        val state = HelixStateManager.getOrCreate(editor)
        HelixKeyHandler.handleKey('m', editor)
        state.pendingSequence shouldBe "m"

        HelixKeyHandler.handleKey('r', editor)
        state.pendingSequence shouldBe "mr"

        HelixKeyHandler.handleKey('(', editor)
        state.pendingSequence shouldBe "mr("

        HelixKeyHandler.handleKey('[', editor)
        state.pendingSequence shouldBe ""

        editor.document.text shouldBe "hello [world] test"
    }

    fun testSurroundReplaceQuotesToCurlyBraces() {
        myFixture.configureByText("test.txt", "val s = \"hello\"")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(11)

        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('{', editor)

        editor.document.text shouldBe "val s = {hello}"
    }

    fun testSurroundNestedParentheses() {
        myFixture.configureByText("test.txt", "val res = ((a + b) * c)")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(13) // inside "a + b"

        // Delete inner parentheses
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('d', editor)
        HelixKeyHandler.handleKey('(', editor)
        editor.document.text shouldBe "val res = (a + b * c)"

        // Delete outer parentheses
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('d', editor)
        HelixKeyHandler.handleKey('(', editor)
        editor.document.text shouldBe "val res = a + b * c"
    }

    fun testSurroundMultiCaret() {
        val text = "(foo) and (bar)"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(text.indexOf("foo"))

        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(text.indexOf("bar")))
        secondary.shouldNotBeNull()

        // Replace '(' with '[' for both carets
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('(', editor)
        HelixKeyHandler.handleKey('[', editor)

        editor.document.text shouldBe "[foo] and [bar]"

        // Delete '[' for both carets
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('d', editor)
        HelixKeyHandler.handleKey('[', editor)

        editor.document.text shouldBe "foo and bar"
    }

    fun testSurroundAddWithoutSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0) // on 'h'

        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('s', editor)
        HelixKeyHandler.handleKey('(', editor)

        editor.document.text shouldBe "(h)ello world"
    }

    fun testSurroundEscapeCancelsPending() {
        myFixture.configureByText("test.txt", "hello (world)")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('r', editor)
        HelixKeyHandler.handleKey('(', editor)
        state.pendingSequence shouldBe "mr("

        myFixture.testAction(jp.titze.intellij.helix.editor.HelixEscapeAction())
        state.pendingSequence shouldBe ""
        editor.document.text shouldBe "hello (world)"
    }

    fun testTextObjectWordInsideAndAround() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // Caret on 'e' in "hello"
        caret.moveToOffset(1)

        // Test miw (select inside word)
        HelixKeyHandler.handleKey('m', editor)
        state.pendingSequence shouldBe "m"
        HelixKeyHandler.handleKey('i', editor)
        state.pendingSequence shouldBe "mi"
        HelixKeyHandler.handleKey('w', editor)
        state.pendingSequence shouldBe ""
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "hello"

        // Clear selection
        caret.removeSelection()
        caret.moveToOffset(1)

        // Test maw (select around word - should include trailing space)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)
        state.pendingSequence shouldBe ""
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "hello "

        // Test maw on last word of line (should include leading space)
        caret.removeSelection()
        caret.moveToOffset(8) // in "world"
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe " world"
    }

    fun testTextObjectWordDeleteAndChange() {
        myFixture.configureByText("test.txt", "first second third")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0) // on 'first'
        // maw then d
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "first "

        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "second third"

        // miw then c
        caret.moveToOffset(2) // in "second"
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "second"

        HelixKeyHandler.handleKey('c', editor)
        editor.document.text shouldBe " third"
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT
    }

    fun testTextObjectBigWord() {
        myFixture.configureByText("test.txt", "foo.bar(123) next")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(4) // on '.'

        // miW selects full non-whitespace token
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('W', editor)
        caret.selectedText shouldBe "foo.bar(123)"

        // maW selects full token + trailing whitespace
        caret.removeSelection()
        caret.moveToOffset(4)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('W', editor)
        caret.selectedText shouldBe "foo.bar(123) "

        // maW on whitespace selects only the single whitespace character under the cursor
        caret.removeSelection()
        caret.moveToOffset(12) // on ' '
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('W', editor)
        caret.selectedText shouldBe " "
        caret.offset shouldBe 12
    }

    fun testTextObjectWordAndBigWordOnWhitespace() {
        myFixture.configureByText("whitespace.txt", "alpha   beta")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Middle of 3 spaces (offset 6): miw, maw, miW, maW all select only that single space
        for (obj in listOf('w', 'W')) {
            for (kind in listOf('i', 'a')) {
                caret.removeSelection()
                caret.moveToOffset(6)
                HelixKeyHandler.handleKey('m', editor)
                HelixKeyHandler.handleKey(kind, editor)
                HelixKeyHandler.handleKey(obj, editor)
                caret.hasSelection().shouldBeTrue()
                caret.selectionStart shouldBe 6
                caret.selectionEnd shouldBe 7
                caret.selectedText shouldBe " "
                caret.offset shouldBe 6
            }
        }

        // Repeating maw stays on the same single space instead of advancing across spaces
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectionStart shouldBe 6
        caret.selectionEnd shouldBe 7
        caret.offset shouldBe 6

        // Yanking after maw yanks only that single space
        HelixKeyHandler.handleKey('y', editor)
        HelixRegisterManager.get('"', editor)?.text shouldBe " "

        // Deleting after maw deletes only that single space
        caret.removeSelection()
        caret.moveToOffset(6)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)
        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "alpha  beta"
    }

    fun testTextObjectParagraph() {
        val text = "line1\nline2\n\nline3\nline4\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2) // on "line1"

        // mip: select lines of first paragraph
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('p', editor)
        caret.selectedText shouldBe "line1\nline2"

        // map: select lines + trailing blank line
        caret.removeSelection()
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('p', editor)
        caret.selectedText shouldBe "line1\nline2\n\n"
    }

    fun testTextObjectPairsAndClosest() {
        myFixture.configureByText("test.txt", "val result = (calculate(\"param\"))")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(26) // inside "param"

        // mi": inside quotes
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('"', editor)
        caret.selectedText shouldBe "param"

        // ma": around quotes
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('"', editor)
        caret.selectedText shouldBe "\"param\""

        // mim: closest enclosing pair (the quotes)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('m', editor)
        caret.selectedText shouldBe "param"

        // Move to calculate(
        caret.removeSelection()
        caret.moveToOffset(15) // on "calculate"
        // mi(: inside outer parens
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('(', editor)
        caret.selectedText shouldBe "calculate(\"param\")"

        // ma(: around outer parens
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('(', editor)
        caret.selectedText shouldBe "(calculate(\"param\"))"
    }

    fun testTextObjectArgument() {
        myFixture.configureByText("test.txt", "call(first, second, third)")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(14) // inside "second"

        // mia: select inside argument
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('a', editor)
        caret.selectedText shouldBe "second"

        // maa: select around argument (including comma and space)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('a', editor)
        caret.selectedText shouldBe "second, "
    }

    fun testTextObjectIndentation() {
        val text = """
            fun main() {
                val a = 1
                val b = 2

                val c = 3
            }
        """.trimIndent()
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Move to "val b = 2"
        caret.moveToOffset(text.indexOf("val b = 2"))

        // mii selects all lines indented at 4 spaces, including the blank line in-between
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('i', editor)
        val expected = "    val a = 1\n    val b = 2\n\n    val c = 3"
        caret.selectedText shouldBe expected

        // mai also selects the same indented block
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("val a = 1"))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('i', editor)
        caret.selectedText shouldBe expected
    }

    fun testTextObjectIndentationNested() {
        val text = """
            root {
                parent {
                    child1
                    child2
                }
                sibling
            }
        """.trimIndent()
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Deepest level: child1
        caret.moveToOffset(text.indexOf("child1"))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('i', editor)
        caret.selectedText shouldBe "        child1\n        child2"

        // Outer level: parent
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("parent"))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('i', editor)
        val outerExpected = "    parent {\n        child1\n        child2\n    }\n    sibling"
        caret.selectedText shouldBe outerExpected
    }

    fun testTextObjectEntireBuffer() {
        val text = "first line\nsecond line\nthird line"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(6)

        // mie selects the entire buffer
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('e', editor)
        caret.selectedText shouldBe text

        // mae also selects the entire buffer
        caret.removeSelection()
        caret.moveToOffset(2)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('e', editor)
        caret.selectedText shouldBe text

        // Delete entire buffer with mie then d
        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe ""
    }

    fun testTextObjectMultiCaret() {
        val text = "foo alpha bar\nbaz beta qux\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(text.indexOf("alpha") + 1)

        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(text.indexOf("beta") + 1))
        secondary.shouldNotBeNull()

        // maw across both carets
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('w', editor)

        primary.selectedText shouldBe "alpha "
        secondary.selectedText shouldBe "beta "

        // Delete selection across both carets
        HelixKeyHandler.handleKey('d', editor)
        editor.document.text shouldBe "foo bar\nbaz qux\n"
    }

    fun testCopySelectionOnNextLineSingleCaret() {
        val text = "hello\nworld\ntest"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(1) // 'e' on line 0

        val handled = HelixKeyHandler.handleKey('C', editor)
        handled.shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].offset shouldBe 1 // 'e' on line 0
        carets[1].offset shouldBe 7 // 'o' on line 1 ("world")
        carets[1] shouldBe editor.caretModel.primaryCaret
    }

    fun testCopySelectionOnNextLineWithSelection() {
        val text = "val foo = 1\nval bar = 2\nval baz = 3"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(7)
        caret.setSelection(4, 7) // "foo"

        val handled = HelixKeyHandler.handleKey('C', editor)
        handled.shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "foo"
        carets[1].selectedText shouldBe "bar"
        editor.caretModel.primaryCaret shouldBe carets[1]
    }

    fun testCopySelectionOnNextLineWithCount() {
        val text = "line 0\nline 1\nline 2\nline 3"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(2)

        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('C', editor)

        editor.caretModel.caretCount shouldBe 4
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        for (i in 0..3) {
            val lineStart = editor.document.getLineStartOffset(i)
            carets[i].offset shouldBe lineStart + 2
        }
    }

    fun testCopySelectionOnPrevLine() {
        val text = "line 0\nline 1\nline 2"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val line2Start = editor.document.getLineStartOffset(2)
        caret.moveToOffset(line2Start + 3)

        HelixMotions.copySelectionOnPrevLine(editor, 1)
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        val line1Start = editor.document.getLineStartOffset(1)
        carets[0].offset shouldBe line1Start + 3
        carets[1].offset shouldBe line2Start + 3
        editor.caretModel.primaryCaret shouldBe carets[0]
    }

    fun testCopySelectionOnNextLineSkipsBlankAndShortLines() {
        val text = "--> Fix...\n-->\n\n--> Fix...\n--> Fix..."
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(4) // 'F' on line 0

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2
        val afterFirst = editor.caretModel.allCarets.sortedBy { it.offset }
        afterFirst[0].offset shouldBe 4
        afterFirst[1].offset shouldBe editor.document.getLineStartOffset(3) + 4
        editor.caretModel.primaryCaret shouldBe afterFirst[1]

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
        val afterSecond = editor.caretModel.allCarets.sortedBy { it.offset }
        afterSecond[2].offset shouldBe editor.document.getLineStartOffset(4) + 4
        editor.caretModel.primaryCaret shouldBe afterSecond[2]
    }

    fun testCopySelectionOnNextLineWithCountSkipsShortLines() {
        val text = "val foo = 1\nval \n\nval bar = 2\nval baz = 3"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(4) // 'f'

        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()

        editor.caretModel.caretCount shouldBe 3
        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].offset shouldBe 4
        carets[1].offset shouldBe editor.document.getLineStartOffset(3) + 4
        carets[2].offset shouldBe editor.document.getLineStartOffset(4) + 4
        editor.caretModel.primaryCaret shouldBe carets[2]
    }

    fun testCopySelectionOnPrevLineSkipsBlankAndShortLines() {
        val text = "val foo = 1\n\nval b\nval bar = 2"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val line3Start = editor.document.getLineStartOffset(3)
        editor.caretModel.primaryCaret.moveToOffset(line3Start + 8) // '='

        HelixMotions.copySelectionOnPrevLine(editor, 1)
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].offset shouldBe 8 // '=' on line 0
        carets[1].offset shouldBe line3Start + 8
        editor.caretModel.primaryCaret shouldBe carets[0]
    }

    fun testCopySelectionWithActiveSelectionSkipsShortLines() {
        val text = "val foo = 1\nval b\n\nval baz"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(7)
        caret.setSelection(4, 7) // "foo"

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "foo"
        carets[1].selectedText shouldBe "baz"
        val line3Start = editor.document.getLineStartOffset(3)
        carets[1].selectionStart shouldBe line3Start + 4
        carets[1].selectionEnd shouldBe line3Start + 7
        editor.caretModel.primaryCaret shouldBe carets[1]
    }

    fun testCopySelectionBackwardSelectionPreservesOrientation() {
        val text = "val foo = 1\nshort\nval bar = 2"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(4)
        caret.setSelection(null, 7, null, 4) // backward "foo"

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        val line2Start = editor.document.getLineStartOffset(2)
        carets[1].selectedText shouldBe "bar"
        carets[1].offset shouldBe line2Start + 4
        carets[1].leadSelectionOffset shouldBe line2Start + 7
        editor.caretModel.primaryCaret shouldBe carets[1]

        // Reset to line 2 only and copy upward with Alt+C
        editor.caretModel.removeCaret(carets[0])
        HelixMotions.copySelectionOnPrevLine(editor, 1)
        editor.caretModel.caretCount shouldBe 2
        val upCarets = editor.caretModel.allCarets.sortedBy { it.offset }
        upCarets[0].selectedText shouldBe "foo"
        upCarets[0].offset shouldBe 4
        upCarets[0].leadSelectionOffset shouldBe 7
        editor.caretModel.primaryCaret shouldBe upCarets[0]
    }

    fun testCopySelectionOnEmptyLineAndNoSuitableTarget() {
        myFixture.configureByText("test.txt", "\n\nfoo")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2
        editor.caretModel.allCarets.sortedBy { it.offset }.map { it.offset } shouldBe listOf(0, 1)

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
        editor.caretModel.allCarets.sortedBy { it.offset }.map { it.offset } shouldBe listOf(0, 1, 2)

        myFixture.configureByText("short.txt", "abcdef\nabc")
        val shortEditor = myFixture.editor
        shortEditor.caretModel.primaryCaret.moveToOffset(4) // 'e'
        HelixKeyHandler.handleKey('C', shortEditor).shouldBeTrue()
        shortEditor.caretModel.caretCount shouldBe 1
        shortEditor.caretModel.primaryCaret.offset shouldBe 4
    }

    fun testCopySelectionAfterWordEndMotionIncludesLastChar() {
        myFixture.configureByText("test.txt", "foo\nbar")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0) // 'f'

        HelixKeyHandler.handleKey('e', editor).shouldBeTrue()
        editor.caretModel.primaryCaret.selectedText shouldBe "foo"
        editor.caretModel.primaryCaret.offset shouldBe 2

        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "foo"
        carets[0].offset shouldBe 2
        carets[1].selectedText shouldBe "bar"
        carets[1].offset shouldBe 6 // 'r'
        carets[1].selectionStart shouldBe 4
        carets[1].selectionEnd shouldBe 7
        editor.caretModel.primaryCaret shouldBe carets[1]

        // Also verify Alt+C upward from bottom inclusive selection
        editor.caretModel.removeCaret(carets[0])
        HelixMotions.copySelectionOnPrevLine(editor, 1)
        val upCarets = editor.caretModel.allCarets.sortedBy { it.offset }
        upCarets.size shouldBe 2
        upCarets[0].selectedText shouldBe "foo"
        upCarets[0].offset shouldBe 2
        upCarets[0].selectionStart shouldBe 0
        upCarets[0].selectionEnd shouldBe 3
    }

    fun testCopyInclusiveSelectionSkipsShorterLineAndHandlesSingleChar() {
        myFixture.configureByText("test.txt", "foo\nba\nbaz")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('e', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets.size shouldBe 2
        carets[0].selectedText shouldBe "foo"
        carets[1].selectedText shouldBe "baz"
        carets[1].offset shouldBe 9

        // 1-char selection via miw on "a\nb"
        myFixture.configureByText("onechar.txt", "a\nb")
        val singleEditor = myFixture.editor
        singleEditor.caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('m', singleEditor).shouldBeTrue()
        HelixKeyHandler.handleKey('i', singleEditor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', singleEditor).shouldBeTrue()
        singleEditor.caretModel.primaryCaret.selectedText shouldBe "a"
        HelixKeyHandler.handleKey('C', singleEditor).shouldBeTrue()

        val singleCarets = singleEditor.caretModel.allCarets.sortedBy { it.offset }
        singleCarets.size shouldBe 2
        singleCarets[0].selectedText shouldBe "a"
        singleCarets[1].selectedText shouldBe "b"
        singleCarets[1].offset shouldBe 3

        // 1-char inclusive selection (head == anchor == 0, selectionEnd == 1)
        singleEditor.caretModel.removeSecondaryCarets()
        val inclusiveCaret = singleEditor.caretModel.primaryCaret
        inclusiveCaret.moveToOffset(0)
        inclusiveCaret.setSelection(null, 0, null, 1)
        HelixKeyHandler.handleKey('C', singleEditor).shouldBeTrue()

        val incCarets = singleEditor.caretModel.allCarets.sortedBy { it.offset }
        incCarets.size shouldBe 2
        incCarets[0].selectedText shouldBe "a"
        incCarets[1].selectedText shouldBe "b"
        incCarets[1].offset shouldBe 2
        incCarets[1].selectionStart shouldBe 2
        incCarets[1].selectionEnd shouldBe 3
    }

    fun testRotateSelectionsPreservesInclusiveSelectionEnd() {
        myFixture.configureByText("test.txt", "foo\nbar")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('e', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('C', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('(', editor).shouldBeTrue()

        val caretsAfterPrev = editor.caretModel.allCarets.sortedBy { it.offset }
        caretsAfterPrev[0].selectedText shouldBe "foo"
        caretsAfterPrev[1].selectedText shouldBe "bar"
        editor.caretModel.primaryCaret shouldBe caretsAfterPrev[0]

        HelixKeyHandler.handleKey(')', editor).shouldBeTrue()
        val caretsAfterNext = editor.caretModel.allCarets.sortedBy { it.offset }
        caretsAfterNext[0].selectedText shouldBe "foo"
        caretsAfterNext[1].selectedText shouldBe "bar"
        editor.caretModel.primaryCaret shouldBe caretsAfterNext[1]
    }

    fun testRemovePrimarySelection() {
        val text = "line 0\nline 1\nline 2"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)
        HelixMotions.copySelectionOnNextLine(editor, 1)
        editor.caretModel.caretCount shouldBe 2

        HelixMotions.removePrimarySelection(editor)
        editor.caretModel.caretCount shouldBe 1
    }

    fun testRotateSelectionsForwardAndBackward() {
        val text = "line 0\nline 1\nline 2"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Create 3 carets: line 0, 1, 2
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('C', editor)
        editor.caretModel.caretCount shouldBe 3

        val line0Offset = editor.document.getLineStartOffset(0)
        val line1Offset = editor.document.getLineStartOffset(1)
        val line2Offset = editor.document.getLineStartOffset(2)

        // Currently primary is on line 2 (bottom one)
        editor.caretModel.primaryCaret.offset shouldBe line2Offset

        // Rotate forward: line 2 -> line 0
        HelixKeyHandler.handleKey(')', editor)
        editor.caretModel.primaryCaret.offset shouldBe line0Offset

        // Rotate forward: line 0 -> line 1
        HelixKeyHandler.handleKey(')', editor)
        editor.caretModel.primaryCaret.offset shouldBe line1Offset

        // Rotate backward: line 1 -> line 0
        HelixKeyHandler.handleKey('(', editor)
        editor.caretModel.primaryCaret.offset shouldBe line0Offset

        // Rotate backward: line 0 -> line 2
        HelixKeyHandler.handleKey('(', editor)
        editor.caretModel.primaryCaret.offset shouldBe line2Offset
    }

    fun testSplitSelectionOnNewlines() {
        val text = "hello\nworld\nagain"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        // Select all
        HelixMotions.selectAll(editor)
        editor.caretModel.primaryCaret.selectedText shouldBe text

        HelixMotions.splitSelectionOnNewlines(editor)
        editor.caretModel.caretCount shouldBe 3

        val carets = editor.caretModel.allCarets.sortedBy { it.offset }
        carets[0].selectedText shouldBe "hello"
        carets[1].selectedText shouldBe "world"
        carets[2].selectedText shouldBe "again"
    }

    fun testFlipSelection() {
        val text = "hello world"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(5)
        caret.setSelection(0, 5) // anchor 0, cursor 5

        caret.leadSelectionOffset shouldBe 0
        caret.offset shouldBe 5

        HelixMotions.flipSelection(editor)
        caret.leadSelectionOffset shouldBe 5
        caret.offset shouldBe 0

        HelixMotions.flipSelection(editor)
        caret.leadSelectionOffset shouldBe 0
        caret.offset shouldBe 5
    }

    fun testTextObjectTestMethod() {
        val text = "@Test\nfun testExample() {\n    val a = 1\n    val b = 2\n}\n"
        myFixture.configureByText("ExampleTest.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Put caret inside the test body on "val a"
        caret.moveToOffset(text.indexOf("val a"))

        // miT (inside test method)
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('i', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('T', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "\n    val a = 1\n    val b = 2\n"

        // Clear selection
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("val a"))

        // maT (around test method)
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('T', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe text.trimEnd()
    }

    fun testTextObjectXmlElement() {
        val text = "<div class=\"container\">\n  <p>Hello World</p>\n</div>"
        myFixture.configureByText("index.html", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Caret on "Hello"
        caret.moveToOffset(text.indexOf("Hello"))

        // mix on inner <p>
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('i', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('x', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "Hello World"

        // max on inner <p>
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("Hello"))
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('x', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "<p>Hello World</p>"

        // Caret outside <p>, inside <div>
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("  <p>"))
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('x', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe text
    }

    fun testTextObjectVcsChange() {
        val text = "diff --git a/foo.txt b/foo.txt\n" +
            "@@ -1,3 +1,4 @@\n" +
            " line 1\n" +
            "+added line\n" +
            " line 2\n"
        myFixture.configureByText("patch.diff", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(text.indexOf("added line"))

        // mig (inside change hunk)
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('i', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe " line 1\n+added line\n line 2\n"

        // mag (around change hunk)
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("added line"))
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "@@ -1,3 +1,4 @@\n line 1\n+added line\n line 2\n"
    }

    fun testAstSiblingAndChildSelection() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Put caret on parameter b
        caret.moveToOffset(text.indexOf("b: String"))

        // selectPrevSibling -> should select parameter a
        HelixActions.selectPrevSibling(editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "a: Int"

        // Put caret back on parameter b
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("b: String"))

        // selectAllSiblings -> should select all parameters: a, b, c
        HelixActions.selectAllSiblings(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
        val selections = editor.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText }
        selections shouldBe listOf("a: Int", "b: String", "c: Boolean")

        // Select the parameter list and test selectAllChildren
        val paramListStart = text.indexOf('(')
        val paramListEnd = text.indexOf(')') + 1
        editor.caretModel.removeSecondaryCarets()
        val activeCaret = editor.caretModel.primaryCaret
        activeCaret.setSelection(paramListStart, paramListEnd)

        HelixActions.selectAllChildren(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
        val childSelections = editor.caretModel.allCarets.sortedBy { it.selectionStart }.map { it.selectedText }
        childSelections shouldBe listOf("a: Int", "b: String", "c: Boolean")
    }

    fun testAstSelectionViaEventDispatcher() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val dispatcher = HelixEventDispatcher()

        // Test Alt-P on "b: String"
        caret.moveToOffset(text.indexOf("b: String"))
        val altP = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_P,
            'p',
        )
        dispatcher.dispatch(altP).shouldBeTrue()
        caret.selectedText shouldBe "a: Int"

        // Test Alt-Left on "b: String"
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("b: String"))
        val altLeft = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_LEFT,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(altLeft).shouldBeTrue()
        caret.selectedText shouldBe "a: Int"

        // Test Alt-A (select all siblings)
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("b: String"))
        val altA = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_A,
            'a',
        )
        dispatcher.dispatch(altA).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3

        // Test Alt-Shift-I (select all children)
        val paramListStart = text.indexOf('(')
        val paramListEnd = text.indexOf(')') + 1
        editor.caretModel.removeSecondaryCarets()
        val activeCaret = editor.caretModel.primaryCaret
        activeCaret.setSelection(paramListStart, paramListEnd)

        val altShiftI = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_I,
            'I',
        )
        dispatcher.dispatch(altShiftI).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3

        // Test Alt-N on "b: String"
        editor.caretModel.removeSecondaryCarets()
        val curCaret = editor.caretModel.primaryCaret
        curCaret.removeSelection()
        curCaret.moveToOffset(text.indexOf("b: String"))
        val altN = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_N,
            'n',
        )
        dispatcher.dispatch(altN).shouldBeTrue()
        editor.caretModel.primaryCaret.selectedText shouldBe "c: Boolean"

        // Test Alt-Right on "a: Int"
        val nextCaret = editor.caretModel.primaryCaret
        nextCaret.removeSelection()
        nextCaret.moveToOffset(text.indexOf("a: Int"))
        val altRight = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_RIGHT,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(altRight).shouldBeTrue()
        editor.caretModel.primaryCaret.selectedText shouldBe "b: String"

        // Test Alt-B (move parent node start)
        val bCaret = editor.caretModel.primaryCaret
        bCaret.removeSelection()
        bCaret.moveToOffset(text.indexOf("b: String"))
        val altB = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_B,
            'b',
        )
        dispatcher.dispatch(altB).shouldBeTrue()
        editor.caretModel.primaryCaret.offset shouldBe text.indexOf('(')

        // Test Alt-E (move parent node end)
        val eCaret = editor.caretModel.primaryCaret
        eCaret.moveToOffset(text.indexOf("b: String"))
        val altE = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_E,
            'e',
        )
        dispatcher.dispatch(altE).shouldBeTrue()
        editor.caretModel.primaryCaret.offset shouldBe text.indexOf(')')
    }

    fun testAstExpandShrinkViaEventDispatcher() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val dispatcher = HelixEventDispatcher()

        // Test Alt-O (expand selection)
        val caret = editor.caretModel.primaryCaret
        caret.removeSelection()
        caret.moveToOffset(text.indexOf("process"))
        val altO = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_O,
            'o',
        )
        dispatcher.dispatch(altO).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()

        // Test Alt-I (shrink selection)
        val altI = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_I,
            'i',
        )
        dispatcher.dispatch(altI).shouldBeTrue()

        // Test Alt-Shift-Down (select all children)
        val paramListStart = text.indexOf('(')
        val paramListEnd = text.indexOf(')') + 1
        caret.setSelection(paramListStart, paramListEnd)
        val altShiftDown = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_DOWN,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(altShiftDown).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3
    }

    fun testAltShortcutsViaEventDispatcher() {
        val text = "alpha\nbeta\ngamma"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val dispatcher = HelixEventDispatcher()

        // 1. Alt-S: split selection on newlines
        HelixMotions.selectAll(editor)
        val altS = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_S,
            's',
        )
        dispatcher.dispatch(altS).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 3

        // 2. Alt-,: remove primary selection
        val altComma = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_COMMA,
            ',',
        )
        dispatcher.dispatch(altComma).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        // 3. Alt-Shift-C: copy selection on prev line
        editor.caretModel.removeSecondaryCarets()
        editor.caretModel.primaryCaret.moveToOffset(text.indexOf("beta"))
        val altShiftC = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK or java.awt.event.InputEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_C,
            'C',
        )
        dispatcher.dispatch(altShiftC).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        // 4. Alt-;: flip selection
        editor.caretModel.removeSecondaryCarets()
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(5)
        caret.setSelection(0, 5)
        val altSemicolon = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            java.awt.event.InputEvent.ALT_DOWN_MASK,
            KeyEvent.VK_SEMICOLON,
            ';',
        )
        dispatcher.dispatch(altSemicolon).shouldBeTrue()
        caret.offset shouldBe 0
        caret.leadSelectionOffset shouldBe 5
    }

    fun testAstNextSiblingSelection() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(text.indexOf("a: Int"))
        HelixActions.selectNextSibling(editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "b: String"

        HelixActions.selectNextSibling(editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "c: Boolean"
    }

    fun testAstParentNodeMotionsNormalMode() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Put caret on b: String
        caret.moveToOffset(text.indexOf("b: String"))

        // Move to start of parameter list '('
        HelixActions.moveParentNodeStart(editor).shouldBeTrue()
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe text.indexOf('(')

        // Move again -> climb to start of function 'fun' (offset 0)
        HelixActions.moveParentNodeStart(editor).shouldBeTrue()
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 0

        // Move back to b: String
        caret.moveToOffset(text.indexOf("b: String"))

        // Move to end of parameter list ')'
        HelixActions.moveParentNodeEnd(editor).shouldBeTrue()
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe text.indexOf(')')

        // Move again -> climb to end of function '}'
        HelixActions.moveParentNodeEnd(editor).shouldBeTrue()
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe text.indexOf('}')
    }

    fun testAstParentNodeMotionsSelectMode() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        val bOffset = text.indexOf("b: String")
        caret.moveToOffset(bOffset)
        caret.setSelection(bOffset, bOffset + "b: String".length)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.SELECT)

        // Extend to start of parameter list
        HelixActions.moveParentNodeStart(editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectionStart shouldBe text.indexOf('(')
        caret.offset shouldBe text.indexOf('(')

        // Reset caret selection and extend to end of parameter list
        caret.setSelection(bOffset, bOffset + "b: String".length)
        HelixActions.moveParentNodeEnd(editor).shouldBeTrue()
        caret.hasSelection().shouldBeTrue()
        caret.selectionEnd shouldBe text.indexOf(')') + 1
        caret.offset shouldBe text.indexOf(')') + 1
    }

    fun testAstCommandsExecution() {
        val text = "fun process(a: Int, b: String, c: Boolean) {}\n"
        myFixture.configureByText("test.kt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(text.indexOf("a: Int"))
        HelixCommands.execute("select_next_sibling", editor)
        caret.selectedText shouldBe "b: String"

        HelixCommands.execute("move_parent_node_start", editor)
        caret.offset shouldBe text.indexOf('(')

        caret.moveToOffset(text.indexOf("b: String"))
        HelixCommands.execute("move_parent_node_end", editor)
        caret.offset shouldBe text.indexOf(')')
    }

    fun testStandardHelixEscapePreservesSelectionsAndCarets() {
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        HelixSettings.instance.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD

        // x selects the line in NORMAL mode; Esc preserves the selection
        caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('x', editor)
        caretModel.primaryCaret.selectedText shouldBe "alpha beta gamma\n"
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.primaryCaret.selectedText shouldBe "alpha beta gamma\n"

        // Multi-caret selections stay intact on Esc under HELIX_STANDARD
        caretModel.primaryCaret.setSelection(0, 5)
        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
        secondary.shouldNotBeNull()
        secondary.setSelection(6, 10)

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.primaryCaret.selectedText shouldBe "alpha"
        secondary.selectedText shouldBe "beta"

        // Explicit ';' and ',' still collapse and drop secondary carets
        HelixKeyHandler.handleKey(';', editor)
        caretModel.primaryCaret.hasSelection().shouldBeFalse()
        secondary.hasSelection().shouldBeFalse()
        HelixKeyHandler.handleKey(',', editor)
        caretModel.caretCount shouldBe 1
    }

    fun testCollapseAndKeepPrimaryEscapeMode() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(0)
        primary.setSelection(0, 5)
        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
        secondary.shouldNotBeNull()
        secondary.setSelection(6, 10)

        // Single Escape in NORMAL mode collapses selections AND drops secondary carets
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.hasSelection().shouldBeFalse()
        caretModel.primaryCaret.offset shouldBe 0
    }

    fun testTomlEscKeymapBindingOverridesUiSetting() {
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val tempToml = java.io.File.createTempFile("helix-esc-", ".toml")
        tempToml.writeText(
            """
            [keys.normal]
            esc = ["collapse_selection", "keep_primary_selection"]

            [keys.select]
            esc = ["normal_mode", "collapse_selection"]
            """.trimIndent(),
        )

        try {
            jp.titze.intellij.helix.config.HelixConfigLoader.loadConfig(tempToml)

            // UI setting is still HELIX_STANDARD, yet TOML [keys.normal] esc overrides it
            HelixSettings.instance.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD
            val primary = caretModel.primaryCaret
            primary.moveToOffset(0)
            primary.setSelection(0, 5)
            val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
            secondary.shouldNotBeNull()
            secondary.setSelection(6, 10)

            HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
            caretModel.caretCount shouldBe 1
            caretModel.primaryCaret.hasSelection().shouldBeFalse()

            // TOML [keys.select] esc overrides SELECT -> NORMAL behavior independently
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('w', editor)
            HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT
            caretModel.primaryCaret.hasSelection().shouldBeTrue()

            HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
            HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL
            caretModel.primaryCaret.hasSelection().shouldBeFalse()
        } finally {
            tempToml.delete()
            HelixKeymapManager.resetToDefaults()
        }
    }

    fun testProgressiveEscapeMultiCaretWithSelection() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(0)
        primary.setSelection(0, 5) // select "alpha"

        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
        secondary.shouldNotBeNull()
        secondary.setSelection(6, 10) // select "beta"

        caretModel.caretCount shouldBe 2
        primary.hasSelection().shouldBeTrue()
        secondary.hasSelection().shouldBeTrue()

        // 1st Escape: collapses selections, carets remain
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        primary.hasSelection().shouldBeFalse()
        secondary.hasSelection().shouldBeFalse()

        // 2nd Escape: removes secondary caret, keeping only primary
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.offset shouldBe 0
    }

    fun testProgressiveEscapeMultiCaretWithoutSelection() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val primary = caretModel.primaryCaret
        primary.moveToOffset(0)

        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
        secondary.shouldNotBeNull()

        caretModel.caretCount shouldBe 2
        primary.hasSelection().shouldBeFalse()
        secondary.hasSelection().shouldBeFalse()

        // 1st Escape: already collapsed, immediately removes secondary caret
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.offset shouldBe 0
    }

    fun testEventDispatcherEscapeInNormalMode() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        myFixture.configureByText("test.txt", "alpha beta gamma\n")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val primary = caretModel.primaryCaret
        primary.moveToOffset(0)
        primary.setSelection(0, 5)
        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(6), false)
        secondary.shouldNotBeNull()
        secondary.setSelection(6, 10)

        val dispatcher = HelixEventDispatcher()
        val escEvent1 = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent1).shouldBeTrue()
        escEvent1.isConsumed.shouldBeTrue()
        caretModel.caretCount shouldBe 2
        primary.hasSelection().shouldBeFalse()
        secondary.hasSelection().shouldBeFalse()

        val escEvent2 = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent2).shouldBeTrue()
        escEvent2.isConsumed.shouldBeTrue()
        caretModel.caretCount shouldBe 1
    }

    fun testEscapeInsideReadActionDoesNotFail() {
        HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
        myFixture.configureByText("test.txt", "alpha beta\n")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)
        caret.setSelection(0, 5)

        val handled = HelixReadAction.compute {
            HelixEscapeHandler.handleEscape(editor)
        }
        handled.shouldBeTrue()
        caret.hasSelection().shouldBeFalse()
    }

    fun testAddSelectionNextFromWord() {
        val text = "val foo = 1\nval foo = 2\nval foo = 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(4) // On first "foo"

        // 1st press: selects "foo" at caret
        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "foo"

        // 2nd press: adds 2nd caret at line 2 "foo"
        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("foo", "foo")

        // 3rd press: adds 3rd caret at line 3 "foo"
        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 3
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("foo", "foo", "foo")

        // 4th press: all occurrences already selected, returns false
        HelixActions.addSelectionNext(editor).shouldBeFalse()
        caretModel.caretCount shouldBe 3
    }

    fun testAddSelectionNextWordBoundaryDistinction() {
        val text = "item = 1\nitemCount = 2\nitem = 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0) // On "item"

        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "item"

        // Next selection should match "item" on line 3, skipping "itemCount" on line 2
        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets[0].selectionStart shouldBe 0
        caretModel.allCarets[1].selectionStart shouldBe text.lastIndexOf("item")
    }

    fun testAddSelectionPrev() {
        val text = "val bar = 1\nval bar = 2\nval bar = 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val lastBarOffset = text.lastIndexOf("bar")
        caretModel.primaryCaret.moveToOffset(lastBarOffset)

        // 1st press: selects "bar" on line 3
        HelixActions.addSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "bar"

        // 2nd press: adds caret at line 2 "bar"
        HelixActions.addSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("bar", "bar")

        // 3rd press: adds caret at line 1 "bar"
        HelixActions.addSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 3
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("bar", "bar", "bar")
    }

    fun testSelectAllOccurrences() {
        val text = "alpha beta alpha gamma alpha\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0) // On first "alpha"

        HelixActions.selectAllOccurrences(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 3
        caretModel.allCarets.forEach {
            it.selectedText shouldBe "alpha"
        }
    }

    fun testMultiCaretPaletteAndRegistryDispatch() {
        val text = "target target target\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        caretModel.primaryCaret.moveToOffset(0)

        // Test command registry execution
        HelixCommandRegistry.execute("add_selection_next", editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "target"

        // Test palette execution via :select-next
        HelixCommands.execute("select-next", editor)
        caretModel.caretCount shouldBe 2

        // Test registry & palette execution for skip_selection_next / skip_selection_prev
        HelixCommandRegistry.execute("skip_selection_next", editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart } shouldBe listOf(0, 14)

        HelixCommands.execute("skip-prev", editor)
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart } shouldBe listOf(0, 7)

        // Test IntelliJ action wrapper delegates to HelixActions.addSelectionNext
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(0)
        myFixture.testAction(jp.titze.intellij.helix.editor.HelixSelectNextOccurrenceAction())
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "target"
        myFixture.testAction(jp.titze.intellij.helix.editor.HelixSelectNextOccurrenceAction())
        caretModel.caretCount shouldBe 2

        // Test palette execution via :select-all-occurrences
        HelixCommands.execute("select-all-occurrences", editor)
        caretModel.caretCount shouldBe 3
    }

    fun testAddSelectionSmartCaseAndExactCase() {
        val text = "foo Foo FOO foo\nfooBar foobar FOOBAR"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        // With smart-case enabled (default), lowercase "foo" matches "Foo", "FOO", and "foo"
        HelixSettings.instance.searchSmartCase = true
        caretModel.primaryCaret.moveToOffset(0)

        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.primaryCaret.selectedText shouldBe "foo"

        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.primaryCaret.selectedText shouldBe "Foo"

        // Even after "Foo" becomes primary, query remains lowercase "foo" and matches "FOO" & "foo"
        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.primaryCaret.selectedText shouldBe "FOO"

        HelixActions.addSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 4
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("foo", "Foo", "FOO", "foo")

        // Mixed-case "fooBar" stays case-sensitive even when smart-case is enabled
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        val fooBarOffset = text.indexOf("fooBar")
        caretModel.primaryCaret.moveToOffset(fooBarOffset)
        HelixActions.selectAllOccurrences(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectedText shouldBe "fooBar"

        // When smart-case is disabled via session override, lowercase "foo" matches exact case only
        HelixEffectiveSettings.setSessionOption("search.smart-case", false)
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(0)
        HelixActions.selectAllOccurrences(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectedText } shouldBe listOf("foo", "foo")
    }

    fun testSkipSelectionNextAndPrevMultiCaret() {
        val text = "one alpha two alpha three alpha four alpha"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val offsets = Regex("alpha").findAll(text).map { it.range.first }.toList()
        offsets.size shouldBe 4

        caretModel.primaryCaret.moveToOffset(offsets[0])
        HelixActions.addSelectionNext(editor).shouldBeTrue() // selects #1
        HelixActions.addSelectionNext(editor).shouldBeTrue() // adds #2 as primary
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[1])

        // Skip #2 -> drops #2 and selects #3 as primary
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[2])
        caretModel.primaryCaret.selectionStart shouldBe offsets[2]

        // Skip #3 -> drops #3 and selects #4 as primary
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[3])
        caretModel.primaryCaret.selectionStart shouldBe offsets[3]

        // Skip #4 wraps forward around #1 to #2
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[1])
        caretModel.primaryCaret.selectionStart shouldBe offsets[1]

        // Skip backward from #2 wraps around #1 to #4
        HelixActions.skipSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[3])
        caretModel.primaryCaret.selectionStart shouldBe offsets[3]

        // Skip backward from #4 selects #3
        HelixActions.skipSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(offsets[0], offsets[2])
        caretModel.primaryCaret.selectionStart shouldBe offsets[2]
    }

    fun testSkipSelectionSingleCaretAndExhaustedFallback() {
        val text = "item one item two item"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val offsets = Regex("item").findAll(text).map { it.range.first }.toList()

        // No selection yet: skipSelectionNext selects word under cursor first
        caretModel.primaryCaret.moveToOffset(0)
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectionStart shouldBe offsets[0]

        // Single-caret with selection: advances selection without adding a second caret
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectionStart shouldBe offsets[1]

        // Single-caret skip backward returns to first occurrence
        HelixActions.skipSelectionPrev(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.selectionStart shouldBe offsets[0]

        // When all occurrences are already selected (caretCount > 1), skip drops current primary
        HelixActions.selectAllOccurrences(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 3
        val droppedStart = caretModel.primaryCaret.selectionStart
        HelixActions.skipSelectionNext(editor).shouldBeTrue()
        caretModel.caretCount shouldBe 2
        caretModel.allCarets.none { it.selectionStart == droppedStart }.shouldBeTrue()

        // Single-caret with unique word has no other match to skip to
        val uniqueText = "uniqueWord"
        myFixture.configureByText("unique.txt", uniqueText)
        val uniqueEditor = myFixture.editor
        uniqueEditor.caretModel.primaryCaret.setSelection(0, uniqueText.length)
        HelixActions.skipSelectionNext(uniqueEditor).shouldBeFalse()
        uniqueEditor.caretModel.caretCount shouldBe 1
    }

    fun testInclusiveSelectionWordEndAndFlipAndSelectMode() {
        val text = "public String toString()"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0) // On 'p'

        // 'e' moves to end of word "public", landing on 'c' (index 5)
        HelixKeyHandler.handleKey('e', editor)
        caret.offset shouldBe 5
        caret.selectedText shouldBe "public"

        // Alt+; flips selection so head is at 'p' (index 0) and anchor is at 'c'
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 0
        caret.selectedText shouldBe "public"

        // 'v' toggles select mode
        HelixActions.toggleSelectMode(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        // 'l' moves right to 'u' (index 1), shrinking selection from head while keeping 'c'
        HelixKeyHandler.handleKey('l', editor)
        caret.offset shouldBe 1
        caret.selectedText shouldBe "ublic"

        // 'l' moves right again to 'b' (index 2)
        HelixKeyHandler.handleKey('l', editor)
        caret.offset shouldBe 2
        caret.selectedText shouldBe "blic"
    }

    fun testInclusiveSelectionSelectModeWordBackward() {
        val text = "public String toString()"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Move to 'c' (index 5) in "public" without selection
        caret.moveToOffset(5)
        HelixMotions.collapseSelection(editor)
        caret.hasSelection().shouldBeFalse()

        // 'v' toggles select mode
        HelixActions.toggleSelectMode(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        // 'b' moves backward to start of "public" ('p', index 0)
        // Inclusive selection must include both 'p' and starting char 'c'
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "public"

        // Alt+; flips selection: head is at 'c' (index 5), anchor is at 'p' (index 0)
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 5
        caret.selectedText shouldBe "public"

        // 'h' moves left to 'i' (index 4), shrinking selection from head while keeping 'p'
        HelixKeyHandler.handleKey('h', editor)
        caret.offset shouldBe 4
        caret.selectedText shouldBe "publi"

        // Exit select mode and collapse
        HelixActions.toggleSelectMode(editor)
        HelixMotions.collapseSelection(editor)

        // Test backward word motion from middle of word "String" on 'r' (index 9)
        caret.moveToOffset(9)
        HelixMotions.collapseSelection(editor)
        HelixActions.toggleSelectMode(editor)

        // 'b' moves backward to 'S' (index 7), selecting "Str" inclusively
        HelixKeyHandler.handleKey('b', editor)
        caret.offset shouldBe 7
        caret.selectedText shouldBe "Str"
    }

    fun testInclusiveSelectionSelectModeBigWordBackward() {
        val text = "foo.bar(\"arg\") baz.qux()"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Move to ')' (index 13) in "foo.bar(\"arg\")" without selection
        caret.moveToOffset(13)
        HelixMotions.collapseSelection(editor)
        caret.hasSelection().shouldBeFalse()

        // 'v' toggles select mode
        HelixActions.toggleSelectMode(editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.SELECT

        // 'B' moves backward to start of WORD ('f', index 0)
        // Inclusive selection must include 'f' through ')'
        HelixKeyHandler.handleKey('B', editor)
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "foo.bar(\"arg\")"
    }

    fun testSelectSemanticOccurrencesIgnoresCommentsStringsAndShadowedVariables() {
        val code = """
            class Example {
                int calc(int id) {
                    // id in comment should stay untouched
                    String label = "id";
                    int other = id + id;
                    return other + id;
                }

                int shadowed(int id) {
                    return id * 2;
                }
            }
        """.trimIndent()
        myFixture.configureByText("Example.java", code)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        HelixSearchActions.lastSearchPattern = "keep_me"

        val declOffset = code.indexOf("int id)") + "int ".length
        val commentOffset = code.indexOf("// id") + "// ".length
        val firstUsageOffset = code.indexOf("id + id")
        val secondUsageOffset = firstUsageOffset + "id + ".length
        val thirdUsageOffset = code.indexOf("return other + id") + "return other + ".length
        val expectedOffsets = listOf(declOffset, firstUsageOffset, secondUsageOffset, thirdUsageOffset)

        try {
            // Start from second usage site inside calc()
            caretModel.primaryCaret.moveToOffset(secondUsageOffset + 1)
            HelixActions.selectSemanticOccurrences(editor).shouldBeTrue()

            caretModel.caretCount shouldBe 4
            caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe expectedOffsets
            caretModel.allCarets.all { it.selectedText == "id" }.shouldBeTrue()
            // Primary caret stays at starting occurrence so ',' collapses back to it
            caretModel.primaryCaret.selectionStart shouldBe secondUsageOffset
            // Semantic occurrence selection must not overwrite the '/' search register
            HelixRegisterManager.get('/')?.text shouldBe "keep_me"
            // Comment and shadowed variable must not be selected
            caretModel.allCarets.none { it.selectionStart == commentOffset }.shouldBeTrue()

            // Pressing ',' keeps the starting occurrence
            HelixMotions.keepOnlyPrimaryCaret(editor)
            caretModel.caretCount shouldBe 1
            caretModel.primaryCaret.selectionStart shouldBe secondUsageOffset

            // Re-select from declaration and perform live multi-caret edit via 'c' + typing
            HelixActions.selectSemanticOccurrences(editor).shouldBeTrue()
            caretModel.caretCount shouldBe 4
            HelixActions.deleteSelection(editor, enterInsert = true)
            myFixture.type("itemId")
            val updated = editor.document.text
            updated.contains("// id in comment should stay untouched").shouldBeTrue()
            updated.contains("""String label = "id";""").shouldBeTrue()
            updated.contains("int shadowed(int id) {\n        return id * 2;\n    }").shouldBeTrue()
            updated.contains("int calc(int itemId)").shouldBeTrue()
            updated.contains("int other = itemId + itemId;").shouldBeTrue()
            updated.contains("return other + itemId;").shouldBeTrue()
        } finally {
            HelixSearchActions.lastSearchPattern = null
        }
    }

    fun testSelectSemanticOccurrencesFunctionAndClassScopes() {
        val code = """
            class Counter {
                int count = 0;

                void inc() {
                    count++;
                    count += 2;
                }

                void dec() {
                    count--;
                }
            }

            class Consumer {
                void touch(Counter c) {
                    c.count = 10;
                }
            }
        """.trimIndent()
        myFixture.configureByText("Counter.java", code)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val fieldDeclOffset = code.indexOf("int count") + "int ".length
        val incUsage1 = code.indexOf("count++;")
        val incUsage2 = code.indexOf("count += 2;")
        val decUsage = code.indexOf("count--;")
        val externalUsage = code.indexOf("c.count = 10;") + "c.".length

        // FILE scope from inside inc() selects all 5 occurrences across both classes
        caretModel.primaryCaret.moveToOffset(incUsage2 + 2)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.FILE,
        ).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(
            fieldDeclOffset,
            incUsage1,
            incUsage2,
            decUsage,
            externalUsage,
        )

        // CLASS scope from inside inc() excludes Consumer's external reference
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(incUsage2 + 2)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.CLASS,
        ).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(
            fieldDeclOffset,
            incUsage1,
            incUsage2,
            decUsage,
        )

        // FUNCTION scope from inside inc() selects only inc()'s usages
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(incUsage1 + 1)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.FUNCTION,
        ).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(incUsage1, incUsage2)
        caretModel.primaryCaret.selectionStart shouldBe incUsage1

        // FUNCTION scope outside any method fails cleanly without widening to FILE
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(fieldDeclOffset)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.FUNCTION,
        ).shouldBeFalse()
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.offset shouldBe fieldDeclOffset
    }

    fun testSelectSemanticOccurrencesClassFailEdgeCasesAndCommandRegistry() {
        val code = """
            // plain comment words
            class Box {
                int value = 1;
                int get() { return value; }
            }
        """.trimIndent()
        myFixture.configureByText("Box.java", code)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        // Comment word has no semantic target
        caretModel.primaryCaret.moveToOffset(code.indexOf("comment"))
        HelixActions.selectSemanticOccurrences(editor).shouldBeFalse()
        caretModel.caretCount shouldBe 1

        // Outside class, CLASS scope fails cleanly
        caretModel.primaryCaret.moveToOffset(0)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.CLASS,
        ).shouldBeFalse()

        // Existing selection with forward caret at selectionEnd still resolves target
        val valDecl = code.indexOf("int value") + "int ".length
        val valUse = code.indexOf("return value") + "return ".length
        caretModel.primaryCaret.setSelection(valUse, valUse + "value".length)
        caretModel.primaryCaret.moveToOffset(valUse + "value".length)
        HelixCommandRegistry.execute("select_semantic_occurrences", editor).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(valDecl, valUse)

        // Registered scoped commands execute via HelixCommandRegistry
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(valUse + 1)
        HelixCommandRegistry.execute("select_semantic_occurrences_in_function", editor).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(valUse)

        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(valUse + 1)
        HelixCommandRegistry.execute("select_semantic_occurrences_in_class", editor).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(valDecl, valUse)

        // Cross-file symbol declared in another file selects all call sites in current file
        myFixture.addFileToProject(
            "Helper.java",
            """
                class Helper {
                    static int pick(int a, int b) {
                        return a;
                    }
                }
            """.trimIndent(),
        )
        val extCode = """
            class Calls {
                int sum(int a, int b, int c) {
                    int first = Helper.pick(a, b);
                    return Helper.pick(first, c);
                }
            }
        """.trimIndent()
        myFixture.configureByText("Calls.java", extCode)
        val extEditor = myFixture.editor
        val pick1 = extCode.indexOf("Helper.pick(a") + "Helper.".length
        val pick2 = extCode.indexOf("Helper.pick(first") + "Helper.".length
        extEditor.caretModel.primaryCaret.moveToOffset(pick1 + 1)
        HelixActions.selectSemanticOccurrences(extEditor).shouldBeTrue()
        extEditor.caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(pick1, pick2)

        // Semantic commands remain unbound by default in Normal and Select modes
        val semanticCommandNames = setOf(
            "select_semantic_occurrences",
            "select_semantic_occurrences_in_function",
            "select_semantic_occurrences_in_class",
        )
        listOf(HelixMode.NORMAL, HelixMode.SELECT).forEach { mode ->
            val boundCommands = jp.titze.intellij.helix.keymap.HelixKeymapExtractor
                .extractRows(mode)
                .map { it.command }
            boundCommands.none { it in semanticCommandNames }.shouldBeTrue()
        }
    }

    fun testSelectSemanticOccurrencesInKotlinFile() {
        val code = """
            class Box(var count: Int) {
                fun inc(step: Int) {
                    // count in comment
                    val text = "count"
                    count += step
                    count++
                }
                fun reset() {
                    val count = 0
                }
            }
        """.trimIndent()
        myFixture.configureByText("Box.kt", code)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val propDecl = code.indexOf("var count") + "var ".length
        val use1 = code.indexOf("count += step")
        val use2 = code.indexOf("count++")

        caretModel.primaryCaret.moveToOffset(use1 + 2)
        HelixActions.selectSemanticOccurrences(editor).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(propDecl, use1, use2)
        caretModel.primaryCaret.selectionStart shouldBe use1

        // FUNCTION scope selects only inc()'s count usages, excluding declaration
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(use2 + 1)
        HelixActions.selectSemanticOccurrences(
            editor,
            jp.titze.intellij.helix.action.SemanticOccurrenceScope.FUNCTION,
        ).shouldBeTrue()
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(use1, use2)
        caretModel.primaryCaret.selectionStart shouldBe use2
    }

    fun testPrimaryVsSecondaryCaretVisualDistinctionAndRotationHighlight() {
        val text = "foo bar foo baz foo"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val state = HelixStateManager.getOrCreate(editor)

        // Single caret has normal weight and no multi-caret highlight
        HelixPrimarySelectionHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caretModel.primaryCaret.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.NORMAL

        // Select entire line and split on regex "foo" -> 3 selections on the same line
        caretModel.primaryCaret.setSelection(0, text.length)
        HelixActions.selectRegex(editor, "foo").shouldBeTrue()
        caretModel.caretCount shouldBe 3

        val sortedCarets = caretModel.allCarets.sortedBy { it.selectionStart }
        val selectionStarts = sortedCarets.map { it.selectionStart }
        val primary = caretModel.primaryCaret
        val secondaries = sortedCarets.filter { it != primary }
        secondaries.size shouldBe 2

        primary.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.HEAVY
        for (secondary in secondaries) {
            secondary.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.THIN
            secondary.visualAttributes.color shouldNotBe primary.visualAttributes.color
        }

        val initialHl = HelixPrimarySelectionHighlighter.getActiveHighlighter(editor)
        initialHl.shouldNotBeNull()
        initialHl.startOffset shouldBe primary.selectionStart
        initialHl.endOffset shouldBe primary.selectionEnd

        // Rotate backward/forward with ( and ) across same-line hits
        HelixKeyHandler.handleKey('(', editor).shouldBeTrue()
        val afterPrevPrimary = caretModel.primaryCaret
        afterPrevPrimary.selectionStart shouldBe selectionStarts[1]
        val prevHl = HelixPrimarySelectionHighlighter.getActiveHighlighter(editor)
        prevHl.shouldNotBeNull()
        prevHl.startOffset shouldBe afterPrevPrimary.selectionStart
        prevHl.endOffset shouldBe afterPrevPrimary.selectionEnd

        HelixKeyHandler.handleKey(')', editor).shouldBeTrue()
        val afterNextPrimary = caretModel.primaryCaret
        afterNextPrimary.selectionStart shouldBe selectionStarts[2]
        val nextHl = HelixPrimarySelectionHighlighter.getActiveHighlighter(editor)
        nextHl.shouldNotBeNull()
        nextHl.startOffset shouldBe afterNextPrimary.selectionStart
        nextHl.endOffset shouldBe afterNextPrimary.selectionEnd

        // Even with cursorTint disabled, primary and secondary carets remain visually distinct
        HelixEffectiveSettings.setSessionOverride("cursor-tint", false)
        HelixStateManager.updateCursor(editor, state.mode)
        val untintedSorted = caretModel.allCarets.sortedBy { it.selectionStart }
        val untintedPrimary = caretModel.primaryCaret
        untintedSorted.first { it != untintedPrimary }.visualAttributes.color shouldNotBe
            untintedPrimary.visualAttributes.color

        // Keeping only primary removes the multi-caret highlight and restores NORMAL weight
        HelixKeyHandler.handleKey(',', editor).shouldBeTrue()
        caretModel.caretCount shouldBe 1
        HelixPrimarySelectionHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caretModel.primaryCaret.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.NORMAL
    }

    fun testCollapsedMultiCaretPrimaryHighlightAndDeactivateCleanup() {
        val text = "foo bar foo baz foo"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        HelixStateManager.getOrCreate(editor)

        caretModel.primaryCaret.moveToOffset(0)
        caretModel.addCaret(editor.offsetToVisualPosition(8), false).shouldNotBeNull()
        caretModel.addCaret(editor.offsetToVisualPosition(16), true).shouldNotBeNull()
        caretModel.caretCount shouldBe 3

        val hl = HelixPrimarySelectionHighlighter.getActiveHighlighter(editor)
        hl.shouldNotBeNull()
        hl.startOffset shouldBe 16
        hl.endOffset shouldBe 17

        // Removing primary caret promotes next caret and updates highlight & attributes
        HelixMotions.removePrimarySelection(editor)
        caretModel.caretCount shouldBe 2
        val promoted = caretModel.primaryCaret
        promoted.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.HEAVY
        val updatedHl = HelixPrimarySelectionHighlighter.getActiveHighlighter(editor)
        updatedHl.shouldNotBeNull()
        updatedHl.startOffset shouldBe promoted.offset

        // Deactivating Helix clears the highlight
        HelixEditorEligibility.deactivate(editor)
        HelixPrimarySelectionHighlighter.hasActiveHighlight(editor).shouldBeFalse()
    }

    fun testExclusiveBlockCursorOverlayOnWordMotionAndToggle() {
        myFixture.configureByText("test.txt", "This is some example text")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        HelixStateManager.getOrCreate(editor)
        caret.moveToOffset(0)

        // Move with 'w' until "example " is selected
        repeat(4) { HelixMotions.moveNextWordStart(editor) }
        caret.selectedText shouldBe "example "
        // Logical caret offset stays at selectionEnd (exclusive)
        caret.offset shouldBe caret.selectionEnd
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        HelixExclusiveBlockCursorHighlighter.isCursorVisible(editor).shouldBeTrue()
        HelixExclusiveBlockCursorHighlighter.getActiveBlockOffsets(editor) shouldBe listOf(caret.selectionEnd - 1)
        editor.document.charsSequence[caret.selectionEnd - 1] shouldBe ' '

        // Turning off the setting immediately restores native block cursor
        HelixSettings.instance.alignBlockCursorOnSelection = false
        HelixEditorEligibility.refreshAllEditors()
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BLOCK

        // Re-enabling restores the overlay
        HelixSettings.instance.alignBlockCursorOnSelection = true
        HelixEditorEligibility.refreshAllEditors()
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN

        // Collapsing selection (';') clears overlay and restores native block cursor
        HelixMotions.collapseSelection(editor)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BLOCK
    }

    fun testExclusiveBlockCursorOverlaySkipsInclusiveBackwardInsertAndBarShapes() {
        myFixture.configureByText("test.txt", "This is some example text")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)
        caret.moveToOffset(0)

        // Inclusive 'e' places caret at selectionEnd - 1 already -> no overlay needed
        HelixMotions.moveWordEnd(editor)
        caret.offset shouldBe caret.selectionEnd - 1
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BLOCK

        // Backward 'b' selection -> no overlay needed
        HelixMotions.moveNextWordStart(editor)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        HelixMotions.movePrevWordStart(editor)
        caret.offset shouldBe caret.selectionStart
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK

        // Insert mode clears overlay
        HelixMotions.moveNextWordStart(editor)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        state.setMode(HelixMode.INSERT)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BAR

        // Non-block cursor shape in Normal mode does not activate overlay
        state.setMode(HelixMode.NORMAL)
        HelixEffectiveSettings.setSessionOverride("cursor-shape.normal", HelixCursorShape.BAR)
        HelixStateManager.updateCursor(editor, state.mode)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BAR
    }

    fun testExclusiveBlockCursorOverlayMultiCaretAndDeactivate() {
        myFixture.configureByText("test.txt", "alpha beta gamma\nalpha beta gamma")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        HelixStateManager.getOrCreate(editor)

        val primary = caretModel.primaryCaret
        primary.moveToOffset(6)
        primary.setSelection(0, 6) // "alpha " exclusive forward

        val secondary = caretModel.addCaret(editor.offsetToVisualPosition(17), false)
        secondary.shouldNotBeNull()
        secondary.moveToOffset(17)
        secondary.removeSelection() // collapsed caret

        HelixStateManager.updateCursor(editor, HelixMode.NORMAL)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        HelixExclusiveBlockCursorHighlighter.getActiveBlockOffsets(editor) shouldBe listOf(5)
        primary.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN
        primary.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.HEAVY
        secondary.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BLOCK
        secondary.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK
        secondary.visualAttributes.weight shouldBe CaretVisualAttributes.Weight.THIN

        HelixEditorEligibility.deactivate(editor)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
    }

    fun testExclusiveBlockCursorOverlaySupportsUnderlineInSelectMode() {
        myFixture.configureByText("test.txt", "this is what ?")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)
        caret.moveToOffset(0)

        HelixEffectiveSettings.setSessionOverride("cursor-shape.select", HelixCursorShape.UNDERLINE)
        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.SELECT
        HelixMotions.moveNextWordStart(editor)

        caret.selectedText shouldBe "this "
        caret.offset shouldBe caret.selectionEnd
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeTrue()
        HelixExclusiveBlockCursorHighlighter.isCursorVisible(editor).shouldBeTrue()
        HelixExclusiveBlockCursorHighlighter.getActiveBlockOffsets(editor) shouldBe listOf(caret.selectionEnd - 1)
        editor.document.charsSequence[caret.selectionEnd - 1] shouldBe ' '

        // Switching select cursor shape to BAR disables the overlay
        HelixEffectiveSettings.setSessionOverride("cursor-shape.select", HelixCursorShape.BAR)
        HelixStateManager.updateCursor(editor, state.mode)
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        caret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        caret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BAR
    }

    fun testToggleSelectModeSelectsCharUnderCollapsedCaret() {
        myFixture.configureByText("test.txt", "this is what ?")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)
        caret.moveToOffset(0)
        caret.removeSelection()

        // Entering SELECT mode selects the char under the caret
        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.SELECT
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "t"
        caret.offset shouldBe 0
        HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(editor).shouldBeFalse()

        // Extending with 'w' selects "this "
        HelixMotions.moveNextWordStart(editor)
        caret.selectedText shouldBe "this "
        caret.offset shouldBe 5

        // Re-entering SELECT mode with an existing selection preserves it
        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.NORMAL
        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.SELECT
        caret.selectedText shouldBe "this "

        // Entering SELECT mode at EOF does not throw or select
        HelixActions.enterNormalMode(editor)
        caret.removeSelection()
        caret.moveToOffset(editor.document.textLength)
        HelixActions.toggleSelectMode(editor)
        state.mode shouldBe HelixMode.SELECT
        caret.hasSelection().shouldBeFalse()
    }

    fun testCycleQuotesFullRotationAndCommands() {
        myFixture.configureByText("test.txt", "val s = 'hello'")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(11) // inside 'hello'

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        editor.document.text shouldBe "val s = \"hello\""

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        editor.document.text shouldBe "val s = `hello`"

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        editor.document.text shouldBe "val s = 'hello'"

        // Command palette commands & aliases
        HelixCommands.execute("cycle-quotes", editor)
        editor.document.text shouldBe "val s = \"hello\""

        HelixCommands.execute("toggle-quotes", editor)
        editor.document.text shouldBe "val s = `hello`"

        HelixCommands.execute("cycle-quotes", editor)
        editor.document.text shouldBe "val s = 'hello'"

        // Count prefix: 2mq jumps ' -> `
        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        editor.document.text shouldBe "val s = `hello`"
    }

    fun testCycleQuotesInnermostNestedAndOnDelimiter() {
        val text = "val s = \"outer 'inner' tail\""
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Caret inside 'inner' cycles only the inner single quotes
        caret.moveToOffset(text.indexOf("inner") + 1)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('q', editor)
        editor.document.text shouldBe "val s = \"outer \"inner\" tail\""

        // Undo back, then place caret in outer region before 'inner'
        HelixActions.cycleQuotes(editor, count = 2)
        editor.document.text shouldBe text

        caret.moveToOffset(text.indexOf("outer") + 1)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('q', editor)
        editor.document.text shouldBe "val s = `outer 'inner' tail`"

        // Caret directly on opening backtick still cycles outer pair
        caret.moveToOffset(editor.document.text.indexOf('`'))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('q', editor)
        editor.document.text shouldBe "val s = 'outer 'inner' tail'"
    }

    fun testCycleBracketsFullRotationAndCommands() {
        myFixture.configureByText("test.txt", "val x = (a + b)")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(10) // inside (a + b)

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
        editor.document.text shouldBe "val x = [a + b]"

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
        editor.document.text shouldBe "val x = {a + b}"

        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
        editor.document.text shouldBe "val x = (a + b)"

        // Command palette commands & aliases
        HelixCommands.execute("cycle-brackets", editor)
        editor.document.text shouldBe "val x = [a + b]"

        HelixCommands.execute("toggle-brackets", editor)
        editor.document.text shouldBe "val x = {a + b}"

        HelixCommands.execute("cycle-brackets", editor)
        editor.document.text shouldBe "val x = (a + b)"

        // Count prefix: 2mb jumps () -> {}
        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
        editor.document.text shouldBe "val x = {a + b}"
    }

    fun testCycleBracketsInnermostNestedAndIgnoresQuotesOrAngle() {
        val text = "val x = [(\"a < b\")]"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        // Caret inside "a < b": mb ignores " and <, cycling the innermost ()
        caret.moveToOffset(text.indexOf("<"))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('b', editor)
        editor.document.text shouldBe "val x = [[\"a < b\"]]"

        // Caret directly on outer '[' cycles only outer [] -> {}
        caret.moveToOffset(editor.document.text.indexOf('['))
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('b', editor)
        editor.document.text shouldBe "val x = {[\"a < b\"]}"
    }

    fun testCycleDelimitersMultiCaretMixedUndoAndSelectionPreservation() {
        val text = "('alpha' and \"beta\")"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val state = HelixStateManager.getOrCreate(editor)

        // Primary caret inside "beta" with backward selection on "et"
        val primary = caretModel.primaryCaret
        val betaStart = text.indexOf("beta")
        primary.moveToOffset(betaStart + 1)
        primary.setSelection(betaStart + 3, betaStart + 1)

        // Two carets inside 'alpha' to verify deduplication (must cycle once, not twice)
        val alphaStart = text.indexOf("alpha")
        val sec1 = caretModel.addCaret(editor.offsetToVisualPosition(alphaStart), false)
        val sec2 = caretModel.addCaret(editor.offsetToVisualPosition(alphaStart + 3), false)
        sec1.shouldNotBeNull()
        sec2.shouldNotBeNull()

        state.setMode(HelixMode.SELECT)

        // Cycle quotes across all carets in one undoable step
        HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()

        editor.document.text shouldBe "(\"alpha\" and `beta`)"
        state.mode shouldBe HelixMode.NORMAL
        caretModel.caretCount shouldBe 3
        caretModel.primaryCaret.selectedText shouldBe "et"
        (caretModel.primaryCaret.offset < caretModel.primaryCaret.leadSelectionOffset).shouldBeTrue()

        // Single undo reverts all carets' delimiter changes together
        HelixKeyHandler.handleKey('u', editor)
        editor.document.text shouldBe text
    }

    fun testCycleDelimitersNoMatchReadOnlyAndWhichKey() {
        myFixture.configureByText("test.txt", "plain words")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(2)

        HelixActions.cycleQuotes(editor).shouldBeFalse()
        HelixActions.cycleBrackets(editor).shouldBeFalse()
        editor.document.text shouldBe "plain words"

        // Read-only document does not mutate
        myFixture.configureByText("readonly.txt", "val x = ('hi')")
        val roEditor = myFixture.editor
        roEditor.caretModel.primaryCaret.moveToOffset(10)
        (roEditor.document as com.intellij.openapi.editor.ex.DocumentEx).setReadOnly(true)
        try {
            HelixActions.cycleQuotes(roEditor).shouldBeFalse()
            HelixActions.cycleBrackets(roEditor).shouldBeFalse()
            roEditor.document.text shouldBe "val x = ('hi')"
        } finally {
            (roEditor.document as com.intellij.openapi.editor.ex.DocumentEx).setReadOnly(false)
        }

        // Which-Key m menu includes q and b
        val (_, matchItems) = HelixWhichKeyMenus.getMenu("m") ?: error("m menu not found")
        matchItems.firstOrNull { it.key == "q" }?.helixCommand shouldBe "cycle_quotes"
        matchItems.firstOrNull { it.key == "b" }?.helixCommand shouldBe "cycle_brackets"
    }

    fun testNestedDelimitedTextObjectsWithCount() {
        myFixture.configureByText("test.txt", "{(foo)}")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(3) // on 'o' inside "foo"

        // 2mim selects inside outer "{...}" -> "(foo)"
        HelixKeyHandler.handleKey('2', editor)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('m', editor)
        editor.caretModel.primaryCaret.selectedText shouldBe "(foo)"

        // Reset caret to 'o' inside "((bar))" and test 2ma(
        myFixture.configureByText("nested.txt", "x((bar))y")
        val nestedEditor = myFixture.editor
        nestedEditor.caretModel.primaryCaret.moveToOffset(4) // on 'a' inside "bar"

        HelixKeyHandler.handleKey('2', nestedEditor)
        HelixKeyHandler.handleKey('m', nestedEditor)
        HelixKeyHandler.handleKey('a', nestedEditor)
        HelixKeyHandler.handleKey('(', nestedEditor)
        nestedEditor.caretModel.primaryCaret.selectedText shouldBe "((bar))"
    }

    fun testNestedMultiCaretSurroundDeleteAndReplace() {
        myFixture.configureByText("nested_delete.txt", "((foo))")
        val delEditor = myFixture.editor
        delEditor.caretModel.primaryCaret.moveToOffset(0)
        delEditor.caretModel.addCaret(delEditor.offsetToVisualPosition(3))

        HelixKeyHandler.handleKey('m', delEditor)
        HelixKeyHandler.handleKey('d', delEditor)
        HelixKeyHandler.handleKey('(', delEditor)
        delEditor.document.text shouldBe "foo"

        myFixture.configureByText("nested_replace.txt", "((foo))")
        val repEditor = myFixture.editor
        repEditor.caretModel.primaryCaret.moveToOffset(0)
        repEditor.caretModel.addCaret(repEditor.offsetToVisualPosition(3))

        HelixKeyHandler.handleKey('m', repEditor)
        HelixKeyHandler.handleKey('r', repEditor)
        HelixKeyHandler.handleKey('(', repEditor)
        HelixKeyHandler.handleKey('[', repEditor)
        repEditor.document.text shouldBe "[[foo]]"
    }

    fun testCollapseExclusiveAndInclusiveSelections() {
        myFixture.configureByText("test.txt", "this is a test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // 'w' selects "this " (0..5) with cursor at exclusive end 5
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "this "
        caret.offset shouldBe 5

        // ';' collapses exclusive forward selection to last char inside selection (space at index 4)
        HelixKeyHandler.handleKey(';', editor)
        caret.hasSelection().shouldBeFalse()
        caret.offset shouldBe 4

        // Pressing 'w' from the collapsed space selects the next word "is " (5..8)
        HelixKeyHandler.handleKey('w', editor)
        caret.selectedText shouldBe "is "
        caret.offset shouldBe 8

        // 'e' on "public String" selects "public" (0..6) inclusively with cursor at 5
        myFixture.configureByText("inclusive.txt", "public String")
        val incEditor = myFixture.editor
        val incCaret = incEditor.caretModel.primaryCaret
        incCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('e', incEditor)
        incCaret.selectedText shouldBe "public"
        incCaret.offset shouldBe 5

        // ';' keeps cursor on 'c' (index 5)
        HelixKeyHandler.handleKey(';', incEditor)
        incCaret.hasSelection().shouldBeFalse()
        incCaret.offset shouldBe 5
    }

    fun testFlipSelectionExclusivityClearedAfterNonFlipMotion() {
        myFixture.configureByText("test.txt", "this is a test")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Exclusive forward selection via 'w' (0..5, cursor at 5)
        HelixKeyHandler.handleKey('w', editor)
        caret.offset shouldBe 5

        // Flip to start (0), then flip back to exclusive end (5)
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 0
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 5

        // Perform a non-flip inclusive motion ('e' from 5 -> "is", 5..7 with cursor at 6)
        HelixKeyHandler.handleKey('e', editor)
        caret.selectedText shouldBe "is"
        caret.offset shouldBe 6

        // Flip to start (5), then flip back: must land on inclusive end (6), not exclusive end (7)
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 5
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe 6
    }

    fun testRemovePrimarySelectionFollowsDocumentOrder() {
        myFixture.configureByText("test.txt", "aaa bbb ccc")
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        // Add carets out of document order: 0 (primary), then 8, then 4 (made primary)
        caretModel.primaryCaret.moveToOffset(0)
        caretModel.addCaret(editor.offsetToVisualPosition(8), false).shouldNotBeNull()
        caretModel.addCaret(editor.offsetToVisualPosition(4), true).shouldNotBeNull()
        caretModel.primaryCaret.offset shouldBe 4

        // Removing primary at 4 promotes next caret in document order: 8
        HelixMotions.removePrimarySelection(editor)
        caretModel.caretCount shouldBe 2
        caretModel.primaryCaret.offset shouldBe 8

        // Removing primary at 8 wraps around in document order to 0
        HelixMotions.removePrimarySelection(editor)
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.offset shouldBe 0
    }
}
