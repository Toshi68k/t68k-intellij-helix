// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.ide.actionMacro.ActionMacro
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorActionHandler
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.editor.HelixTypedActionHandler
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.macro.HelixMacroExecutor
import jp.titze.intellij.helix.macro.HelixMacroItem
import jp.titze.intellij.helix.macro.HelixMacroManager
import jp.titze.intellij.helix.macro.HelixMacroRecorder
import jp.titze.intellij.helix.macro.HelixMacroToken
import jp.titze.intellij.helix.motion.HelixMotionHistory
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixMacroRecordingMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.event.KeyEvent

class HelixMacroTest : BasePlatformTestCase() {

    private val executedActions = mutableListOf<String>()

    override fun setUp() {
        super.setUp()
        resetAllState()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }
    }

    override fun tearDown() {
        try {
            HelixActionDelegate.actionExecutor = null
            resetAllState()
        } finally {
            super.tearDown()
        }
    }

    private fun resetAllState() {
        executedActions.clear()
        HelixMacroRecorder.reset()
        HelixRegisterManager.clear()
        HelixMotionHistory.lastMotion = null
        HelixInsertTracker.reset()
        HelixKeymapManager.resetToDefaults()
        HelixEffectiveSettings.clearAllOverrides()
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.HELIX_NATIVE
    }

    fun testMacroActionIdsExistInPlatform() {
        val actionManager = ActionManager.getInstance()
        actionManager.getAction("StartStopMacroRecording").shouldNotBeNull()
        actionManager.getAction("PlaybackLastMacro").shouldNotBeNull()
    }

    fun testNativeMacroFallbackToPlaybackLastMacroWhenRegisterEmpty() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        // Empty @ register falls back to PlaybackLastMacro on q
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        executedActions shouldContainExactly listOf("PlaybackLastMacro")

        executedActions.clear()

        // Named register holding plain yanked text (isMacro = false) also falls back on "aq
        HelixRegisterManager.set('a', HelixRegisterEntry(text = "plain yank", isMacro = false))
        HelixKeyHandler.handleKey('"', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('a', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        executedActions shouldContainExactly listOf("PlaybackLastMacro")
    }

    fun testLegacyIdeModeDelegationInKeyHandler() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO

        // Q should trigger StartStopMacroRecording delegation
        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        executedActions shouldContainExactly listOf("StartStopMacroRecording")

        executedActions.clear()

        // q should trigger PlaybackLastMacro delegation
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        executedActions shouldContainExactly listOf("PlaybackLastMacro")
    }

    fun testMacroPlaybackWithCountPrefixNativeAndLegacy() {
        myFixture.configureByText("test.txt", "a\nb\nc\nd")
        val editor = myFixture.editor

        // Native mode: 3q replays @ macro 3 times
        HelixRegisterManager.recordMacro('@', "@I!<esc>j")
        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('3', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        editor.document.text shouldBe "!a\n!b\n!c\nd"
        HelixStateManager.getOrCreate(editor).hasCount.shouldBeFalse()

        // Legacy IDE mode: 3q delegates PlaybackLastMacro 3 times
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO
        HelixKeyHandler.handleKey('3', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()
        executedActions shouldContainExactly listOf(
            "PlaybackLastMacro",
            "PlaybackLastMacro",
            "PlaybackLastMacro",
        )
        HelixStateManager.getOrCreate(editor).hasCount.shouldBeFalse()
    }

    fun testMacroKeysInSelectMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        // In HELIX_NATIVE mode, Q starts/stops recording even from SELECT mode
        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeTrue()
        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeFalse()

        // In IDE_ACTION_MACRO mode, Q and q delegate directly
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO
        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()

        executedActions shouldContainExactly listOf(
            "StartStopMacroRecording",
            "PlaybackLastMacro",
        )
    }

    fun testNativeMacroDefaultAtRegisterRecordAndReplay() {
        myFixture.configureByText(
            "test.txt",
            """
            |val a = "one"
            |val b = "two"
            |val c = "three"
            """.trimMargin(),
        )
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        // Record Q f " l m i " c f o o <esc> g h j Q
        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeTrue()
        HelixMacroRecorder.activeRegister shouldBe '@'

        HelixKeyHandler.handleKey('f', editor)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('l', editor)
        HelixKeyHandler.handleKey('m', editor)
        HelixKeyHandler.handleKey('i', editor)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('c', editor)
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.INSERT

        typeInsertChar('f', editor)
        typeInsertChar('o', editor)
        typeInsertChar('o', editor)
        HelixEscapeHandler.handleEscape(editor)
        HelixKeyHandler.handleKey('g', editor)
        HelixKeyHandler.handleKey('h', editor)
        HelixKeyHandler.handleKey('j', editor)

        HelixKeyHandler.handleKey('Q', editor).shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeFalse()

        HelixRegisterManager.getMacro('@') shouldBe "@f\"lmi\"cfoo<esc>ghj"

        // Replay remaining two lines via 2q
        HelixKeyHandler.handleKey('2', editor).shouldBeTrue()
        HelixKeyHandler.handleKey('q', editor).shouldBeTrue()

        editor.document.text shouldBe """
            |val a = "foo"
            |val b = "foo"
            |val c = "foo"
        """.trimMargin()
    }

    fun testNamedMacroRecordReplayAndUppercaseAppend() {
        myFixture.configureByText("test.txt", "alpha\nbeta\ngamma")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        // Record into named register 'a': "aQ i [ <esc> j Q
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('Q', editor)
        HelixMacroRecorder.activeRegister shouldBe 'a'
        HelixStateManager.getOrCreate(editor).selectedRegister shouldBe null

        HelixKeyHandler.handleKey('i', editor)
        typeInsertChar('[', editor)
        HelixEscapeHandler.handleEscape(editor)
        HelixKeyHandler.handleKey('j', editor)
        HelixKeyHandler.handleKey('Q', editor)

        HelixRegisterManager.getMacro('a') shouldBe "@i[<esc>j"

        // Replay "aq (must clear selectedRegister before running so operations inside macro don't clobber "a)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('q', editor)
        HelixRegisterManager.getMacro('a') shouldBe "@i[<esc>j"

        // Append via "AQ: append i ] <esc> Q
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('A', editor)
        HelixKeyHandler.handleKey('Q', editor)
        HelixKeyHandler.handleKey('i', editor)
        typeInsertChar(']', editor)
        HelixEscapeHandler.handleEscape(editor)
        HelixKeyHandler.handleKey('Q', editor)

        HelixRegisterManager.getMacro('a') shouldBe "@i[<esc>ji]<esc>"

        // Replay combined macro on fresh buffer
        myFixture.configureByText("fresh.txt", "gamma")
        val freshEditor = myFixture.editor
        freshEditor.caretModel.primaryCaret.moveToOffset(0)
        HelixKeyHandler.handleKey('"', freshEditor)
        HelixKeyHandler.handleKey('a', freshEditor)
        HelixKeyHandler.handleKey('q', freshEditor)
        freshEditor.document.text shouldBe "[]gamma"
    }

    fun testNamedMacroSelectedRegisterClearedBeforeDeleteDoesNotOverwriteMacro() {
        myFixture.configureByText("test.txt", "abc def")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixRegisterManager.recordMacro('a', "@wd")

        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('q', editor)

        // If selectedRegister wasn't cleared before replay, `d` inside the macro would overwrite register 'a'
        HelixRegisterManager.getMacro('a') shouldBe "@wd"
        editor.document.text shouldBe "def"
    }

    fun testNestedMacroReplayInsideRecording() {
        myFixture.configureByText("test.txt", "one\ntwo")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(0)

        HelixRegisterManager.recordMacro('a', "@I*<esc>")

        // Record "bQ that replays "aq and then moves down
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('b', editor)
        HelixKeyHandler.handleKey('Q', editor)
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('a', editor)
        HelixKeyHandler.handleKey('q', editor)
        HelixKeyHandler.handleKey('j', editor)
        HelixKeyHandler.handleKey('Q', editor)

        HelixRegisterManager.getMacro('b') shouldBe "@\"aqj"
        editor.document.text shouldBe "*one\ntwo"

        // Replay "bq again on line 2
        HelixKeyHandler.handleKey('"', editor)
        HelixKeyHandler.handleKey('b', editor)
        HelixKeyHandler.handleKey('q', editor)
        editor.document.text shouldBe "*one\n*two"
    }

    fun testEmptyRecordingDoesNotClobberExistingMacro() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor

        HelixRegisterManager.recordMacro('@', "@dw")
        HelixKeyHandler.handleKey('Q', editor)
        HelixKeyHandler.handleKey('Q', editor)

        HelixRegisterManager.getMacro('@') shouldBe "@dw"
    }

    fun testRecordingEscapesAngleBracketsAndInsertSpecialKeys() {
        myFixture.configureByText("test.txt", "start")
        val editor = myFixture.editor

        HelixRegisterManager.set('x', HelixRegisterEntry("REG"))
        editor.caretModel.primaryCaret.moveToOffset(5)

        HelixKeyHandler.handleKey('Q', editor)
        HelixKeyHandler.handleKey('a', editor)
        typeInsertChar('<', editor)
        typeInsertChar('a', editor)
        typeInsertChar('b', editor)
        executeEditorAction(com.intellij.openapi.actionSystem.IdeActions.ACTION_EDITOR_BACKSPACE, editor)
        typeInsertChar('>', editor)
        executeEditorAction(com.intellij.openapi.actionSystem.IdeActions.ACTION_EDITOR_TAB, editor)
        executeEditorAction(com.intellij.openapi.actionSystem.IdeActions.ACTION_EDITOR_ENTER, editor)
        // C-r x in insert mode
        HelixKeyHandler.handleKey('\u0012', editor)
        HelixKeyHandler.handleKey('x', editor)
        HelixEscapeHandler.handleEscape(editor)
        HelixKeyHandler.handleKey('Q', editor)

        val recorded = HelixRegisterManager.getMacro('@')
        recorded.shouldNotBeNull()
        recorded shouldBe "@a<lt>ab<backspace><gt><tab><ret><C-r>x<esc>"

        // Replay recorded macro on a fresh buffer
        myFixture.configureByText("replay.txt", "begin")
        val replayEditor = myFixture.editor
        replayEditor.caretModel.primaryCaret.moveToOffset(5)
        HelixKeyHandler.handleKey('q', replayEditor).shouldBeTrue()
        replayEditor.document.text shouldBe "begin<a>    \nREG"
    }

    private fun typeInsertChar(charTyped: Char, editor: com.intellij.openapi.editor.Editor) {
        val raw = com.intellij.openapi.editor.actionSystem.TypedAction.getInstance().rawHandler
        val wrapped = if (raw is HelixTypedActionHandler) raw else HelixTypedActionHandler(raw)
        val dataContext = com.intellij.openapi.actionSystem.impl.SimpleDataContext.builder()
            .add(com.intellij.openapi.actionSystem.CommonDataKeys.EDITOR, editor)
            .add(com.intellij.openapi.actionSystem.CommonDataKeys.PROJECT, editor.project)
            .build()
        wrapped.execute(editor, charTyped, dataContext)
    }

    private fun executeEditorAction(actionId: String, editor: com.intellij.openapi.editor.Editor) {
        val handler = com.intellij.openapi.editor.actionSystem.EditorActionManager.getInstance()
            .getActionHandler(actionId)
        val wrapped = if (handler is HelixEditorActionHandler) handler else HelixEditorActionHandler(actionId, handler)
        val dataContext = com.intellij.openapi.actionSystem.impl.SimpleDataContext.builder()
            .add(com.intellij.openapi.actionSystem.CommonDataKeys.EDITOR, editor)
            .add(com.intellij.openapi.actionSystem.CommonDataKeys.PROJECT, editor.project)
            .build()
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(editor.project) {
            wrapped.execute(editor, editor.caretModel.primaryCaret, dataContext)
        }
    }

    fun testMacroExecutorInsertModeSpecialKeysDirect() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(5)

        HelixMacroExecutor.execute("@a<A-backspace>hi<tab>there<ret>next<del><esc>", editor).shouldBeTrue()
        editor.document.text shouldBe "hi  there\nnextorld"
    }

    fun testMacroCommandPaletteItems() {
        val recordCmd = HelixCommands.COMMANDS.firstOrNull { it.name == "record-macro" }
        recordCmd.shouldNotBeNull()
        recordCmd.aliases shouldBe listOf("macro-record")

        val replayCmd = HelixCommands.COMMANDS.firstOrNull { it.name == "replay-macro" }
        replayCmd.shouldNotBeNull()
        replayCmd.aliases shouldBe listOf("macro-play", "playback-macro")
    }

    fun testMacroCommandsExecutionNativeAndLegacy() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        // HELIX_NATIVE: :record-macro starts/stops native recording, :replay-macro falls back if empty
        HelixCommands.execute("record-macro", editor)
        HelixMacroRecorder.isRecording.shouldBeTrue()
        HelixCommands.execute(":macro-record", editor)
        HelixMacroRecorder.isRecording.shouldBeFalse()
        HelixCommands.execute("replay-macro", editor)
        executedActions shouldContainExactly listOf("PlaybackLastMacro")

        // IDE_ACTION_MACRO: delegates to IDE actions
        executedActions.clear()
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO
        HelixCommands.execute("record-macro", editor)
        HelixCommands.execute(":macro-record", editor)
        HelixCommands.execute("replay-macro", editor)
        HelixCommands.execute(":macro-play", editor)
        HelixCommands.execute(":playback-macro", editor)

        executedActions shouldContainExactly listOf(
            "StartStopMacroRecording",
            "StartStopMacroRecording",
            "PlaybackLastMacro",
            "PlaybackLastMacro",
            "PlaybackLastMacro",
        )
    }

    fun testMacroEventDispatcherInterceptionAtKeyPressed() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val dispatcher = HelixEventDispatcher()

        val shiftQEvent = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            KeyEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_Q,
            'Q',
        )

        // HELIX_NATIVE: Shift+Q starts recording, subsequent KEY_TYPED 'Q' is suppressed and NOT recorded
        dispatcher.dispatch(shiftQEvent).shouldBeTrue()
        shiftQEvent.isConsumed.shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeTrue()

        val typedHandler = HelixTypedActionHandler(null)
        typedHandler.execute(editor, 'Q', DataContext.EMPTY_CONTEXT)
        HelixMacroRecorder.getCurrentCanonicalMacro() shouldBe "@"
        HelixMacroRecorder.stopRecording()

        // Preserves "a selectedRegister across "aQ via EventDispatcher
        HelixStateManager.getOrCreate(editor).setSelectedRegister('a')
        val shiftQNamed = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            KeyEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_Q,
            'Q',
        )
        dispatcher.dispatch(shiftQNamed).shouldBeTrue()
        HelixMacroRecorder.isRecording.shouldBeTrue()
        HelixMacroRecorder.activeRegister shouldBe 'a'
        HelixMacroRecorder.stopRecording()

        // IDE_ACTION_MACRO: delegates once and consumes subsequent KEY_TYPED 'Q'
        HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO
        val shiftQLegacy = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            KeyEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_Q,
            'Q',
        )
        dispatcher.dispatch(shiftQLegacy).shouldBeTrue()
        executedActions shouldContainExactly listOf("StartStopMacroRecording")
        typedHandler.execute(editor, 'Q', DataContext.EMPTY_CONTEXT)
        executedActions shouldContainExactly listOf("StartStopMacroRecording")
    }

    fun testMacroEventDispatcherDoesNotInterceptWhenPendingSequence() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setPendingSequence("r")

        val dispatcher = HelixEventDispatcher()
        val shiftQEvent = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            KeyEvent.SHIFT_DOWN_MASK,
            KeyEvent.VK_Q,
            'Q',
        )

        val handled = dispatcher.dispatch(shiftQEvent)
        handled.shouldBeFalse()
        shiftQEvent.isConsumed.shouldBeFalse()
        HelixMacroRecorder.isRecording.shouldBeFalse()
        executedActions.isEmpty().shouldBeTrue()
    }

    fun testMacroPickerCommandPaletteItems() {
        val macrosCmd = HelixCommands.COMMANDS.firstOrNull { it.name == "macros" }
        macrosCmd.shouldNotBeNull()
        macrosCmd.aliases shouldBe listOf("macro", "macro-picker")
    }

    fun testMacroPickerCommandsExecution() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        // Executing :macros, :macro, and :macro-picker should complete safely without throwing in headless mode
        HelixCommands.execute("macros", editor)
        HelixCommands.execute(":macro", editor)
        HelixCommands.execute(":macro-picker", editor)
    }

    fun testMacroPickerActionRegistration() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        val actionManager = ActionManager.getInstance()
        actionManager.getAction("jp.titze.intellij.helix.macrosPicker").shouldNotBeNull()

        val registeredCmd = HelixCommandRegistry.get("macro_picker")
        registeredCmd.shouldNotBeNull()

        // Calling showMacrosPicker should run safely in headless mode
        HelixActions.showMacrosPicker(editor)
    }

    fun testMacroItemFormattingAndMatching() {
        val macro = ActionMacro("IndentLine")
        macro.appendAction("EditorIndentLineOrSelection")
        macro.appendKeyPressed('x', 0, 0)
        macro.appendShortcut("alt O")

        val item = HelixMacroItem.fromActionMacro(macro)
        item.name shouldBe "IndentLine"
        item.isRecent shouldBe false
        item.actionCount shouldBe 3
        item.badgeText shouldBe "M"
        item.isHelixMacro.shouldBeFalse()
        item.previewText.contains("EditorIndentLineOrSelection").shouldBeTrue()
        item.previewText.contains("\"x\"").shouldBeTrue()
        item.previewText.contains("alt O").shouldBeTrue()

        item.matches("").shouldBeTrue()
        item.matches("indent").shouldBeTrue()
        item.matches("EditorIndent").shouldBeTrue()
        item.matches("alt O").shouldBeTrue()
        item.matches("nonexistent").shouldBeFalse()
    }

    fun testMacroItemNoNameFormatting() {
        val emptyMacro = ActionMacro()
        val item = HelixMacroItem.fromActionMacro(emptyMacro)
        item.name shouldBe "<noname>"
        item.isRecent shouldBe true
        item.badgeText shouldBe "REC"
        item.actionCount shouldBe 0
        item.previewText shouldBe "(empty)"

        val nonameMacro = ActionMacro("<noname>")
        val nonameItem = HelixMacroItem.fromActionMacro(nonameMacro)
        nonameItem.name shouldBe "<noname>"
        nonameItem.isRecent shouldBe true
    }

    fun testHelixRegisterMacroItemsGetAllMacrosPlayAndTomlSnippet() {
        myFixture.configureByText("test.txt", "one two")
        val editor = myFixture.editor

        HelixRegisterManager.recordMacro('@', "@wd")
        HelixRegisterManager.recordMacro('a', "@f\"mi\"cfoo<esc>\\")

        val allMacros = HelixMacroManager.getAllMacros()
        val defaultItem = allMacros.first { it.register == '@' }
        defaultItem.isHelixMacro.shouldBeTrue()
        defaultItem.badgeText shouldBe "@"
        defaultItem.macroText shouldBe "@wd"
        defaultItem.toTomlBindingSnippet() shouldBe "\"<key>\" = \"@wd\""

        val namedItem = allMacros.first { it.register == 'a' }
        namedItem.isHelixMacro.shouldBeTrue()
        namedItem.badgeText shouldBe "@a"
        namedItem.matches("@a").shouldBeTrue()
        namedItem.toTomlBindingSnippet("space m") shouldBe
            "\"space m\" = \"@f\\\"mi\\\"cfoo<esc>\\\\\""

        // Play Helix macro item directly via HelixMacroManager.playMacro
        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixMacroManager.playMacro(defaultItem, count = 1, editor = editor)
        editor.document.text shouldBe "two"

        // IDE macro TOML snippet formatting
        val ideItem = HelixMacroItem.fromActionMacro(ActionMacro("FormatAll"))
        ideItem.toTomlBindingSnippet() shouldBe "\"<key>\" = \":action Macro.FormatAll\""
    }

    fun testMacroExecutorTokenParsing() {
        val tokens = HelixMacroExecutor.parseMacro("@f\"lmi\"<ret><esc><lt><gt>")
        tokens.size shouldBe 10
        (tokens[0] as HelixMacroToken.TypedChar).char shouldBe 'f'
        (tokens[1] as HelixMacroToken.TypedChar).char shouldBe '"'
        (tokens[2] as HelixMacroToken.TypedChar).char shouldBe 'l'
        (tokens[3] as HelixMacroToken.TypedChar).char shouldBe 'm'
        (tokens[4] as HelixMacroToken.TypedChar).char shouldBe 'i'
        (tokens[5] as HelixMacroToken.TypedChar).char shouldBe '"'
        (tokens[6] as HelixMacroToken.SpecialStroke).stroke.keyCode shouldBe KeyEvent.VK_ENTER
        (tokens[7] as HelixMacroToken.SpecialStroke).stroke.keyCode shouldBe KeyEvent.VK_ESCAPE
        (tokens[8] as HelixMacroToken.TypedChar).char shouldBe '<'
        (tokens[9] as HelixMacroToken.TypedChar).char shouldBe '>'
    }

    fun testMacroExecutorInlineExecution() {
        myFixture.configureByText("test.txt", "val msg = \"hello world\"")
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(0)

        val success = HelixMacroExecutor.execute("@f\"lmi\"", editor)
        success.shouldBeTrue()
        editor.selectionModel.selectedText shouldBe "hello world"
    }

    fun testMacroExecutorViaCommandRegistry() {
        myFixture.configureByText("test.txt", "val msg = \"helix rocks\"")
        val editor = myFixture.editor
        editor.caretModel.moveToOffset(0)

        val success = HelixCommandRegistry.execute("@f\"lmi\"", editor)
        success.shouldBeTrue()
        editor.selectionModel.selectedText shouldBe "helix rocks"
    }
}
