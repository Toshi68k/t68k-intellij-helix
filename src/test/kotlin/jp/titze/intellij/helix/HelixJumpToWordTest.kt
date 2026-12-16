// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorActionHandler
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.motion.JumpTargetKind
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixStatusBarWidget
import jp.titze.intellij.helix.ui.HelixWhichKeyMenus
import java.awt.event.InputEvent
import java.awt.event.KeyEvent

class HelixJumpToWordTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        jp.titze.intellij.helix.settings.HelixEffectiveSettings.clearAllOverrides()
        jp.titze.intellij.helix.settings.HelixSettings.instance.jumpLabelAlphabet = "jfkdlsaurieowpqnvmcxz"
        HelixKeymapManager.resetToDefaults()
    }

    override fun tearDown() {
        runCatching { HelixJumpToWord.cancel(myFixture.editor) }
        jp.titze.intellij.helix.settings.HelixEffectiveSettings.clearAllOverrides()
        jp.titze.intellij.helix.settings.HelixSettings.instance.jumpLabelAlphabet = "jfkdlsaurieowpqnvmcxz"
        HelixKeymapManager.resetToDefaults()
        super.tearDown()
    }

    fun testJumpToWordSingleLetterMode() {
        val text = "apple banana cherry date elderberry fig grape\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0)

        // Trigger 'gw'
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // 'cherry' is the 3rd word -> label 'k' (alphabet: j, f, k, d, l, s, a...)
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        val cherryOffset = text.indexOf("cherry")
        caret.selectionStart shouldBe cherryOffset
        caret.selectionEnd shouldBe cherryOffset + "cherry".length
        caret.selectedText shouldBe "cherry"
    }

    fun testJumpToWordTwoLetterMode() {
        // Create 25 words to exceed alphabet length (21)
        val words = (1..25).map { "word$it" }
        val text = words.joinToString(" ")
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0)

        // Trigger 'gw'
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // 3rd word ("word3", index 2) has label "jk" (j=0, f=1, k=2)
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue() // 1st character typed, waiting for 2nd

        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        val word3Offset = text.indexOf("word3")
        caret.selectionStart shouldBe word3Offset
        caret.selectionEnd shouldBe word3Offset + "word3".length
        caret.selectedText shouldBe "word3"
    }

    fun testJumpToWordInSelectMode() {
        val text = "one two three four five\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        caret.moveToOffset(0)
        state.setMode(HelixMode.SELECT)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // 2nd word ("two") -> label 'f'
        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        val twoOffset = text.indexOf("two")
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe twoOffset + "two".length
        caret.selectedText shouldBe "one two"
    }

    fun testJumpToWordInSelectModeBackward() {
        val text = "one two three four five\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        val threeEnd = text.indexOf("three") + "three".length
        caret.moveToOffset(threeEnd)
        state.setMode(HelixMode.SELECT)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // 1st word ("one") -> label 'j'
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        // Cursor was at threeEnd (space after "three", index 13).
        // Since anchor was at index 13 with no prior selection,
        // inclusive selection includes index 13 -> selectionEnd is 14
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe threeEnd + 1
        caret.selectedText shouldBe "one two three "
    }

    fun testJumpToWordInSelectModeBackwardPreservesAnchor() {
        val text = "one two three four five\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // Select "three" forward ([8, 13)), cursor at 13
        val threeStart = text.indexOf("three")
        val threeEnd = threeStart + "three".length
        caret.moveToOffset(threeEnd)
        caret.setSelection(threeStart, threeEnd)
        state.setMode(HelixMode.SELECT)

        // Flip selection so head is at 8, anchor at 13
        HelixMotions.flipSelection(editor)
        caret.offset shouldBe threeStart

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Jump to 1st word ("one") -> label 'j'
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe threeEnd
        caret.selectedText shouldBe "one two three"
    }

    fun testJumpToWordInSelectModeBackwardAcrossWordBoundary() {
        val text = "one two three four five\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // Position on 'r' (index 11) in "three" with NO selection
        val threeStart = text.indexOf("three")
        caret.moveToOffset(threeStart + 3) // on 'e' / 'r'
        caret.removeSelection()
        state.setMode(HelixMode.SELECT)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Jump backward to 1st word ("one") -> label 'j'
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        // Selection should start at 0 ('o') and end at index 11 + 1 = 12 (inclusive of starting char)
        caret.selectionStart shouldBe 0
        caret.selectionEnd shouldBe threeStart + 4
        caret.selectedText shouldBe "one two thre"
    }

    fun testJumpToWordInSelectModeCurrentWord() {
        val text = "one two three four five\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        // Position on 't' (index 8) of "three" with NO selection
        val threeStart = text.indexOf("three")
        caret.moveToOffset(threeStart)
        caret.removeSelection()
        state.setMode(HelixMode.SELECT)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Jump to 3rd word ("three") -> label 'k'
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        // Selects the word from target.offset to target.endOffset
        caret.selectionStart shouldBe threeStart
        caret.selectionEnd shouldBe threeStart + "three".length
        caret.selectedText shouldBe "three"
    }

    fun testJumpToWordRecordsJumpList() {
        val text = "first second third fourth\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret
        val project = myFixture.project

        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()

        // Jump to 'third' -> label 'k'
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        val thirdOffset = text.indexOf("third")
        caret.selectionStart shouldBe thirdOffset
        caret.selectedText shouldBe "third"

        // Jump back via Ctrl-O
        HelixJumpListService.getInstance(project).jumpBackward(editor, 1)
        caret.offset shouldBe 0
    }

    fun testJumpToWordCancelledByEscape() {
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
        caret.offset shouldBe 0
    }

    fun testJumpToWordBackspaceRestoresPrefix() {
        val words = (1..25).map { "word$it" }
        val text = words.joinToString(" ")
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Type 'j'
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Backspace should clear pending 'j' but remain in jump mode
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Backspace again cancels jump mode
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
    }

    fun testJumpToWordInvalidKeyCancels() {
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val caret = editor.caretModel.primaryCaret

        caret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // '9' is not a valid jump label
        HelixKeyHandler.handleKey('9', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
        caret.offset shouldBe 0
    }

    fun testAddCaretStickyModeMultipleWordsAcrossLines() {
        val text = "alpha beta gamma\ndelta epsilon zeta\neta theta iota\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret

        primary.moveToOffset(0)

        // Trigger 'gW'
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        HelixJumpToWord.activeMode(editor) shouldBe HelixJumpToWord.JumpMode.ADD_CARET

        // Pick 'f' -> "beta" (index 1), 'l' -> "epsilon" (index 4), 'r' -> "iota" (index 8)
        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('r', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Esc exits sticky mode while keeping primary and spawned word selections intact
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        val carets = editor.caretModel.allCarets
        carets.size shouldBe 4
        primary.selectedText shouldBe "alpha"
        carets.map { it.selectedText } shouldBe listOf("alpha", "beta", "epsilon", "iota")
    }

    fun testAddCaretTwoLetterLabelsMistypedSecondCharResetsPrefix() {
        val words = (1..25).map { "word$it" }
        val text = words.joinToString(" ")
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor

        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Type 'f' then invalid 2nd char 'z' ("fz" does not exist among 25 labels) -> stays active, resets prefix
        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Now pick "word3" ("jk") and "word5" ("jl")
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        // Invalid 1st char '9' exits sticky mode while preserving spawned carets
        HelixKeyHandler.handleKey('9', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        val carets = editor.caretModel.allCarets
        carets.size shouldBe 3
        carets.map { it.selectedText } shouldBe listOf("word1", "word3", "word5")
    }

    fun testAddCaretTogglesSecondaryAndPrimaryCaretWhenMultipleExist() {
        val text = "apple banana cherry date\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret

        primary.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()

        // Pick 'j' ("apple", sole caret with no selection) -> selects "apple" on primary caret
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        primary.selectedText shouldBe "apple"

        // Pick 'j' again while sole caret -> primary caret stays intact
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        primary.selectedText shouldBe "apple"

        // Pick 'k' ("cherry") -> adds secondary caret
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2

        // Pick 'j' ("apple", primary caret) when caretCount > 1 -> toggles primary caret off (parity with Alt+,)
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe "cherry"

        // Pick 'j' again -> adds "apple" back as secondary, then toggles it off again
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe "cherry"

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
    }

    fun testAddCaretBadgeColorsDistinguishPrimarySecondaryAndUnmarked() {
        val text = "apple banana cherry\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()

        val session = HelixJumpToWord.activeSession(editor)!!
        val appleTarget = session.targets[0]
        val bananaTarget = session.targets[1]
        val cherryTarget = session.targets[2]

        // Before spawning: primary target uses primary color, others use cyan add-caret color
        session.overlay.resolveBadgeColors(session, appleTarget).first shouldBe HelixJumpToWord.PRIMARY_CARET_BADGE_BG
        session.overlay.resolveBadgeColors(session, bananaTarget).first shouldBe HelixJumpToWord.ADD_CARET_BADGE_BG

        // Spawn "cherry" ('k') -> primary is purple, secondary is emerald, unmarked is cyan
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        session.overlay.resolveBadgeColors(session, appleTarget).first shouldBe HelixJumpToWord.PRIMARY_CARET_BADGE_BG
        session.overlay.resolveBadgeColors(session, cherryTarget).first shouldBe HelixJumpToWord.MARKED_CARET_BADGE_BG
        session.overlay.resolveBadgeColors(session, bananaTarget).first shouldBe HelixJumpToWord.ADD_CARET_BADGE_BG

        // Toggle off "apple" ('j') -> "cherry" becomes primary (purple), "apple" becomes unmarked (cyan)
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        session.overlay.resolveBadgeColors(session, cherryTarget).first shouldBe HelixJumpToWord.PRIMARY_CARET_BADGE_BG
        session.overlay.resolveBadgeColors(session, appleTarget).first shouldBe HelixJumpToWord.ADD_CARET_BADGE_BG

        val image = java.awt.image.BufferedImage(400, 100, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            session.overlay.updateBounds()
            session.overlay.paint(graphics)
        } finally {
            graphics.dispose()
        }
    }

    fun testAddCaretSpawningFromUnselectedPrimaryCaretOnWordAndWhitespace() {
        val text = "apple banana cherry\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret

        // Case 1: primary mid-word (unselected) spawns secondary -> both get full word selections
        primary.moveToOffset(2)
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()

        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("apple", "cherry")

        // Case 2: primary on space right after "apple" (offset 5) does NOT mark "apple" or select it
        editor.caretModel.removeSecondaryCarets()
        primary.removeSelection()
        primary.moveToOffset("apple".length)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        val session = HelixJumpToWord.activeSession(editor)!!
        session.overlay.resolveBadgeColors(session, session.targets[0]).first shouldBe
            HelixJumpToWord.ADD_CARET_BADGE_BG

        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 2
        primary.hasSelection().shouldBeFalse()
        primary.offset shouldBe "apple".length
        editor.caretModel.allCarets[1].selectedText shouldBe "banana"
    }

    fun testAddCaretBackspaceUndoesLastToggledCaretBeforeCanceling() {
        val words = (1..25).map { "word$it" }
        val text = words.joinToString(" ")
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        primary.moveToOffset(2) // inside "word1", unselected

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()

        // Pending prefix Backspace clears prefix without canceling or touching carets
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1

        // Spawn "word3" ("jk") and "word5" ("jl")
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("word1", "word3", "word5")

        // Toggle off primary caret ("word1" -> "jj")
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("word3", "word5")
        editor.caretModel.primaryCaret.selectedText shouldBe "word3"

        // Backspace 1: undoes primary removal, restoring "word1" as primary
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("word1", "word3", "word5")
        editor.caretModel.primaryCaret.selectedText shouldBe "word1"

        // Backspace 2: undoes "word5" spawn
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("word1", "word3")

        // Backspace 3: undoes "word3" spawn and restores unselected primary caret at offset 2
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.hasSelection().shouldBeFalse()
        editor.caretModel.primaryCaret.offset shouldBe 2

        // Backspace 4: undo stack empty -> cancels gW session
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
    }

    fun testAddCaretCancelledByEnterPreservesSelections() {
        val text = "alpha beta gamma delta\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixEditorActionHandler.install()
        try {
            HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
            HelixJumpToWord.isActive(editor).shouldBeTrue()

            myFixture.performEditorAction(IdeActions.ACTION_EDITOR_ENTER)

            HelixJumpToWord.isActive(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 3
            editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("alpha", "beta", "gamma")
        } finally {
            HelixEditorActionHandler.uninstall()
        }
    }

    fun testAddCaretInSelectModePreservesPrimarySelection() {
        val text = "alpha beta gamma delta\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        val alphaEnd = "alpha".length
        primary.moveToOffset(alphaEnd)
        primary.setSelection(0, alphaEnd)
        state.setMode(HelixMode.SELECT)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()

        state.mode shouldBe HelixMode.SELECT
        editor.caretModel.caretCount shouldBe 2
        primary.selectedText shouldBe "alpha"
        editor.caretModel.allCarets[1].selectedText shouldBe "gamma"
    }

    fun testAddCaretCommandPaletteWhichKeyAndStatusWidget() {
        val text = "alpha beta gamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixWhichKeyMenus.gotoItems.any { it.key == "W" && it.helixCommand == "add_caret_to_word" }.shouldBeTrue()

        val widget = HelixStatusBarWidget(myFixture.project)
        widget.attachEditor(editor)

        HelixCommands.execute("add-caret-word", editor)
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        HelixJumpToWord.activeMode(editor) shouldBe HelixJumpToWord.JumpMode.ADD_CARET
        widget.updateComponent()
        widget.getText().contains("gW (+caret)").shouldBeTrue()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
        widget.updateComponent()
        widget.getText().contains("gW (+caret)").shouldBeFalse()
    }

    fun testJumpToWordCollapsesSecondaryCaretsInNormalMode() {
        val text = "alpha beta gamma delta epsilon\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret

        val alphaEnd = "alpha".length
        primary.moveToOffset(alphaEnd)
        primary.setSelection(0, alphaEnd)

        val gammaStart = text.indexOf("gamma")
        val gammaEnd = gammaStart + "gamma".length
        val secondary = editor.caretModel.addCaret(editor.offsetToVisualPosition(gammaEnd), false)!!
        secondary.moveToOffset(gammaEnd)
        secondary.setSelection(gammaStart, gammaEnd)
        editor.caretModel.caretCount shouldBe 2

        // Trigger 'gw' and jump to "epsilon" (5th word -> label 'l')
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe "epsilon"
    }

    fun testJumpToWordCollapsesSecondaryCaretsInSelectMode() {
        val text = "alpha beta gamma delta epsilon\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        val state = HelixStateManager.getOrCreate(editor)

        val alphaEnd = "alpha".length
        primary.moveToOffset(alphaEnd)
        primary.setSelection(0, alphaEnd)

        val epsilonStart = text.indexOf("epsilon")
        val epsilonEnd = epsilonStart + "epsilon".length
        val secondary = editor.caretModel.addCaret(editor.offsetToVisualPosition(epsilonEnd), false)!!
        secondary.moveToOffset(epsilonEnd)
        secondary.setSelection(epsilonStart, epsilonEnd)
        state.setMode(HelixMode.SELECT)
        editor.caretModel.caretCount shouldBe 2

        // Trigger 'gw' and jump to "gamma" (3rd word -> label 'k')
        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        editor.caretModel.caretCount shouldBe 1
        editor.caretModel.primaryCaret.selectedText shouldBe "alpha beta gamma"
    }

    fun testJumpToWordCancelPreservesMultipleCarets() {
        val text = "alpha beta gamma delta\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret

        val alphaEnd = "alpha".length
        primary.moveToOffset(alphaEnd)
        primary.setSelection(0, alphaEnd)

        val gammaStart = text.indexOf("gamma")
        val gammaEnd = gammaStart + "gamma".length
        val secondary = editor.caretModel.addCaret(editor.offsetToVisualPosition(gammaEnd), false)!!
        secondary.moveToOffset(gammaEnd)
        secondary.setSelection(gammaStart, gammaEnd)
        editor.caretModel.caretCount shouldBe 2

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeTrue()

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()

        editor.caretModel.caretCount shouldBe 2
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("alpha", "gamma")
    }

    fun testGotoSubwordSplitsCamelSnakeAndAcronyms() {
        val text = "myCamelCase HTTPServer foo_bar_baz v2Beta\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixCommands.execute("goto-subword", editor)
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        HelixJumpToWord.activeMode(editor) shouldBe HelixJumpToWord.JumpMode.GOTO_WORD
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.SUBWORD

        // Subwords: my(j), Camel(f), Case(k), HTTP(d), Server(l), foo(s), bar(a), baz(u), v2(r), Beta(i)
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
        editor.caretModel.primaryCaret.selectedText shouldBe "Server"

        HelixCommands.execute("goto-subword", editor)
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        editor.caretModel.primaryCaret.selectedText shouldBe "bar"
    }

    fun testAddCaretSubwordMultiTargetsAndBackspace() {
        val text = "myCamelCase foo_bar_baz v2Beta\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        primary.moveToOffset(0)

        HelixCommands.execute("add-caret-subword", editor)
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        HelixJumpToWord.activeMode(editor) shouldBe HelixJumpToWord.JumpMode.ADD_CARET
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.SUBWORD

        // Subwords: my(j), Camel(f), Case(k), foo(d), bar(l), baz(s), v2(a), Beta(u)
        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('l', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('u', editor).shouldBeTrue()

        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("my", "Camel", "bar", "Beta")

        // Backspace undoes "Beta"
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("my", "Camel", "bar")

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        HelixJumpToWord.isActive(editor).shouldBeFalse()
    }

    fun testAddCaretLineEndSkipsBlankLinesTogglesAndAppendsCleanly() {
        val text = "val a = 1\n\n   \nval b = 2\nval c = 3\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        val line1End = "val a = 1".length
        val line4End = text.indexOf("val b = 2") + "val b = 2".length
        val line5End = text.indexOf("val c = 3") + "val c = 3".length

        primary.moveToOffset(line1End)
        val widget = HelixStatusBarWidget(myFixture.project)
        widget.attachEditor(editor)

        HelixCommands.execute("add-caret-line-end", editor)
        HelixJumpToWord.isActive(editor).shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.LINE_END
        widget.updateComponent()
        widget.getText().contains("gW (+line-end)").shouldBeTrue()

        val session = HelixJumpToWord.activeSession(editor)!!
        session.targets.map { it.offset to it.endOffset } shouldBe listOf(
            line1End to line1End,
            line4End to line4End,
            line5End to line5End,
        )
        session.overlay.resolveBadgeColors(session, session.targets[0]).first shouldBe
            HelixJumpToWord.PRIMARY_CARET_BADGE_BG

        // Re-picking sole 0-width primary caret is a no-op and pushes nothing to undoStack
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        session.undoStack.isEmpty().shouldBeTrue()

        // Spawn line 5 ('k'), toggle line 1 primary off ('j'), undo line 1 removal, then add line 4 ('f')
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.offset } shouldBe listOf(line1End, line5End)

        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.offset } shouldBe listOf(line5End)

        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.offset } shouldBe listOf(line1End, line5End)

        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
        editor.caretModel.allCarets.all { !it.hasSelection() }.shouldBeTrue()

        // Pressing 'i' at line ends appends ';' cleanly to both picked lines
        HelixActions.enterInsert(editor)
        myFixture.type(';')
        editor.document.text shouldBe "val a = 1;\n\n   \nval b = 2\nval c = 3;\n"
    }

    fun testAddCaretLineStartSkipsBlankLinesAndSelectJump() {
        val text = "  alpha\n\n    beta\ngamma\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val primary = editor.caretModel.primaryCaret
        primary.moveToOffset(0)

        HelixCommands.execute("add-caret-line-start", editor)
        val session = HelixJumpToWord.activeSession(editor)!!
        session.targets.map { it.offset to it.endOffset } shouldBe listOf(
            text.indexOf("alpha") to text.indexOf("alpha"),
            text.indexOf("beta") to text.indexOf("beta"),
            text.indexOf("gamma") to text.indexOf("gamma"),
        )

        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('k', editor).shouldBeTrue()
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()

        editor.caretModel.allCarets.map { it.offset } shouldBe listOf(
            0,
            text.indexOf("beta"),
            text.indexOf("gamma"),
        )
        editor.caretModel.allCarets.all { !it.hasSelection() }.shouldBeTrue()

        // Single-jump to 0-width target in SELECT mode extends selection inclusively
        editor.caretModel.removeSecondaryCarets()
        primary.removeSelection()
        primary.moveToOffset(0)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.SELECT)
        HelixJumpToWord.start(editor, HelixJumpToWord.JumpMode.GOTO_WORD, JumpTargetKind.LINE_END)
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        primary.selectedText shouldBe "  alpha\n"
    }

    fun testTabAndShiftTabCycleTargetKindViaEventDispatcher() {
        val paddingWords = (1..22).joinToString(" ") { "w$it" }
        val text = "myCamelCase foo_bar $paddingWords\nnextLine\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.WORD

        // Spawn "foo_bar" ("jf") in WORD mode, then type partial prefix 'j'
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("myCamelCase", "foo_bar")
        HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
        HelixJumpToWord.activeSession(editor)!!.typedPrefix.toString() shouldBe "j"

        val dispatcher = HelixEventDispatcher()
        val tabPress = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_TAB,
            '\t',
        )
        dispatcher.dispatch(tabPress).shouldBeTrue()
        tabPress.isConsumed.shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.SUBWORD
        HelixJumpToWord.activeSession(editor)!!.typedPrefix.isEmpty().shouldBeTrue()

        val tabTyped = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_TYPED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_UNDEFINED,
            '\t',
        )
        dispatcher.dispatch(tabTyped).shouldBeTrue()
        tabTyped.isConsumed.shouldBeTrue()

        // Tab -> LINE_START, Tab -> LINE_END, Shift+Tab -> LINE_START
        dispatcher.dispatch(
            KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_TAB,
                '\t',
            ),
        ).shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.LINE_START

        dispatcher.dispatch(
            KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_TAB,
                '\t',
            ),
        ).shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.LINE_END

        dispatcher.dispatch(
            KeyEvent(
                editor.contentComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_TAB,
                '\t',
            ),
        ).shouldBeTrue()
        HelixJumpToWord.activeTargetKind(editor) shouldBe JumpTargetKind.LINE_START

        // Spawned carets and undoStack survived cycling across modes
        editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("myCamelCase", "foo_bar")
        HelixJumpToWord.handleBackspace(editor).shouldBeTrue()
        editor.caretModel.caretCount shouldBe 1
    }

    fun testJumpOverlayPaintDoesNotAcquireReadLock() {
        myFixture.configureByText("test.txt", "alpha beta gamma delta\n")
        val editor = myFixture.editor

        val app = com.intellij.openapi.application.ApplicationManager.getApplication()
        val prohibitMethod = app.javaClass.methods.firstOrNull {
            it.name == "withLocksSoftlyProhibited" && it.parameterCount == 2
        }

        fun paintUnderLockProhibition(overlay: HelixJumpToWord.JumpOverlay) {
            val image = java.awt.image.BufferedImage(400, 100, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            val graphics = image.createGraphics()
            try {
                overlay.updateBounds()
                val doPaint = Runnable { overlay.paint(graphics) }
                if (prohibitMethod != null) {
                    prohibitMethod.invoke(app, "Read/Write lock is disallowed during paint", doPaint)
                } else {
                    doPaint.run()
                }
            } finally {
                graphics.dispose()
            }
        }

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('w', editor).shouldBeTrue()
        val gotoSession = HelixJumpToWord.activeSession(editor)!!
        paintUnderLockProhibition(gotoSession.overlay)
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()

        HelixKeyHandler.handleKey('g', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('W', editor).shouldBeTrue()
        val addCaretSession = HelixJumpToWord.activeSession(editor)!!
        paintUnderLockProhibition(addCaretSession.overlay)
        HelixEscapeHandler.handleEscape(editor).shouldBeTrue()
    }
}
