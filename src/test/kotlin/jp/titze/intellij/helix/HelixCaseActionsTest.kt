// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

class HelixCaseActionsTest : BasePlatformTestCase() {

    fun testSwitchCaseSingleCharNoSelection() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "Hello"
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()

        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "hello"
    }

    fun testSwitchCaseWithCountNoSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('3', editor)
        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "HELlo world"
        caret.offset shouldBe 0
        caret.hasSelection().shouldBeFalse()
    }

    fun testSwitchCaseWithSelection() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)
        caret.setSelection(0, 5)

        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "HELLO world"
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "HELLO"

        HelixKeyHandler.handleKey('~', editor)
        editor.document.text shouldBe "hello world"
        caret.selectedText shouldBe "hello"
    }

    fun testSwitchToLowercaseKeyHandler() {
        myFixture.configureByText("test.txt", "HELLO WORLD")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // Single character toggle with `
        HelixKeyHandler.handleKey('`', editor)
        editor.document.text shouldBe "hELLO WORLD"

        // Selection toggle with `
        caret.setSelection(6, 11)
        HelixKeyHandler.handleKey('`', editor)
        editor.document.text shouldBe "hELLO world"
        caret.selectedText shouldBe "world"
    }

    fun testSwitchToUppercase() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        HelixActions.toUpperCase(editor, count = 1)
        editor.document.text shouldBe "Hello world"

        caret.setSelection(6, 11)
        HelixActions.toUpperCase(editor)
        editor.document.text shouldBe "Hello WORLD"
        caret.selectedText shouldBe "WORLD"
    }

    fun testMultiCaretCaseTransform() {
        myFixture.configureByText("test.txt", "foo\nbar\nbaz")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(4))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(8))

        // All carets have 1 char under cursor
        HelixActions.toggleCase(editor)
        editor.document.text shouldBe "Foo\nBar\nBaz"

        HelixActions.toLowerCase(editor)
        editor.document.text shouldBe "foo\nbar\nbaz"

        HelixActions.toUpperCase(editor)
        editor.document.text shouldBe "Foo\nBar\nBaz"
    }

    fun testCaseChangingInSelectMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        val caret = editor.caretModel.primaryCaret
        caret.moveToOffset(0)

        // In select mode, unselected character gets selected when transformed
        HelixActions.toggleCase(editor, count = 2)
        editor.document.text shouldBe "HEllo world"
        caret.hasSelection().shouldBeTrue()
        caret.selectedText shouldBe "HE"
    }

    fun testCommandsPaletteExecution() {
        myFixture.configureByText("test.txt", "MiXeD cAsE")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(0, 10)

        HelixCommands.execute("switch-to-lowercase", editor)
        editor.document.text shouldBe "mixed case"

        HelixCommands.execute("switch_to_uppercase", editor)
        editor.document.text shouldBe "MIXED CASE"

        HelixCommands.execute("switch_case", editor)
        editor.document.text shouldBe "mixed case"
    }

    fun testIdentifierCaseTransformsOnSelections() {
        val cases = listOf(
            "case-camel" to "helloWorldTest",
            "case-snake" to "hello_world_test",
            "case-kebab" to "hello-world-test",
            "case-pascal" to "HelloWorldTest",
            "case-screaming" to "HELLO_WORLD_TEST",
        )

        for ((cmd, expected) in cases) {
            myFixture.configureByText("test.txt", "hello_world_test")
            val editor = myFixture.editor
            val caret = editor.caretModel.primaryCaret
            caret.setSelection(0, editor.document.textLength)

            HelixCommands.execute(cmd, editor)
            editor.document.text shouldBe expected
            caret.selectedText shouldBe expected
        }
    }

    fun testIdentifierCaseTransformsAcronymsDigitsAndWrappers() {
        myFixture.configureByText("test.txt", "parseHTTPResponse")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)
        HelixCommands.execute("case-snake", editor)
        editor.document.text shouldBe "parse_http_response"

        myFixture.configureByText("test.txt", "ipv4Address")
        val editor2 = myFixture.editor
        editor2.caretModel.primaryCaret.setSelection(0, editor2.document.textLength)
        HelixCommands.execute("case-kebab", editor2)
        editor2.document.text shouldBe "ipv4-address"

        myFixture.configureByText("test.txt", "\"my_json_key\" ")
        val editor3 = myFixture.editor
        editor3.caretModel.primaryCaret.setSelection(0, editor3.document.textLength)
        HelixCommands.execute("case-camel", editor3)
        editor3.document.text shouldBe "\"myJsonKey\" "
    }

    fun testIdentifierCaseTransformMultilineSelectionPreservesLines() {
        myFixture.configureByText("test.txt", "firstVar\nsecondVar")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)

        HelixCommands.execute("case-snake", editor)
        editor.document.text shouldBe "first_var\nsecond_var"
    }

    fun testIdentifierCaseTransformUnselectedCaretFindsIdentifier() {
        myFixture.configureByText("test.txt", "val my-kebab-var = fooBarBaz - otherThing")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        // Caret on '-' inside "my-kebab-var"
        caret.moveToOffset(6)

        HelixCommands.execute("case-camel", editor)
        editor.document.text shouldBe "val myKebabVar = fooBarBaz - otherThing"
        caret.hasSelection().shouldBeFalse()

        // Caret on "fooBarBaz"
        val fooOffset = editor.document.text.indexOf("fooBarBaz") + 3
        caret.moveToOffset(fooOffset)
        HelixCommands.execute("case-screaming", editor)
        editor.document.text shouldBe "val myKebabVar = FOO_BAR_BAZ - otherThing"

        // Caret on standalone '-' between spaces should not merge adjacent words
        val minusOffset = editor.document.text.indexOf(" - ") + 1
        caret.moveToOffset(minusOffset)
        HelixCommands.execute("case-snake", editor)
        editor.document.text shouldBe "val myKebabVar = FOO_BAR_BAZ - otherThing"
    }

    fun testIdentifierCaseMultiCaretAndRegistryAndSelectMode() {
        myFixture.configureByText("test.txt", "first_name\nlast_name\nuser_id")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(2)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineStartOffset(1) + 2))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineStartOffset(2) + 2))

        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        jp.titze.intellij.helix.keymap.HelixCommandRegistry.execute("case_pascal", editor).shouldBeTrue()
        editor.document.text shouldBe "FirstName\nLastName\nUserId"
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testIdentifierCaseBlockedInReadOnlyDocument() {
        myFixture.configureByText("ro.txt", "hello_world")
        val editor = myFixture.editor as com.intellij.openapi.editor.ex.EditorEx
        editor.caretModel.primaryCaret.moveToOffset(2)
        editor.document.setReadOnly(true)
        try {
            HelixCommands.execute("case-camel", editor)
            editor.document.text shouldBe "hello_world"
        } finally {
            editor.document.setReadOnly(false)
        }
    }

    fun testCaseTransformPreservesBackwardSelectionOrientationAndSelectExtension() {
        myFixture.configureByText("test.txt", "foo_bar baz")
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        caret.setSelection(7, 0) // backward selection on "foo_bar"
        caret.moveToOffset(0)

        HelixCommands.execute("case-camel", editor)
        editor.document.text shouldBe "fooBar baz"
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe 6
        caret.offset shouldBe 0
        caret.leadSelectionOffset shouldBe 6
        caret.leadSelectionPosition shouldBe editor.offsetToVisualPosition(6)

        // Subsequent SELECT-mode extension and Alt+; flip still anchor at end (6)
        jp.titze.intellij.helix.motion.HelixMotions.flipSelection(editor)
        caret.leadSelectionOffset shouldBe 0
        caret.leadSelectionPosition shouldBe editor.offsetToVisualPosition(0)
        caret.offset shouldBe 5

        // Flip back to backward and extend backward/right in SELECT mode
        jp.titze.intellij.helix.motion.HelixMotions.flipSelection(editor)
        caret.offset shouldBe 0
        caret.leadSelectionOffset shouldBe 6
        HelixActions.toggleSelectMode(editor)
        HelixKeyHandler.handleKey('l', editor)
        caret.offset shouldBe 1
        caret.selectedText shouldBe "ooBar"
    }
}
