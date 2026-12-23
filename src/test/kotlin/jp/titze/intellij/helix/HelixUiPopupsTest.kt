// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix

import com.intellij.ide.KeyboardAwareFocusOwner
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.CollectionListModel
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixCaretUtils
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.action.HelixVisualToggleActions
import jp.titze.intellij.helix.command.HelixCommandPopup
import jp.titze.intellij.helix.command.HelixCommands
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixDebugKeymap
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixSpaceKeymap
import jp.titze.intellij.helix.keymap.HelixWindowKeymap
import jp.titze.intellij.helix.motion.HelixMotionHistory
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.register.HelixYankHistoryService
import jp.titze.intellij.helix.register.HelixYankSourceKind
import jp.titze.intellij.helix.search.GlobalSearchBatch
import jp.titze.intellij.helix.search.GlobalSearchContextSnippet
import jp.titze.intellij.helix.search.GlobalSearchMatch
import jp.titze.intellij.helix.search.GlobalSearchOptions
import jp.titze.intellij.helix.search.HelixProjectSearchService
import jp.titze.intellij.helix.search.SearchCaseMode
import jp.titze.intellij.helix.settings.HelixBufferPickerMode
import jp.titze.intellij.helix.settings.HelixDiagnosticsPickerMode
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixGlobalSearchPickerMode
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixLineNumberMode
import jp.titze.intellij.helix.settings.HelixScratchSplitMode
import jp.titze.intellij.helix.settings.HelixSearchUiMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.BufferPickerItem
import jp.titze.intellij.helix.ui.DirectoryFileItem
import jp.titze.intellij.helix.ui.FileDiagnosticItem
import jp.titze.intellij.helix.ui.HelixBufferPickerPopup
import jp.titze.intellij.helix.ui.HelixDiagnosticsPickerPopup
import jp.titze.intellij.helix.ui.HelixDirectoryFilePickerPopup
import jp.titze.intellij.helix.ui.HelixGlobalSearchPopup
import jp.titze.intellij.helix.ui.HelixListUI
import jp.titze.intellij.helix.ui.HelixMacrosPopup
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixPromptRegisterHelper
import jp.titze.intellij.helix.ui.HelixPromptType
import jp.titze.intellij.helix.ui.HelixRegexPreviewHighlighter
import jp.titze.intellij.helix.ui.HelixRegistersPopup
import jp.titze.intellij.helix.ui.HelixSearchPopup
import jp.titze.intellij.helix.ui.HelixSelectRegexPopup
import jp.titze.intellij.helix.ui.HelixStatusBarWidget
import jp.titze.intellij.helix.ui.HelixStatusBarWidgetFactory
import jp.titze.intellij.helix.ui.HelixUndotreePopup
import jp.titze.intellij.helix.ui.HelixWhichKeyMenus
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup
import jp.titze.intellij.helix.ui.HelixYankHistoryPopup
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent

class HelixUiPopupsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixRegisterManager.clear()
        HelixMotionHistory.lastMotion = null
        HelixInsertTracker.reset()
        HelixKeymapManager.resetToDefaults()
        HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.HELIX_NATIVE
        HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.HELIX_NATIVE
        HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
        HelixSettings.instance.yankHistoryMaxEntries = HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES
        HelixSettings.instance.yankHistoryIncludeDeletes = false
        HelixSettings.instance.pasteCycleEnabled = true
        HelixBufferPickerPopup.isShowing = false
        HelixBufferPickerPopup.fileOpener = null
        HelixBufferPickerPopup.bufferCloser = null
        HelixDiagnosticsPickerPopup.isShowing = false
        HelixDiagnosticsPickerPopup.diagnosticJumper = null
        HelixGlobalSearchPopup.isShowing = false
        HelixGlobalSearchPopup.fileOpener = null
        HelixProjectSearchService.resetForTesting()
        HelixYankHistoryPopup.isShowing = false
        HelixSpaceKeymap.lastPickerChar = null
        HelixWhichKeyPopup.hide()
        HelixSearchPopup.cancelActive()
        HelixSelectRegexPopup.cancelActive()
    }

    override fun tearDown() {
        HelixWhichKeyPopup.hide()
        HelixSearchPopup.cancelActive()
        HelixSelectRegexPopup.cancelActive()
        HelixBufferPickerPopup.isShowing = false
        HelixBufferPickerPopup.fileOpener = null
        HelixBufferPickerPopup.bufferCloser = null
        HelixDiagnosticsPickerPopup.isShowing = false
        HelixDiagnosticsPickerPopup.diagnosticJumper = null
        HelixGlobalSearchPopup.isShowing = false
        HelixGlobalSearchPopup.fileOpener = null
        HelixProjectSearchService.resetForTesting()
        HelixYankHistoryPopup.isShowing = false
        HelixSpaceKeymap.lastPickerChar = null
        HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.HELIX_NATIVE
        HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.HELIX_NATIVE
        HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
        HelixSettings.instance.yankHistoryMaxEntries = HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES
        HelixSettings.instance.yankHistoryIncludeDeletes = false
        HelixSettings.instance.pasteCycleEnabled = true
        if (myFixture.editor != null && !myFixture.editor.isDisposed) {
            HelixRegexPreviewHighlighter.clear(myFixture.editor)
        }
        HelixRegisterManager.clear()
        HelixMotionHistory.lastMotion = null
        HelixInsertTracker.reset()
        HelixKeymapManager.resetToDefaults()
        super.tearDown()
    }

    fun testSpaceMenuChords() {
        myFixture.configureByText("test.txt", "sample text for space testing")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Press ' ' begins chord
        HelixKeyHandler.handleKey(' ', editor)
        state.pendingSequence shouldBe " "

        // Second key clears chord and executes handler
        HelixKeyHandler.handleKey('y', editor)
        state.pendingSequence.isEmpty().shouldBeTrue()
    }

    fun testWhichKeyChordsSequenceReset() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        HelixKeyHandler.handleKey('g', editor)
        state.pendingSequence shouldBe "g"

        HelixKeyHandler.handleKey('h', editor) // move line start
        state.pendingSequence.isEmpty().shouldBeTrue()
    }

    fun testHelixCommandPopupMatchingAndExecution() {
        myFixture.configureByText("test.txt", "line 1\nline 2")
        val editor = myFixture.editor

        // Verify command item matching
        val writeCmd = HelixCommandPopup.COMMANDS.first { it.name == "write" }
        writeCmd.matches("w").shouldBeTrue()
        writeCmd.matches("write").shouldBeTrue()
        writeCmd.matches("unknown_xyz").shouldBeFalse()

        // Verify colon triggering HelixCommandPopup.show in tests without throwing
        HelixKeyHandler.handleKey(':', editor)
        // Execute command directly
        HelixCommandPopup.executeCommand("format", editor)
    }

    fun testHelixCommandFilterRelevanceRanking() {
        // "reg" should rank registers (alias "reg") above fold (alias "collapse-region")
        val regMatches = HelixCommands.filterCommands("reg")
        regMatches.isNotEmpty().shouldBeTrue()
        regMatches.first().name shouldBe "registers"
        regMatches.first().aliases.contains("reg").shouldBeTrue()

        // ":reg" with colon prefix should also rank registers first
        val colonRegMatches = HelixCommands.filterCommands(":reg")
        colonRegMatches.first().name shouldBe "registers"

        // "w" should rank write (alias "w") first
        val wMatches = HelixCommands.filterCommands("w")
        wMatches.first().name shouldBe "write"

        // "q" should rank quit (alias "q") first
        val qMatches = HelixCommands.filterCommands("q")
        qMatches.first().name shouldBe "quit"

        // Exact name "jumps" should rank jumps first
        val jumpsMatches = HelixCommands.filterCommands("jumps")
        jumpsMatches.first().name shouldBe "jumps"
    }

    fun testHelixSettingsSearchUiMode() {
        val settings = HelixSettings.instance
        val original = settings.searchUiMode

        try {
            settings.searchUiMode = HelixSearchUiMode.STOCK_HELIX
            settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX

            settings.searchUiMode = HelixSearchUiMode.POPUP
            settings.searchUiMode shouldBe HelixSearchUiMode.POPUP
        } finally {
            settings.searchUiMode = original
        }
    }

    fun testHelixCommandToggleSearchUi() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        val original = settings.searchUiMode

        try {
            settings.searchUiMode = HelixSearchUiMode.STOCK_HELIX
            HelixCommandPopup.executeCommand("toggle-search-ui", editor)
            settings.searchUiMode shouldBe HelixSearchUiMode.POPUP

            HelixCommandPopup.executeCommand("toggle-search-ui", editor)
            settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX

            HelixCommandPopup.executeCommand("set search-ui=popup", editor)
            settings.searchUiMode shouldBe HelixSearchUiMode.POPUP

            HelixCommandPopup.executeCommand("set search-ui=inline", editor)
            settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX
        } finally {
            settings.searchUiMode = original
        }
    }

    fun testHelixCommandLineNavigationMode() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        val original = settings.lineNavigationMode

        try {
            settings.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
            HelixCommandPopup.executeCommand("toggle-line-nav", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

            HelixCommandPopup.executeCommand("toggle-line-nav", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD

            HelixCommandPopup.executeCommand("set line-nav=vim", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

            HelixCommandPopup.executeCommand("set line-nav=helix", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD

            HelixCommandPopup.executeCommand("set-line-nav-vim", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

            HelixCommandPopup.executeCommand("set-line-nav-helix", editor)
            settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD
        } finally {
            settings.lineNavigationMode = original
        }
    }

    fun testWhichKeyGotoMenuReflectsLineNavigationMode() {
        val settings = HelixSettings.instance
        val original = settings.lineNavigationMode

        try {
            settings.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
            val (_, helixItems) = HelixWhichKeyMenus.getMenu("g") ?: error("g menu not found")
            val helixJ = helixItems.first { it.key == "j" }
            val helixK = helixItems.first { it.key == "k" }
            helixJ.label shouldBe "Move down line"
            helixJ.helixCommand shouldBe "move_line_down"
            helixK.label shouldBe "Move up line"
            helixK.helixCommand shouldBe "move_line_up"

            settings.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
            val (_, vimItems) = HelixWhichKeyMenus.getMenu("g") ?: error("g menu not found")
            val vimJ = vimItems.first { it.key == "j" }
            val vimK = vimItems.first { it.key == "k" }
            vimJ.label shouldBe "Move down visual line"
            vimJ.helixCommand shouldBe "move_visual_line_down"
            vimK.label shouldBe "Move up visual line"
            vimK.helixCommand shouldBe "move_visual_line_up"
        } finally {
            settings.lineNavigationMode = original
        }
    }

    fun testPromptBarComponentCreation() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        val bar = HelixPromptBar.getOrCreate(editor)
        bar.shouldNotBeNull()
        HelixPromptBar.getOrCreate(editor) shouldBeSameInstanceAs bar

        bar.show(HelixPromptType.SEARCH)
        bar.isVisible.shouldBeTrue()

        bar.cancelAndClose()
        bar.isVisible.shouldBeFalse()
    }

    fun testHelixWhichKeyPopupPositionCalculation() {
        // Normal dimensions: 1000x800 viewport, 300x200 popup, margin 20
        val pos = HelixWhichKeyPopup.calculatePopupPosition(
            viewWidth = 1000,
            viewHeight = 800,
            prefWidth = 300,
            prefHeight = 200,
            visibleX = 0,
            visibleY = 0,
            marginX = 20,
            marginY = 20,
        )
        pos.x shouldBe 680 // 1000 - 300 - 20
        pos.y shouldBe 580 // 800 - 200 - 20

        // With viewport offset: visibleX = 50, visibleY = 100
        val posWithOffset = HelixWhichKeyPopup.calculatePopupPosition(
            viewWidth = 1000,
            viewHeight = 800,
            prefWidth = 300,
            prefHeight = 200,
            visibleX = 50,
            visibleY = 100,
            marginX = 20,
            marginY = 20,
        )
        posWithOffset.x shouldBe 730 // 50 + 680
        posWithOffset.y shouldBe 680 // 100 + 580

        // Very small viewport (smaller than popup) clamps to 0 offset
        val posClamped = HelixWhichKeyPopup.calculatePopupPosition(
            viewWidth = 200,
            viewHeight = 150,
            prefWidth = 300,
            prefHeight = 200,
            visibleX = 0,
            visibleY = 0,
            marginX = 20,
            marginY = 20,
        )
        posClamped.x shouldBe 0
        posClamped.y shouldBe 0
    }

    fun testHelixWhichKeyPopupTriggerAndHide() {
        myFixture.configureByText("test.txt", "line 1\nline 2\n")
        val editor = myFixture.editor

        // Typing space or g should trigger which-key show safely without throwing
        HelixWhichKeyPopup.show(editor, " ")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "g")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "m")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "[")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "]")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "z")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "Z")
        HelixWhichKeyPopup.hide()

        HelixWhichKeyPopup.show(editor, "C-w")
        HelixWhichKeyPopup.hide()
        HelixWhichKeyPopup.isShowing() shouldBe false
    }

    fun testTerminalAndShCommandExecution() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor
        var executedAction: String? = null
        val originalExecutor = HelixActionDelegate.actionExecutor

        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedAction = actionId
                true
            }

            HelixCommandPopup.executeCommand("terminal", editor)
            executedAction shouldBe "ActivateTerminalToolWindow"

            executedAction = null
            HelixCommandPopup.executeCommand("sh", editor)
            executedAction shouldBe "ActivateTerminalToolWindow"

            val terminalCmd = HelixCommandPopup.COMMANDS.first { it.name == "terminal" }
            terminalCmd.aliases.contains("sh").shouldBeTrue()
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testDirectoryCommandsCdAndPwd() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        jp.titze.intellij.helix.command.HelixDirectoryManager.reset()
        val initialDir = jp.titze.intellij.helix.command.HelixDirectoryManager.getCurrentDirectory(editor)

        val pwdMsg = jp.titze.intellij.helix.command.HelixDirectoryManager.printWorkingDirectory(editor)
        pwdMsg shouldBe "Working directory: $initialDir"

        val tempDir = java.io.File(System.getProperty("java.io.tmpdir")).canonicalPath
        val cdMsg = jp.titze.intellij.helix.command.HelixDirectoryManager.changeDirectory(tempDir, editor)
        cdMsg shouldBe "Working directory changed to: $tempDir"
        jp.titze.intellij.helix.command.HelixDirectoryManager.getCurrentDirectory(editor) shouldBe tempDir

        // Test cd - returns to previous directory
        val cdBackMsg = jp.titze.intellij.helix.command.HelixDirectoryManager.changeDirectory("-", editor)
        cdBackMsg shouldBe "Working directory changed to: $initialDir"
        jp.titze.intellij.helix.command.HelixDirectoryManager.getCurrentDirectory(editor) shouldBe initialDir

        // Test non-existent directory
        val invalidMsg = jp.titze.intellij.helix.command.HelixDirectoryManager
            .changeDirectory("/non_existent_path_xyz_123", editor)
        invalidMsg shouldBe "Directory not found: /non_existent_path_xyz_123"

        jp.titze.intellij.helix.command.HelixDirectoryManager.reset()
    }

    fun testSpaceMenuNewParityChords() {
        myFixture.configureByText("test.txt", "test content")
        val editor = myFixture.editor

        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // Space + 'c' (toggle comment)
            HelixSpaceKeymap.handle('c', editor).shouldBeTrue()
            executedActions.contains("CommentByLineComment").shouldBeTrue()

            // Space + 'C' (toggle block comment)
            HelixSpaceKeymap.handle('C', editor).shouldBeTrue()
            executedActions.contains("CommentByBlockComment").shouldBeTrue()

            // Space + 'h' (usages)
            HelixSpaceKeymap.handle('h', editor).shouldBeTrue()

            // Space + 'k' (hover documentation)
            HelixSpaceKeymap.handle('k', editor).shouldBeTrue()
            executedActions.contains("QuickJavaDoc").shouldBeTrue()

            // Space + 'e' (project tree)
            HelixSpaceKeymap.handle('e', editor).shouldBeTrue()
            executedActions.contains("ActivateProjectToolWindow").shouldBeTrue()

            // Space + '.' (select in project)
            HelixSpaceKeymap.handle('.', editor).shouldBeTrue()
            executedActions.contains("SelectInProjectView").shouldBeTrue()

            // Space + 'g' (git changes)
            HelixSpaceKeymap.handle('g', editor).shouldBeTrue()

            // Space + 'f' (file picker)
            HelixSpaceKeymap.handle('f', editor).shouldBeTrue()
            executedActions.contains("GotoFile").shouldBeTrue()
            HelixSpaceKeymap.lastPickerChar shouldBe 'f'

            // Space + 'F' (file picker in current directory)
            HelixDirectoryFilePickerPopup.isShowing = false
            HelixSpaceKeymap.handle('F', editor).shouldBeTrue()
            HelixDirectoryFilePickerPopup.isShowing.shouldBeTrue()
            HelixSpaceKeymap.lastPickerChar shouldBe 'F'

            // Space + ''' (last picker - repeats 'F')
            HelixDirectoryFilePickerPopup.isShowing = false
            HelixSpaceKeymap.handle('\'', editor).shouldBeTrue()
            HelixDirectoryFilePickerPopup.isShowing.shouldBeTrue()

            // Hover command palette execution
            executedActions.clear()
            HelixCommands.execute("hover", editor)
            executedActions.contains("QuickJavaDoc").shouldBeTrue()
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testWhichKeyMultiColumnLayoutForLargeMenus() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: return
        val panel = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor, maxHeight = 400)
        panel.shouldNotBeNull()
        (panel.preferredSize.width >= 500).shouldBeTrue()
    }

    fun testWhichKeySingleColumnLayoutForSmallMenus() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val (matchTitle, matchItems) = HelixWhichKeyMenus.getMenu("m") ?: return
        val panel = HelixWhichKeyPopup.createWhichKeyPanel(matchTitle, matchItems, editor, maxHeight = 600)
        panel.shouldNotBeNull()
        (panel.preferredSize.width < 500).shouldBeTrue()
    }

    fun testWhichKeyKeyboardScrolling() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: return
        val panel = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor, maxHeight = 200)

        val scrollPane = panel.components.filterIsInstance<com.intellij.ui.components.JBScrollPane>().first()
        val scrollBar = scrollPane.verticalScrollBar
        scrollBar.isOpaque.shouldBeFalse()
        scrollBar.ui.shouldBeInstanceOf<jp.titze.intellij.helix.ui.HelixScrollBarUI>()

        val keyListener = panel.keyListeners.first()

        // Down arrow
        val downEvent = KeyEvent(
            panel,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_DOWN,
            KeyEvent.CHAR_UNDEFINED,
        )
        keyListener.keyPressed(downEvent)
        downEvent.isConsumed.shouldBeTrue()

        // Page down
        val pageDownEvent = KeyEvent(
            panel,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_PAGE_DOWN,
            KeyEvent.CHAR_UNDEFINED,
        )
        keyListener.keyPressed(pageDownEvent)
        pageDownEvent.isConsumed.shouldBeTrue()

        // Home
        val homeEvent = KeyEvent(
            panel,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_HOME,
            KeyEvent.CHAR_UNDEFINED,
        )
        keyListener.keyPressed(homeEvent)
        homeEvent.isConsumed.shouldBeTrue()
        scrollBar.value shouldBe 0
    }

    fun testWhichKeyItemDataModelAndSnakeCaseCommands() {
        val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: error("Missing space menu")
        spaceTitle shouldBe "SPACE MENU"
        val filePicker = spaceItems.first { it.key == "f" }
        filePicker.label shouldBe "File picker"
        filePicker.helixCommand shouldBe "file_picker"
        filePicker.intelliJAction shouldBe "GotoFile"
        filePicker.description shouldBe "file_picker"

        val filePickerCurDir = spaceItems.first { it.key == "F" }
        filePickerCurDir.label shouldBe "Current dir file picker"
        filePickerCurDir.helixCommand shouldBe "file_picker_in_current_directory"
        filePickerCurDir.intelliJAction shouldBe ""
        filePickerCurDir.description shouldBe "file_picker_in_current_directory"

        val yankToClipboard = spaceItems.first { it.key == "y" }
        yankToClipboard.helixCommand shouldBe "yank_to_clipboard"

        val yankMain = spaceItems.first { it.key == "Y" }
        yankMain.helixCommand shouldBe "yank_main_selection_to_clipboard"

        // Ensure all commands follow Helix snake_case convention
        val regex = Regex("^[a-z0-9_]+( <[a-z0-9_]+>)*$")
        for (item in spaceItems) {
            if (item.helixCommand.isNotEmpty()) {
                val matches = regex.matches(item.helixCommand)
                matches.shouldBeTrue()
            }
        }
    }

    fun testGotoWhichKeyMenuContainsDeclarationAndDefinition() {
        val (title, items) = HelixWhichKeyMenus.getMenu("g") ?: error("Missing goto menu")
        title shouldBe "GOTO MENU"
        val defItem = items.first { it.key == "d" }
        defItem.label shouldBe "Goto definition"
        defItem.helixCommand shouldBe "goto_definition"
        defItem.intelliJAction shouldBe "GotoDeclaration"

        val declItem = items.first { it.key == "D" }
        declItem.label shouldBe "Goto declaration"
        declItem.helixCommand shouldBe "goto_declaration"
        declItem.intelliJAction shouldBe "GotoDeclarationOnly"
    }

    fun testHelixSettingsWhichKeyOptions() {
        val settings = HelixSettings.instance
        val originalEnabled = settings.enableWhichKeyPopups
        val originalMode = settings.whichKeyHintMode

        try {
            settings.enableWhichKeyPopups = false
            settings.enableWhichKeyPopups.shouldBeFalse()
            settings.enableWhichKeyPopups = true
            settings.enableWhichKeyPopups.shouldBeTrue()

            settings.whichKeyHintMode = jp.titze.intellij.helix.settings.WhichKeyHintMode.INTELLIJ_ACTION
            settings.whichKeyHintMode shouldBe jp.titze.intellij.helix.settings.WhichKeyHintMode.INTELLIJ_ACTION

            settings.whichKeyHintMode = jp.titze.intellij.helix.settings.WhichKeyHintMode.HELIX_COMMAND
            settings.whichKeyHintMode shouldBe jp.titze.intellij.helix.settings.WhichKeyHintMode.HELIX_COMMAND
        } finally {
            settings.enableWhichKeyPopups = originalEnabled
            settings.whichKeyHintMode = originalMode
        }
    }

    fun testWhichKeyPanelTabKeyTogglesHintMode() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: return
        val panel = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)

        val keyListener = panel.keyListeners.first()
        val tabEvent = KeyEvent(
            panel,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_TAB,
            '\t',
        )
        keyListener.keyPressed(tabEvent)
        tabEvent.isConsumed.shouldBeTrue()
    }

    fun testHelixWhichKeyDisabledSetting() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        val original = settings.enableWhichKeyPopups

        try {
            settings.enableWhichKeyPopups = false
            HelixWhichKeyPopup.show(editor, " ")
            HelixWhichKeyPopup.isShowing().shouldBeFalse()
        } finally {
            settings.enableWhichKeyPopups = original
        }
    }

    fun testHelixWhichKeyPopupToggleHintModeMethod() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: return
        val panel = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
        panel.shouldNotBeNull()

        // Calling toggleHintMode invokes the registered action
        HelixWhichKeyPopup.toggleHintMode().shouldBeTrue()
        HelixWhichKeyPopup.toggleHintMode().shouldBeTrue()
    }

    fun testWhichKeyCancellationViaEscapeAndStateCleanup() {
        myFixture.configureByText("test.txt", "line 1\nline 2\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Show Which-Key popup with " " prefix
        state.setPendingSequence(" ")
        HelixWhichKeyPopup.show(editor, " ")
        HelixWhichKeyPopup.isShowing(" ").shouldBeTrue()
        state.pendingSequence shouldBe " "

        // Dispatch Escape event via HelixEventDispatcher
        val dispatcher = HelixEventDispatcher()
        val escEvent = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        val handled = dispatcher.dispatch(escEvent)
        handled.shouldBeTrue()
        escEvent.isConsumed.shouldBeTrue()
        HelixWhichKeyPopup.isShowing().shouldBeFalse()
        state.pendingSequence shouldBe ""
    }

    fun testWhichKeyDismissalAllowsSingleEscapeModeExit() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Enter INSERT mode
        state.setMode(HelixMode.INSERT)
        state.mode shouldBe HelixMode.INSERT

        // Show WhichKey popup (e.g. C-r register insertion)
        state.setPendingSequence("C-r")
        HelixWhichKeyPopup.show(editor, "C-r")
        HelixWhichKeyPopup.isShowing("C-r").shouldBeTrue()

        // Cancel WhichKey popup via Escape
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
        HelixWhichKeyPopup.isShowing().shouldBeFalse()
        state.pendingSequence shouldBe ""
        state.mode shouldBe HelixMode.INSERT

        // Next Escape in editor should IMMEDIATELY return to NORMAL mode on 1st press
        val escEvent2 = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        dispatcher.dispatch(escEvent2).shouldBeTrue()
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testWhichKeySubmenuCancellationViaCtrlC() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        // Show Refactor submenu " m"
        state.setPendingSequence(" m")
        HelixWhichKeyPopup.show(editor, " m")
        HelixWhichKeyPopup.isShowing(" m").shouldBeTrue()

        // Cancel via Ctrl-C
        val dispatcher = HelixEventDispatcher()
        val ctrlC = KeyEvent(
            editor.contentComponent,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            InputEvent.CTRL_DOWN_MASK,
            KeyEvent.VK_C,
            'c',
        )
        dispatcher.dispatch(ctrlC).shouldBeTrue()
        ctrlC.isConsumed.shouldBeTrue()
        HelixWhichKeyPopup.isShowing().shouldBeFalse()
        state.pendingSequence shouldBe ""
    }

    fun testWhichKeyKeyTypedPreservesPendingSequenceForExecution() {
        myFixture.configureByText("test.txt", "word1 word2 word3\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        editor.caretModel.moveToOffset(0)

        val originalCmd = HelixCommandRegistry.get("file_explorer")!!
        var spaceEExecuted = false
        HelixCommandRegistry.register("file_explorer", "File explorer") { _, _ ->
            spaceEExecuted = true
            true
        }

        try {
            state.setPendingSequence(" ")
            val (title, items) = HelixWhichKeyMenus.getMenu(" ", HelixMode.NORMAL)!!
            val panel = HelixWhichKeyPopup.createWhichKeyPanel(title, items, editor)
            val keyListener = panel.keyListeners.first()

            val keyEvent = KeyEvent(
                panel,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_UNDEFINED,
                'e',
            )
            keyListener.keyTyped(keyEvent)

            // If pending sequence had been wiped, 'e' would have moved the caret (move_next_word_end).
            // With the fix, 'space e' (file_explorer) must execute, caret must NOT move as 'e'.
            spaceEExecuted.shouldBeTrue()
            editor.caretModel.offset shouldBe 0
            state.pendingSequence shouldBe ""
        } finally {
            HelixCommandRegistry.register(
                originalCmd.id,
                originalCmd.description,
                originalCmd.intelliJAction,
                originalCmd.requiresWritable,
                originalCmd.action,
            )
        }
    }

    fun testWhichKeyColumnLayoutSettingAndPanelDimensions() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        val originalLayout = settings.whichKeyColumnLayout
        val originalMaxRows = settings.whichKeyMaxRows

        try {
            settings.whichKeyMaxRows = 0

            settings.whichKeyColumnLayout = jp.titze.intellij.helix.settings.WhichKeyColumnLayout.SINGLE_COLUMN
            val (spaceTitle, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: return
            val panel1Col = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            (panel1Col.preferredSize.width >= 260).shouldBeTrue()

            settings.whichKeyColumnLayout = jp.titze.intellij.helix.settings.WhichKeyColumnLayout.TWO_COLUMNS
            val panel2Cols = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            (panel2Cols.preferredSize.width >= 500).shouldBeTrue()
            (panel2Cols.preferredSize.width > panel1Col.preferredSize.width).shouldBeTrue()

            settings.whichKeyColumnLayout = jp.titze.intellij.helix.settings.WhichKeyColumnLayout.THREE_COLUMNS
            val panel3Cols = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            (panel3Cols.preferredSize.width > panel2Cols.preferredSize.width).shouldBeTrue()

            settings.whichKeyColumnLayout = jp.titze.intellij.helix.settings.WhichKeyColumnLayout.FOUR_COLUMNS
            val panel4Cols = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            (panel4Cols.preferredSize.width > panel3Cols.preferredSize.width).shouldBeTrue()

            // In Default / AUTO mode without maxRows constraint, space menu uses 3 columns
            settings.whichKeyColumnLayout = jp.titze.intellij.helix.settings.WhichKeyColumnLayout.AUTO
            val panelAuto = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            panelAuto.preferredSize.width shouldBe panel3Cols.preferredSize.width

            // Test Preferred Max Rows packing
            settings.whichKeyMaxRows = 8
            val panelMaxRows8 = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            panelMaxRows8.preferredSize.width shouldBe panel4Cols.preferredSize.width

            val targetRows2Cols = kotlin.math.ceil(spaceItems.size / 2.0).toInt()
            settings.whichKeyMaxRows = targetRows2Cols
            val panelMaxRows2Cols = HelixWhichKeyPopup.createWhichKeyPanel(spaceTitle, spaceItems, editor)
            panelMaxRows2Cols.preferredSize.width shouldBe panel2Cols.preferredSize.width

            // Test responsive width clamping: narrow maxWidth restricts column allocation
            val clampedPanel = HelixWhichKeyPopup.createWhichKeyPanel(
                spaceTitle,
                spaceItems,
                editor,
                maxHeight = 600,
                maxWidth = 600,
            )
            clampedPanel.preferredSize.width shouldBe panel2Cols.preferredSize.width
        } finally {
            settings.whichKeyColumnLayout = originalLayout
            settings.whichKeyMaxRows = originalMaxRows
        }
    }

    fun testOpenAndEditCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor

        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedActions.add(actionId)
                true
            }

            HelixCommandPopup.executeCommand("open", editor)
            executedActions.last() shouldBe "GotoFile"

            HelixCommandPopup.executeCommand("edit", editor)
            executedActions.last() shouldBe "GotoFile"

            HelixCommandPopup.executeCommand("e", editor)
            executedActions.last() shouldBe "GotoFile"

            HelixCommandPopup.executeCommand("file-picker", editor)
            executedActions.last() shouldBe "GotoFile"

            HelixCommandPopup.executeCommand("file_picker", editor)
            executedActions.last() shouldBe "GotoFile"

            HelixDirectoryFilePickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("file-picker-in-current-directory", editor)
            HelixDirectoryFilePickerPopup.isShowing.shouldBeTrue()

            HelixDirectoryFilePickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("file_picker_in_current_directory", editor)
            HelixDirectoryFilePickerPopup.isShowing.shouldBeTrue()

            val openCmd = HelixCommandPopup.COMMANDS.first { it.name == "open" }
            openCmd.matches("edit").shouldBeTrue()
            openCmd.matches("e").shouldBeTrue()
            openCmd.matches("file-picker").shouldBeTrue()
            openCmd.matches("file_picker").shouldBeTrue()
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }

        val testFile = java.io.File.createTempFile("opened_file", ".txt")
        testFile.writeText("hello opened")
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(testRootDisposable, testFile.canonicalPath)
        try {
            HelixCommandPopup.executeCommand("open ${testFile.absolutePath}", editor)
            testFile.exists().shouldBeTrue()
        } finally {
            testFile.delete()
        }
    }

    fun testBufferAndFindCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor

        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedActions.add(actionId)
                true
            }

            // Default HELIX_NATIVE opens HelixBufferPickerPopup instead of delegating to RecentFiles
            HelixCommandPopup.executeCommand("buffer", editor)
            HelixBufferPickerPopup.isShowing.shouldBeTrue()
            executedActions.isEmpty().shouldBeTrue()

            HelixBufferPickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("b", editor)
            HelixBufferPickerPopup.isShowing.shouldBeTrue()
            executedActions.isEmpty().shouldBeTrue()

            // Legacy IDE_RECENT_FILES delegates to RecentFiles
            HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.IDE_RECENT_FILES
            HelixCommandPopup.executeCommand("buffer", editor)
            executedActions.last() shouldBe "RecentFiles"

            HelixCommandPopup.executeCommand("b", editor)
            executedActions.last() shouldBe "RecentFiles"

            HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            HelixCommandPopup.executeCommand("find", editor)
            executedActions.last() shouldBe "FindInPath"

            HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
            HelixCommandPopup.executeCommand("find", editor)
            HelixGlobalSearchPopup.isShowing.shouldBeTrue()
            HelixGlobalSearchPopup.isShowing = false

            val bufCmd = HelixCommandPopup.COMMANDS.first { it.name == "buffer" }
            bufCmd.matches("b").shouldBeTrue()

            val findCmd = HelixCommandPopup.COMMANDS.first { it.name == "find" }
            findCmd.matches("find").shouldBeTrue()
        } finally {
            HelixBufferPickerPopup.isShowing = false
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testBufferLifecycleCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor

        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedActions.add(actionId)
                true
            }

            HelixCommandPopup.executeCommand("buffer-close", editor)
            executedActions.last() shouldBe "CloseContent"
            HelixCommandPopup.executeCommand("bc", editor)
            executedActions.last() shouldBe "CloseContent"
            HelixCommandPopup.executeCommand("bclose", editor)
            executedActions.last() shouldBe "CloseContent"

            HelixCommandPopup.executeCommand("buffer-close-others", editor)
            executedActions.last() shouldBe "CloseAllEditorsButActive"
            HelixCommandPopup.executeCommand("bco", editor)
            executedActions.last() shouldBe "CloseAllEditorsButActive"

            HelixCommandPopup.executeCommand("buffer-close-all", editor)
            executedActions.last() shouldBe "CloseAllEditors"
            HelixCommandPopup.executeCommand("bca", editor)
            executedActions.last() shouldBe "CloseAllEditors"

            val preCountNext = executedActions.size
            HelixCommandPopup.executeCommand("bn 2", editor)
            executedActions.subList(preCountNext, executedActions.size) shouldBe listOf("NextTab", "NextTab")

            val preCountPrev = executedActions.size
            HelixCommandPopup.executeCommand("bp 2", editor)
            executedActions.subList(preCountPrev, executedActions.size) shouldBe listOf("PreviousTab", "PreviousTab")

            HelixCommandPopup.executeCommand("new", editor)
            executedActions.last() shouldBe "NewScratchFile"
            HelixCommandPopup.executeCommand("n", editor)
            executedActions.last() shouldBe "NewScratchFile"

            val prevScratchMode = HelixSettings.instance.scratchSplitMode
            try {
                HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
                HelixCommandPopup.executeCommand("new", editor)
                executedActions.last() shouldBe "NewScratchBuffer"
            } finally {
                HelixSettings.instance.scratchSplitMode = prevScratchMode
            }

            HelixCommandPopup.executeCommand("new-buffer", editor)
            executedActions.last() shouldBe "NewScratchBuffer"
            HelixCommandPopup.executeCommand("scratch-buffer", editor)
            executedActions.last() shouldBe "NewScratchBuffer"
            HelixCommandPopup.executeCommand("new buffer", editor)
            executedActions.last() shouldBe "NewScratchBuffer"
            HelixCommandPopup.executeCommand("new file", editor)
            executedActions.last() shouldBe "NewScratchFile"
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testNewScratchCommandRealActionExecution() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val performed = mutableListOf<Pair<String, String>>()
        val connection = com.intellij.openapi.application.ApplicationManager.getApplication()
            .messageBus.connect(testRootDisposable)
        connection.subscribe(
            com.intellij.openapi.actionSystem.ex.AnActionListener.TOPIC,
            object : com.intellij.openapi.actionSystem.ex.AnActionListener {
                override fun beforeActionPerformed(
                    action: com.intellij.openapi.actionSystem.AnAction,
                    event: com.intellij.openapi.actionSystem.AnActionEvent,
                ) {
                    val id = com.intellij.openapi.actionSystem.ActionManager.getInstance().getId(action)
                    if (id != null) performed.add(id to event.place)
                }
            },
        )

        val prevExecutor = HelixActionDelegate.actionExecutor
        val prevScratchMode = HelixSettings.instance.scratchSplitMode
        HelixActionDelegate.actionExecutor = null
        try {
            // Regression guard: NewScratchFile disables itself under ActionPlaces.EDITOR_POPUP without IDE_VIEW.
            HelixActionDelegate.executeAction(
                "NewScratchFile",
                editor,
                place = com.intellij.openapi.actionSystem.ActionPlaces.EDITOR_POPUP,
            )
            performed.any { it.first == "NewScratchFile" }.shouldBeFalse()

            // Must dispatch with ActionPlaces.ACTION_SEARCH (not KEYBOARD_SHORTCUT, which
            // IntelliJ 2026 disables inside Welcome Experience / IDEA Home frames).
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE
            HelixCommandPopup.executeCommand("new", editor)
            com.intellij.openapi.ui.popup.JBPopupFactory.getInstance().getChildPopups(editor.component)
                .forEach { it.cancel() }
            performed.contains(
                "NewScratchFile" to com.intellij.openapi.actionSystem.ActionPlaces.ACTION_SEARCH,
            ).shouldBeTrue()

            // Instant buffer mode creates and opens a real plain-text scratch buffer.
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
            HelixCommandPopup.executeCommand("new", editor)
            performed.any { it.first == "NewScratchBuffer" }.shouldBeTrue()
            val openFiles = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).openFiles
            openFiles.any {
                com.intellij.ide.scratch.ScratchUtil.isScratch(it)
            }.shouldBeTrue()
        } finally {
            HelixSettings.instance.scratchSplitMode = prevScratchMode
            HelixActionDelegate.actionExecutor = prevExecutor
        }
    }

    fun testNewScratchUnwrapsDisabledWrapperAndFallsBack() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor

        val delegateInvoked = java.util.concurrent.atomic.AtomicInteger(0)
        val innerAction = object : com.intellij.openapi.actionSystem.AnAction() {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                delegateInvoked.incrementAndGet()
            }
        }
        val disabledWrapper = object : com.intellij.openapi.actionSystem.AnActionWrapper(innerAction) {
            override fun update(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                e.presentation.isEnabledAndVisible = false
            }
        }
        val testActionId = "HelixTestDisabledWrapperAction"
        val actionManager = com.intellij.openapi.actionSystem.ActionManager.getInstance()
        val prevExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = null
        actionManager.registerAction(testActionId, disabledWrapper)
        try {
            val succeeded = HelixActionDelegate.executeActionChecked(
                testActionId,
                editor,
                place = com.intellij.openapi.actionSystem.ActionPlaces.ACTION_SEARCH,
            )
            succeeded.shouldBeTrue()
            delegateInvoked.get() shouldBe 1
        } finally {
            actionManager.unregisterAction(testActionId)
            HelixActionDelegate.actionExecutor = prevExecutor
        }

        // Fallback to NewScratchBuffer when NewScratchFile execution is rejected.
        val attempted = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            attempted.add(id)
            id != "NewScratchFile"
        }
        try {
            jp.titze.intellij.helix.action.HelixSplitActions.openScratch(editor, "NewScratchFile").shouldBeTrue()
            attempted shouldBe listOf("NewScratchFile", "NewScratchBuffer")
        } finally {
            HelixActionDelegate.actionExecutor = prevExecutor
        }
    }

    fun testPersistentScratchpadOpenToggleAndProjectIsolation() {
        myFixture.configureByText("main.kt", "fun main() = Unit\n")
        val initialEditor = myFixture.editor
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        val docMgr = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance()

        fun cleanupScratchpads() {
            listOf(false, true).forEach { scoped ->
                val vf = jp.titze.intellij.helix.action.HelixScratchpadActions
                    .findExistingScratchpadFile(project, scoped)
                if (vf != null && vf.isValid) {
                    if (fem.isFileOpen(vf)) fem.closeFile(vf)
                    com.intellij.openapi.application.ApplicationManager.getApplication().runWriteAction {
                        vf.delete(this)
                    }
                }
            }
        }

        cleanupScratchpads()
        try {
            // Global scratchpad: creates helix-scratchpad.md with starter heading
            HelixCommandPopup.executeCommand("scratchpad", initialEditor)
            val globalFile = jp.titze.intellij.helix.action.HelixScratchpadActions
                .findExistingScratchpadFile(project, projectScoped = false)
            globalFile.shouldNotBeNull()
            globalFile.name shouldBe "helix-scratchpad.md"
            com.intellij.ide.scratch.ScratchUtil.isScratch(globalFile).shouldBeTrue()

            val globalEditor = fem.selectedTextEditor.shouldNotBeNull()
            docMgr.getFile(globalEditor.document) shouldBe globalFile
            globalEditor.document.text shouldBe "# Scratchpad\n\n"
            globalEditor.caretModel.offset shouldBe globalEditor.document.textLength

            // Edit content, then toggle-close via :scratchpad while focused in scratchpad
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                globalEditor.document.insertString(globalEditor.document.textLength, "- persistent note\n")
            }
            HelixCommandPopup.executeCommand("scratchpad", globalEditor)
            fem.isFileOpen(globalFile).shouldBeFalse()
            fem.openFiles.any { it.name == "main.kt" }.shouldBeTrue()

            // Re-open from initialEditor reuses the exact same VirtualFile and preserves persisted text
            HelixCommandPopup.executeCommand("scratchpad", initialEditor)
            val reopenedFile = docMgr.getFile(fem.selectedTextEditor!!.document)
            reopenedFile shouldBe globalFile
            fem.selectedTextEditor!!.document.text.contains("- persistent note").shouldBeTrue()

            // Project-scoped scratchpad creates a separate file isolated from global
            HelixCommandPopup.executeCommand("scratchpad project", fem.selectedTextEditor!!)
            val projectFile = jp.titze.intellij.helix.action.HelixScratchpadActions
                .findExistingScratchpadFile(project, projectScoped = true)
            projectFile.shouldNotBeNull()
            projectFile shouldNotBe globalFile
            projectFile.name.startsWith("helix-scratchpad-").shouldBeTrue()
            projectFile.name.endsWith(".md").shouldBeTrue()
            val projectEditor = fem.selectedTextEditor.shouldNotBeNull()
            docMgr.getFile(projectEditor.document) shouldBe projectFile
            projectEditor.document.text.startsWith("# Scratchpad — ${project.name}").shouldBeTrue()
        } finally {
            cleanupScratchpads()
        }
    }

    fun testScratchpadAppendAndSplitRegistryCommands() {
        myFixture.configureByText("snippet.kt", "val a = 1\nval md = \"```nested```\"\nval c = 3\n")
        val editor = myFixture.editor
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        val docMgr = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance()

        fun cleanupScratchpads() {
            listOf(false, true).forEach { scoped ->
                val vf = jp.titze.intellij.helix.action.HelixScratchpadActions
                    .findExistingScratchpadFile(project, scoped)
                if (vf != null && vf.isValid) {
                    if (fem.isFileOpen(vf)) fem.closeFile(vf)
                    com.intellij.openapi.application.ApplicationManager.getApplication().runWriteAction {
                        vf.delete(this)
                    }
                }
            }
        }

        cleanupScratchpads()
        val prevExecutor = HelixActionDelegate.actionExecutor
        try {
            // Append active selection (including backticks) without switching active tab
            val line2Start = editor.document.getLineStartOffset(1)
            val line2End = editor.document.getLineEndOffset(1)
            editor.selectionModel.setSelection(line2Start, line2End)
            HelixCommandPopup.executeCommand("scratchpad append", editor)

            docMgr.getFile(fem.selectedTextEditor!!.document)?.name shouldBe "snippet.kt"
            val globalFile = jp.titze.intellij.helix.action.HelixScratchpadActions
                .findExistingScratchpadFile(project, projectScoped = false).shouldNotBeNull()
            val globalText = docMgr.getDocument(globalFile)!!.text
            globalText.contains("`snippet.kt:2`").shouldBeTrue()
            globalText.contains("````kt\nval md = \"```nested```\"\n````").shouldBeTrue()

            // Append without selection falls back to current line into project scratchpad
            editor.selectionModel.removeSelection()
            editor.caretModel.moveToOffset(editor.document.getLineStartOffset(0))
            HelixCommandPopup.executeCommand("scratchpad-project-append", editor)
            val projectFile = jp.titze.intellij.helix.action.HelixScratchpadActions
                .findExistingScratchpadFile(project, projectScoped = true).shouldNotBeNull()
            val projectText = docMgr.getDocument(projectFile)!!.text
            projectText.contains("`snippet.kt:1`").shouldBeTrue()
            projectText.contains("```kt\nval a = 1\n```").shouldBeTrue()

            // Verify split and registry bindings
            val executed = mutableListOf<String>()
            HelixActionDelegate.actionExecutor = { id, _ ->
                executed.add(id)
                true
            }
            HelixCommandRegistry.execute("scratchpad_vsplit", editor).shouldBeTrue()
            HelixCommandRegistry.execute("scratchpad_hsplit", editor).shouldBeTrue()
            executed shouldBe listOf("SplitVertically", "SplitHorizontally")

            HelixCommandRegistry.get("scratchpad").shouldNotBeNull()
            HelixCommandRegistry.get("scratchpad_project").shouldNotBeNull()
            HelixCommandRegistry.get("scratchpad_append").shouldNotBeNull()
            HelixCommandRegistry.get("scratchpad_project_append").shouldNotBeNull()
        } finally {
            HelixActionDelegate.actionExecutor = prevExecutor
            cleanupScratchpads()
        }
    }

    fun testStatusBarWidgetFactoryMetadata() {
        val factory = HelixStatusBarWidgetFactory()
        factory.id shouldBe HelixStatusBarWidget.WIDGET_ID
        factory.displayName shouldBe "Helix Mode"
        factory.isAvailable(project).shouldBeTrue()
        val widget = factory.createWidget(project)
        widget.ID() shouldBe HelixStatusBarWidget.WIDGET_ID
        (widget as HelixStatusBarWidget).component.shouldNotBeNull()
        factory.disposeWidget(widget)
    }

    fun testStatusBarWidgetSingleCaretNormalMode() {
        myFixture.configureByText("test.txt", "line1\nline2")
        val editor = myFixture.editor
        val widget = HelixStatusBarWidget(project)
        val origColorModes = HelixSettings.instance.colorModes
        try {
            HelixSettings.instance.colorModes = true
            widget.attachEditor(editor)
            widget.getText() shouldBe ""
            widget.getTooltipText() shouldBe "Helix Mode: Normal"
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeTrue()

            HelixSettings.instance.colorModes = false
            widget.updateComponent()
            widget.getText() shouldBe "NOR"
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeFalse()
        } finally {
            HelixSettings.instance.colorModes = origColorModes
            widget.dispose()
        }
    }

    fun testStatusBarWidgetMultiCaretIndicator() {
        myFixture.configureByText("test.txt", "line1\nline2\nline3\nline4")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)
            widget.getText() shouldBe ""

            caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
            caretModel.caretCount shouldBe 2
            widget.getText() shouldBe "sel 1/2"
            widget.getTooltipText() shouldContain "2 selections (1/2)"

            // Adding a primary caret at line 3 makes it index 3 of 3
            caretModel.addCaret(editor.offsetToLogicalPosition(12), true)
            caretModel.caretCount shouldBe 3
            widget.getText() shouldBe "sel 3/3"
            widget.getTooltipText() shouldContain "3 selections (3/3)"

            // Rotating selections with ) and ( updates the displayed primary index
            HelixKeyHandler.handleKey(')', editor)
            widget.getText() shouldBe "sel 1/3"

            HelixKeyHandler.handleKey(')', editor)
            widget.getText() shouldBe "sel 2/3"

            HelixKeyHandler.handleKey('(', editor)
            widget.getText() shouldBe "sel 1/3"

            // Moving primary caret past the second caret updates its sorted index via caretPositionChanged
            caretModel.primaryCaret.moveToOffset(18)
            widget.getText() shouldBe "sel 3/3"

            HelixKeyHandler.handleKey(',', editor)
            caretModel.caretCount shouldBe 1
            widget.getText() shouldBe ""
        } finally {
            widget.dispose()
        }
    }

    fun testStatusBarWidgetSelectedRegisterIndicator() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)
            widget.getText() shouldBe ""

            state.setSelectedRegister('a')
            widget.getText() shouldBe "reg: a"
            widget.getTooltipText() shouldContain "Register: \"a"

            state.setSelectedRegister('_')
            widget.getText() shouldBe "reg: _"

            state.clearSelectedRegister()
            widget.getText() shouldBe ""
        } finally {
            widget.dispose()
        }
    }

    fun testStatusBarWidgetCombinedMultiCaretAndRegister() {
        myFixture.configureByText("test.txt", "line1\nline2\nline3")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        caretModel.addCaret(editor.offsetToLogicalPosition(6), false)
        caretModel.addCaret(editor.offsetToLogicalPosition(12), false)

        val state = HelixStateManager.getOrCreate(editor)
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)
            state.setSelectedRegister('a')
            state.appendCountDigit('2')
            state.appendKey('g')

            widget.getText() shouldBe "sel 1/3 reg: a 2 g-"
            widget.getTooltipText() shouldContain "3 selections (1/3)"
            widget.getTooltipText() shouldContain "Register: \"a"
            widget.getTooltipText() shouldContain "Count: 2"
            widget.getTooltipText() shouldContain "Pending: g-"

            state.setMode(HelixMode.SELECT)
            widget.getText() shouldBe "sel 1/3"

            state.setMode(HelixMode.INSERT)
            widget.getText() shouldBe "sel 1/3"
        } finally {
            widget.dispose()
        }
    }

    fun testStatusBarWidgetMacroRecordingIndicator() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)
            widget.macroRecordingProvider = { true }
            widget.getText() shouldBe "[REC]"
            widget.getTooltipText() shouldContain "Recording Macro"

            widget.macroRecordingProvider = { false }
            widget.getText() shouldBe ""
        } finally {
            widget.dispose()
        }
    }

    fun testStatusBarWidgetNativeMacroRecordingPreviewAndWhichKeyAtRegister() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)

            // Default @ register without preview yet
            widget.nativeMacroRecordingProvider = {
                jp.titze.intellij.helix.macro.HelixMacroRecordingStatus('@', "")
            }
            widget.getText() shouldBe "[REC @]"
            widget.getTooltipText() shouldContain "Recording Macro (@)"

            // Named @a register with short preview
            widget.nativeMacroRecordingProvider = {
                jp.titze.intellij.helix.macro.HelixMacroRecordingStatus('a', "dwj")
            }
            widget.getText() shouldBe "[REC @a: dwj]"
            widget.getTooltipText() shouldContain "Recording Macro (@a): dwj"

            // Long preview truncates older prefix with ellipsis (24 chars max)
            val longSeq = "1234567890abcdefghijklmnop"
            widget.nativeMacroRecordingProvider = {
                jp.titze.intellij.helix.macro.HelixMacroRecordingStatus('@', longSeq)
            }
            widget.getText() shouldBe "[REC @: …4567890abcdefghijklmnop]"
            widget.getTooltipText() shouldContain "Recording Macro (@): $longSeq"

            // Which-Key " and C-r menus include @ Default macro
            HelixRegisterManager.recordMacro('@', "@dwj")
            val regMenu = HelixWhichKeyMenus.getMenu("\"", editor)
            val atItem = regMenu?.second?.firstOrNull { it.key == "@" }
            atItem.shouldNotBeNull()
            atItem.label shouldBe "Default macro"
            atItem.snippet shouldBe "[macro] @dwj"

            val insertRegMenu = HelixWhichKeyMenus.getMenu("C-r", editor)
            insertRegMenu?.second?.any { it.key == "@" && it.snippet == "[macro] @dwj" }?.shouldBeTrue()
        } finally {
            HelixRegisterManager.clear()
            widget.dispose()
        }
    }

    fun testStatusBarWidgetClickConsumer() {
        myFixture.configureByText("test.txt", "hello")
        val editor = myFixture.editor
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)
            val clickConsumer = widget.getClickConsumer()
            clickConsumer.shouldNotBeNull()

            val panel = widget.component
            val mouseListeners = panel.mouseListeners
            mouseListeners.shouldNotBeEmpty()

            val dummyEvent = MouseEvent(
                panel,
                MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(),
                0,
                10,
                10,
                1,
                false,
            )
            // Clicking opens command popup or registers popup safely without throwing
            clickConsumer.consume(dummyEvent)
            mouseListeners.forEach { it.mouseClicked(dummyEvent) }
        } finally {
            widget.dispose()
        }
    }

    fun testStatusBarWidgetModePillAndCursorTint() {
        myFixture.configureByText("test.txt", "mode pill test")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val widget = HelixStatusBarWidget(project)
        val origColorModes = HelixSettings.instance.colorModes
        try {
            HelixSettings.instance.colorModes = true
            widget.attachEditor(editor)
            widget.getText() shouldBe ""
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeTrue()

            state.setMode(HelixMode.INSERT)
            widget.getText() shouldBe ""
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeTrue()

            state.setMode(HelixMode.SELECT)
            widget.getText() shouldBe ""
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeTrue()

            // Disable colorModes via refreshAllEditors -> icon is null, mode text restored
            HelixSettings.instance.colorModes = false
            HelixEditorEligibility.refreshAllEditors()
            state.setMode(HelixMode.NORMAL)
            widget.getText() shouldBe "NOR"
            (widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows)?.hasIcon()
                ?.shouldBeFalse()
        } finally {
            HelixSettings.instance.colorModes = origColorModes
            HelixEditorEligibility.refreshAllEditors()
            widget.dispose()
        }
    }

    fun testCursorTintIndependentToggle() {
        myFixture.configureByText("test.txt", "cursor tint test")
        val editor = myFixture.editor
        val origCursorTint = HelixSettings.instance.cursorTint
        val origColorModes = HelixSettings.instance.colorModes
        val widget = HelixStatusBarWidget(project)
        try {
            widget.attachEditor(editor)

            // Both enabled
            HelixSettings.instance.colorModes = true
            HelixSettings.instance.cursorTint = true
            HelixEditorEligibility.refreshAllEditors()
            val panel = widget.component as? com.intellij.openapi.wm.impl.status.TextPanel.WithIconAndArrows
            panel?.hasIcon()?.shouldBeTrue()
            val caretColor = editor.colorsScheme.getColor(com.intellij.openapi.editor.colors.EditorColors.CARET_COLOR)
            caretColor shouldBe jp.titze.intellij.helix.ui.HelixTheme.MODE_NOR_CARET

            // Disable cursorTint, keep colorModes enabled
            HelixSettings.instance.cursorTint = false
            HelixEditorEligibility.refreshAllEditors()
            panel?.hasIcon()?.shouldBeTrue()
            val revertedColor = editor.colorsScheme.getColor(
                com.intellij.openapi.editor.colors.EditorColors.CARET_COLOR,
            )
            revertedColor shouldNotBe jp.titze.intellij.helix.ui.HelixTheme.MODE_NOR_CARET

            // Toggle via HelixVisualToggleActions
            HelixVisualToggleActions.handleToggleOption("cursor-tint", editor)
            HelixSettings.instance.cursorTint.shouldBeTrue()
            editor.colorsScheme.getColor(com.intellij.openapi.editor.colors.EditorColors.CARET_COLOR) shouldBe
                jp.titze.intellij.helix.ui.HelixTheme.MODE_NOR_CARET

            // Set option via HelixVisualToggleActions
            HelixVisualToggleActions.handleSetOption("cursor-tint", "off", editor)
            HelixSettings.instance.cursorTint.shouldBeFalse()
            editor.colorsScheme.getColor(com.intellij.openapi.editor.colors.EditorColors.CARET_COLOR) shouldNotBe
                jp.titze.intellij.helix.ui.HelixTheme.MODE_NOR_CARET
        } finally {
            HelixSettings.instance.cursorTint = origCursorTint
            HelixSettings.instance.colorModes = origColorModes
            HelixEditorEligibility.refreshAllEditors()
            widget.dispose()
        }
    }

    fun testRelativeLineNumbersAndSmartInsertToggle() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\nline 4\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val origLineNumberMode = HelixSettings.instance.lineNumberMode
        try {
            // 1. SMART mode in Normal mode -> HYBRID (actual line at cursor)
            HelixSettings.instance.lineNumberMode = HelixLineNumberMode.SMART
            state.setMode(HelixMode.NORMAL)
            HelixStateManager.updateCursor(editor, HelixMode.NORMAL)
            editor.settings.isLineNumbersShown.shouldBeTrue()
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            // 2. Transition to INSERT mode -> falls back to ABSOLUTE
            state.setMode(HelixMode.INSERT)
            HelixStateManager.updateCursor(editor, HelixMode.INSERT)
            editor.settings.isLineNumbersShown.shouldBeTrue()
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.ABSOLUTE

            // 3. Return to NORMAL mode -> back to HYBRID
            state.setMode(HelixMode.NORMAL)
            HelixStateManager.updateCursor(editor, HelixMode.NORMAL)
            editor.settings.isLineNumbersShown.shouldBeTrue()
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            // 4. Set option via HelixVisualToggleActions
            HelixVisualToggleActions.handleSetOption("line-number", "hybrid", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.HYBRID
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            HelixVisualToggleActions.handleSetOption("line-number", "relative", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            HelixVisualToggleActions.handleSetOption("line-number", "pure-relative", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.PURE_RELATIVE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.RELATIVE

            HelixVisualToggleActions.handleSetOption("line-number", "absolute", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.ABSOLUTE

            HelixVisualToggleActions.handleSetOption("line-number", "off", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.OFF
            editor.settings.isLineNumbersShown.shouldBeFalse()

            // 5. Toggle relative command
            HelixVisualToggleActions.handleToggleOption("relative-numbers", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.SMART

            HelixVisualToggleActions.handleToggleOption("rnu", editor)
            HelixSettings.instance.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE
        } finally {
            HelixSettings.instance.lineNumberMode = origLineNumberMode
            HelixEditorEligibility.refreshAllEditors()
        }
    }

    fun testToggleOptionCycleValues() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\n")
        val editor = myFixture.editor
        val origLineNumberMode = HelixSettings.instance.lineNumberMode
        try {
            // Start at absolute
            HelixCommands.execute("set-option line-number absolute", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.ABSOLUTE

            // 1. Cycle line-number between relative and absolute using canonical toggle-option
            HelixCommands.execute("toggle-option line-number relative absolute", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            HelixCommands.execute("toggle-option line-number relative absolute", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.ABSOLUTE

            // 2. Cycle using toggle shorthand alias
            HelixCommands.execute("toggle line-number relative absolute", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            // 3. Multi-value cycle across three options
            HelixCommands.execute("toggle-option line-number relative absolute off", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE

            HelixCommands.execute("toggle-option line-number relative absolute off", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.OFF
            editor.settings.isLineNumbersShown.shouldBeFalse()

            HelixCommands.execute("toggle-option line-number relative absolute off", editor)
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE
            editor.settings.isLineNumbersShown.shouldBeTrue()
            editor.settings.lineNumerationType shouldBe
                com.intellij.openapi.editor.EditorSettings.LineNumerationType.HYBRID

            // 4. Cycle whitespace rendering values (all / none)
            HelixCommands.execute("toggle-option whitespace.render all none", editor)
            editor.settings.isWhitespacesShown.shouldBeTrue()

            HelixCommands.execute("toggle-option whitespace.render all none", editor)
            editor.settings.isWhitespacesShown.shouldBeFalse()

            // 5. Cycle boolean soft-wrap
            HelixCommands.execute("toggle-option soft-wrap.enable true false", editor)
            editor.settings.isUseSoftWraps.shouldBeTrue()

            HelixCommands.execute("toggle-option soft-wrap.enable true false", editor)
            editor.settings.isUseSoftWraps.shouldBeFalse()
        } finally {
            HelixSettings.instance.lineNumberMode = origLineNumberMode
            HelixEffectiveSettings.clearAllOverrides()
            HelixEditorEligibility.refreshAllEditors()
        }
    }

    fun testSpaceDebugMenuChordsAndExecution() {
        myFixture.configureByText("test.txt", "fun main() {\n    println(\"debug\")\n}")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // Space followed by G transitions to pending debug chord
            HelixKeyHandler.handleKey(' ', editor)
            state.pendingSequence shouldBe " "

            HelixKeyHandler.handleKey('G', editor)
            state.pendingSequence shouldBe " G"

            // b toggles line breakpoint
            HelixKeyHandler.handleKey('b', editor)
            state.pendingSequence.isEmpty().shouldBeTrue()
            executedActions.last() shouldBe "ToggleLineBreakpoint"

            // Test step in
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('s', editor)
            executedActions.last() shouldBe "StepInto"

            // Test step over (next)
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('n', editor)
            executedActions.last() shouldBe "StepOver"

            // Test step out
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('o', editor)
            executedActions.last() shouldBe "StepOut"

            // Test continue / resume
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('c', editor)
            executedActions.last() shouldBe "Resume"

            // Test terminate / stop
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('t', editor)
            executedActions.last() shouldBe "Stop"

            // Test restart / rerun
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('r', editor)
            executedActions.last() shouldBe "Rerun"

            // Test pause
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('p', editor)
            executedActions.last() shouldBe "Pause"

            // Test launch debug
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('l', editor)
            executedActions.last() shouldBe "Debug"

            // Test evaluate expression
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('k', editor)
            executedActions.last() shouldBe "EvaluateExpression"

            // Test edit breakpoint
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('e', editor)
            executedActions.last() shouldBe "EditBreakpoint"

            // Test view breakpoints
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('B', editor)
            executedActions.last() shouldBe "ViewBreakpoints"

            // Test variables / debug panel
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('G', editor)
            HelixKeyHandler.handleKey('v', editor)
            executedActions.last() shouldBe "ActivateDebugToolWindow"
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testDapCommandsExecution() {
        myFixture.configureByText("test.txt", "sample code")
        val editor = myFixture.editor

        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandPopup.executeCommand("dap-toggle-breakpoint", editor)
            executedActions.last() shouldBe "ToggleLineBreakpoint"

            HelixCommandPopup.executeCommand("breakpoint", editor)
            executedActions.last() shouldBe "ToggleLineBreakpoint"

            HelixCommandPopup.executeCommand("dap-continue", editor)
            executedActions.last() shouldBe "Resume"

            HelixCommandPopup.executeCommand("continue", editor)
            executedActions.last() shouldBe "Resume"

            HelixCommandPopup.executeCommand("dap-step-in", editor)
            executedActions.last() shouldBe "StepInto"

            HelixCommandPopup.executeCommand("step-in", editor)
            executedActions.last() shouldBe "StepInto"

            HelixCommandPopup.executeCommand("dap-next", editor)
            executedActions.last() shouldBe "StepOver"

            HelixCommandPopup.executeCommand("step-over", editor)
            executedActions.last() shouldBe "StepOver"

            HelixCommandPopup.executeCommand("dap-step-out", editor)
            executedActions.last() shouldBe "StepOut"

            HelixCommandPopup.executeCommand("dap-terminate", editor)
            executedActions.last() shouldBe "Stop"

            HelixCommandPopup.executeCommand("dap-restart", editor)
            executedActions.last() shouldBe "Rerun"

            HelixCommandPopup.executeCommand("dap-pause", editor)
            executedActions.last() shouldBe "Pause"

            HelixCommandPopup.executeCommand("dap-launch", editor)
            executedActions.last() shouldBe "Debug"

            HelixCommandPopup.executeCommand("dap-variables", editor)
            executedActions.last() shouldBe "ActivateDebugToolWindow"

            HelixCommandPopup.executeCommand("dap-evaluate", editor)
            executedActions.last() shouldBe "EvaluateExpression"

            HelixCommandPopup.executeCommand("eval", editor)
            executedActions.last() shouldBe "EvaluateExpression"

            HelixCommandPopup.executeCommand("dap-edit-condition", editor)
            executedActions.last() shouldBe "EditBreakpoint"

            HelixCommandPopup.executeCommand("dap-view-breakpoints", editor)
            executedActions.last() shouldBe "ViewBreakpoints"

            HelixCommandPopup.executeCommand("breakpoints", editor)
            executedActions.last() shouldBe "ViewBreakpoints"

            HelixCommandPopup.executeCommand("signature-help", editor)
            executedActions.last() shouldBe "ParameterInfo"

            HelixCommandPopup.executeCommand("param-info", editor)
            executedActions.last() shouldBe "ParameterInfo"
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testProductivityCommandsExecution() {
        myFixture.configureByText("test.txt", "class Foo {}")
        val editor = myFixture.editor

        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandPopup.executeCommand("optimize-imports", editor)
            executedActions.last() shouldBe "OptimizeImports"

            HelixCommandPopup.executeCommand("oi", editor)
            executedActions.last() shouldBe "OptimizeImports"

            HelixCommandPopup.executeCommand("goto-test", editor)
            executedActions.last() shouldBe "GotoTest"

            HelixCommandPopup.executeCommand("test", editor)
            executedActions.last() shouldBe "GotoTest"

            HelixCommandPopup.executeCommand("goto-declaration", editor)
            executedActions.last() shouldBe "GotoDeclarationOnly"

            HelixCommandPopup.executeCommand("declaration", editor)
            executedActions.last() shouldBe "GotoDeclarationOnly"

            HelixCommandPopup.executeCommand("goto-definition", editor)
            executedActions.last() shouldBe "GotoDeclaration"

            HelixCommandPopup.executeCommand("definition", editor)
            executedActions.last() shouldBe "GotoDeclaration"

            HelixCommandPopup.executeCommand("earlier", editor)
            executedActions.last() shouldBe $$"$Undo"

            HelixCommandPopup.executeCommand("undo-earlier", editor)
            executedActions.last() shouldBe $$"$Undo"

            HelixCommandPopup.executeCommand("later", editor)
            executedActions.last() shouldBe $$"$Redo"

            HelixCommandPopup.executeCommand("redo-later", editor)
            executedActions.last() shouldBe $$"$Redo"

            HelixCommandPopup.executeCommand("undotree", editor)
            HelixUndotreePopup.isShowing().shouldBeTrue()
            HelixUndotreePopup.cancelActive()
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testWhichKeyDebugMenuRegistration() {
        val (title, items) = HelixWhichKeyMenus.getMenu(" G") ?: error("Debug menu not registered")
        title shouldBe "DEBUG (DAP) MENU"
        items.any { it.key == "b" && it.helixCommand == "dap_toggle_breakpoint" }.shouldBeTrue()
        items.any { it.key == "c" && it.helixCommand == "dap_continue" }.shouldBeTrue()
        items.any { it.key == "s" && it.helixCommand == "dap_step_in" }.shouldBeTrue()
        items.any { it.key == "n" && it.helixCommand == "dap_next" }.shouldBeTrue()
        items.any { it.key == "o" && it.helixCommand == "dap_step_out" }.shouldBeTrue()
        items.any { it.key == "p" && it.helixCommand == "dap_pause" }.shouldBeTrue()
        items.any { it.key == "l" && it.helixCommand == "dap_launch" }.shouldBeTrue()
        items.any { it.key == "r" && it.helixCommand == "dap_restart" }.shouldBeTrue()
        items.any { it.key == "t" && it.helixCommand == "dap_terminate" }.shouldBeTrue()
        items.any { it.key == "v" && it.helixCommand == "dap_variables" }.shouldBeTrue()
        items.any { it.key == "k" && it.helixCommand == "dap_evaluate" }.shouldBeTrue()
        items.any { it.key == "e" && it.helixCommand == "dap_edit_condition" }.shouldBeTrue()
        items.any { it.key == "B" && it.helixCommand == "dap_view_breakpoints" }.shouldBeTrue()
    }

    fun testViewFoldingChordsAndExecution() {
        myFixture.configureByText("test.txt", "fun test() {\n    val x = 1\n}")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // zc -> align_view_center (Helix standard)
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            state.pendingSequence shouldBe "z"
            HelixKeyHandler.handleKey('c', editor).shouldBeTrue()
            state.pendingSequence.isEmpty().shouldBeTrue()

            // zz -> align_view_center
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            state.pendingSequence.isEmpty().shouldBeTrue()

            // zt -> align_view_top
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('t', editor).shouldBeTrue()
            state.pendingSequence.isEmpty().shouldBeTrue()

            // zb -> align_view_bottom
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('b', editor).shouldBeTrue()
            state.pendingSequence.isEmpty().shouldBeTrue()

            // zm -> align_view_middle
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('m', editor).shouldBeTrue()
            state.pendingSequence.isEmpty().shouldBeTrue()

            // zj, zk -> scroll_down, scroll_up
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('j', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('k', editor).shouldBeTrue()

            // zd, zu -> half page
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('d', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('u', editor).shouldBeTrue()

            // zf, zF -> full page
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('f', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('z', editor).shouldBeTrue()
            HelixKeyHandler.handleKey('F', editor).shouldBeTrue()

            // Folding actions should NOT be invoked by View mode chords
            executedActions.isEmpty().shouldBeTrue()
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testFoldingCommandsExecution() {
        myFixture.configureByText("test.txt", "class Example {\n    fun method() {}\n}")
        val editor = myFixture.editor

        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandPopup.executeCommand("fold", editor)
            executedActions.last() shouldBe "CollapseRegion"

            HelixCommandPopup.executeCommand("unfold", editor)
            executedActions.last() shouldBe "ExpandRegion"

            HelixCommandPopup.executeCommand("fold-all", editor)
            executedActions.last() shouldBe "CollapseAllRegions"

            HelixCommandPopup.executeCommand("fold_all", editor)
            executedActions.last() shouldBe "CollapseAllRegions"

            HelixCommandPopup.executeCommand("unfold-all", editor)
            executedActions.last() shouldBe "ExpandAllRegions"

            HelixCommandPopup.executeCommand("unfold_all", editor)
            executedActions.last() shouldBe "ExpandAllRegions"
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testWhichKeyViewMenuRegistration() {
        val (title, items) = HelixWhichKeyMenus.getMenu("z") ?: error("View menu not registered")
        title shouldBe "VIEW MENU"
        items.any { it.key == "z" && it.helixCommand == "align_view_center" }.shouldBeTrue()
        items.any { it.key == "c" && it.helixCommand == "align_view_center" }.shouldBeTrue()
        items.any { it.key == "t" && it.helixCommand == "align_view_top" }.shouldBeTrue()
        items.any { it.key == "b" && it.helixCommand == "align_view_bottom" }.shouldBeTrue()
        items.any { it.key == "m" && it.helixCommand == "align_view_middle" }.shouldBeTrue()
        items.any { it.key == "j" && it.helixCommand == "scroll_down" }.shouldBeTrue()
        items.any { it.key == "k" && it.helixCommand == "scroll_up" }.shouldBeTrue()
        items.any { it.key == "d" && it.helixCommand == "page_cursor_half_down" }.shouldBeTrue()
        items.any { it.key == "u" && it.helixCommand == "page_cursor_half_up" }.shouldBeTrue()
        items.any { it.key == "f" && it.helixCommand == "page_down" }.shouldBeTrue()
        items.any { it.key == "F" && it.helixCommand == "page_up" }.shouldBeTrue()
    }

    fun testDirectoryFilePickerPopupScanFilterAndOpen() {
        myFixture.configureByText("test.txt", "sample")
        val rootDir = myFixture.tempDirFixture.findOrCreateDir("picker_test")
        val fileA = myFixture.addFileToProject("picker_test/alpha.kt", "fun a() {}").virtualFile
        myFixture.tempDirFixture.findOrCreateDir("picker_test/nested")
        myFixture.addFileToProject("picker_test/nested/beta.kt", "fun b() {}").virtualFile
        myFixture.tempDirFixture.findOrCreateDir("picker_test/build")
        myFixture.addFileToProject("picker_test/build/ignored.txt", "repo")

        val items = HelixDirectoryFilePickerPopup.collectFiles(rootDir)
        items.any { it.fileName == "alpha.kt" }.shouldBeTrue()
        items.any { it.fileName == "beta.kt" }.shouldBeTrue()
        items.any { it.relativePath.contains("build") }.shouldBeFalse()

        val alphaItem = items.first { it.fileName == "alpha.kt" }
        alphaItem.matches("").shouldBeTrue()
        alphaItem.matches("alp").shouldBeTrue()
        alphaItem.matches("beta").shouldBeFalse()
        alphaItem.matches("ak").shouldBeTrue()

        val editor = myFixture.editor
        var openedFile: com.intellij.openapi.vfs.VirtualFile? = null
        HelixDirectoryFilePickerPopup.fileOpener = { _, f -> openedFile = f }
        try {
            HelixDirectoryFilePickerPopup.openSelectedFile(editor, fileA)
            openedFile shouldBe fileA
        } finally {
            HelixDirectoryFilePickerPopup.fileOpener = null
        }
    }

    fun testNewBuiltInHelixCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val prevVimCompat = HelixSettings.instance.vimCompatCommands
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }

        try {
            // :reset-diff-change and aliases (diffget/diffg require opt-in Vim compat)
            executedActions.clear()
            HelixCommands.execute("reset-diff-change", editor)
            executedActions shouldBe listOf("Vcs.RollbackChangedLines")

            HelixSettings.instance.vimCompatCommands = true
            executedActions.clear()
            HelixCommands.execute("diffget", editor)
            executedActions shouldBe listOf("Vcs.RollbackChangedLines")

            executedActions.clear()
            HelixCommands.execute("diffg", editor)
            executedActions shouldBe listOf("Vcs.RollbackChangedLines")
            HelixSettings.instance.vimCompatCommands = prevVimCompat

            // :reflow and aliases
            executedActions.clear()
            HelixCommands.execute("reflow", editor)
            executedActions shouldBe listOf("FillParagraph")

            executedActions.clear()
            HelixCommands.execute("fill-paragraph", editor)
            executedActions shouldBe listOf("FillParagraph")

            // :file-explorer-buffer
            executedActions.clear()
            HelixCommands.execute("file-explorer-buffer", editor)
            executedActions shouldBe listOf("SelectInProjectView")

            // Space + 'E' chord
            executedActions.clear()
            HelixSpaceKeymap.handle('E', editor).shouldBeTrue()
            executedActions shouldBe listOf("SelectInProjectView")
        } finally {
            HelixSettings.instance.vimCompatCommands = prevVimCompat
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testToggleHelixModeAndEligibility() {
        myFixture.configureByText("test.txt", "initial text")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        settings.enabled = true

        HelixEditorEligibility.isActive(editor).shouldBeTrue()

        // Toggle via command palette :toggle-helix
        HelixCommands.execute("toggle-helix", editor)
        settings.enabled.shouldBeFalse()
        HelixEditorEligibility.isActive(editor).shouldBeFalse()

        // Re-enable
        HelixCommands.execute("toggle-helix", editor)
        settings.enabled.shouldBeTrue()
        HelixEditorEligibility.isActive(editor).shouldBeTrue()
    }

    fun testUpdateAndExitCommands() {
        myFixture.configureByText("test.txt", "sample text")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val prevVimCompat = HelixSettings.instance.vimCompatCommands
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }
        try {
            HelixSettings.instance.vimCompatCommands = true
            executedActions.clear()
            HelixCommands.execute("update", editor)
            executedActions shouldBe listOf("SaveAll")

            executedActions.clear()
            HelixCommands.execute("u", editor)
            executedActions shouldBe listOf("SaveAll")

            executedActions.clear()
            HelixCommands.execute("exit", editor)
            executedActions shouldBe listOf("SaveAll", "CloseContent")

            executedActions.clear()
            HelixCommands.execute("xit", editor)
            executedActions shouldBe listOf("SaveAll", "CloseContent")
        } finally {
            HelixSettings.instance.vimCompatCommands = prevVimCompat
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testYankJoinCommand() {
        myFixture.configureByText("test.txt", "alpha beta gamma delta")
        val editor = myFixture.editor
        HelixRegisterManager.clear()

        // Create two carets selecting "alpha" and "gamma"
        HelixCaretUtils.applyCarets(editor, listOf(Pair(0, 5), Pair(11, 16)))
        editor.caretModel.caretCount shouldBe 2

        HelixCommands.execute("yank-join", editor)
        HelixRegisterManager.defaultRegister?.text shouldBe "alpha\ngamma"
    }

    fun testScratchSplitModeCommands() {
        myFixture.configureByText("test.txt", "sample text")
        val editor = myFixture.editor
        val settings = HelixSettings.instance
        settings.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE

        HelixCommands.execute("set scratch-mode=buffer", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.EMPTY_BUFFER

        HelixCommands.execute("set scratch-mode=interactive", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.INTERACTIVE

        HelixCommands.execute("toggle-scratch-mode", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.EMPTY_BUFFER

        HelixCommands.execute("toggle-scratch-mode", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.INTERACTIVE
    }

    fun testSearchPopupCancellation() {
        myFixture.configureByText("test.txt", "line 1\nline 2\n")
        val editor = myFixture.editor

        HelixSearchPopup.show(editor)
        try {
            HelixSearchPopup.isShowing().shouldBeTrue()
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
            HelixSearchPopup.isShowing().shouldBeFalse()
        } finally {
            HelixSearchPopup.cancelActive()
        }
    }

    fun testSelectRegexPopupCancellation() {
        myFixture.configureByText("test.txt", "line 1\nline 2\n")
        val editor = myFixture.editor

        HelixSelectRegexPopup.show(editor)
        try {
            HelixSelectRegexPopup.isShowing().shouldBeTrue()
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
            HelixSelectRegexPopup.isShowing().shouldBeFalse()
        } finally {
            HelixSelectRegexPopup.cancelActive()
        }
    }

    fun testSelectRegexPopupLiveHighlightPreviewAndTeardown() {
        val text = "foo 10 bar 20 baz"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        editor.selectionModel.setSelection(0, text.length)

        // 1. SELECT mode: live RangeHighlighters appear, invalid clears, cancelActive disposes all highlighters
        HelixSelectRegexPopup.show(editor, HelixSelectRegexPopup.Mode.SELECT)
        try {
            val field = HelixSelectRegexPopup.activeInputField.shouldNotBeNull()
            field.text = """\d+"""
            editor.caretModel.caretCount shouldBe 1
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            HelixRegexPreviewHighlighter.getActiveHighlighters(editor).size shouldBe 2

            field.text = "["
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()

            field.text = """\d+"""
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.caretCount shouldBe 1
        } finally {
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.clear(editor)
        }

        // 2. SPLIT mode: Enter commits split and cleans up highlighters
        HelixSelectRegexPopup.show(editor, HelixSelectRegexPopup.Mode.SPLIT)
        try {
            val field = HelixSelectRegexPopup.activeInputField.shouldNotBeNull()
            field.text = """\s+"""
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeTrue()

            val enterEvent = KeyEvent(
                field,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ENTER,
                '\n',
            )
            field.keyListeners.forEach { it.keyPressed(enterEvent) }
            enterEvent.isConsumed.shouldBeTrue()
            HelixSelectRegexPopup.isShowing().shouldBeFalse()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(editor).shouldBeFalse()
            editor.caretModel.allCarets.map { it.selectedText } shouldBe listOf("foo", "10", "bar", "20", "baz")
        } finally {
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.clear(editor)
        }

        // 3. KEEP & REMOVE modes on multi-carets
        myFixture.configureByText("multi.txt", "keep_a drop_b keep_c")
        val multiEd = myFixture.editor
        multiEd.caretModel.primaryCaret.setSelection(0, 6)
        multiEd.caretModel.addCaret(multiEd.offsetToVisualPosition(13))!!.setSelection(7, 13)
        multiEd.caretModel.addCaret(multiEd.offsetToVisualPosition(20))!!.setSelection(14, 20)

        HelixSelectRegexPopup.show(multiEd, HelixSelectRegexPopup.Mode.KEEP)
        try {
            val field = HelixSelectRegexPopup.activeInputField.shouldNotBeNull()
            field.text = "keep"
            multiEd.caretModel.caretCount shouldBe 3
            HelixRegexPreviewHighlighter.getActiveHighlighters(multiEd).size shouldBe 3
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.hasActiveHighlighters(multiEd).shouldBeFalse()
            multiEd.caretModel.caretCount shouldBe 3
        } finally {
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.clear(multiEd)
        }

        HelixSelectRegexPopup.show(multiEd, HelixSelectRegexPopup.Mode.REMOVE)
        try {
            val field = HelixSelectRegexPopup.activeInputField.shouldNotBeNull()
            field.text = "drop"
            HelixRegexPreviewHighlighter.getActiveHighlighters(multiEd).size shouldBe 3

            val enterEvent = KeyEvent(
                field,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_ENTER,
                '\n',
            )
            field.keyListeners.forEach { it.keyPressed(enterEvent) }
            HelixRegexPreviewHighlighter.hasActiveHighlighters(multiEd).shouldBeFalse()
            multiEd.caretModel.allCarets.map { it.selectedText } shouldBe listOf("keep_a", "keep_c")
        } finally {
            HelixSelectRegexPopup.cancelActive()
            HelixRegexPreviewHighlighter.clear(multiEd)
        }
    }

    fun testBuildAndRunWorkflowCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }

        try {
            executedActions.clear()
            HelixCommands.execute("run", editor)
            executedActions shouldBe listOf("RunClass")

            executedActions.clear()
            HelixCommands.execute("run-context", editor)
            executedActions shouldBe listOf("RunClass")

            executedActions.clear()
            HelixCommands.execute("run-target", editor)
            executedActions shouldBe listOf("Run")

            executedActions.clear()
            HelixCommands.execute("rerun", editor)
            executedActions shouldBe listOf("Rerun")

            executedActions.clear()
            HelixCommands.execute("build", editor)
            executedActions shouldBe listOf("CompileDirty")

            executedActions.clear()
            HelixCommands.execute("make", editor)
            executedActions shouldBe listOf("CompileDirty")

            executedActions.clear()
            HelixCommands.execute("stop", editor)
            executedActions shouldBe listOf("Stop")

            executedActions.clear()
            HelixDebugKeymap.handle('R', editor).shouldBeTrue()
            executedActions shouldBe listOf("RunClass")

            HelixWhichKeyMenus.debugItems.any { it.key == "R" && it.helixCommand == "run" }.shouldBeTrue()
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testGitAndVcsWorkflowCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }

        try {
            executedActions.clear()
            HelixCommands.execute("blame", editor)
            executedActions shouldBe listOf("Annotate")

            executedActions.clear()
            HelixCommands.execute("git-blame", editor)
            executedActions shouldBe listOf("Annotate")

            executedActions.clear()
            HelixCommands.execute("diff", editor)
            executedActions shouldBe listOf("Compare.SameVersion")

            executedActions.clear()
            HelixCommands.execute("show-diff", editor)
            executedActions shouldBe listOf("Compare.SameVersion")

            executedActions.clear()
            HelixCommands.execute("commit", editor)
            executedActions shouldBe listOf("CheckinProject")

            executedActions.clear()
            HelixCommands.execute("push", editor)
            executedActions shouldBe listOf("Vcs.Push")

            executedActions.clear()
            HelixCommands.execute("pull", editor)
            executedActions shouldBe listOf("Vcs.UpdateProject")

            executedActions.clear()
            HelixCommands.execute("vcs-log", editor)
            executedActions shouldBe listOf("Vcs.Show.Log")

            executedActions.clear()
            HelixCommands.execute("file-history", editor)
            executedActions shouldBe listOf("Vcs.ShowTabbedFileHistory")

            executedActions.clear()
            HelixCommands.execute("history", editor)
            executedActions shouldBe listOf("Vcs.ShowTabbedFileHistory")

            executedActions.clear()
            HelixCommands.execute("stash", editor)
            executedActions shouldBe listOf("Git.Stash")

            executedActions.clear()
            HelixCommands.execute("git-stash", editor)
            executedActions shouldBe listOf("Git.Stash")

            executedActions.clear()
            HelixCommands.execute("unstash", editor)
            executedActions shouldBe listOf("Git.Unstash")

            executedActions.clear()
            HelixCommands.execute("git-unstash", editor)
            executedActions shouldBe listOf("Git.Unstash")

            executedActions.clear()
            HelixCommands.execute("rollback-hunk", editor)
            executedActions shouldBe listOf("Vcs.RollbackChangedLines")

            executedActions.clear()
            HelixCommands.execute("revert-hunk", editor)
            executedActions shouldBe listOf("Vcs.RollbackChangedLines")
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testNavigationWorkflowCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }

        try {
            executedActions.clear()
            HelixCommands.execute("goto-implementation", editor)
            executedActions shouldBe listOf("GotoImplementation")

            executedActions.clear()
            HelixCommands.execute("goto-type-definition", editor)
            executedActions shouldBe listOf("GotoTypeDeclaration")

            executedActions.clear()
            HelixCommands.execute("goto-reference", editor)
            executedActions shouldBe listOf("FindUsages")

            executedActions.clear()
            HelixCommands.execute("goto-super", editor)
            executedActions shouldBe listOf("GotoSuperMethod")

            executedActions.clear()
            HelixCommands.execute("call-hierarchy", editor)
            executedActions shouldBe listOf("CallHierarchy")

            executedActions.clear()
            HelixCommands.execute("type-hierarchy", editor)
            executedActions shouldBe listOf("TypeHierarchy")

            executedActions.clear()
            HelixCommands.execute("file-structure", editor)
            executedActions shouldBe listOf("FileStructurePopup")

            executedActions.clear()
            HelixCommands.execute("replace-in-path", editor)
            executedActions shouldBe listOf("ReplaceInPath")
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testRefactoringAndCleanupWorkflowCommands() {
        myFixture.configureByText("test.txt", "sample")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { id, _ ->
            executedActions.add(id)
            true
        }

        try {
            executedActions.clear()
            HelixCommands.execute("extract-variable", editor)
            executedActions shouldBe listOf("IntroduceVariable")

            executedActions.clear()
            HelixCommands.execute("var", editor)
            executedActions shouldBe listOf("IntroduceVariable")

            executedActions.clear()
            HelixCommands.execute("extract-method", editor)
            executedActions shouldBe listOf("ExtractMethod")

            executedActions.clear()
            HelixCommands.execute("method", editor)
            executedActions shouldBe listOf("ExtractMethod")

            executedActions.clear()
            HelixCommands.execute("extract-constant", editor)
            executedActions shouldBe listOf("IntroduceConstant")

            executedActions.clear()
            HelixCommands.execute("const", editor)
            executedActions shouldBe listOf("IntroduceConstant")

            executedActions.clear()
            HelixCommands.execute("extract-field", editor)
            executedActions shouldBe listOf("IntroduceField")

            executedActions.clear()
            HelixCommands.execute("field", editor)
            executedActions shouldBe listOf("IntroduceField")

            executedActions.clear()
            HelixCommands.execute("extract-parameter", editor)
            executedActions shouldBe listOf("IntroduceParameter")

            executedActions.clear()
            HelixCommands.execute("param", editor)
            executedActions shouldBe listOf("IntroduceParameter")

            executedActions.clear()
            HelixCommands.execute("inline", editor)
            executedActions shouldBe listOf("Inline")

            executedActions.clear()
            HelixCommands.execute("change-signature", editor)
            executedActions shouldBe listOf("ChangeSignature")

            executedActions.clear()
            HelixCommands.execute("cs", editor)
            executedActions shouldBe listOf("ChangeSignature")

            executedActions.clear()
            HelixCommands.execute("move", editor)
            executedActions shouldBe listOf("Move")

            executedActions.clear()
            HelixCommands.execute("override", editor)
            executedActions shouldBe listOf("OverrideMethods")

            executedActions.clear()
            HelixCommands.execute("implement", editor)
            executedActions shouldBe listOf("ImplementMethods")

            executedActions.clear()
            HelixCommands.execute("surround-with", editor)
            executedActions shouldBe listOf("SurroundWith")

            executedActions.clear()
            HelixCommands.execute("surround", editor)
            executedActions shouldBe listOf("SurroundWith")

            executedActions.clear()
            HelixCommands.execute("refactor-this", editor)
            executedActions shouldBe listOf("Refactorings.QuickListPopupAction")

            executedActions.clear()
            HelixCommands.execute("refactor", editor)
            executedActions shouldBe listOf("Refactorings.QuickListPopupAction")

            executedActions.clear()
            HelixCommands.execute("generate", editor)
            executedActions shouldBe listOf("Generate")

            executedActions.clear()
            HelixCommands.execute("gen", editor)
            executedActions shouldBe listOf("Generate")

            executedActions.clear()
            HelixCommands.execute("safe-delete", editor)
            executedActions shouldBe listOf("SafeDelete")

            executedActions.clear()
            HelixCommands.execute("safe_delete", editor)
            executedActions shouldBe listOf("SafeDelete")

            executedActions.clear()
            HelixCommands.execute("pull-up", editor)
            executedActions shouldBe listOf("MembersPullUp")

            executedActions.clear()
            HelixCommands.execute("pull_up", editor)
            executedActions shouldBe listOf("MembersPullUp")

            executedActions.clear()
            HelixCommands.execute("push-down", editor)
            executedActions shouldBe listOf("PushMembersDown")

            executedActions.clear()
            HelixCommands.execute("push_down", editor)
            executedActions shouldBe listOf("PushMembersDown")

            executedActions.clear()
            HelixCommands.execute("cleanup", editor)
            executedActions shouldBe listOf("ReformatWithCodeCleanup")

            executedActions.clear()
            HelixCommands.execute("clean", editor)
            executedActions shouldBe listOf("ReformatWithCodeCleanup")

            // Test cleanup fallback to ReformatCode + OptimizeImports when ReformatWithCodeCleanup returns false
            executedActions.clear()
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                if (actionId == "ReformatWithCodeCleanup") {
                    false
                } else {
                    executedActions.add(actionId)
                    true
                }
            }
            HelixCommands.execute("cleanup", editor)
            executedActions shouldBe listOf("ReformatCode", "OptimizeImports")
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testToggleCommentsInSelectModeReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "val a = 1")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        var executedAction: String? = null
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedAction = actionId
            true
        }
        try {
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('c', editor)
            executedAction shouldBe "CommentByLineComment"
            state.mode shouldBe HelixMode.NORMAL
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testSortLinesInSelectModeReturnsToNormalMode() {
        myFixture.configureByText("test.txt", "banana\napple\ncherry")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.setSelection(0, editor.document.textLength)
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.SELECT)

        HelixActions.sortLines(editor, reverse = false)
        editor.document.text shouldBe "apple\nbanana\ncherry"
        state.mode shouldBe HelixMode.NORMAL
    }

    fun testSpaceRefactorMenuChordsAndExecution() {
        myFixture.configureByText("test.txt", "val x = 42\nfun sample() = x")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // Verify Which-Key space menu contains m with Refactor menu label
            val spaceMenu = HelixWhichKeyMenus.getMenu(" ")
            spaceMenu.shouldNotBeNull()
            val spaceItemM = spaceMenu.second.find { it.key == "m" }
            spaceItemM.shouldNotBeNull()
            spaceItemM.label shouldBe "Refactor menu"
            spaceItemM.helixCommand shouldBe "refactor_menu"

            // Verify Which-Key refactor menu metadata
            val menu = HelixWhichKeyMenus.getMenu(" m")
            menu.shouldNotBeNull()
            menu.first shouldBe "REFACTOR MENU"
            menu.second.shouldNotBeEmpty()
            menu.second.any { it.key == "v" && it.helixCommand == "extract_variable" }.shouldBeTrue()
            menu.second.any { it.key == "m" && it.helixCommand == "extract_method" }.shouldBeTrue()
            menu.second.any { it.key == "i" && it.helixCommand == "inline" }.shouldBeTrue()
            menu.second.any {
                it.key == "g" && it.helixCommand == "generate" && it.intelliJAction == "Generate"
            }.shouldBeTrue()
            menu.second.any {
                it.key == "d" && it.helixCommand == "safe_delete" && it.intelliJAction == "SafeDelete"
            }.shouldBeTrue()
            menu.second.any {
                it.key == "u" && it.helixCommand == "pull_up" && it.intelliJAction == "MembersPullUp"
            }.shouldBeTrue()
            menu.second.any {
                it.key == "D" && it.helixCommand == "push_down" && it.intelliJAction == "PushMembersDown"
            }.shouldBeTrue()

            // Space followed by m transitions to pending refactor chord
            HelixKeyHandler.handleKey(' ', editor)
            state.pendingSequence shouldBe " "

            HelixKeyHandler.handleKey('m', editor)
            state.pendingSequence shouldBe " m"

            // Test extract variable
            HelixKeyHandler.handleKey('v', editor)
            state.pendingSequence.isEmpty().shouldBeTrue()
            executedActions.last() shouldBe "IntroduceVariable"

            // Test extract method
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('m', editor)
            executedActions.last() shouldBe "ExtractMethod"

            // Test extract constant
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('c', editor)
            executedActions.last() shouldBe "IntroduceConstant"

            // Test extract field
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('f', editor)
            executedActions.last() shouldBe "IntroduceField"

            // Test extract parameter
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('p', editor)
            executedActions.last() shouldBe "IntroduceParameter"

            // Test inline
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('i', editor)
            executedActions.last() shouldBe "Inline"

            // Test change signature
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('s', editor)
            executedActions.last() shouldBe "ChangeSignature"

            // Test rename symbol
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('r', editor)
            executedActions.last() shouldBe "RenameElement"

            // Test move
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('M', editor)
            executedActions.last() shouldBe "Move"

            // Test surround with
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('w', editor)
            executedActions.last() shouldBe "SurroundWith"

            // Test override methods
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('o', editor)
            executedActions.last() shouldBe "OverrideMethods"

            // Test implement methods
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('I', editor)
            executedActions.last() shouldBe "ImplementMethods"

            // Test generate
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('g', editor)
            executedActions.last() shouldBe "Generate"

            // Test safe delete
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('d', editor)
            executedActions.last() shouldBe "SafeDelete"

            // Test pull up
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('u', editor)
            executedActions.last() shouldBe "MembersPullUp"

            // Test push down
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('D', editor)
            executedActions.last() shouldBe "PushMembersDown"

            // Test refactor this popup
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('?', editor)
            executedActions.last() shouldBe "Refactorings.QuickListPopupAction"

            // Test space m in SELECT mode resets to NORMAL
            state.setMode(HelixMode.SELECT)
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('m', editor)
            HelixKeyHandler.handleKey('v', editor)
            executedActions.last() shouldBe "IntroduceVariable"
            state.mode shouldBe HelixMode.NORMAL
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testVcsMenuChordsAndConflictNavigation() {
        val text = "line 0\n" +
            "<<<<<<< HEAD\n" +
            "ours 1\n" +
            "=======\n" +
            "theirs 1\n" +
            ">>>>>>> branch\n" +
            "middle line\n" +
            "<<<<<<< HEAD\n" +
            "ours 2\n" +
            "=======\n" +
            "theirs 2\n" +
            ">>>>>>> branch\n"
        myFixture.configureByText("test.txt", text)
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            // Verify Which-Key Space menu metadata contains VCS item
            val spaceMenu = HelixWhichKeyMenus.getMenu(" ")
            spaceMenu.shouldNotBeNull()
            val spaceItemV = spaceMenu.second.find { it.key == "v" }
            spaceItemV.shouldNotBeNull()
            spaceItemV.label shouldBe "VCS / Git menu"
            spaceItemV.helixCommand shouldBe "vcs_menu"

            // Verify Which-Key VCS menu metadata
            val vcsMenu = HelixWhichKeyMenus.getMenu(" v")
            vcsMenu.shouldNotBeNull()
            vcsMenu.first shouldBe "VCS / GIT MENU"
            vcsMenu.second.shouldNotBeEmpty()
            vcsMenu.second.any { it.key == "r" && it.helixCommand == "vcs_rollback_hunk" }.shouldBeTrue()
            vcsMenu.second.any { it.key == "d" && it.helixCommand == "vcs_diff" }.shouldBeTrue()
            vcsMenu.second.any { it.key == "h" && it.helixCommand == "vcs_file_history" }.shouldBeTrue()
            vcsMenu.second.any { it.key == "s" && it.helixCommand == "vcs_stash" }.shouldBeTrue()
            vcsMenu.second.any { it.key == "u" && it.helixCommand == "vcs_unstash" }.shouldBeTrue()

            // Space followed by v transitions to pending vcs chord
            HelixKeyHandler.handleKey(' ', editor)
            state.pendingSequence shouldBe " "
            HelixKeyHandler.handleKey('v', editor)
            state.pendingSequence shouldBe " v"

            // Test rollback hunk
            HelixKeyHandler.handleKey('r', editor)
            state.pendingSequence.isEmpty().shouldBeTrue()
            executedActions.last() shouldBe "Vcs.RollbackChangedLines"

            // Test show diff
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('d', editor)
            executedActions.last() shouldBe "Compare.SameVersion"

            // Test file history
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('h', editor)
            executedActions.last() shouldBe "Vcs.ShowTabbedFileHistory"

            // Test stash
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('s', editor)
            executedActions.last() shouldBe "Git.Stash"

            // Test unstash
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('u', editor)
            executedActions.last() shouldBe "Git.Unstash"

            // Test blame
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('b', editor)
            executedActions.last() shouldBe "Annotate"

            // Test commit
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('c', editor)
            executedActions.last() shouldBe "CheckinProject"

            // Test push
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('p', editor)
            executedActions.last() shouldBe "Vcs.Push"

            // Test pull
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('P', editor)
            executedActions.last() shouldBe "Vcs.UpdateProject"

            // Test log
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('l', editor)
            executedActions.last() shouldBe "Vcs.Show.Log"

            // Test branches
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('B', editor)
            executedActions.last() shouldBe "Git.Branches"

            // Test VCS popup menu
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('?', editor)
            executedActions.last() shouldBe "Vcs.QuickListPopupAction"

            // Verify bracket menu items for conflict navigation
            val bracketOpen = HelixWhichKeyMenus.getMenu("[")
            bracketOpen.shouldNotBeNull()
            bracketOpen.second.any { it.key == "C" && it.helixCommand == "goto_prev_conflict" }.shouldBeTrue()

            val bracketClose = HelixWhichKeyMenus.getMenu("]")
            bracketClose.shouldNotBeNull()
            bracketClose.second.any { it.key == "C" && it.helixCommand == "goto_next_conflict" }.shouldBeTrue()

            // Test conflict action dispatch when IDE action succeeds
            HelixKeyHandler.handleKey(']', editor)
            HelixKeyHandler.handleKey('C', editor)
            executedActions.last() shouldBe "NextConflict"

            HelixKeyHandler.handleKey('[', editor)
            HelixKeyHandler.handleKey('C', editor)
            executedActions.last() shouldBe "PreviousConflict"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }

        // Test fallback text conflict navigation when IDE action fails / returns false
        editor.caretModel.moveToOffset(0)
        HelixKeyHandler.handleKey(']', editor)
        HelixKeyHandler.handleKey('C', editor)
        // First conflict starts at line 1 ("<<<<<<< HEAD")
        val line1 = editor.document.getLineNumber(editor.caretModel.offset)
        line1 shouldBe 1

        HelixKeyHandler.handleKey(']', editor)
        HelixKeyHandler.handleKey('C', editor)
        // Second conflict starts at line 7
        val line2 = editor.document.getLineNumber(editor.caretModel.offset)
        line2 shouldBe 7

        HelixKeyHandler.handleKey('[', editor)
        HelixKeyHandler.handleKey('C', editor)
        // Back to line 1
        val line3 = editor.document.getLineNumber(editor.caretModel.offset)
        line3 shouldBe 1
    }

    fun testVisualTogglePaletteCommands() {
        myFixture.configureByText("test.txt", "sample visual toggle text")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommands.execute("toggle-soft-wrap", editor)
            executedActions.last() shouldBe "EditorToggleUseSoftWraps"

            HelixCommands.execute("soft-wrap", editor)
            executedActions.last() shouldBe "EditorToggleUseSoftWraps"

            HelixCommands.execute("wrap", editor)
            executedActions.last() shouldBe "EditorToggleUseSoftWraps"

            HelixCommands.execute("toggle-inlay-hints", editor)
            executedActions.last() shouldBe "ToggleInlayHintsGloballyAction"

            HelixCommands.execute("inlay-hints", editor)
            executedActions.last() shouldBe "ToggleInlayHintsGloballyAction"

            HelixCommands.execute("hints", editor)
            executedActions.last() shouldBe "ToggleInlayHintsGloballyAction"

            HelixCommands.execute("toggle-sticky-context", editor)
            executedActions.last() shouldBe "EditorGutterToggleGlobalStickyLines"

            HelixCommands.execute("sticky-context", editor)
            executedActions.last() shouldBe "EditorGutterToggleGlobalStickyLines"

            HelixCommands.execute("sticky-lines", editor)
            executedActions.last() shouldBe "EditorGutterToggleGlobalStickyLines"

            HelixCommands.execute("toggle-line-numbers", editor)
            executedActions.last() shouldBe "EditorToggleShowLineNumbers"

            HelixCommands.execute("line-numbers", editor)
            executedActions.last() shouldBe "EditorToggleShowLineNumbers"

            HelixCommands.execute("numbers", editor)
            executedActions.last() shouldBe "EditorToggleShowLineNumbers"

            HelixCommands.execute("toggle-render-whitespace", editor)
            executedActions.last() shouldBe "EditorToggleShowWhitespaces"

            HelixCommands.execute("whitespace", editor)
            executedActions.last() shouldBe "EditorToggleShowWhitespaces"

            HelixCommands.execute("whitespaces", editor)
            executedActions.last() shouldBe "EditorToggleShowWhitespaces"

            HelixCommands.execute("toggle-breadcrumbs", editor)
            executedActions.last() shouldBe "EditorToggleShowBreadcrumbs"

            HelixCommands.execute("breadcrumbs", editor)
            executedActions.last() shouldBe "EditorToggleShowBreadcrumbs"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testSetOptionAndToggleOptionCommands() {
        myFixture.configureByText("test.txt", "option testing buffer")
        val editor = myFixture.editor

        // Soft wrap: set and toggle
        HelixCommands.execute("set-option soft-wrap.enable true", editor)
        editor.settings.isUseSoftWraps.shouldBeTrue()

        HelixCommands.execute("set soft-wrap.enable false", editor)
        editor.settings.isUseSoftWraps.shouldBeFalse()

        HelixCommands.execute("set soft-wrap=on", editor)
        editor.settings.isUseSoftWraps.shouldBeTrue()

        HelixCommands.execute("set soft-wrap=off", editor)
        editor.settings.isUseSoftWraps.shouldBeFalse()

        HelixCommands.execute("toggle-option soft-wrap.enable", editor)
        editor.settings.isUseSoftWraps.shouldBeTrue()

        HelixCommands.execute("toggle soft-wrap", editor)
        editor.settings.isUseSoftWraps.shouldBeFalse()

        // Whitespace: set and toggle
        HelixCommands.execute("set-option whitespace.render all", editor)
        editor.settings.isWhitespacesShown.shouldBeTrue()

        HelixCommands.execute("set whitespace.render none", editor)
        editor.settings.isWhitespacesShown.shouldBeFalse()

        HelixCommands.execute("toggle-option whitespace.render", editor)
        editor.settings.isWhitespacesShown.shouldBeTrue()

        HelixCommands.execute("toggle whitespace", editor)
        editor.settings.isWhitespacesShown.shouldBeFalse()

        // Line numbers: set and toggle
        HelixCommands.execute("set-option line-number absolute", editor)
        editor.settings.isLineNumbersShown.shouldBeTrue()

        HelixCommands.execute("set line-numbers=none", editor)
        editor.settings.isLineNumbersShown.shouldBeFalse()

        HelixCommands.execute("toggle-option line-numbers", editor)
        editor.settings.isLineNumbersShown.shouldBeTrue()

        HelixCommands.execute("toggle line-number", editor)
        editor.settings.isLineNumbersShown.shouldBeFalse()

        // Breadcrumbs: set and toggle
        val ext = com.intellij.openapi.editor.ex.EditorSettingsExternalizable.getInstance()
        HelixCommands.execute("set-option breadcrumbs.enable true", editor)
        ext.isBreadcrumbsShown.shouldBeTrue()

        HelixCommands.execute("set breadcrumbs.enable false", editor)
        ext.isBreadcrumbsShown.shouldBeFalse()

        HelixCommands.execute("toggle-option breadcrumbs.enable", editor)
        ext.isBreadcrumbsShown.shouldBeTrue()

        HelixCommands.execute("toggle breadcrumbs", editor)
        ext.isBreadcrumbsShown.shouldBeFalse()

        // search-ui: set and toggle via canonical commands
        val settings = HelixSettings.instance
        HelixCommands.execute("set-option search-ui popup", editor)
        settings.searchUiMode shouldBe HelixSearchUiMode.POPUP

        HelixCommands.execute("set search-ui inline", editor)
        settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX

        HelixCommands.execute("toggle-option search-ui", editor)
        settings.searchUiMode shouldBe HelixSearchUiMode.POPUP

        HelixCommands.execute("toggle search-ui", editor)
        settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX

        // line-nav: set and toggle via canonical commands
        HelixCommands.execute("set-option line-nav vim", editor)
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

        HelixCommands.execute("set line-nav helix", editor)
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD

        HelixCommands.execute("toggle-option line-nav", editor)
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

        HelixCommands.execute("toggle line-nav", editor)
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD

        // scratch-mode: set and toggle via canonical commands
        HelixCommands.execute("set-option scratch-mode buffer", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.EMPTY_BUFFER

        HelixCommands.execute("set scratch-mode interactive", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.INTERACTIVE

        HelixCommands.execute("toggle-option scratch-mode", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.EMPTY_BUFFER

        HelixCommands.execute("toggle scratch-mode", editor)
        settings.scratchSplitMode shouldBe HelixScratchSplitMode.INTERACTIVE
    }

    fun testHelixCommandRegistryVisualToggles() {
        myFixture.configureByText("test.txt", "registry test buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandRegistry.execute("toggle_soft_wrap", editor)
            executedActions.last() shouldBe "EditorToggleUseSoftWraps"

            HelixCommandRegistry.execute("toggle_inlay_hints", editor)
            executedActions.last() shouldBe "ToggleInlayHintsGloballyAction"

            HelixCommandRegistry.execute("toggle_sticky_context", editor)
            executedActions.last() shouldBe "EditorGutterToggleGlobalStickyLines"

            HelixCommandRegistry.execute("toggle_line_numbers", editor)
            executedActions.last() shouldBe "EditorToggleShowLineNumbers"

            HelixCommandRegistry.execute("toggle_whitespace", editor)
            executedActions.last() shouldBe "EditorToggleShowWhitespaces"

            HelixCommandRegistry.execute("toggle_breadcrumbs", editor)
            executedActions.last() shouldBe "EditorToggleShowBreadcrumbs"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testWorkflowPaletteCommands() {
        myFixture.configureByText("test.txt", "workflow test buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommands.execute("reopen-closed-tab", editor)
            executedActions.last() shouldBe "ReopenClosedTab"

            HelixCommands.execute("reopen", editor)
            executedActions.last() shouldBe "ReopenClosedTab"

            HelixCommands.execute("copy-path", editor)
            executedActions.last() shouldBe "CopyAbsolutePath"

            HelixCommands.execute("copy-relative-path", editor)
            executedActions.last() shouldBe "CopyContentRootPath"

            HelixCommands.execute("copy-reference", editor)
            executedActions.last() shouldBe "CopyReferencePopup"

            HelixCommands.execute("branches", editor)
            executedActions.last() shouldBe "Git.Branches"

            HelixCommands.execute("git-branches", editor)
            executedActions.last() shouldBe "Git.Branches"

            HelixCommands.execute("log-open", editor)
            executedActions.last() shouldBe "ShowLog"

            HelixCommands.execute("show-log", editor)
            executedActions.last() shouldBe "ShowLog"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testWorkflowCommandRegistryExecution() {
        myFixture.configureByText("test.txt", "registry workflow buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandRegistry.execute("reopen_closed_tab", editor)
            executedActions.last() shouldBe "ReopenClosedTab"

            HelixCommandRegistry.execute("copy_path", editor)
            executedActions.last() shouldBe "CopyAbsolutePath"

            HelixCommandRegistry.execute("copy_relative_path", editor)
            executedActions.last() shouldBe "CopyContentRootPath"

            HelixCommandRegistry.execute("copy_reference", editor)
            executedActions.last() shouldBe "CopyReferencePopup"

            HelixCommandRegistry.execute("branches", editor)
            executedActions.last() shouldBe "Git.Branches"

            HelixCommandRegistry.execute("log_open", editor)
            executedActions.last() shouldBe "ShowLog"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testIdeIntelligencePaletteCommands() {
        myFixture.configureByText("test.txt", "ide intelligence test buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommands.execute("recent-locations", editor)
            executedActions.last() shouldBe "RecentLocations"

            HelixCommands.execute("locations", editor)
            executedActions.last() shouldBe "RecentLocations"

            HelixCommands.execute("show-usages", editor)
            executedActions.last() shouldBe "ShowUsages"

            HelixCommands.execute("usages-popup", editor)
            executedActions.last() shouldBe "ShowUsages"

            HelixCommands.execute("maximize-view", editor)
            executedActions.last() shouldBe "MaximizeEditorInSplit"

            HelixCommands.execute("maximize", editor)
            executedActions.last() shouldBe "MaximizeEditorInSplit"

            HelixCommands.execute("close-to-right", editor)
            executedActions.last() shouldBe "CloseAllToTheRight"

            HelixCommands.execute("close-unmodified", editor)
            executedActions.last() shouldBe "CloseAllUnmodifiedEditors"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testIdeIntelligenceRegistryCommands() {
        myFixture.configureByText("test.txt", "registry ide intelligence buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixCommandRegistry.execute("recent_locations", editor)
            executedActions.last() shouldBe "RecentLocations"

            HelixCommandRegistry.execute("show_usages", editor)
            executedActions.last() shouldBe "ShowUsages"

            HelixCommandRegistry.execute("maximize_view", editor)
            executedActions.last() shouldBe "MaximizeEditorInSplit"

            HelixCommandRegistry.execute("wmaximize", editor)
            executedActions.last() shouldBe "MaximizeEditorInSplit"

            HelixCommandRegistry.execute("close_to_right", editor)
            executedActions.last() shouldBe "CloseAllToTheRight"

            HelixCommandRegistry.execute("close_unmodified", editor)
            executedActions.last() shouldBe "CloseAllUnmodifiedEditors"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testWindowMaximizeAndRecentLocationsChords() {
        myFixture.configureByText("test.txt", "chords test buffer")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }

        try {
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('B', editor)
            executedActions.last() shouldBe "RecentLocations"

            HelixWindowKeymap.handle('m', editor)
            executedActions.last() shouldBe "MaximizeEditorInSplit"
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testHelixCommandPopupListConfiguredWithTransparentSelection() {
        val listModel = CollectionListModel(HelixCommandPopup.COMMANDS)
        val list = HelixCommandPopup.createCommandList(listModel)

        list.ui.shouldBeInstanceOf<HelixListUI>()
        list.selectionBackground.alpha shouldBe 0
    }

    fun testCommandPopupInputFieldDisablesFocusTraversal() {
        val textField = HelixCommandPopup.createCommandInputField()
        textField.focusTraversalKeysEnabled.shouldBeFalse()
    }

    fun testCommandPopupCtrlRInsertsRegistersAndSkipsIdeDispatcher() {
        myFixture.configureByText("CommandTarget.kt", "content")
        val editor = myFixture.editor
        val prevSearch = HelixSearchActions.lastSearchPattern
        HelixRegisterManager.clear()
        HelixSearchActions.lastSearchPattern = "searchTerm"
        HelixRegisterManager.set('"', HelixRegisterEntry("first\nsecond\n"))

        try {
            val helper = HelixPromptRegisterHelper()
            val textField = HelixCommandPopup.createCommandInputField(helper)
            val statusLabel = HelixCommandPopup.createCommandStatusLabel()
            helper.attach(textField, statusLabel, { editor }) { statusLabel.text = "" }

            val aware = textField as KeyboardAwareFocusOwner
            val ctrlR = KeyEvent(
                textField,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                InputEvent.CTRL_DOWN_MASK,
                KeyEvent.VK_R,
                '\u0012',
            )
            aware.skipKeyEventDispatcher(ctrlR).shouldBeTrue()

            textField.keyListeners.forEach { it.keyPressed(ctrlR) }
            helper.isPending.shouldBeTrue()
            statusLabel.text shouldBe "reg?"

            val slashTyped = KeyEvent(
                textField,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                0,
                KeyEvent.VK_UNDEFINED,
                '/',
            )
            textField.keyListeners.forEach { it.keyTyped(slashTyped) }
            helper.isPending.shouldBeFalse()
            statusLabel.text shouldBe ""
            textField.text shouldBe "searchTerm"

            textField.text = "open "
            textField.caretPosition = textField.text.length
            textField.keyListeners.forEach { it.keyPressed(ctrlR) }
            val pctTyped = KeyEvent(
                textField,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_UNDEFINED,
                '%',
            )
            textField.keyListeners.forEach { it.keyTyped(pctTyped) }
            textField.text shouldBe "open CommandTarget.kt"

            textField.text = ""
            textField.keyListeners.forEach { it.keyPressed(ctrlR) }
            val quoteTyped = KeyEvent(
                textField,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                InputEvent.SHIFT_DOWN_MASK,
                KeyEvent.VK_UNDEFINED,
                '"',
            )
            textField.keyListeners.forEach { it.keyTyped(quoteTyped) }
            textField.text shouldBe "first second"
        } finally {
            HelixSearchActions.lastSearchPattern = prevSearch
            HelixRegisterManager.clear()
        }
    }

    fun testCommandPopupTabCompletionEntersParameterMode() {
        val dropEvery = HelixCommands.COMMANDS.first { it.name == "drop-every" }

        HelixCommandPopup.completeSelectedCommand("drop", dropEvery) shouldBe "drop-every "
        HelixCommandPopup.completeSelectedCommand(":drop", dropEvery) shouldBe "drop-every "
        HelixCommandPopup.completeSelectedCommand("", dropEvery) shouldBe "drop-every "
        HelixCommandPopup.completeSelectedCommand("drop-every ", dropEvery).shouldBeNull()
        HelixCommandPopup.completeSelectedCommand("drop-every 2", dropEvery).shouldBeNull()
        HelixCommandPopup.completeSelectedCommand("drop", null).shouldBeNull()
    }

    fun testFilterCommandsRetainsActiveCommandWhileTypingParameters() {
        val withTrailingSpace = HelixCommands.filterCommands("drop-every ")
        withTrailingSpace.shouldNotBeEmpty()
        withTrailingSpace.first().name shouldBe "drop-every"

        val withParameter = HelixCommands.filterCommands("drop-every 2 1")
        withParameter.shouldNotBeEmpty()
        withParameter.first().name shouldBe "drop-every"

        // Multi-word description searches prefer exact phrase matches before token fallback
        val phraseMatches = HelixCommands.filterCommands("every nth caret")
        phraseMatches.map { it.name }.toSet() shouldBe setOf("keep-every", "drop-every")
    }

    fun testExecuteCommandWithTrailingSpaceFromTabCompletion() {
        myFixture.configureByText("carets.txt", "one\ntwo\nthree\nfour\n")
        val editor = myFixture.editor
        val caretModel = editor.caretModel
        val doc = editor.document
        caretModel.caretsAndSelections = (0..3).map { line ->
            val start = doc.getLineStartOffset(line)
            com.intellij.openapi.editor.CaretState(
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(start),
                editor.offsetToLogicalPosition(start + 1),
            )
        }
        caretModel.caretCount shouldBe 4

        HelixCommandPopup.executeCommand("drop-every 2 ", editor)
        caretModel.caretCount shouldBe 2
    }

    fun testHelixScrollBarUIConfiguresListTransparentSelection() {
        val listModel = CollectionListModel(listOf("item1", "item2"))
        val list = com.intellij.ui.components.JBList(listModel)
        val scrollPane = com.intellij.ui.components.JBScrollPane(list)

        jp.titze.intellij.helix.ui.HelixScrollBarUI.apply(scrollPane, list)

        list.ui.shouldBeInstanceOf<HelixListUI>()
        list.selectionBackground.alpha shouldBe 0
    }

    fun testHelixScrollBarUIConfiguresNonOpaqueScrollbarsAndLowerRightCorner() {
        val content = javax.swing.JPanel()
        val scrollPane = com.intellij.ui.components.JBScrollPane(content).apply {
            isOpaque = true
            viewport.isOpaque = true
        }

        jp.titze.intellij.helix.ui.HelixScrollBarUI.apply(scrollPane)

        scrollPane.isOpaque.shouldBeFalse()
        scrollPane.viewport.isOpaque.shouldBeFalse()
        scrollPane.verticalScrollBar.isOpaque.shouldBeFalse()
        scrollPane.horizontalScrollBar.isOpaque.shouldBeFalse()
        scrollPane.verticalScrollBar.ui.shouldBeInstanceOf<jp.titze.intellij.helix.ui.HelixScrollBarUI>()
        scrollPane.horizontalScrollBar.ui.shouldBeInstanceOf<jp.titze.intellij.helix.ui.HelixScrollBarUI>()
        val corner = scrollPane.getCorner(javax.swing.ScrollPaneConstants.LOWER_RIGHT_CORNER)
        corner.shouldNotBeNull()
        corner.isOpaque.shouldBeFalse()
    }

    fun testHelixScrollBarUIApplyNonTransparentPreservesScrollPaneOpaque() {
        val content = javax.swing.JPanel()
        val scrollPane = com.intellij.ui.components.JBScrollPane(content).apply {
            isOpaque = true
            viewport.isOpaque = true
            background = jp.titze.intellij.helix.ui.HelixTheme.INPUT_BG
        }

        jp.titze.intellij.helix.ui.HelixScrollBarUI.apply(scrollPane, transparent = false)

        scrollPane.isOpaque.shouldBeTrue()
        scrollPane.viewport.isOpaque.shouldBeTrue()
        scrollPane.background shouldBe jp.titze.intellij.helix.ui.HelixTheme.INPUT_BG
        scrollPane.verticalScrollBar.isOpaque.shouldBeFalse()
        scrollPane.horizontalScrollBar.isOpaque.shouldBeFalse()
        val corner = scrollPane.getCorner(javax.swing.ScrollPaneConstants.LOWER_RIGHT_CORNER)
        corner.shouldNotBeNull()
        corner.isOpaque.shouldBeFalse()
    }

    fun testRegisteredPickerActionsExecute() {
        myFixture.configureByText("popup_test.txt", "sample text")

        // Test Directory File Picker Action
        HelixDirectoryFilePickerPopup.isShowing = false
        myFixture.testAction(jp.titze.intellij.helix.editor.HelixDirectoryFilePickerAction())
        HelixDirectoryFilePickerPopup.isShowing.shouldBeTrue()
        HelixDirectoryFilePickerPopup.isShowing = false

        // Test Harpoon Picker Action
        myFixture.testAction(jp.titze.intellij.helix.editor.HelixHarpoonPickerAction())

        // Test Command Palette Action
        myFixture.testAction(jp.titze.intellij.helix.editor.HelixCommandPaletteAction())
    }

    fun testWhichKeySubmenuItemsAreFlagged() {
        val (_, spaceItems) = HelixWhichKeyMenus.getMenu(" ") ?: error("space menu not found")
        val submenuKeys = setOf("m", "t", "v", "w", "W", "G", "H")
        for (key in submenuKeys) {
            spaceItems.first { it.key == key }.isSubmenu.shouldBeTrue()
        }
        val leafKeys = setOf("f", "b", "y", "c", "?")
        for (key in leafKeys) {
            spaceItems.first { it.key == key }.isSubmenu.shouldBeFalse()
        }

        val (_, matchItems) = HelixWhichKeyMenus.getMenu("m") ?: error("match menu not found")
        matchItems.first { it.key == "a" }.isSubmenu.shouldBeTrue()
        matchItems.first { it.key == "i" }.isSubmenu.shouldBeTrue()
        matchItems.first { it.key == "m" }.isSubmenu.shouldBeFalse()

        // Dynamic custom branch under space -> z -> a should flag 'z' as submenu
        HelixKeymapManager.bind(HelixMode.NORMAL, "space z a", "file_picker")
        val (_, mergedSpace) = HelixWhichKeyMenus.getMenu(" ", HelixMode.NORMAL) ?: error("space menu not found")
        mergedSpace.first { it.key == "z" }.isSubmenu.shouldBeTrue()
    }

    fun testSelectSemanticOccurrencesCommandPaletteFilteringAndExecution() {
        val code = """
            class Demo {
                int n = 1;
                void run() {
                    n += n;
                }
            }
        """.trimIndent()
        myFixture.configureByText("Demo.java", code)
        val editor = myFixture.editor
        val caretModel = editor.caretModel

        val matches = HelixCommands.filterCommands("select-semantic-occurrences ")
        matches.shouldNotBeEmpty()
        matches.first().name shouldBe "select-semantic-occurrences"

        val scopedMatches = HelixCommands.filterCommands("select-semantic-in-function")
        scopedMatches.shouldNotBeEmpty()
        scopedMatches.first().name shouldBe "select-semantic-in-function"

        val declOffset = code.indexOf("int n") + "int ".length
        val firstUse = code.indexOf("n += n")
        val secondUse = firstUse + "n += ".length

        caretModel.primaryCaret.moveToOffset(firstUse)
        HelixCommandPopup.executeCommand("select-semantic-occurrences", editor)
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(declOffset, firstUse, secondUse)

        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(firstUse)
        HelixCommandPopup.executeCommand("select-semantic-occurrences function", editor)
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(firstUse, secondUse)

        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(firstUse)
        HelixCommandPopup.executeCommand("select-semantic-in-class", editor)
        caretModel.allCarets.map { it.selectionStart }.sorted() shouldBe listOf(declOffset, firstUse, secondUse)

        // Invalid scope argument leaves carets unchanged
        caretModel.removeSecondaryCarets()
        caretModel.primaryCaret.removeSelection()
        caretModel.primaryCaret.moveToOffset(firstUse)
        HelixCommandPopup.executeCommand("select-semantic-occurrences invalidscope", editor)
        caretModel.caretCount shouldBe 1
        caretModel.primaryCaret.hasSelection().shouldBeFalse()
    }

    fun testBufferPickerCollectFilterCloseAndSpaceRouting() {
        val alphaFile = myFixture.configureByText("alpha.kt", "fun alpha() = 1").virtualFile
        val betaFile = myFixture.configureByText("beta.kt", "fun beta() = 2").virtualFile
        val activeEditor = myFixture.editor

        // 1. Item filtering (filename, path, status, multi-token, fuzzy)
        val mockOpenItem = BufferPickerItem(
            file = betaFile,
            fileName = "BetaService.kt",
            relativePath = "src/service/BetaService.kt",
            isOpen = true,
            isCurrent = true,
            isModified = true,
            splitLabel = "active • split 1",
        )
        mockOpenItem.matches("").shouldBeTrue()
        mockOpenItem.matches("beta").shouldBeTrue()
        mockOpenItem.matches("src service").shouldBeTrue()
        mockOpenItem.matches("split").shouldBeTrue()
        mockOpenItem.matches("bsvc").shouldBeTrue()
        mockOpenItem.matches("nonexistent").shouldBeFalse()

        // 2. collectBuffers lists current file first, open buffers ahead of closed recent files
        val fem = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
        fem.openFile(alphaFile, false)
        fem.openFile(betaFile, true)

        val initialItems = HelixBufferPickerPopup.collectBuffers(project, activeEditor)
        initialItems.shouldNotBeEmpty()
        initialItems.first().file shouldBe betaFile
        initialItems.first().isCurrent.shouldBeTrue()
        initialItems.first().isOpen.shouldBeTrue()
        initialItems.any { it.file == alphaFile && it.isOpen }.shouldBeTrue()

        // Mark alpha doc modified -> collected item reflects isModified
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            val alphaDoc = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance().getDocument(alphaFile)!!
            alphaDoc.setText("fun alpha() = 42")
        }
        val modifiedAlpha = HelixBufferPickerPopup.collectBuffers(project, activeEditor)
            .first { it.file == alphaFile }
        modifiedAlpha.isModified.shouldBeTrue()

        // 3. closeBuffer delegates to bufferCloser hook and real closeFile updates open buffers
        val closedViaHook = mutableListOf<String>()
        HelixBufferPickerPopup.bufferCloser = { _, item -> closedViaHook.add(item.fileName) }
        HelixBufferPickerPopup.closeBuffer(project, modifiedAlpha).shouldBeTrue()
        closedViaHook shouldBe listOf(modifiedAlpha.fileName)

        HelixBufferPickerPopup.bufferCloser = null
        HelixBufferPickerPopup.closeBuffer(project, modifiedAlpha).shouldBeTrue()
        fem.openFiles.contains(alphaFile).shouldBeFalse()

        // 4. openSelectedBuffer delegates cleanly through fileOpener hook
        val opened = mutableListOf<String>()
        HelixBufferPickerPopup.fileOpener = { _, vf -> opened.add(vf.name) }
        HelixBufferPickerPopup.openSelectedBuffer(activeEditor, alphaFile)
        opened shouldBe listOf("alpha.kt")

        // 5. space+b routing, runtime toggles, and dynamic Which-Key entry
        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedActions.add(actionId)
                true
            }

            // HELIX_NATIVE default
            HelixKeyHandler.handleKey(' ', activeEditor)
            HelixKeyHandler.handleKey('b', activeEditor).shouldBeTrue()
            HelixBufferPickerPopup.isShowing.shouldBeTrue()
            executedActions.isEmpty().shouldBeTrue()
            HelixWhichKeyMenus.spaceItems.first { it.key == "b" }.intelliJAction shouldBe
                "jp.titze.intellij.helix.bufferPicker"

            // Toggle to IDE_RECENT_FILES via command palette
            HelixBufferPickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("toggle-buffer-picker", activeEditor)
            HelixSettings.instance.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES
            HelixWhichKeyMenus.spaceItems.first { it.key == "b" }.intelliJAction shouldBe "RecentFiles"

            HelixKeyHandler.handleKey(' ', activeEditor)
            HelixKeyHandler.handleKey('b', activeEditor).shouldBeTrue()
            executedActions.last() shouldBe "RecentFiles"
            HelixBufferPickerPopup.isShowing.shouldBeFalse()

            // Set back to helix via :set and :set-buffer-picker-ide / -helix
            HelixCommandPopup.executeCommand("set buffer-picker helix", activeEditor)
            HelixSettings.instance.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
            HelixCommandPopup.executeCommand("set-buffer-picker-ide", activeEditor)
            HelixSettings.instance.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES
            HelixCommandPopup.executeCommand("set-buffer-picker-helix", activeEditor)
            HelixSettings.instance.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testFileDiagnosticsPickerCollectSortJumpAndSpaceRouting() {
        val code = """
            fun demo() {
                val infoLine = 1
                val errorLine = missingSymbol
                val warnLine = unusedVar
            }
        """.trimIndent()
        myFixture.configureByText("DiagDemo.kt", code)
        val editor = myFixture.editor
        val doc = editor.document

        // 1. Item filtering (message, severity, line:col, code preview, multi-token)
        val sampleItem = FileDiagnosticItem(
            severity = com.intellij.lang.annotation.HighlightSeverity.ERROR,
            severityName = "error",
            message = "Unresolved reference: missingSymbol",
            line = 3,
            column = 21,
            startOffset = code.indexOf("missingSymbol"),
            endOffset = code.indexOf("missingSymbol") + "missingSymbol".length,
            codePreview = "val errorLine = missingSymbol",
        )
        sampleItem.matches("").shouldBeTrue()
        sampleItem.matches("unresolved").shouldBeTrue()
        sampleItem.matches("error 3:21").shouldBeTrue()
        sampleItem.matches("errorLine").shouldBeTrue()
        sampleItem.matches("doesNotExist").shouldBeFalse()

        // 2. Empty file produces empty diagnostics list
        HelixDiagnosticsPickerPopup.collectDiagnostics(editor).isEmpty().shouldBeTrue()

        // 3. Add diagnostics of mixed severities and verify severity-descending then offset-ascending sort
        val markup = editor.markupModel
        fun addDiag(token: String, type: com.intellij.codeInsight.daemon.impl.HighlightInfoType, msg: String) {
            val start = code.indexOf(token)
            val end = start + token.length
            val hl = markup.addRangeHighlighter(
                start,
                end,
                com.intellij.openapi.editor.markup.HighlighterLayer.ERROR,
                null,
                com.intellij.openapi.editor.markup.HighlighterTargetArea.EXACT_RANGE,
            )
            hl.errorStripeTooltip = com.intellij.codeInsight.daemon.impl.HighlightInfo
                .newHighlightInfo(type)
                .range(start, end)
                .descriptionAndTooltip(msg)
                .create()
        }

        addDiag("infoLine", com.intellij.codeInsight.daemon.impl.HighlightInfoType.INFORMATION, "Style hint")
        addDiag("unusedVar", com.intellij.codeInsight.daemon.impl.HighlightInfoType.WARNING, "Unused variable")
        addDiag("missingSymbol", com.intellij.codeInsight.daemon.impl.HighlightInfoType.ERROR, "Unresolved symbol")
        // Duplicate at exact same range/message should be deduplicated
        addDiag("missingSymbol", com.intellij.codeInsight.daemon.impl.HighlightInfoType.ERROR, "Unresolved symbol")

        val collected = HelixDiagnosticsPickerPopup.collectDiagnostics(editor)
        collected.map { it.severityName to it.message } shouldBe listOf(
            "error" to "Unresolved symbol",
            "warning" to "Unused variable",
            "info" to "Style hint",
        )
        val firstDiag = collected.first()
        firstDiag.line shouldBe doc.getLineNumber(code.indexOf("missingSymbol")) + 1
        firstDiag.codePreview shouldBe "val errorLine = missingSymbol"

        // 4. jumpToDiagnostic moves caret, records jump, exits SELECT mode
        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixStateManager.getOrCreate(editor).setMode(HelixMode.SELECT)
        HelixDiagnosticsPickerPopup.jumpToDiagnostic(editor, collected[1])
        editor.caretModel.offset shouldBe collected[1].startOffset
        HelixStateManager.getOrCreate(editor).mode shouldBe HelixMode.NORMAL

        // Also test diagnosticJumper hook
        val jumped = mutableListOf<FileDiagnosticItem>()
        HelixDiagnosticsPickerPopup.diagnosticJumper = { _, item -> jumped.add(item) }
        HelixDiagnosticsPickerPopup.jumpToDiagnostic(editor, firstDiag)
        jumped shouldBe listOf(firstDiag)

        // 5. space+d / :diagnostics routing, space+D unchanged, toggles, Which-Key
        val executedActions = mutableListOf<String>()
        val originalExecutor = HelixActionDelegate.actionExecutor
        try {
            HelixActionDelegate.actionExecutor = { actionId, _ ->
                executedActions.add(actionId)
                true
            }

            // HELIX_NATIVE default on space+d and :diagnostics
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('d', editor).shouldBeTrue()
            HelixDiagnosticsPickerPopup.isShowing.shouldBeTrue()
            executedActions.isEmpty().shouldBeTrue()
            HelixWhichKeyMenus.spaceItems.first { it.key == "d" }.intelliJAction shouldBe
                "jp.titze.intellij.helix.diagnosticsPicker"

            HelixDiagnosticsPickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("diagnostics", editor)
            HelixDiagnosticsPickerPopup.isShowing.shouldBeTrue()

            // space+D stays Workspace Diagnostics
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('D', editor).shouldBeTrue()
            executedActions.last() shouldBe "ActivateProblemsViewToolWindow"

            // Toggle to legacy IDE_ERROR_DESCRIPTION
            HelixDiagnosticsPickerPopup.isShowing = false
            HelixCommandPopup.executeCommand("toggle-diagnostics-picker", editor)
            HelixSettings.instance.diagnosticsPickerMode shouldBe
                HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
            HelixWhichKeyMenus.spaceItems.first { it.key == "d" }.intelliJAction shouldBe "ShowErrorDescription"

            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('d', editor).shouldBeTrue()
            executedActions.last() shouldBe "ShowErrorDescription"
            HelixDiagnosticsPickerPopup.isShowing.shouldBeFalse()

            // Switch back via :set and :set-diagnostics-picker-*
            HelixCommandPopup.executeCommand("set diagnostics-picker helix", editor)
            HelixSettings.instance.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE
            HelixCommandPopup.executeCommand("set-diagnostics-picker-ide", editor)
            HelixSettings.instance.diagnosticsPickerMode shouldBe
                HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
            HelixCommandPopup.executeCommand("set-diagnostics-picker-helix", editor)
            HelixSettings.instance.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE
        } finally {
            HelixActionDelegate.actionExecutor = originalExecutor
        }
    }

    fun testWhichKeyTypedSelectionOpensDiagnosticsPickerCleanly() {
        myFixture.configureByText("WhichKeyDiag.kt", "fun ok() = 1\n")
        val editor = myFixture.editor
        val state = HelixStateManager.getOrCreate(editor)

        val (_, items) = HelixWhichKeyMenus.getMenu("space") ?: error("space menu missing")
        val panel = HelixWhichKeyPopup.createWhichKeyPanel("Space Menu", items, editor)

        // Simulate pressing Space first (which leaves pendingSequence = " ") and then typing 'd'
        // directly into the focused Which-Key panel key listener (without IdeEventQueue lock).
        HelixKeyHandler.handleKey(' ', editor)
        state.pendingSequence shouldBe " "

        val keyTyped = KeyEvent(
            panel,
            KeyEvent.KEY_TYPED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_UNDEFINED,
            'd',
        )
        panel.keyListeners.forEach { it.keyTyped(keyTyped) }

        keyTyped.isConsumed.shouldBeTrue()
        state.pendingSequence.isEmpty().shouldBeTrue()
        HelixDiagnosticsPickerPopup.isShowing.shouldBeTrue()
    }

    fun testFloatingPickerListsDisableExpandableOverflowPreventOverlapAndFitWholeRows() {
        val sampleFile = myFixture.configureByText(
            "HelixDiagnosticsPickerPopup.kt",
            "class HelixDiagnosticsPickerPopup",
        ).virtualFile

        // 1. Buffer Picker list configuration, exact integer row sizing, and non-overlapping cell rendering
        val longPathItem = BufferPickerItem(
            file = sampleFile,
            fileName = "HelixDiagnosticsPickerPopup.kt",
            relativePath = "src/main/kotlin/jp/titze/intellij/helix/ui/HelixDiagnosticsPickerPopup.kt",
            isOpen = true,
            isCurrent = true,
            isModified = true,
            splitLabel = "active • split 1",
        )
        val rootItem = BufferPickerItem(
            file = sampleFile,
            fileName = "README.md",
            relativePath = "README.md",
            isOpen = true,
            isCurrent = false,
            isModified = false,
            splitLabel = "open",
        )
        val bufferModel = CollectionListModel(listOf(longPathItem, rootItem))
        val bufferList = HelixBufferPickerPopup.createBufferList(bufferModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(bufferList, 12)
        val bufferScrollPane = HelixBufferPickerPopup.createBufferScrollPane(bufferList, rowHeight)

        bufferList.expandableItemsHandler.isEnabled.shouldBeFalse()
        bufferList.scrollableTracksViewportWidth.shouldBeTrue()
        bufferList.fixedCellHeight shouldBe rowHeight
        val viewportPrefHeight = bufferScrollPane.preferredSize.height -
            bufferScrollPane.insets.top -
            bufferScrollPane.insets.bottom
        (viewportPrefHeight % rowHeight) shouldBe 0

        // Lay out at real popup viewport width and verify filename/path never overlap or exceed bounds
        bufferList.setBounds(0, 0, 592, rowHeight * 12)
        val longComp = bufferList.cellRenderer.getListCellRendererComponent(
            bufferList,
            longPathItem,
            0,
            false,
            false,
        ) as java.awt.Container
        longComp.setBounds(0, 0, 592, rowHeight)
        layoutRecursively(longComp)

        val textPanel = longComp.getComponent(1) as java.awt.Container
        val westDetails = textPanel.getComponent(0)
        val pathLabel = textPanel.getComponent(1) as com.intellij.ui.components.JBLabel
        (westDetails.x + westDetails.width <= pathLabel.x).shouldBeTrue()
        (pathLabel.x + pathLabel.width <= textPanel.width).shouldBeTrue()
        (pathLabel.text == longPathItem.relativePath).shouldBeFalse()

        // Root files omit duplicate filename on the right
        val rootComp = bufferList.cellRenderer.getListCellRendererComponent(
            bufferList,
            rootItem,
            1,
            false,
            false,
        ) as java.awt.Container
        val rootTextPanel = rootComp.getComponent(1) as java.awt.Container
        val rootPathLabel = rootTextPanel.getComponent(1) as com.intellij.ui.components.JBLabel
        rootPathLabel.text shouldBe ""

        // 2. Directory helper checks
        HelixListUI.extractParentDirectory("README.md") shouldBe ""
        HelixListUI.extractParentDirectory("src/main/kotlin/App.kt") shouldBe "src/main/kotlin"

        // 3. Sister pickers also disable ExpandableItemsHandler and track viewport width
        val dirList = HelixDirectoryFilePickerPopup.createFileList(
            CollectionListModel(listOf(DirectoryFileItem(sampleFile, "a/b/c/File.kt", "File.kt"))),
        )
        dirList.expandableItemsHandler.isEnabled.shouldBeFalse()
        dirList.scrollableTracksViewportWidth.shouldBeTrue()

        val diagList = HelixDiagnosticsPickerPopup.createDiagnosticsList(CollectionListModel(emptyList()))
        diagList.expandableItemsHandler.isEnabled.shouldBeFalse()
        diagList.scrollableTracksViewportWidth.shouldBeTrue()
        HelixListUI.configureFixedRowSizing(diagList, 12) shouldBe diagList.fixedCellHeight

        val cmdList = HelixCommandPopup.createCommandList(CollectionListModel(HelixCommandPopup.COMMANDS))
        cmdList.expandableItemsHandler.isEnabled.shouldBeFalse()
        cmdList.scrollableTracksViewportWidth.shouldBeTrue()

        val regList = HelixRegistersPopup.createRegisterList(CollectionListModel(emptyList()))
        regList.expandableItemsHandler.isEnabled.shouldBeFalse()
        regList.scrollableTracksViewportWidth.shouldBeTrue()

        val macroList = HelixMacrosPopup.createMacroList(CollectionListModel(emptyList()))
        macroList.expandableItemsHandler.isEnabled.shouldBeFalse()
        macroList.scrollableTracksViewportWidth.shouldBeTrue()
    }

    fun testFileOperationsCommands() {
        val tempRoot = java.nio.file.Files.createTempDirectory("helix-file-ops-test").toFile()
        try {
            val fileA = myFixture.addFileToProject("dirA/Alpha.txt", "alpha content")
            val fileB = myFixture.addFileToProject("dirB/Ref.txt", "ref")
            fileB.shouldNotBeNull()
            myFixture.openFileInEditor(fileA.virtualFile)
            val editor = myFixture.editor

            // 1. :mkdir creates nested directories relative to :cd working directory
            jp.titze.intellij.helix.command.HelixDirectoryManager.changeDirectory(tempRoot.absolutePath, editor)
            HelixCommands.execute("mkdir sub/nested", editor)
            val nestedDir = java.io.File(tempRoot, "sub/nested")
            nestedDir.exists().shouldBeTrue()
            nestedDir.isDirectory.shouldBeTrue()

            // 2. :w <path> writes buffer content to a new file and handles overwrite confirmation
            HelixCommands.execute("w sub/nested/saved.txt", editor)
            val savedIo = java.io.File(nestedDir, "saved.txt")
            savedIo.exists().shouldBeTrue()
            savedIo.readText() shouldBe "alpha content"

            // Overwrite declined cancels write; :w! forces overwrite
            val currentDoc = myFixture.getDocument(fileA)
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                currentDoc.setText("updated alpha")
            }
            myFixture.openFileInEditor(fileA.virtualFile)
            jp.titze.intellij.helix.action.HelixFileOperations.confirmHandler = { _, _, _ -> false }
            try {
                HelixCommands.execute("w sub/nested/saved.txt", myFixture.editor)
                savedIo.readText() shouldBe "alpha content"

                HelixCommands.execute("w! sub/nested/saved.txt", myFixture.editor)
                savedIo.readText() shouldBe "updated alpha"
            } finally {
                jp.titze.intellij.helix.action.HelixFileOperations.confirmHandler = null
            }

            // 3. :mv renames in same directory (PSI rename) and moves to another project directory
            myFixture.openFileInEditor(fileA.virtualFile)
            HelixCommands.execute("mv Beta.txt", myFixture.editor)
            myFixture.findFileInTempDir("dirA/Alpha.txt").shouldBeNull()
            val renamedVFile = myFixture.findFileInTempDir("dirA/Beta.txt")
            renamedVFile.shouldNotBeNull()

            // Switch CWD to project base so relative project paths resolve cleanly for cross-dir :mv
            val projectBase = project.basePath ?: error("Project basePath missing")
            jp.titze.intellij.helix.command.HelixDirectoryManager.changeDirectory(projectBase, myFixture.editor)
            myFixture.openFileInEditor(renamedVFile)
            HelixCommands.execute("mv dirB/Gamma.txt", myFixture.editor)
            myFixture.findFileInTempDir("dirA/Beta.txt").shouldBeNull()
            val movedVFile = myFixture.findFileInTempDir("dirB/Gamma.txt")
            movedVFile.shouldNotBeNull()

            // 4. :rm respects confirmation and :rm! deletes without confirmation
            myFixture.openFileInEditor(movedVFile)
            jp.titze.intellij.helix.action.HelixFileOperations.confirmHandler = { _, _, _ -> false }
            try {
                HelixCommands.execute("rm", myFixture.editor)
                myFixture.findFileInTempDir("dirB/Gamma.txt").shouldNotBeNull()
            } finally {
                jp.titze.intellij.helix.action.HelixFileOperations.confirmHandler = null
            }

            HelixCommands.execute("rm!", myFixture.editor)
            myFixture.findFileInTempDir("dirB/Gamma.txt").shouldBeNull()

            // :rm with explicit path in tempRoot (external VFS fallback)
            jp.titze.intellij.helix.command.HelixDirectoryManager.changeDirectory(
                tempRoot.absolutePath,
                myFixture.editor,
            )
            HelixCommands.execute("rm! sub/nested/saved.txt", myFixture.editor)
            savedIo.exists().shouldBeFalse()
        } finally {
            jp.titze.intellij.helix.action.HelixFileOperations.confirmHandler = null
            jp.titze.intellij.helix.command.HelixDirectoryManager.reset()
            tempRoot.deleteRecursively()
        }
    }

    fun testYankHistoryPickerSpaceChordCommandAndFiltering() {
        myFixture.configureByText("YankPicker.kt", "hello world\nsecond")
        val editor = myFixture.editor
        val service = HelixYankHistoryService.instance

        // 1. Space Which-Key menu registers `"` -> yank_history
        val yankItem = HelixWhichKeyMenus.spaceItems.firstOrNull { it.key == "\"" }
        yankItem.shouldNotBeNull()
        yankItem.helixCommand shouldBe "yank_history"
        yankItem.intelliJAction shouldBe "jp.titze.intellij.helix.yankHistoryPicker"

        // 2. Command Palette includes yank-history and clear-yank-history
        val cmdItem = HelixCommandPopup.COMMANDS.first { it.name == "yank-history" }
        cmdItem.matches("yh").shouldBeTrue()
        cmdItem.matches("yanks").shouldBeTrue()

        // 3. Populate history with single, linewise, deleted, and multi-caret entries
        service.record(
            text = "alpha\nbeta",
            isLinewise = false,
            pieces = listOf("alpha", "beta"),
            sourceFileName = "AlphaFile.kt",
            timestamp = 1_000L,
        )
        service.record(
            text = "removedLine\n",
            isLinewise = true,
            sourceKind = HelixYankSourceKind.DELETE,
            sourceFileName = "DeleteFile.kt",
            timestamp = 2_000L,
        )

        // 4. Filter, multi-caret preview formatting, metadata badges, delete, and copy
        val allItems = HelixYankHistoryPopup.collectItems()
        allItems.size shouldBe 2
        allItems[0].indexLabel shouldBe "#1"
        allItems[0].entry.tagText shouldBe "[L] [del]"
        allItems[0].formatMetaText(nowMs = 12_000L) shouldBe "[L] [del] • DeleteFile.kt • 10s ago"
        allItems[1].entry.tagText shouldBe "[2 sel]"
        allItems[1].formatPreview() shouldBe "[0] alpha\n[1] beta"

        HelixYankHistoryPopup.collectItems("alpha").single().entry.text shouldBe "alpha\nbeta"
        HelixYankHistoryPopup.collectItems("DeleteFile").single().entry.text shouldBe "removedLine\n"
        HelixYankHistoryPopup.collectItems("ab").single().entry.text shouldBe "alpha\nbeta" // fuzzy match

        val historyList = HelixYankHistoryPopup.createHistoryList(CollectionListModel(allItems))
        historyList.expandableItemsHandler.isEnabled.shouldBeFalse()
        historyList.scrollableTracksViewportWidth.shouldBeTrue()

        HelixYankHistoryPopup.copyItemToClipboard(allItems[1])
        HelixRegisterManager.get('+')?.text shouldBe "alpha\nbeta"

        HelixYankHistoryPopup.deleteItem(allItems[0]).shouldBeTrue()
        service.size() shouldBe 1

        // 5. Space + " opens popup and updates last_picker; Space + ' re-opens it; :yank-history & :clear work
        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('"', editor)
        HelixYankHistoryPopup.isShowing.shouldBeTrue()
        HelixSpaceKeymap.lastPickerChar shouldBe '"'

        HelixYankHistoryPopup.isShowing = false
        HelixKeyHandler.handleKey(' ', editor)
        HelixKeyHandler.handleKey('\'', editor)
        HelixYankHistoryPopup.isShowing.shouldBeTrue()

        HelixYankHistoryPopup.isShowing = false
        HelixCommands.execute("yh", editor)
        HelixYankHistoryPopup.isShowing.shouldBeTrue()

        HelixCommands.execute("clear-yank-history", editor)
        service.isEmpty().shouldBeTrue()
    }

    fun testVcsHunkPreviewAndStageHunk() {
        myFixture.configureByText("sample.txt", "line0\nline1_new\nline2\n")
        val editor = myFixture.editor
        editor.caretModel.primaryCaret.moveToOffset(editor.document.getLineStartOffset(1))

        val hunk = jp.titze.intellij.helix.vcs.HelixVcsHunk(
            index = 0,
            totalCount = 2,
            line1 = 1,
            line2 = 2,
            vcsLine1 = 1,
            vcsLine2 = 2,
            type = jp.titze.intellij.helix.vcs.HunkChangeType.MODIFIED,
            removedLines = listOf("line1_old"),
            addedLines = listOf("line1_new"),
        )
        val hunk2 = hunk.copy(index = 1, line1 = 2, line2 = 3, vcsLine1 = 2, vcsLine2 = 3)

        val gitCalls = mutableListOf<List<String>>()
        try {
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.hunkProvider = { listOf(hunk, hunk2) }

            // Unified patch generation
            val patch = jp.titze.intellij.helix.vcs.HelixVcsHunkService.buildUnifiedPatch("src/sample.txt", hunk)
            patch.shouldContain("@@ -2,1 +2,1 @@")
            patch.shouldContain("-line1_old")
            patch.shouldContain("+line1_new")

            // space + v + v opens floating hunk preview card
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('v', editor)
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.isShowing().shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.currentHunkInTest?.index shouldBe 0

            // Step to next hunk
            val next = jp.titze.intellij.helix.ui.HelixVcsHunkPopup.stepHunk(editor, hunk, 1)
            next?.index shouldBe 1
            editor.caretModel.primaryCaret.logicalPosition.line shouldBe 2

            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.cancelActive().shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.isShowing().shouldBeFalse()

            // Invoking space v v from an unchanged line jumps to nearest next hunk (line 1)
            editor.caretModel.primaryCaret.moveToOffset(editor.document.getLineStartOffset(0))
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('v', editor)
            HelixKeyHandler.handleKey('v', editor)
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.isShowing().shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.currentHunkInTest?.index shouldBe 0
            editor.caretModel.primaryCaret.logicalPosition.line shouldBe 1
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.cancelActive().shouldBeTrue()

            // Stage & unstage fallback toggle via applyPatchToIndex
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.gitCommandRunner = { _, cmd, _ ->
                gitCalls.add(cmd)
                if ("--reverse" in cmd) {
                    jp.titze.intellij.helix.vcs.GitCommandResult(0, "", "")
                } else if (gitCalls.size == 1) {
                    jp.titze.intellij.helix.vcs.GitCommandResult(0, "", "")
                } else {
                    jp.titze.intellij.helix.vcs.GitCommandResult(1, "", "already staged")
                }
            }

            val tmpDir = java.io.File(System.getProperty("java.io.tmpdir"))
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.applyPatchToIndex(tmpDir, patch) shouldBe
                "Staged hunk to Git index"
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.applyPatchToIndex(tmpDir, patch) shouldBe
                "Unstaged hunk from Git index"
            gitCalls.any { "--cached" in it && "--reverse" !in it }.shouldBeTrue()
            gitCalls.any { "--reverse" in it && "--cached" in it }.shouldBeTrue()

            // Hunk yank stores diff in default register
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.yankHunk(editor, hunk)
            HelixRegisterManager.get('"')?.text.shouldContain("-line1_old")
            HelixRegisterManager.get('"')?.text.shouldContain("+line1_new")

            // Untracked file staging fallback
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.gitCommandRunner = { _, cmd, _ ->
                if ("ls-files" in cmd) {
                    jp.titze.intellij.helix.vcs.GitCommandResult(1, "", "")
                } else {
                    jp.titze.intellij.helix.vcs.GitCommandResult(0, "", "")
                }
            }
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.stageUntrackedFileIfApplicable(tmpDir, "new.txt") shouldBe
                "Staged new file to Git index"

            // Security hardening: safe git flags, no bare PATH fallback, and control-char path rejection
            val safeCmd = jp.titze.intellij.helix.vcs.HelixVcsHunkService.buildSafeGitCommand(
                listOf("git", "status"),
                "/usr/bin/git",
            )
            safeCmd.first() shouldBe "/usr/bin/git"
            safeCmd.contains("-c").shouldBeTrue()
            safeCmd.contains("core.fsmonitor=false").shouldBeTrue()

            jp.titze.intellij.helix.vcs.HelixVcsHunkService.gitCommandRunner = null
            val missingExec = jp.titze.intellij.helix.vcs.HelixVcsHunkService.runGit(
                tmpDir,
                listOf("git", "status"),
                project = null,
            )
            missingExec.exitCode shouldBe -1
            missingExec.stderr.shouldContain("Git executable not configured")

            io.kotest.assertions.throwables.shouldThrow<IllegalArgumentException> {
                jp.titze.intellij.helix.vcs.HelixVcsHunkService.buildUnifiedPatch("bad\npath.txt", hunk)
            }
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.computeRelativePath(
                java.io.File("/repo"),
                "/outside/file.txt",
            ) shouldBe null
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.computeRelativePath(
                java.io.File("/repo"),
                "/repo/src/file.txt",
            ) shouldBe "src/file.txt"
        } finally {
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.hunkProvider = null
            jp.titze.intellij.helix.vcs.HelixVcsHunkService.gitCommandRunner = null
            jp.titze.intellij.helix.ui.HelixVcsHunkPopup.cancelActive()
        }
    }

    fun testVcsHunkPopupPositioningAndWidth() {
        val visibleArea = java.awt.Rectangle(0, 1000, 1000, 800)
        val popupSize = java.awt.Dimension(680, 200)

        // Places popup directly below caret when space is available below
        val belowPos = jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculatePopupPosition(
            anchorPoint = java.awt.Point(120, 1100),
            lineHeight = 20,
            popupSize = popupSize,
            visibleArea = visibleArea,
            gap = 4,
            margin = 8,
        )
        belowPos shouldBe java.awt.Point(120, 1124)

        // Flips popup above caret when space below is insufficient
        val abovePos = jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculatePopupPosition(
            anchorPoint = java.awt.Point(120, 1700),
            lineHeight = 20,
            popupSize = popupSize,
            visibleArea = visibleArea,
            gap = 4,
            margin = 8,
        )
        abovePos shouldBe java.awt.Point(120, 1496)

        // Clamps horizontally inside visibleArea when caret is near the right edge
        val rightEdgePos = jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculatePopupPosition(
            anchorPoint = java.awt.Point(900, 1100),
            lineHeight = 20,
            popupSize = popupSize,
            visibleArea = visibleArea,
            gap = 4,
            margin = 8,
        )
        rightEdgePos shouldBe java.awt.Point(312, 1124)

        // Clamps vertically inside short viewports
        val shortViewport = java.awt.Rectangle(0, 0, 1000, 250)
        val clampedVertical = jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculatePopupPosition(
            anchorPoint = java.awt.Point(50, 100),
            lineHeight = 20,
            popupSize = popupSize,
            visibleArea = shortViewport,
            gap = 4,
            margin = 8,
        )
        clampedVertical shouldBe java.awt.Point(50, 42)

        // Card width adapts to narrow viewports and caps at POPUP_MAX_WIDTH
        jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculateCardWidth(1200, margin = 8) shouldBe 680
        jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculateCardWidth(500, margin = 8) shouldBe 484
        jp.titze.intellij.helix.ui.HelixVcsHunkPopup.calculateCardWidth(0, margin = 8) shouldBe 680
    }

    fun testGitBlameServiceParsingFormattingAndInlay() {
        val samplePorcelain = """
            aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa 1 1 1
            author Ada Lovelace
            author-time 1700000000
            summary Initial commit for analytical engine
            ${"\t"}val x = 1
            0000000000000000000000000000000000000000 2 2 1
            author Not Committed Yet
            author-time 1700000100
            summary Version of sample.kt from index
            ${"\t"}val y = 2
        """.trimIndent()

        val parsed = jp.titze.intellij.helix.vcs.HelixGitBlameService.parsePorcelainBlame(samplePorcelain)
        parsed.size shouldBe 2
        parsed[0]?.author shouldBe "Ada Lovelace"
        parsed[0]?.summary shouldBe "Initial commit for analytical engine"
        parsed[0]?.isUncommitted shouldBe false
        parsed[1]?.isUncommitted shouldBe true

        val formatted = jp.titze.intellij.helix.vcs.HelixGitBlameService.formatBlameText(
            parsed[0]!!,
            nowSeconds = 1700000000L + 3L * 86_400L,
        )
        formatted shouldBe "   Ada Lovelace • 3d ago • Initial commit for analytical engine"

        val uncommittedFormatted = jp.titze.intellij.helix.vcs.HelixGitBlameService.formatBlameText(parsed[1]!!)
        uncommittedFormatted shouldBe "   You • Uncommitted changes"

        myFixture.configureByText("blame.kt", "val x = 1\nval y = 2\n")
        val editor = myFixture.editor
        try {
            jp.titze.intellij.helix.vcs.HelixGitBlameService.attach(editor)
            jp.titze.intellij.helix.vcs.HelixGitBlameService.renderInlayForLine(editor, 0, parsed[0])
            editor.inlayModel.getAfterLineEndElementsInRange(0, editor.document.textLength).size shouldBe 1

            jp.titze.intellij.helix.vcs.HelixGitBlameService.renderInlayForLine(editor, 0, null)
            editor.inlayModel.getAfterLineEndElementsInRange(0, editor.document.textLength).size shouldBe 0
        } finally {
            jp.titze.intellij.helix.vcs.HelixGitBlameService.detach(editor)
            jp.titze.intellij.helix.vcs.HelixGitBlameService.clearCache()
        }
    }

    fun testGitBlameServiceDetachIsIdempotentOnEditorRelease() {
        myFixture.configureByText("blame_dispose.kt", "val a = 1\n")
        val factory = com.intellij.openapi.editor.EditorFactory.getInstance()
        val tempEditor = factory.createEditor(myFixture.editor.document, project)
        try {
            jp.titze.intellij.helix.vcs.HelixGitBlameService.attach(tempEditor)
            factory.releaseEditor(tempEditor)
            jp.titze.intellij.helix.vcs.HelixGitBlameService.detach(tempEditor)
        } finally {
            if (!tempEditor.isDisposed) {
                factory.releaseEditor(tempEditor)
            }
            jp.titze.intellij.helix.vcs.HelixGitBlameService.clearCache()
        }
    }

    private fun layoutRecursively(container: java.awt.Container) {
        container.doLayout()
        for (child in container.components) {
            if (child is java.awt.Container) {
                layoutRecursively(child)
            }
        }
    }

    fun testNativeHelixColonCommands() {
        myFixture.configureByText("chars.txt", "A😀\n")
        val editor = myFixture.editor

        editor.caretModel.primaryCaret.moveToOffset(0)
        HelixCommands.formatCharacterInfo(editor) shouldBe "'A' U+0041 (dec 65, UTF-8: 41)"

        editor.caretModel.primaryCaret.moveToOffset(1)
        HelixCommands.formatCharacterInfo(editor) shouldBe "'😀' U+1F600 (dec 128512, UTF-8: F0 9F 98 80)"

        editor.caretModel.primaryCaret.moveToOffset(editor.document.textLength)
        HelixCommands.formatCharacterInfo(editor) shouldBe "EOF"

        HelixEffectiveSettings.setSessionOption("scrolloff", 7)
        try {
            HelixCommands.formatOptionInfo("scrolloff", editor) shouldBe "scrolloff = 7 (:set-option)"
            HelixCommands.formatOptionInfo("nonexistent-opt", editor) shouldBe "Unknown option: nonexistent-opt"
        } finally {
            HelixEffectiveSettings.clearAllOverrides()
        }

        // :rsort sorts lines/selections in reverse order
        myFixture.configureByText("sort.txt", "apple\ncherry\nbanana")
        val sortEditor = myFixture.editor
        HelixCommands.execute("rsort", sortEditor)
        sortEditor.document.text shouldBe "cherry\nbanana\napple"

        // :wqa, :q!, :qa! delegate to expected IDE actions
        val executed = mutableListOf<String>()
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executed.add(actionId)
            true
        }
        try {
            HelixCommands.execute("q!", sortEditor)
            HelixCommands.execute("qa!", sortEditor)
            HelixCommands.execute("wqa", sortEditor)
            com.intellij.util.ui.UIUtil.dispatchAllInvocationEvents()
            executed shouldBe listOf("CloseContent", "CloseAllEditors", "SaveAll", "CloseAllEditors")
        } finally {
            HelixActionDelegate.actionExecutor = null
        }
    }

    fun testReloadAndReloadAllFollowHelix() {
        val docManager = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance()
        val tempDir = java.nio.file.Files.createTempDirectory("helix_reload_test_").toRealPath().toFile()
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(testRootDisposable, tempDir.canonicalPath)
        val ioFile1 = java.io.File(tempDir, "reload_one.txt")
        val ioFile2 = java.io.File(tempDir, "reload_two.txt")
        try {
            ioFile1.writeText("disk-one")
            ioFile2.writeText("disk-two")
            val lfs = com.intellij.openapi.vfs.LocalFileSystem.getInstance()
            val file1 = lfs.refreshAndFindFileByIoFile(ioFile1)!!
            val file2 = lfs.refreshAndFindFileByIoFile(ioFile2)!!

            myFixture.openFileInEditor(file1)
            val editor1 = myFixture.editor
            myFixture.openFileInEditor(file2)
            val editor2 = myFixture.editor
            val doc1 = editor1.document
            val doc2 = editor2.document

            // Strict Helix: :e! and :reload! are not registered
            val allNamesAndAliases = HelixCommands.COMMANDS.flatMap { listOf(it.name) + it.aliases }.toSet()
            allNamesAndAliases.contains("rl") shouldBe true
            allNamesAndAliases.contains("rla") shouldBe true
            allNamesAndAliases.contains("e!") shouldBe false
            allNamesAndAliases.contains("reload!") shouldBe false

            // :reload discards unsaved edits on current buffer
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                doc2.setText("unsaved-two")
            }
            docManager.isDocumentUnsaved(doc2) shouldBe true
            HelixCommands.execute("reload", editor2)
            doc2.text shouldBe "disk-two"
            docManager.isDocumentUnsaved(doc2) shouldBe false

            // :rl picks up external disk modification even when buffer has unsaved edits
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                doc2.setText("unsaved-two-again")
            }
            ioFile2.writeText("external-two")
            HelixCommands.execute("rl", editor2)
            doc2.text shouldBe "external-two"
            docManager.isDocumentUnsaved(doc2) shouldBe false

            // :reload-all and :rla discard unsaved changes across all open buffers
            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                doc1.setText("unsaved-one")
                doc2.setText("unsaved-two-third")
            }
            ioFile1.writeText("external-one")
            HelixCommands.execute("reload-all", editor2)
            doc1.text shouldBe "external-one"
            doc2.text shouldBe "external-two"
            docManager.isDocumentUnsaved(doc1) shouldBe false
            docManager.isDocumentUnsaved(doc2) shouldBe false

            com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                doc1.setText("dirty-one")
                doc2.setText("dirty-two")
            }
            HelixCommands.execute("rla", editor2)
            doc1.text shouldBe "external-one"
            doc2.text shouldBe "external-two"
            docManager.isDocumentUnsaved(doc1) shouldBe false
            docManager.isDocumentUnsaved(doc2) shouldBe false
        } finally {
            tempDir.deleteRecursively()
        }
    }

    fun testVimCompatCommandGating() {
        myFixture.configureByText("vim_compat.txt", "hello\n")
        val editor = myFixture.editor
        val executed = mutableListOf<String>()
        val prevVimCompat = HelixSettings.instance.vimCompatCommands
        HelixActionDelegate.actionExecutor = { id, _ ->
            executed.add(id)
            true
        }
        try {
            HelixSettings.instance.vimCompatCommands = false

            // Vim-only aliases are ignored when disabled
            for (cmd in listOf("u", "update", "only", "clo", "wmaximize", "diffget", "diffg")) {
                HelixCommands.execute(cmd, editor)
            }
            executed shouldBe emptyList()

            // Standard Helix commands stay active
            HelixCommands.execute("w", editor)
            HelixCommands.execute("unsplit", editor)
            HelixCommands.execute("close-split", editor)
            HelixCommands.execute("reset-diff-change", editor)
            executed shouldBe listOf("SaveAll", "UnsplitAll", "Unsplit", "Vcs.RollbackChangedLines")

            // Toggle option enables Vim-only aliases
            executed.clear()
            HelixCommands.execute("toggle-option vim-compat-commands", editor)
            HelixSettings.instance.vimCompatCommands.shouldBeTrue()

            HelixCommands.execute("u", editor)
            HelixCommands.execute("only", editor)
            HelixCommands.execute("clo", editor)
            HelixCommands.execute("wmaximize", editor)
            HelixCommands.execute("diffget", editor)
            executed shouldBe listOf(
                "SaveAll",
                "UnsplitAll",
                "Unsplit",
                "MaximizeEditorInSplit",
                "Vcs.RollbackChangedLines",
            )

            HelixCommands.execute("set-option vim-compat-commands=false", editor)
            HelixSettings.instance.vimCompatCommands.shouldBeFalse()
        } finally {
            HelixActionDelegate.actionExecutor = null
            HelixSettings.instance.vimCompatCommands = prevVimCompat
        }
    }

    fun testGlobalSearchPickerRoutingReplayAndToggleCommands() {
        myFixture.configureByText("SearchSample.kt", "alpha\nbeta\nGamma\ndelta\n")
        val editor = myFixture.editor
        val executedActions = mutableListOf<String>()
        val prevExecutor = HelixActionDelegate.actionExecutor
        HelixActionDelegate.actionExecutor = { actionId, _ ->
            executedActions.add(actionId)
            true
        }
        try {
            // Default HELIX_NATIVE: Space + / opens HelixGlobalSearchPopup and tracks lastPickerChar
            HelixSettings.instance.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.HELIX_NATIVE
            val spaceItem = HelixWhichKeyMenus.spaceItems.first { it.key == "/" }
            spaceItem.intelliJAction shouldBe "jp.titze.intellij.helix.globalSearchPicker"

            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('/', editor)
            HelixGlobalSearchPopup.isShowing.shouldBeTrue()
            HelixSpaceKeymap.lastPickerChar shouldBe '/'
            executedActions.isEmpty().shouldBeTrue()

            // Space + ' replays Space + /
            HelixGlobalSearchPopup.isShowing = false
            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('\'', editor)
            HelixGlobalSearchPopup.isShowing.shouldBeTrue()

            // :grep opens HelixGlobalSearchPopup directly
            HelixGlobalSearchPopup.isShowing = false
            HelixCommands.execute("grep", editor)
            HelixGlobalSearchPopup.isShowing.shouldBeTrue()

            // Toggle commands switch to legacy FindInPath and back
            HelixGlobalSearchPopup.isShowing = false
            HelixCommands.execute("toggle-global-search-picker", editor)
            HelixSettings.instance.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            HelixWhichKeyMenus.spaceItems.first { it.key == "/" }.intelliJAction shouldBe "FindInPath"

            HelixKeyHandler.handleKey(' ', editor)
            HelixKeyHandler.handleKey('/', editor)
            executedActions.last() shouldBe "FindInPath"
            HelixGlobalSearchPopup.isShowing.shouldBeFalse()

            HelixCommands.execute("set-global-search-picker-helix", editor)
            HelixSettings.instance.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.HELIX_NATIVE
            HelixCommands.execute("set-global-search-picker-ide", editor)
            HelixSettings.instance.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            HelixCommands.execute("toggle-global-search-picker", editor)
            HelixSettings.instance.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.HELIX_NATIVE
        } finally {
            HelixGlobalSearchPopup.isShowing = false
            HelixActionDelegate.actionExecutor = prevExecutor
        }
    }

    fun testProjectSearchServiceFilteringSmartCaseAndContextSnippet() {
        val file = myFixture.configureByText(
            "Sample.kt",
            "line1\nline2\nline3\ntargetMatch here\nline5\nline6\nline7\n",
        ).virtualFile

        // Smart case resolution
        GlobalSearchOptions(query = "hello", caseMode = SearchCaseMode.SMART).resolveCaseSensitive().shouldBeFalse()
        GlobalSearchOptions(query = "Hello", caseMode = SearchCaseMode.SMART).resolveCaseSensitive().shouldBeTrue()
        GlobalSearchOptions(query = "hello", caseMode = SearchCaseMode.SENSITIVE).resolveCaseSensitive().shouldBeTrue()
        GlobalSearchOptions(query = "Hello", caseMode = SearchCaseMode.INSENSITIVE)
            .resolveCaseSensitive().shouldBeFalse()

        // File glob and path prefix parsing
        val parsed = HelixProjectSearchService.parseFileFilter("*.kt, !*Test.kt, src/main/")
        parsed.fileMasks shouldBe "*.kt,!*Test.kt"
        parsed.pathPrefixes shouldBe listOf("src/main/")

        HelixProjectSearchService.matchesPathFilter("src/main/Foo.kt", parsed.pathPrefixes).shouldBeTrue()
        HelixProjectSearchService.matchesPathFilter("src/test/FooTest.kt", parsed.pathPrefixes).shouldBeFalse()
        HelixProjectSearchService.matchesPathFilter("src/main/gen/Foo.kt", listOf("!gen/")).shouldBeFalse()

        // Context snippet extraction
        val snippet = HelixProjectSearchService.loadContextSnippet(file, lineNumber = 4, contextRadius = 2)
        snippet.startLine shouldBe 2
        snippet.matchLineIndex shouldBe 2
        snippet.lines shouldBe listOf("line2", "line3", "targetMatch here", "line5", "line6")

        // Search runner hook validates invalid regex error path and batch forwarding
        var capturedBatch: GlobalSearchBatch? = null
        HelixProjectSearchService.startSearch(
            project,
            GlobalSearchOptions(query = "[unclosed", isRegex = true),
        ) { batch -> capturedBatch = batch }
        capturedBatch.shouldNotBeNull()
        capturedBatch.errorMessage.shouldNotBeNull()
        capturedBatch.isDone shouldBe true

        val dummyMatch = GlobalSearchMatch(
            file = file,
            fileName = file.name,
            relativePath = "Sample.kt",
            lineNumber = 4,
            column = 1,
            matchStartInLine = 0,
            matchEndInLine = 11,
            lineText = "targetMatch here",
        )
        HelixProjectSearchService.searchRunner = { _, _, gen, onBatch ->
            onBatch(GlobalSearchBatch(gen, listOf(dummyMatch), isTruncated = false, isDone = true))
        }
        HelixProjectSearchService.startSearch(project, GlobalSearchOptions(query = "targetMatch")) { batch ->
            capturedBatch = batch
        }
        capturedBatch?.matches shouldBe listOf(dummyMatch)
    }

    fun testGlobalSearchPopupCtrlRRegisterInsertion() {
        myFixture.configureByText("RegSearch.kt", "hello world\n")
        val editor = myFixture.editor
        HelixRegisterManager.set('a', HelixRegisterEntry("needle\nvalue"))

        val helper = HelixPromptRegisterHelper()
        val field = HelixGlobalSearchPopup.createRegisterAwareField("", helper)
        val statusLabel = com.intellij.ui.components.JBLabel("")
        var restored = 0
        helper.attach(field, statusLabel, { editor }) { restored++ }

        val ctrlR = KeyEvent(
            field,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            InputEvent.CTRL_DOWN_MASK,
            KeyEvent.VK_R,
            '\u0012',
        )
        (field as KeyboardAwareFocusOwner).skipKeyEventDispatcher(ctrlR).shouldBeTrue()
        field.keyListeners.forEach { it.keyPressed(ctrlR) }
        helper.isPending.shouldBeTrue()
        statusLabel.text shouldBe HelixBundle.message("prompt.register.pending")

        val regKeyTyped = KeyEvent(
            field,
            KeyEvent.KEY_TYPED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_UNDEFINED,
            'a',
        )
        field.keyListeners.forEach { it.keyTyped(regKeyTyped) }
        helper.isPending.shouldBeFalse()
        field.text shouldBe "needle value"
        restored shouldBe 1

        // Esc while armed only disarms reg?
        field.keyListeners.forEach { it.keyPressed(ctrlR) }
        helper.isPending.shouldBeTrue()
        val escEvent = KeyEvent(
            field,
            KeyEvent.KEY_PRESSED,
            System.currentTimeMillis(),
            0,
            KeyEvent.VK_ESCAPE,
            KeyEvent.CHAR_UNDEFINED,
        )
        field.keyListeners.forEach { it.keyPressed(escEvent) }
        helper.isPending.shouldBeFalse()
        escEvent.isConsumed.shouldBeTrue()
        field.text shouldBe "needle value"
        restored shouldBe 2
    }

    fun testGlobalSearchPopupFocusTraversalAndListNavigation() {
        val helper = HelixPromptRegisterHelper()
        val field = HelixGlobalSearchPopup.createRegisterAwareField("", helper)
        // Must be false so Swing does not swallow Tab before KeyListener sees it
        field.focusTraversalKeysEnabled.shouldBeFalse()

        // 2-element focus ring (empty results list): query <-> glob
        HelixGlobalSearchPopup.resolveNextFocusIndex(0, 2, reverse = false) shouldBe 1
        HelixGlobalSearchPopup.resolveNextFocusIndex(1, 2, reverse = false) shouldBe 0
        HelixGlobalSearchPopup.resolveNextFocusIndex(0, 2, reverse = true) shouldBe 1
        HelixGlobalSearchPopup.resolveNextFocusIndex(1, 2, reverse = true) shouldBe 0

        // 3-element focus ring (non-empty results list): query -> glob -> list -> query
        HelixGlobalSearchPopup.resolveNextFocusIndex(0, 3, reverse = false) shouldBe 1
        HelixGlobalSearchPopup.resolveNextFocusIndex(1, 3, reverse = false) shouldBe 2
        HelixGlobalSearchPopup.resolveNextFocusIndex(2, 3, reverse = false) shouldBe 0
        HelixGlobalSearchPopup.resolveNextFocusIndex(0, 3, reverse = true) shouldBe 2
        HelixGlobalSearchPopup.resolveNextFocusIndex(2, 3, reverse = true) shouldBe 1
        HelixGlobalSearchPopup.resolveNextFocusIndex(1, 3, reverse = true) shouldBe 0

        // Guard for empty count
        HelixGlobalSearchPopup.resolveNextFocusIndex(0, 0, reverse = false) shouldBe 0

        fun keyPressed(code: Int, modifiers: Int = 0): KeyEvent =
            KeyEvent(field, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), modifiers, code, KeyEvent.CHAR_UNDEFINED)

        fun keyTyped(ch: Char, modifiers: Int = 0): KeyEvent =
            KeyEvent(field, KeyEvent.KEY_TYPED, System.currentTimeMillis(), modifiers, KeyEvent.VK_UNDEFINED, ch)

        HelixGlobalSearchPopup.isListNavigationKeyPressed(keyPressed(KeyEvent.VK_J)).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(keyPressed(KeyEvent.VK_K)).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(keyPressed(KeyEvent.VK_G)).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(
            keyPressed(KeyEvent.VK_G, InputEvent.SHIFT_DOWN_MASK),
        ).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(
            keyPressed(KeyEvent.VK_J, InputEvent.SHIFT_DOWN_MASK),
        ).shouldBeFalse()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(
            keyPressed(KeyEvent.VK_J, InputEvent.CTRL_DOWN_MASK),
        ).shouldBeFalse()
        HelixGlobalSearchPopup.isListNavigationKeyPressed(keyPressed(KeyEvent.VK_A)).shouldBeFalse()

        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('j')).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('k')).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('g')).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('G', InputEvent.SHIFT_DOWN_MASK)).shouldBeTrue()
        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('j', InputEvent.CTRL_DOWN_MASK)).shouldBeFalse()
        HelixGlobalSearchPopup.isListNavigationTypedChar(keyTyped('a')).shouldBeFalse()

        val footer = HelixBundle.message("popup.globalSearch.footer")
        footer.contains("glob/list").shouldBeTrue()
        footer.contains("j/k").shouldBeTrue()
    }

    fun testGlobalSearchPreviewHighlightRanges() {
        val file = myFixture.configureByText("Preview.kt", "val a = 1\nval target = 2\nval c = 3\n").virtualFile
        val match = GlobalSearchMatch(
            file = file,
            fileName = "Preview.kt",
            relativePath = "Preview.kt",
            lineNumber = 10,
            column = 5,
            matchStartInLine = 4,
            matchEndInLine = 10,
            lineText = "val target = 2",
        )
        val snippet = GlobalSearchContextSnippet(
            lines = listOf("val a = 1", "val target = 2", "val c = 3"),
            startLine = 9,
            matchLineIndex = 1,
        )
        val (formatted, ranges) = HelixGlobalSearchPopup.buildFormattedPreview(snippet, match)
        ranges shouldNotBe null
        val r = ranges!!
        formatted.substring(r.lineStartOffset, r.lineEndOffset) shouldBe "> 10 | val target = 2"
        formatted.substring(r.matchStartOffset!!, r.matchEndOffset!!) shouldBe "target"

        // Empty / invalid span yields null inline match offsets while keeping line highlight
        val emptySpanMatch = match.copy(matchStartInLine = 4, matchEndInLine = 4)
        val (_, emptyRanges) = HelixGlobalSearchPopup.buildFormattedPreview(snippet, emptySpanMatch)
        emptyRanges shouldNotBe null
        emptyRanges!!.matchStartOffset shouldBe null
        emptyRanges.matchEndOffset shouldBe null

        // Out-of-bounds span is clamped safely within the line
        val longSpanMatch = match.copy(matchStartInLine = 4, matchEndInLine = 999)
        val (_, clampedRanges) = HelixGlobalSearchPopup.buildFormattedPreview(snippet, longSpanMatch)
        formatted.substring(clampedRanges!!.matchStartOffset!!, clampedRanges.matchEndOffset!!) shouldBe "target = 2"

        // Fallback when snippet.lines is empty
        val emptySnippet = GlobalSearchContextSnippet(emptyList(), startLine = 1, matchLineIndex = 0)
        val (fallbackText, fallbackRanges) = HelixGlobalSearchPopup.buildFormattedPreview(emptySnippet, match)
        fallbackText shouldBe "val target = 2"
        fallbackRanges!!.lineStartOffset shouldBe 0
        fallbackRanges.lineEndOffset shouldBe fallbackText.length
        fallbackText.substring(fallbackRanges.matchStartOffset!!, fallbackRanges.matchEndOffset!!) shouldBe "target"
    }

    fun testGlobalSearchPopupToggleChipsUpdateUiOnClick() {
        var searchCount = 0
        val initial = GlobalSearchOptions(
            query = "foo",
            caseMode = SearchCaseMode.SMART,
            isRegex = false,
            wholeWord = false,
        )
        val (controls, state) = HelixGlobalSearchPopup.buildInteractiveControls(initial) {
            searchCount++
        }

        fun clickChip(component: java.awt.Component) {
            val event = MouseEvent(
                component,
                MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(),
                0,
                1,
                1,
                1,
                false,
            )
            component.mouseListeners.forEach { it.mouseClicked(event) }
        }

        // Initial visual state matches initial options
        controls.caseChip.displayText shouldBe SearchCaseMode.SMART.chipLabel
        controls.caseChip.isActive.shouldBeTrue()
        controls.caseChip.toolTipText shouldBe SearchCaseMode.SMART.tooltip
        controls.regexChip.isActive.shouldBeFalse()
        controls.wordChip.isActive.shouldBeFalse()

        // Clicking caseChip cycles state and updates label, tooltip, and active highlight
        val nextCase = SearchCaseMode.SMART.next()
        clickChip(controls.caseChip)
        state.caseMode shouldBe nextCase
        controls.caseChip.displayText shouldBe nextCase.chipLabel
        controls.caseChip.toolTipText shouldBe nextCase.tooltip
        controls.caseChip.isActive shouldBe (nextCase != SearchCaseMode.INSENSITIVE)
        searchCount shouldBe 1

        // Clicking regexChip toggles state and active highlight
        clickChip(controls.regexChip)
        state.isRegex.shouldBeTrue()
        controls.regexChip.isActive.shouldBeTrue()
        searchCount shouldBe 2

        clickChip(controls.regexChip)
        state.isRegex.shouldBeFalse()
        controls.regexChip.isActive.shouldBeFalse()
        searchCount shouldBe 3

        // Clicking wordChip toggles state and active highlight
        clickChip(controls.wordChip)
        state.wholeWord.shouldBeTrue()
        controls.wordChip.isActive.shouldBeTrue()
        searchCount shouldBe 4

        clickChip(controls.wordChip)
        state.wholeWord.shouldBeFalse()
        controls.wordChip.isActive.shouldBeFalse()
        searchCount shouldBe 5
    }

    fun testGlobalSearchPreviewScrollMathAndContextRadius() {
        // Center a middle line within a taller scrollable snippet
        HelixGlobalSearchPopup.resolveCenteredScrollY(
            lineY = 400,
            lineHeight = 20,
            viewportHeight = 160,
            contentHeight = 900,
        ) shouldBe 330

        // Near top clamps to 0
        HelixGlobalSearchPopup.resolveCenteredScrollY(
            lineY = 20,
            lineHeight = 20,
            viewportHeight = 160,
            contentHeight = 900,
        ) shouldBe 0

        // Near bottom clamps to contentHeight - viewportHeight
        HelixGlobalSearchPopup.resolveCenteredScrollY(
            lineY = 860,
            lineHeight = 20,
            viewportHeight = 160,
            contentHeight = 900,
        ) shouldBe 740

        // Content shorter than viewport stays at 0
        HelixGlobalSearchPopup.resolveCenteredScrollY(
            lineY = 40,
            lineHeight = 20,
            viewportHeight = 160,
            contentHeight = 100,
        ) shouldBe 0

        // Half-page preview scrolling clamps at bounds
        HelixGlobalSearchPopup.resolvePreviewScrollY(
            currentY = 100,
            viewportHeight = 160,
            contentHeight = 900,
            down = true,
        ) shouldBe 180
        HelixGlobalSearchPopup.resolvePreviewScrollY(
            currentY = 100,
            viewportHeight = 160,
            contentHeight = 900,
            down = false,
        ) shouldBe 20
        HelixGlobalSearchPopup.resolvePreviewScrollY(
            currentY = 700,
            viewportHeight = 160,
            contentHeight = 900,
            down = true,
        ) shouldBe 740
        HelixGlobalSearchPopup.resolvePreviewScrollY(
            currentY = 30,
            viewportHeight = 160,
            contentHeight = 900,
            down = false,
        ) shouldBe 0

        // Default context radius loads 25 lines before and after the match (51 total)
        HelixProjectSearchService.DEFAULT_CONTEXT_RADIUS shouldBe 25
        val content = (1..80).joinToString("\n") { "line $it" }
        val file = myFixture.configureByText("LongContext.kt", content).virtualFile
        val midSnippet = HelixProjectSearchService.loadContextSnippet(file, lineNumber = 40)
        midSnippet.lines.size shouldBe 51
        midSnippet.startLine shouldBe 15
        midSnippet.matchLineIndex shouldBe 25
        midSnippet.lines[midSnippet.matchLineIndex] shouldBe "line 40"

        // Clamps cleanly at start of file
        val topSnippet = HelixProjectSearchService.loadContextSnippet(file, lineNumber = 3)
        topSnippet.startLine shouldBe 1
        topSnippet.matchLineIndex shouldBe 2
        topSnippet.lines.size shouldBe 28

        // Footer advertises Ctrl+d/u preview scrolling and Ctrl+r register insertion
        val footer = HelixBundle.message("popup.globalSearch.footer")
        footer.contains("Ctrl+d/u").shouldBeTrue()
        footer.contains("Ctrl+r").shouldBeTrue()
    }
}
