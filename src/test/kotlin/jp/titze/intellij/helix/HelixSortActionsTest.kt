// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.command.HelixCommandPopup
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.motion.HelixMotions

class HelixSortActionsTest : BasePlatformTestCase() {

    fun testSortLinesAscending() {
        myFixture.configureByText("test.txt", "banana\napple\ncherry\n")
        val editor = myFixture.editor
        HelixMotions.selectAll(editor)

        HelixCommands.execute("sort", editor)
        editor.document.text shouldBe "apple\nbanana\ncherry\n"
    }

    fun testSortLinesDescending() {
        myFixture.configureByText("test.txt", "banana\napple\ncherry\n")
        val editor = myFixture.editor
        HelixMotions.selectAll(editor)

        HelixCommands.execute("sort -r", editor)
        editor.document.text shouldBe "cherry\nbanana\napple\n"
    }

    fun testSortLinesPartialSelection() {
        myFixture.configureByText("test.txt", "header\nzebra\nmonkey\nape\nfooter\n")
        val editor = myFixture.editor
        val doc = editor.document

        // Select lines 1..3 ("zebra\nmonkey\nape")
        val startOffset = doc.getLineStartOffset(1)
        val endOffset = doc.getLineEndOffset(3)
        editor.caretModel.primaryCaret.setSelection(startOffset, endOffset)

        HelixCommands.execute(":sort", editor)
        editor.document.text shouldBe "header\nape\nmonkey\nzebra\nfooter\n"
    }

    fun testSortBufferWhenNoSelection() {
        myFixture.configureByText("test.txt", "gamma\nalpha\nbeta\n")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.removeSelection()
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixCommands.execute("sort", editor)
        editor.document.text shouldBe "alpha\nbeta\ngamma\n"
    }

    fun testSortCommandAliases() {
        val sortCmd = HelixCommandPopup.COMMANDS.firstOrNull { it.name == "sort" }
        (sortCmd != null).shouldBeTrue()

        val sortRevCmd = HelixCommandPopup.COMMANDS.firstOrNull { it.name == "sort-reverse" }
        (sortRevCmd != null).shouldBeTrue()
        sortRevCmd!!.aliases.contains("sort -r").shouldBeTrue()

        val sortLinesCmd = HelixCommandPopup.COMMANDS.firstOrNull { it.name == "sort-lines" }
        (sortLinesCmd != null).shouldBeTrue()
    }

    fun testSortWithMultipleCaretsSortsSelectionContents() {
        myFixture.configureByText("test.txt", "cherry item10, apple item2, banana item1")
        val editor = myFixture.editor
        val offsets = listOf(0 to 13, 15 to 26, 28 to 41)
        val states = offsets.map { (start, end) ->
            com.intellij.openapi.editor.CaretState(
                editor.offsetToLogicalPosition(end),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(end),
            )
        }
        editor.caretModel.setCaretsAndSelections(states)
        val state = jp.titze.intellij.helix.state.HelixStateManager.getOrCreate(editor)
        state.setMode(jp.titze.intellij.helix.state.HelixMode.SELECT)

        HelixCommands.execute("sort", editor)
        editor.document.text shouldBe "apple item2, banana item1, cherry item10"
        state.mode shouldBe jp.titze.intellij.helix.state.HelixMode.NORMAL

        HelixCommands.execute("sort -n", editor)
        editor.document.text shouldBe "banana item1, apple item2, cherry item10"

        HelixCommands.execute("sort -rn", editor)
        editor.document.text shouldBe "cherry item10, apple item2, banana item1"
    }

    fun testSortLinesSortsLinesEvenWithMultipleCarets() {
        myFixture.configureByText("test.txt", "cherry 2\napple 10\nbanana 1\n")
        val editor = myFixture.editor
        val doc = editor.document
        editor.caretModel.primaryCaret.moveToOffset(0)
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineStartOffset(1)))
        editor.caretModel.addCaret(editor.offsetToVisualPosition(doc.getLineStartOffset(2)))

        HelixCommands.execute("sort-lines", editor)
        doc.text shouldBe "apple 10\nbanana 1\ncherry 2\n"

        HelixCommands.execute("sort-lines -n", editor)
        doc.text shouldBe "banana 1\ncherry 2\napple 10\n"
    }
}
