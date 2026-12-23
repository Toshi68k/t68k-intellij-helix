// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.settings

import com.intellij.notification.Notification
import com.intellij.notification.NotificationType
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.config.HelixOptionOverride
import jp.titze.intellij.helix.config.OptionStatus
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.keymap.HelixKeyContext
import jp.titze.intellij.helix.keymap.HelixKeyOwner
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixShortcutPolicy
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.ui.HelixTheme

class HelixSettingsTest : BasePlatformTestCase() {

    override fun tearDown() {
        // Reset settings to defaults
        val settings = HelixSettings.instance
        settings.searchUiMode = HelixSearchUiMode.STOCK_HELIX
        settings.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        settings.escapeMode = HelixEscapeMode.HELIX_STANDARD
        settings.macroRecordingMode = HelixMacroRecordingMode.HELIX_NATIVE
        settings.bufferPickerMode = HelixBufferPickerMode.HELIX_NATIVE
        settings.diagnosticsPickerMode = HelixDiagnosticsPickerMode.HELIX_NATIVE
        settings.lineNumberMode = HelixLineNumberMode.IDE_DEFAULT
        settings.jumpListMaxEntries = HelixSettings.DEFAULT_JUMP_LIST_MAX_ENTRIES
        settings.promptHistoryMaxEntries = HelixSettings.DEFAULT_PROMPT_HISTORY_MAX_ENTRIES
        settings.colorTheme = HelixColorTheme.SYNC
        settings.colorModes = true
        settings.cursorTint = true
        settings.resetToNormalOnTabSwitch = true
        settings.whichKeyColumnLayout = WhichKeyColumnLayout.AUTO
        settings.whichKeyMaxRows = 0
        settings.ctrlKeyOverrides = emptyMap()
        settings.cursorShapeNormal = HelixCursorShape.BLOCK
        settings.cursorShapeInsert = HelixCursorShape.BAR
        settings.cursorShapeSelect = HelixCursorShape.BLOCK
        settings.searchSmartCase = true
        settings.searchWrapAround = true
        settings.jumpLabelAlphabet = "jfkdlsaurieowpqnvmcxz"
        settings.toolWindowNavigationEnabled = false
        settings.toolWindowSeamlessFocusJump = true
        settings.toolWindowSearchConfirmOnEnter = true
        settings.toolWindowSpaceSwitcher = true
        settings.toolWindowCommitSpaceSwitcher = true
        settings.activateInReadOnlyViewers = true
        settings.yankHistoryMaxEntries = HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES
        settings.yankHistoryIncludeDeletes = false
        settings.yankHistoryPersistToDisk = false
        settings.yankHistorySkipSecrets = true
        settings.pasteCycleEnabled = true
        settings.selectAfterPaste = true
        settings.cliConfigFallbackMode = HelixCliConfigFallbackMode.KEYMAPS_ONLY
        settings.lastSeenVersion = ""
        settings.drainPendingUpgradeNotices()
        HelixUpgradeNotices.notificationDisplayer = null
        HelixKeymapManager.resetToDefaults()
        HelixEffectiveSettings.clearAllOverrides()
        jp.titze.intellij.helix.ui.HelixPromptHistory.clear()
        jp.titze.intellij.helix.register.HelixYankHistoryService.instanceOrNull()?.clear()
        super.tearDown()
    }

    fun testDefaultSettings() {
        val settings = HelixSettings.instance
        settings.searchUiMode shouldBe HelixSearchUiMode.STOCK_HELIX
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD
        settings.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD
        settings.macroRecordingMode shouldBe HelixMacroRecordingMode.HELIX_NATIVE
        settings.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
        settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE
        settings.jumpListMaxEntries shouldBe 100
        settings.promptHistoryMaxEntries shouldBe 100
        settings.colorTheme shouldBe HelixColorTheme.SYNC
        settings.colorModes.shouldBeTrue()
        settings.cursorTint.shouldBeTrue()
        settings.lineNumberMode shouldBe HelixLineNumberMode.IDE_DEFAULT
        settings.resetToNormalOnTabSwitch.shouldBeTrue()
        settings.whichKeyColumnLayout shouldBe WhichKeyColumnLayout.AUTO
        settings.whichKeyMaxRows shouldBe 0
        settings.cursorShapeNormal shouldBe HelixCursorShape.BLOCK
        settings.cursorShapeInsert shouldBe HelixCursorShape.BAR
        settings.cursorShapeSelect shouldBe HelixCursorShape.BLOCK
        settings.searchSmartCase.shouldBeTrue()
        settings.searchWrapAround.shouldBeTrue()
        settings.jumpLabelAlphabet shouldBe "jfkdlsaurieowpqnvmcxz"
        settings.toolWindowNavigationEnabled.shouldBeFalse()
        settings.toolWindowSeamlessFocusJump.shouldBeTrue()
        settings.toolWindowSearchConfirmOnEnter.shouldBeTrue()
        settings.toolWindowSpaceSwitcher.shouldBeTrue()
        settings.toolWindowCommitSpaceSwitcher.shouldBeTrue()
        settings.activateInReadOnlyViewers.shouldBeTrue()
        settings.yankHistoryMaxEntries shouldBe 50
        settings.yankHistoryIncludeDeletes.shouldBeFalse()
        settings.yankHistoryPersistToDisk.shouldBeFalse()
        settings.yankHistorySkipSecrets.shouldBeTrue()
        settings.pasteCycleEnabled.shouldBeTrue()
        settings.selectAfterPaste.shouldBeTrue()
        settings.cliConfigFallbackMode shouldBe HelixCliConfigFallbackMode.KEYMAPS_ONLY
    }

    fun testLineNumberModePersistence() {
        val settings = HelixSettings.instance
        settings.lineNumberMode = HelixLineNumberMode.SMART
        settings.lineNumberMode shouldBe HelixLineNumberMode.SMART

        settings.lineNumberMode = HelixLineNumberMode.RELATIVE
        settings.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE

        settings.lineNumberMode = HelixLineNumberMode.HYBRID
        settings.lineNumberMode shouldBe HelixLineNumberMode.HYBRID

        settings.lineNumberMode = HelixLineNumberMode.PURE_RELATIVE
        settings.lineNumberMode shouldBe HelixLineNumberMode.PURE_RELATIVE

        settings.lineNumberMode = HelixLineNumberMode.ABSOLUTE
        settings.lineNumberMode shouldBe HelixLineNumberMode.ABSOLUTE

        settings.lineNumberMode = HelixLineNumberMode.OFF
        settings.lineNumberMode shouldBe HelixLineNumberMode.OFF
    }

    fun testWhichKeyLayoutAndMaxRowsPersistence() {
        val settings = HelixSettings.instance

        settings.whichKeyColumnLayout = WhichKeyColumnLayout.FOUR_COLUMNS
        settings.whichKeyColumnLayout shouldBe WhichKeyColumnLayout.FOUR_COLUMNS

        settings.whichKeyColumnLayout = WhichKeyColumnLayout.SINGLE_COLUMN
        settings.whichKeyColumnLayout shouldBe WhichKeyColumnLayout.SINGLE_COLUMN

        settings.whichKeyColumnLayout = WhichKeyColumnLayout.AUTO
        settings.whichKeyColumnLayout shouldBe WhichKeyColumnLayout.AUTO

        settings.whichKeyMaxRows = 8
        settings.whichKeyMaxRows shouldBe 8

        settings.whichKeyMaxRows = -5
        settings.whichKeyMaxRows shouldBe 0

        settings.whichKeyMaxRows = 100
        settings.whichKeyMaxRows shouldBe 50
    }

    fun testJumpListMaxEntriesClamping() {
        val settings = HelixSettings.instance

        settings.jumpListMaxEntries = 50
        settings.jumpListMaxEntries shouldBe 50

        settings.jumpListMaxEntries = 5
        settings.jumpListMaxEntries shouldBe HelixSettings.MIN_JUMP_LIST_ENTRIES

        settings.jumpListMaxEntries = 5000
        settings.jumpListMaxEntries shouldBe HelixSettings.MAX_JUMP_LIST_ENTRIES
    }

    fun testColorThemeSettingsAndResolution() {
        val settings = HelixSettings.instance

        settings.colorTheme = HelixColorTheme.DARK
        settings.colorTheme shouldBe HelixColorTheme.DARK
        HelixTheme.isDark.shouldBeTrue()
        HelixTheme.CARD_BG.rgb shouldBe java.awt.Color(0x151622).rgb
        HelixTheme.KEYCAP_SUBMENU_FG.rgb shouldBe java.awt.Color(0xC7D2FE).rgb

        settings.colorTheme = HelixColorTheme.DARK_NEUTRAL
        settings.colorTheme shouldBe HelixColorTheme.DARK_NEUTRAL
        HelixTheme.isDark.shouldBeTrue()
        HelixTheme.CARD_BG.rgb shouldBe java.awt.Color(0x26282E).rgb
        HelixTheme.KEYCAP_SUBMENU_FG.rgb shouldBe java.awt.Color(0x8AB4F8).rgb

        settings.colorTheme = HelixColorTheme.LIGHT
        settings.colorTheme shouldBe HelixColorTheme.LIGHT
        HelixTheme.isDark.shouldBeFalse()
        HelixTheme.CARD_BG.rgb shouldBe java.awt.Color(0xFAFAFC).rgb
        HelixTheme.KEYCAP_SUBMENU_FG.rgb shouldBe java.awt.Color(0x3730A3).rgb

        settings.colorTheme = HelixColorTheme.SYNC
        settings.colorTheme shouldBe HelixColorTheme.SYNC
        HelixTheme.currentSyncDarkPalette().cardBg.rgb shouldBe java.awt.Color(0x26282E).rgb
    }

    fun testDeriveDarkPaletteAdaptsToIdeTheme() {
        val editorBg = java.awt.Color(0x1E1F22)
        val popupBg = java.awt.Color(0x2B2D30)
        val labelFg = java.awt.Color(0xDFE1E5)
        val helpFg = java.awt.Color(0x7A7E85)
        val linkFg = java.awt.Color(0x548AF7)
        val border = java.awt.Color(0x393B40)

        val palette = HelixTheme.deriveDarkPalette(
            key = 1L,
            popupBg = popupBg,
            editorBg = editorBg,
            labelFg = labelFg,
            helpFg = helpFg,
            linkFg = linkFg,
            ideBorder = border,
        )

        com.intellij.ui.ColorUtil.isDark(palette.cardBg).shouldBeTrue()
        // Elevated above editor background instead of sinking darker than it
        (palette.cardBg.red > editorBg.red).shouldBeTrue()
        // Leaf keycaps stay neutral while submenu keycaps carry accent tint
        (palette.keycapSubmenuFg.rgb != palette.keycapFg.rgb).shouldBeTrue()
        (palette.keycapSubmenuBg.rgb != palette.keycapBg.rgb).shouldBeTrue()
        palette.itemTextColor.rgb shouldBe labelFg.rgb

        // When editor and popup share the exact same color, cardBg lifts slightly so it remains distinct
        val sameBgPalette = HelixTheme.deriveDarkPalette(
            key = 2L,
            popupBg = editorBg,
            editorBg = editorBg,
            labelFg = labelFg,
            helpFg = helpFg,
            linkFg = linkFg,
            ideBorder = border,
        )
        (sameBgPalette.cardBg.rgb != editorBg.rgb).shouldBeTrue()
    }

    fun testConfigurableModificationsAndApply() {
        val configurable = HelixConfigurable()
        configurable.createComponent()

        val settings = HelixSettings.instance
        settings.jumpListMaxEntries = 100
        settings.colorTheme = HelixColorTheme.SYNC
        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.jumpListMaxEntries = 50
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.promptHistoryMaxEntries = 50
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.resetToNormalOnTabSwitch = false
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.escapeMode = HelixEscapeMode.PROGRESSIVE
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        configurable.disposeUIResources()
    }

    fun testLineNavigationModeSetting() {
        val settings = HelixSettings.instance
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD

        settings.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.VIM_STANDARD

        settings.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        settings.lineNavigationMode shouldBe HelixLineNavigationMode.HELIX_STANDARD
    }

    fun testEscapeModePersistenceAndPanel() {
        val settings = HelixSettings.instance
        settings.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD

        settings.escapeMode = HelixEscapeMode.PROGRESSIVE
        settings.escapeMode shouldBe HelixEscapeMode.PROGRESSIVE

        settings.escapeMode = HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY
        settings.escapeMode shouldBe HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY

        HelixEscapeMode.fromString("helix") shouldBe HelixEscapeMode.HELIX_STANDARD
        HelixEscapeMode.fromString("progressive") shouldBe HelixEscapeMode.PROGRESSIVE
        HelixEscapeMode.fromString("collapse-and-keep-primary") shouldBe HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY

        val behaviorPanel = HelixBehaviorPanel()
        try {
            behaviorPanel.reset(settings)
            behaviorPanel.collapseAllEscapeRadio?.isSelected?.shouldBeTrue()
            behaviorPanel.isModified(settings).shouldBeFalse()

            behaviorPanel.progressiveEscapeRadio?.isSelected = true
            behaviorPanel.isModified(settings).shouldBeTrue()
            behaviorPanel.apply(settings)
            settings.escapeMode shouldBe HelixEscapeMode.PROGRESSIVE
            behaviorPanel.isModified(settings).shouldBeFalse()

            // TOML override locks radio buttons and shows provenance notice
            val overrides = mapOf(
                "escape-mode" to HelixOptionOverride(
                    key = "escape-mode",
                    value = HelixEscapeMode.HELIX_STANDARD,
                    rawValueString = "helix",
                    sourceFile = java.io.File("/path/to/intellij.toml"),
                    lineNumber = 4,
                    status = OptionStatus.APPLIED,
                ),
            )
            HelixEffectiveSettings.applyTomlOverrides(overrides)
            behaviorPanel.reset(settings)

            behaviorPanel.helixEscapeRadio?.isEnabled?.shouldBeFalse()
            behaviorPanel.progressiveEscapeRadio?.isEnabled?.shouldBeFalse()
            behaviorPanel.collapseAllEscapeRadio?.isEnabled?.shouldBeFalse()
            behaviorPanel.helixEscapeRadio?.isSelected?.shouldBeTrue()
            behaviorPanel.escapeModeNotice?.isVisible?.shouldBeTrue()

            HelixEffectiveSettings.clearTomlOverrides()
            behaviorPanel.reset(settings)
            behaviorPanel.helixEscapeRadio?.isEnabled?.shouldBeTrue()
            behaviorPanel.progressiveEscapeRadio?.isEnabled?.shouldBeTrue()
            behaviorPanel.collapseAllEscapeRadio?.isEnabled?.shouldBeTrue()
            behaviorPanel.progressiveEscapeRadio?.isSelected?.shouldBeTrue()
            behaviorPanel.escapeModeNotice?.isVisible?.shouldBeFalse()
        } finally {
            behaviorPanel.disposeUIResources()
        }
    }

    fun testCustomJumpListCapacityEnforced() {
        val settings = HelixSettings.instance
        settings.jumpListMaxEntries = 20

        myFixture.configureByText("limit_custom.txt", (1..50).joinToString("\n") { "line $it" })
        val editor = myFixture.editor
        val jumpService = HelixJumpListService.getInstance(myFixture.project)
        jumpService.clear()

        for (i in 0..30) {
            editor.caretModel.primaryCaret.moveToOffset(editor.document.getLineStartOffset(i))
            jumpService.recordCurrent(editor, force = true)
        }

        jumpService.getEntries().size shouldBe 20

        // Test trimToCapacity when capacity is reduced further
        settings.jumpListMaxEntries = 12
        jumpService.trimToCapacity()
        jumpService.getEntries().size shouldBe 12
    }

    fun testPromptHistoryMaxEntriesClamping() {
        val settings = HelixSettings.instance

        settings.promptHistoryMaxEntries = 50
        settings.promptHistoryMaxEntries shouldBe 50

        settings.promptHistoryMaxEntries = 5
        settings.promptHistoryMaxEntries shouldBe HelixSettings.MIN_PROMPT_HISTORY_ENTRIES

        settings.promptHistoryMaxEntries = 5000
        settings.promptHistoryMaxEntries shouldBe HelixSettings.MAX_PROMPT_HISTORY_ENTRIES
    }

    fun testPromptHistoryCapacityAndTrim() {
        val settings = HelixSettings.instance
        settings.promptHistoryMaxEntries = 15

        repeat(25) { i ->
            jp.titze.intellij.helix.ui.HelixPromptHistory.add(
                jp.titze.intellij.helix.ui.HelixPromptCategory.SEARCH,
                "pattern-$i",
            )
        }
        val history = jp.titze.intellij.helix.ui.HelixPromptHistory.get(
            jp.titze.intellij.helix.ui.HelixPromptCategory.SEARCH,
        )
        history.size shouldBe 15

        settings.promptHistoryMaxEntries = 10
        jp.titze.intellij.helix.ui.HelixPromptHistory.trimToCapacity()
        val trimmed = jp.titze.intellij.helix.ui.HelixPromptHistory.get(
            jp.titze.intellij.helix.ui.HelixPromptCategory.SEARCH,
        )
        trimmed.size shouldBe 10
    }

    fun testHelixBundleMessageResolution() {
        HelixBundle.message("settings.displayName") shouldBe "Helix Keymap"
        HelixBundle.message("status.widget.displayName") shouldBe "Helix Mode"
        HelixBundle.message("action.jp.titze.intellij.helix.escape.text") shouldBe "Helix: Escape"

        val am = com.intellij.openapi.actionSystem.ActionManager.getInstance()
        val helixActionIds = am.getActionIdList("jp.titze.intellij.helix.")
        helixActionIds.isNotEmpty().shouldBeTrue()
        helixActionIds.forEach { actionId ->
            val text = am.getAction(actionId)?.templatePresentation?.text
            assertNotNull("Missing action text for $actionId", text)
            text!!.startsWith("Helix: ").shouldBeTrue()
        }

        // Prompts & Search
        HelixBundle.message("prompt.shell.pressEnter") shouldBe "press Enter to execute"
        HelixBundle.message("prompt.matches.count", 3) shouldBe "3 matches"
        HelixBundle.message("prompt.selections.count", 2) shouldBe "2 selections"
        HelixBundle.message("popup.search.matches.found", 5) shouldBe "5 matches found"

        // Popups
        HelixBundle.message("popup.command.title") shouldBe "COMMAND PALETTE"
        HelixBundle.message("popup.filePicker.header", "src", 42) shouldBe "Current Dir: src (42 files)"
        HelixBundle.message("popup.jumplist.title", 10) shouldBe "Jumplist (10)"
        HelixBundle.message("popup.registers.title", 8) shouldBe "Registers (8)"
        HelixBundle.message("popup.yankHistory.title", 5) shouldBe "Yank History (5)"

        // Which-Key Menus
        HelixBundle.message("whichKey.menu.space") shouldBe "SPACE MENU"
        HelixBundle.message("whichKey.menu.goto") shouldBe "GOTO MENU"

        // Notifications & Status
        HelixBundle.message("notification.jumplist.saved", 25) shouldBe "Jump list: saved (line 25)"
        HelixBundle.message("status.directory.cwd", "/tmp") shouldBe "Working directory: /tmp"
        HelixBundle.message("status.shell.piped", 3, "sort") shouldBe "Piped 3 selection(s) through 'sort'"
    }

    fun testHelixConfigurableDisplayNameAndComponent() {
        val configurable = HelixConfigurable()
        configurable.id shouldBe "jp.titze.intellij.helix.settings"
        configurable.displayName shouldBe "Helix Keymap"
        val component = configurable.createComponent()
        assertNotNull(component)
        configurable.disposeUIResources()

        val keybindingsConfigurable = HelixKeybindingsConfigurable()
        keybindingsConfigurable.id shouldBe "jp.titze.intellij.helix.settings.keybindings"
        keybindingsConfigurable.displayName shouldBe "Keybindings"
        assertNotNull(keybindingsConfigurable.createComponent())
        keybindingsConfigurable.disposeUIResources()

        val configFileConfigurable = HelixConfigFileConfigurable()
        configFileConfigurable.id shouldBe "jp.titze.intellij.helix.settings.config"
        configFileConfigurable.displayName shouldBe "Configuration (TOML)"
        assertNotNull(configFileConfigurable.createComponent())
        configFileConfigurable.disposeUIResources()
    }

    fun testActivationScopeSettings() {
        val settings = HelixSettings.instance
        settings.enabled.shouldBeTrue()
        settings.activateInDiff.shouldBeTrue()
        settings.activateInReadOnlyViewers.shouldBeTrue()
        settings.activateInConsole.shouldBeFalse()
        settings.activateInCommitMessage.shouldBeFalse()
        settings.activateInAiPrompt.shouldBeFalse()
        settings.activateInOtherEditors.shouldBeFalse()

        val activationPanel = HelixActivationPanel()
        activationPanel.reset(settings)
        activationPanel.readOnlyViewersBox.isSelected.shouldBeTrue()
        activationPanel.isModified(settings).shouldBeFalse()

        activationPanel.readOnlyViewersBox.isSelected = false
        activationPanel.isModified(settings).shouldBeTrue()
        activationPanel.apply(settings)
        settings.activateInReadOnlyViewers.shouldBeFalse()
        activationPanel.isModified(settings).shouldBeFalse()

        settings.activateInReadOnlyViewers = true
        activationPanel.isModified(settings).shouldBeTrue()
        activationPanel.reset(settings)
        activationPanel.readOnlyViewersBox.isSelected.shouldBeTrue()
        activationPanel.isModified(settings).shouldBeFalse()

        settings.activateInAiPrompt = true
        settings.activateInAiPrompt.shouldBeTrue()
        settings.activateInAiPrompt = false

        settings.enabled = false
        settings.enabled.shouldBeFalse()
        settings.enabled = true
    }

    fun testShortcutPolicyMacDefaults() {
        HelixShortcutPolicy.macOverride = true
        try {
            for (key in HelixShortcutPolicy.KEYS) {
                if (key.supports(HelixKeyContext.NORMAL)) {
                    HelixShortcutPolicy.defaultOwner(key, HelixKeyContext.NORMAL) shouldBe
                        HelixKeyOwner.HELIX
                }
                if (key.supports(HelixKeyContext.INSERT)) {
                    HelixShortcutPolicy.defaultOwner(key, HelixKeyContext.INSERT) shouldBe
                        HelixKeyOwner.HELIX
                }
            }
        } finally {
            HelixShortcutPolicy.macOverride = null
        }
    }

    fun testShortcutPolicyNonMacDefaults() {
        HelixShortcutPolicy.macOverride = false
        try {
            val ctrlC = HelixShortcutPolicy.KEYS.first { it.letter == 'C' }
            val ctrlS = HelixShortcutPolicy.KEYS.first { it.letter == 'S' }
            val ctrlD = HelixShortcutPolicy.KEYS.first { it.letter == 'D' }

            HelixShortcutPolicy.defaultOwner(ctrlC, HelixKeyContext.NORMAL) shouldBe
                HelixKeyOwner.HELIX
            HelixShortcutPolicy.defaultOwner(ctrlS, HelixKeyContext.NORMAL) shouldBe
                HelixKeyOwner.HELIX
            HelixShortcutPolicy.defaultOwner(ctrlD, HelixKeyContext.NORMAL) shouldBe
                HelixKeyOwner.HELIX

            HelixShortcutPolicy.defaultOwner(ctrlC, HelixKeyContext.INSERT) shouldBe
                HelixKeyOwner.IDE
            HelixShortcutPolicy.defaultOwner(ctrlS, HelixKeyContext.INSERT) shouldBe
                HelixKeyOwner.IDE
            HelixShortcutPolicy.defaultOwner(ctrlD, HelixKeyContext.INSERT) shouldBe
                HelixKeyOwner.IDE
        } finally {
            HelixShortcutPolicy.macOverride = null
        }
    }

    fun testShortcutPolicyOverrides() {
        val ctrlC = HelixShortcutPolicy.KEYS.first { it.letter == 'C' }
        val overrides = mapOf("NORMAL:C" to "IDE", "INSERT:C" to "HELIX")

        HelixShortcutPolicy.owner(ctrlC, HelixKeyContext.NORMAL, overrides) shouldBe HelixKeyOwner.IDE
        HelixShortcutPolicy.owner(ctrlC, HelixKeyContext.INSERT, overrides) shouldBe HelixKeyOwner.HELIX
    }

    fun testShortcutPolicyCtrlKeyPrecedenceWithCustomBindings() {
        myFixture.configureByText("test.txt", "alpha\nbeta")
        val editor = myFixture.editor
        val state = jp.titze.intellij.helix.state.HelixStateManager.getOrCreate(editor)
        val dispatcher = jp.titze.intellij.helix.editor.HelixEventDispatcher()
        val settings = HelixSettings.instance

        HelixShortcutPolicy.macOverride = false
        try {
            HelixKeymapManager.bind(HelixMode.NORMAL, "C-j", "move_line_down")
            HelixKeymapManager.bind(HelixMode.INSERT, "C-j", "insert_newline")

            fun dispatchCtrl(keyCode: Int, keyChar: Char): Boolean = dispatcher.dispatch(
                java.awt.event.KeyEvent(
                    editor.contentComponent,
                    java.awt.event.KeyEvent.KEY_PRESSED,
                    System.currentTimeMillis(),
                    java.awt.event.InputEvent.CTRL_DOWN_MASK,
                    keyCode,
                    keyChar,
                ),
            )

            // Custom C-j in Normal mode works even on Windows/Linux
            state.setMode(HelixMode.NORMAL)
            dispatchCtrl(java.awt.event.KeyEvent.VK_J, 'j').shouldBeTrue()
            editor.caretModel.logicalPosition.line shouldBe 1

            // Explicit IDE override in Ctrl Keys wins over Helix binding
            settings.ctrlKeyOverrides = mapOf("NORMAL:C" to "IDE")
            dispatchCtrl(java.awt.event.KeyEvent.VK_C, 'c').shouldBeFalse()

            // Insert mode: default C-s/C-a yield to IDE on Windows/Linux, custom C-j runs in Helix
            state.setMode(HelixMode.INSERT)
            dispatchCtrl(java.awt.event.KeyEvent.VK_S, 's').shouldBeFalse()
            dispatchCtrl(java.awt.event.KeyEvent.VK_A, 'a').shouldBeFalse()

            val executedActions = mutableListOf<String>()
            jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = { id, _ ->
                executedActions.add(id)
                true
            }
            try {
                dispatchCtrl(java.awt.event.KeyEvent.VK_J, 'j').shouldBeTrue()
                executedActions shouldBe listOf("EditorEnter")
            } finally {
                jp.titze.intellij.helix.action.HelixActionDelegate.actionExecutor = null
            }
        } finally {
            HelixShortcutPolicy.macOverride = null
            settings.ctrlKeyOverrides = emptyMap()
            HelixKeymapManager.resetToDefaults()
        }
    }

    fun testShortcutPolicyNormalization() {
        HelixShortcutPolicy.macOverride = false
        try {
            val raw = mapOf(
                "NORMAL:C" to "IDE",
                "NORMAL:INVALID" to "HELIX",
                "NORMAL:S" to "IDE",
                "INSERT:UNKNOWN" to "IDE",
                "INSERT:R" to "HELIX",
            )
            val normalized = HelixShortcutPolicy.normalize(raw)
            normalized shouldBe mapOf(
                "NORMAL:C" to "IDE",
                "NORMAL:S" to "IDE",
                "INSERT:R" to "HELIX",
            )
        } finally {
            HelixShortcutPolicy.macOverride = null
        }
    }

    fun testCtrlKeyConfigurableModification() {
        val configurable = HelixKeybindingsConfigurable()
        configurable.createComponent()
        val settings = HelixSettings.instance

        configurable.reset()
        configurable.isModified.shouldBeFalse()

        settings.ctrlKeyOverrides = mapOf("NORMAL:C" to "IDE")
        configurable.isModified.shouldBeTrue()

        configurable.reset()
        configurable.isModified.shouldBeFalse()
        configurable.disposeUIResources()
    }

    fun testCustomConfigPathInSettingsAndConfigurable() {
        val configurable = HelixConfigFileConfigurable()
        configurable.createComponent()
        val settings = HelixSettings.instance
        val originalPath = settings.customConfigPath

        try {
            settings.customConfigPath = ""
            configurable.reset()
            configurable.isModified.shouldBeFalse()

            settings.customConfigPath = "/custom/path/config.toml"
            configurable.isModified.shouldBeTrue()

            configurable.reset()
            configurable.isModified.shouldBeFalse()
        } finally {
            settings.customConfigPath = originalPath
            configurable.disposeUIResources()
        }
    }

    fun testHelixConfigPathPanelStatus() {
        val panel = HelixConfigPathPanel()
        panel.pathField.text = "/non/existent/path/config.toml"
        panel.refreshStatus()
        panel.statusLabel.text.shouldContain("No config file found")

        val tempFile = java.io.File.createTempFile("helix-test-config", ".toml")
        try {
            tempFile.writeText("[keys.normal]\nesc = \"collapse_selection\"\n")
            panel.pathField.text = tempFile.absolutePath
            panel.refreshStatus()
            panel.statusLabel.text.shouldContain("1 custom bindings loaded")
        } finally {
            tempFile.delete()
        }
    }

    fun testHelixConfigPathPanelShowsProjectOverrides() {
        val basePath = project.basePath ?: error("Project basePath missing")
        val helixDir = java.io.File(basePath, ".helix")
        helixDir.mkdirs()
        val projectToml = java.io.File(helixDir, "intellij.toml")
        projectToml.writeText(
            """
            [editor]
            rulers = [80, 120]
            line-number = "relative"
            """.trimIndent(),
        )

        try {
            HelixConfigLoader.loadProjectConfig(project)
            val panel = HelixConfigPathPanel()
            panel.pathField.text = ""
            panel.refreshStatus()

            panel.overridesTableModel.rowCount shouldBe 2
            val keys = (0 until panel.overridesTableModel.rowCount).map {
                panel.overridesTableModel.getValueAt(it, 0) as String
            }
            keys.contains("rulers").shouldBeTrue()
            keys.contains("line-number").shouldBeTrue()

            val sources = (0 until panel.overridesTableModel.rowCount).map {
                panel.overridesTableModel.getValueAt(it, 2) as String
            }
            sources.all { it.startsWith(".helix/") }.shouldBeTrue()
        } finally {
            projectToml.delete()
            helixDir.delete()
            HelixConfigLoader.unloadProjectConfig(project)
        }
    }

    fun testCursorShapePersistence() {
        val settings = HelixSettings.instance
        settings.cursorShapeNormal = HelixCursorShape.UNDERLINE
        settings.cursorShapeNormal shouldBe HelixCursorShape.UNDERLINE

        settings.cursorShapeInsert = HelixCursorShape.HIDDEN
        settings.cursorShapeInsert shouldBe HelixCursorShape.HIDDEN

        settings.cursorShapeSelect = HelixCursorShape.BAR
        settings.cursorShapeSelect shouldBe HelixCursorShape.BAR
    }

    fun testSearchAndJumpSettingsPersistence() {
        val settings = HelixSettings.instance
        settings.searchSmartCase = false
        settings.searchSmartCase.shouldBeFalse()

        settings.searchWrapAround = false
        settings.searchWrapAround.shouldBeFalse()

        settings.jumpLabelAlphabet = "asdf"
        settings.jumpLabelAlphabet shouldBe "asdf"
    }

    fun testEffectiveSettingsOverriddenNoticeInPanels() {
        val appearancePanel = HelixAppearancePanel()
        val behaviorPanel = HelixBehaviorPanel()

        // Initially no overrides
        appearancePanel.lineNumberModeComboBox?.isEnabled?.shouldBeTrue()
        appearancePanel.lineNumberNotice?.isVisible?.shouldBeFalse()
        behaviorPanel.searchSmartCaseCheckBox?.isEnabled?.shouldBeTrue()
        behaviorPanel.searchSmartCaseNotice?.isVisible?.shouldBeFalse()

        // Apply overrides
        val overrides = mapOf(
            "line-number" to HelixOptionOverride(
                key = "line-number",
                value = HelixLineNumberMode.RELATIVE,
                rawValueString = "relative",
                sourceFile = java.io.File("/path/to/intellij.toml"),
                lineNumber = 10,
                status = OptionStatus.APPLIED,
            ),
            "search.smart-case" to HelixOptionOverride(
                key = "search.smart-case",
                value = false,
                rawValueString = "false",
                sourceFile = java.io.File("/path/to/intellij.toml"),
                lineNumber = 15,
                status = OptionStatus.APPLIED,
            ),
        )
        HelixEffectiveSettings.applyTomlOverrides(overrides)

        // Reset panels to update overridden UI states
        appearancePanel.reset()
        behaviorPanel.reset()

        appearancePanel.lineNumberModeComboBox?.isEnabled?.shouldBeFalse()
        appearancePanel.lineNumberNotice?.isVisible?.shouldBeTrue()
        behaviorPanel.searchSmartCaseCheckBox?.isEnabled?.shouldBeFalse()
        behaviorPanel.searchSmartCaseNotice?.isVisible?.shouldBeTrue()

        // Clear overrides
        HelixEffectiveSettings.clearTomlOverrides()
        appearancePanel.reset()
        behaviorPanel.reset()

        appearancePanel.lineNumberModeComboBox?.isEnabled?.shouldBeTrue()
        appearancePanel.lineNumberNotice?.isVisible?.shouldBeFalse()
        behaviorPanel.searchSmartCaseCheckBox?.isEnabled?.shouldBeTrue()
        behaviorPanel.searchSmartCaseNotice?.isVisible?.shouldBeFalse()
    }

    fun testToolWindowSeamlessFocusJumpSettingsPanel() {
        val settings = HelixSettings.instance
        settings.toolWindowSeamlessFocusJump = false
        settings.toolWindowSeamlessFocusJump.shouldBeFalse()

        val panel = HelixToolWindowSettingsPanel()
        panel.reset(settings)
        panel.isModified(settings).shouldBeFalse()

        settings.toolWindowSeamlessFocusJump = true
        panel.isModified(settings).shouldBeTrue()

        panel.apply(settings)
        settings.toolWindowSeamlessFocusJump.shouldBeFalse()
    }

    fun testToolWindowSearchConfirmOnEnterSettingsPanel() {
        val settings = HelixSettings.instance
        settings.toolWindowSearchConfirmOnEnter = false
        settings.toolWindowSearchConfirmOnEnter.shouldBeFalse()

        val panel = HelixToolWindowSettingsPanel()
        panel.reset(settings)
        panel.isModified(settings).shouldBeFalse()

        settings.toolWindowSearchConfirmOnEnter = true
        panel.isModified(settings).shouldBeTrue()

        panel.apply(settings)
        settings.toolWindowSearchConfirmOnEnter.shouldBeFalse()
    }

    fun testToolWindowSpaceSwitcherSettingsPanel() {
        val settings = HelixSettings.instance
        settings.toolWindowSpaceSwitcher = false
        settings.toolWindowSpaceSwitcher.shouldBeFalse()

        val panel = HelixToolWindowSettingsPanel()
        panel.reset(settings)
        panel.isModified(settings).shouldBeFalse()

        settings.toolWindowSpaceSwitcher = true
        panel.isModified(settings).shouldBeTrue()

        panel.apply(settings)
        settings.toolWindowSpaceSwitcher.shouldBeFalse()
    }

    fun testToolWindowCommitSpaceSwitcherSettingsPanel() {
        val settings = HelixSettings.instance
        settings.toolWindowCommitSpaceSwitcher = false
        settings.toolWindowCommitSpaceSwitcher.shouldBeFalse()

        val panel = HelixToolWindowSettingsPanel()
        panel.reset(settings)
        panel.isModified(settings).shouldBeFalse()

        settings.toolWindowCommitSpaceSwitcher = true
        panel.isModified(settings).shouldBeTrue()

        panel.apply(settings)
        settings.toolWindowCommitSpaceSwitcher.shouldBeFalse()
    }

    fun testVersionComparisonAndDeclarativeUpgradeCatalog() {
        (HelixUpgradeNotices.compareVersions("", "0.11.0") < 0).shouldBeTrue()
        (HelixUpgradeNotices.compareVersions("0.10.1", "0.11.0") < 0).shouldBeTrue()
        (HelixUpgradeNotices.compareVersions("0.10.2", "0.10.10") < 0).shouldBeTrue()
        (HelixUpgradeNotices.compareVersions("0.11.0", "0.11.0") == 0).shouldBeTrue()
        (HelixUpgradeNotices.compareVersions("0.11.0-SNAPSHOT", "0.11.0") == 0).shouldBeTrue()
        (HelixUpgradeNotices.compareVersions("0.12.0", "0.11.0") > 0).shouldBeTrue()

        val futureCatalog = HelixUpgradeNotices.notices + HelixUpgradeNotice(
            id = "future-notice-0.13.0",
            showIfLowerThan = "0.13.0",
            title = { "Future" },
            content = { "Future change" },
        )

        // Pre-0.11.0 dev build triggers nothing
        HelixUpgradeNotices.collectApplicable("0.10.0", "0.10.1", futureCatalog).isEmpty().shouldBeTrue()

        // Upgrading 0.10.1 -> 0.11.0 shows only the 0.11.0 Escape notice
        HelixUpgradeNotices.collectApplicable("0.10.1", "0.11.0", futureCatalog)
            .map { it.id } shouldBe listOf("escape-mode-stock-helix-0.11.0")

        // Upgrading 0.11.0 -> 0.12.0 shows the two 0.12.0 notices
        HelixUpgradeNotices.collectApplicable("0.11.0", "0.12.0", futureCatalog)
            .map { it.id } shouldBe listOf(
            "macro-recording-helix-native-0.12.0",
            "pickers-helix-native-0.12.0",
        )

        // Upgrading directly from pre-tracking ("") -> 0.12.0 collects all three real notices
        HelixUpgradeNotices.collectApplicable("", "0.12.0", futureCatalog)
            .map { it.id } shouldBe listOf(
            "escape-mode-stock-helix-0.11.0",
            "macro-recording-helix-native-0.12.0",
            "pickers-helix-native-0.12.0",
        )

        // Upgrading 0.12.0 -> 0.13.0 collects future notice
        HelixUpgradeNotices.collectApplicable("0.12.0", "0.13.0", futureCatalog)
            .map { it.id } shouldBe listOf("future-notice-0.13.0")
    }

    fun testSettingsVersionLifecycleLoadStateAndNoStateLoaded() {
        val originalProvider = HelixSettings.pluginVersionProvider
        val settings = HelixSettings.instance
        try {
            HelixSettings.pluginVersionProvider = { "0.11.0" }

            // Fresh install: noStateLoaded writes current version and queues zero notices
            settings.noStateLoaded()
            settings.lastSeenVersion shouldBe "0.11.0"
            settings.drainPendingUpgradeNotices().isEmpty().shouldBeTrue()

            // Existing user upgrading from pre-tracking (<= 0.10.1, missing lastSeenVersion)
            settings.loadState(HelixSettingsState())
            settings.lastSeenVersion shouldBe "0.11.0"
            settings.drainPendingUpgradeNotices().map { it.id } shouldBe listOf("escape-mode-stock-helix-0.11.0")

            // Existing user upgrading from explicit 0.10.1 -> 0.11.0
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.10.1" })
            settings.lastSeenVersion shouldBe "0.11.0"
            settings.drainPendingUpgradeNotices().map { it.id } shouldBe listOf("escape-mode-stock-helix-0.11.0")

            // Subsequent startup on 0.11.0 does not re-queue the notice
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            settings.lastSeenVersion shouldBe "0.11.0"
            settings.drainPendingUpgradeNotices().isEmpty().shouldBeTrue()

            // Upgrade 0.11.0 -> 0.12.0 queues the two 0.12.0 Helix-native notices
            HelixSettings.pluginVersionProvider = { "0.12.0" }
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            settings.lastSeenVersion shouldBe "0.12.0"
            settings.drainPendingUpgradeNotices().map { it.id } shouldBe listOf(
                "macro-recording-helix-native-0.12.0",
                "pickers-helix-native-0.12.0",
            )
        } finally {
            HelixSettings.pluginVersionProvider = originalProvider
        }
    }

    fun testEscapeUpgradeNoticeGuardsAndProgressiveAction() {
        val originalProvider = HelixSettings.pluginVersionProvider
        val settings = HelixSettings.instance
        try {
            HelixSettings.pluginVersionProvider = { "0.11.0" }
            val displayed = mutableListOf<HelixUpgradeNotice>()
            HelixUpgradeNotices.notificationDisplayer = { _, notice ->
                displayed.add(notice)
                true
            }

            // 1. Default upgrade from 0.10.1 displays once and drains on first project
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.10.1" })
            HelixUpgradeNotices.showPending(project)
            displayed.map { it.id } shouldBe listOf("escape-mode-stock-helix-0.11.0")

            // Second project startup sees empty drained queue
            displayed.clear()
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()

            // 2. Skip if escape-mode is overridden by TOML
            HelixEffectiveSettings.applyTomlOverrides(
                mapOf(
                    "escape-mode" to HelixOptionOverride(
                        key = "escape-mode",
                        value = HelixEscapeMode.HELIX_STANDARD,
                        rawValueString = "helix",
                        sourceFile = java.io.File("/path/to/intellij.toml"),
                        lineNumber = 2,
                        status = OptionStatus.APPLIED,
                    ),
                ),
            )
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.10.1" })
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()
            HelixEffectiveSettings.clearTomlOverrides()

            // 3. Skip if [keys.normal] esc is bound in keymap
            HelixKeymapManager.bind(HelixMode.NORMAL, "esc", "collapse_selection")
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.10.1" })
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()
            HelixKeymapManager.resetToDefaults()

            // 4. Skip if user already switched away from HELIX_STANDARD
            settings.loadState(
                HelixSettingsState().apply {
                    lastSeenVersion = "0.10.1"
                    escapeMode = HelixEscapeMode.PROGRESSIVE.name
                },
            )
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()

            // 5. Action button switches escapeMode back to PROGRESSIVE and expires notification
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.10.1" })
            HelixUpgradeNotices.showPending(project)
            val notice = displayed.single()
            val fakeNotification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                notice.title(),
                notice.content(),
                NotificationType.INFORMATION,
            )
            val actions = notice.createActions(project, fakeNotification)
            actions.size shouldBe 2
            val actionEvent = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) fakeNotification else null
            }
            actions.first().actionPerformed(actionEvent)
            settings.escapeMode shouldBe HelixEscapeMode.PROGRESSIVE
            fakeNotification.isExpired.shouldBeTrue()
        } finally {
            HelixSettings.pluginVersionProvider = originalProvider
            HelixUpgradeNotices.notificationDisplayer = null
            HelixKeymapManager.resetToDefaults()
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testMacroRecordingModeSettingsPanelAndPersistence() {
        val settings = HelixSettings.instance
        settings.macroRecordingMode shouldBe HelixMacroRecordingMode.HELIX_NATIVE

        val panel = HelixBehaviorPanel()
        try {
            panel.reset(settings)
            panel.isModified(settings).shouldBeFalse()
            panel.helixNativeMacroRadio?.isSelected shouldBe true
            panel.ideActionMacroRadio?.isSelected shouldBe false

            panel.ideActionMacroRadio?.isSelected = true
            panel.isModified(settings).shouldBeTrue()

            panel.apply(settings)
            settings.macroRecordingMode shouldBe HelixMacroRecordingMode.IDE_ACTION_MACRO
            panel.isModified(settings).shouldBeFalse()

            // Verify XML state round-trip preserves IDE_ACTION_MACRO
            val savedState = settings.state
            savedState.macroRecordingMode shouldBe HelixMacroRecordingMode.IDE_ACTION_MACRO.name
            settings.loadState(savedState)
            settings.macroRecordingMode shouldBe HelixMacroRecordingMode.IDE_ACTION_MACRO

            panel.helixNativeMacroRadio?.isSelected = true
            panel.apply(settings)
            settings.macroRecordingMode shouldBe HelixMacroRecordingMode.HELIX_NATIVE
        } finally {
            panel.disposeUIResources()
        }
    }

    fun testBufferAndDiagnosticsPickerSettingsPanelAndPersistence() {
        val settings = HelixSettings.instance
        settings.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
        settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE

        val panel = HelixBehaviorPanel()
        try {
            panel.reset(settings)
            panel.isModified(settings).shouldBeFalse()
            panel.helixBufferPickerRadio?.isSelected shouldBe true
            panel.ideRecentFilesPickerRadio?.isSelected shouldBe false
            panel.helixDiagnosticsPickerRadio?.isSelected shouldBe true
            panel.ideErrorDescriptionPickerRadio?.isSelected shouldBe false

            panel.ideRecentFilesPickerRadio?.isSelected = true
            panel.isModified(settings).shouldBeTrue()
            panel.apply(settings)
            settings.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES
            settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE
            panel.isModified(settings).shouldBeFalse()

            panel.ideErrorDescriptionPickerRadio?.isSelected = true
            panel.isModified(settings).shouldBeTrue()
            panel.apply(settings)
            settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
            panel.isModified(settings).shouldBeFalse()

            // Verify XML state round-trip preserves legacy picker selections
            val savedState = settings.state
            savedState.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES.name
            savedState.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION.name
            settings.loadState(savedState)
            settings.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES
            settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION

            panel.helixBufferPickerRadio?.isSelected = true
            panel.helixDiagnosticsPickerRadio?.isSelected = true
            panel.apply(settings)
            settings.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
            settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.HELIX_NATIVE
        } finally {
            panel.disposeUIResources()
        }
    }

    fun testGlobalSearchPickerSettingsPanelAndPersistence() {
        val settings = HelixSettings.instance
        settings.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
        val panel = HelixBehaviorPanel()
        try {
            panel.reset(settings)
            panel.isModified(settings).shouldBeFalse()
            panel.helixGlobalSearchPickerRadio?.isSelected shouldBe true
            panel.ideFindInPathPickerRadio?.isSelected shouldBe false

            panel.ideFindInPathPickerRadio?.isSelected = true
            panel.isModified(settings).shouldBeTrue()
            panel.apply(settings)
            settings.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            panel.isModified(settings).shouldBeFalse()

            val savedState = settings.state
            savedState.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH.name
            settings.loadState(savedState)
            settings.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH

            panel.helixGlobalSearchPickerRadio?.isSelected = true
            panel.apply(settings)
            settings.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.HELIX_NATIVE
        } finally {
            settings.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
            panel.disposeUIResources()
        }
    }

    fun testHelixNative012UpgradeNoticeGuardsAndLegacyActions() {
        val originalProvider = HelixSettings.pluginVersionProvider
        val settings = HelixSettings.instance
        try {
            HelixSettings.pluginVersionProvider = { "0.12.0" }
            val displayed = mutableListOf<HelixUpgradeNotice>()
            HelixUpgradeNotices.notificationDisplayer = { _, notice ->
                displayed.add(notice)
                true
            }

            // 1. Default upgrade from 0.11.0 displays both 0.12.0 notices once and drains
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            HelixUpgradeNotices.showPending(project)
            displayed.map { it.id } shouldBe listOf(
                "macro-recording-helix-native-0.12.0",
                "pickers-helix-native-0.12.0",
            )

            displayed.clear()
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()

            // 2. Remapping Q skips only macro notice; pickers notice still displays
            HelixKeymapManager.bind(HelixMode.NORMAL, "Q", "move_line_down")
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            HelixUpgradeNotices.showPending(project)
            displayed.map { it.id } shouldBe listOf("pickers-helix-native-0.12.0")
            displayed.clear()
            HelixKeymapManager.resetToDefaults()

            // 3. Remapping BOTH space b and space d skips only pickers notice; macro notice still displays
            HelixKeymapManager.bind(HelixMode.NORMAL, "space b", "file_picker")
            HelixKeymapManager.bind(HelixMode.NORMAL, "space d", "file_picker")
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            HelixUpgradeNotices.showPending(project)
            displayed.map { it.id } shouldBe listOf("macro-recording-helix-native-0.12.0")
            displayed.clear()
            HelixKeymapManager.resetToDefaults()

            // 4. Skip both if keymaps remapped or already switched to legacy
            HelixKeymapManager.bind(HelixMode.NORMAL, "q", "move_line_up")
            HelixKeymapManager.bind(HelixMode.NORMAL, "space b", "file_picker")
            HelixKeymapManager.bind(HelixMode.NORMAL, "space d", "file_picker")
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()
            HelixKeymapManager.resetToDefaults()

            settings.loadState(
                HelixSettingsState().apply {
                    lastSeenVersion = "0.11.0"
                    macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO.name
                    bufferPickerMode = HelixBufferPickerMode.IDE_RECENT_FILES.name
                    diagnosticsPickerMode = HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION.name
                },
            )
            HelixUpgradeNotices.showPending(project)
            displayed.isEmpty().shouldBeTrue()

            // 5. Each notice offers 2 clean inline actions; clicking opt-out updates only its own settings
            settings.loadState(HelixSettingsState().apply { lastSeenVersion = "0.11.0" })
            HelixUpgradeNotices.showPending(project)
            val macroNotice = displayed[0]
            val pickersNotice = displayed[1]

            val macroNotification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                macroNotice.title(),
                macroNotice.content(),
                NotificationType.INFORMATION,
            )
            val macroActions = macroNotice.createActions(project, macroNotification)
            macroActions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.macroRecording.action.ide"),
                HelixBundle.message("notification.upgrade.macroRecording.action.settings"),
            )
            val macroEvent = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) macroNotification else null
            }
            macroActions.first().actionPerformed(macroEvent)
            settings.macroRecordingMode shouldBe HelixMacroRecordingMode.IDE_ACTION_MACRO
            settings.bufferPickerMode shouldBe HelixBufferPickerMode.HELIX_NATIVE
            macroNotification.isExpired.shouldBeTrue()

            val pickersNotification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                pickersNotice.title(),
                pickersNotice.content(),
                NotificationType.INFORMATION,
            )
            val pickersActions = pickersNotice.createActions(project, pickersNotification)
            pickersActions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.pickers012.action.ide"),
                HelixBundle.message("notification.upgrade.pickers012.action.settings"),
            )
            val pickersEvent = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) pickersNotification else null
            }
            pickersActions.first().actionPerformed(pickersEvent)
            settings.bufferPickerMode shouldBe HelixBufferPickerMode.IDE_RECENT_FILES
            settings.diagnosticsPickerMode shouldBe HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
            pickersNotification.isExpired.shouldBeTrue()
        } finally {
            HelixSettings.pluginVersionProvider = originalProvider
            HelixUpgradeNotices.notificationDisplayer = null
            HelixKeymapManager.resetToDefaults()
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testVimCompatCommandsSettingAndUpgradeNotice014() {
        val settings = HelixSettings.instance
        val originalProvider = HelixSettings.pluginVersionProvider
        val previousVimCompat = settings.vimCompatCommands
        try {
            settings.vimCompatCommands = false
            val panel = HelixBehaviorPanel()
            try {
                panel.reset(settings)
                val checkBox = checkNotNull(panel.vimCompatCommandsCheckBox)
                checkBox.isSelected.shouldBeFalse()
                panel.isModified(settings).shouldBeFalse()

                checkBox.isSelected = true
                panel.isModified(settings).shouldBeTrue()
                panel.apply(settings)
                settings.vimCompatCommands.shouldBeTrue()
            } finally {
                panel.disposeUIResources()
            }

            settings.vimCompatCommands = false
            val notice = HelixUpgradeNotices.notices.first { it.id == "vim-compat-commands-off-0.14.0" }
            HelixUpgradeNotices.collectApplicable("0.13.0", "0.14.0").any { it.id == notice.id }.shouldBeTrue()
            HelixUpgradeNotices.collectApplicable("0.14.0", "0.15.0").any { it.id == notice.id }.shouldBeFalse()

            notice.shouldShow(project).shouldBeTrue()
            settings.vimCompatCommands = true
            notice.shouldShow(project).shouldBeFalse()
            settings.vimCompatCommands = false

            val notification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                notice.title(),
                notice.content(),
                NotificationType.INFORMATION,
            )
            val actions = notice.createActions(project, notification)
            actions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.vimCompat.action.enable"),
                HelixBundle.message("notification.upgrade.vimCompat.action.settings"),
            )
            val event = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) notification else null
            }
            actions.first().actionPerformed(event)
            settings.vimCompatCommands.shouldBeTrue()
            notification.isExpired.shouldBeTrue()
        } finally {
            settings.vimCompatCommands = previousVimCompat
            HelixSettings.pluginVersionProvider = originalProvider
            HelixUpgradeNotices.notificationDisplayer = null
        }
    }

    fun testBlockCursorAlignUpgradeNoticeAndAction() {
        val settings = HelixSettings.instance
        val previousAlign = settings.alignBlockCursorOnSelection
        val project = myFixture.project
        try {
            settings.alignBlockCursorOnSelection = true
            val notice = HelixUpgradeNotices.notices.first { it.id == "block-cursor-alignment-helix-0.14.0" }
            HelixUpgradeNotices.collectApplicable("0.13.0", "0.14.0").any { it.id == notice.id }.shouldBeTrue()
            HelixUpgradeNotices.collectApplicable("0.14.0", "0.15.0").any { it.id == notice.id }.shouldBeFalse()

            notice.shouldShow(project).shouldBeTrue()
            settings.alignBlockCursorOnSelection = false
            notice.shouldShow(project).shouldBeFalse()
            settings.alignBlockCursorOnSelection = true

            val notification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                notice.title(),
                notice.content(),
                NotificationType.INFORMATION,
            )
            val actions = notice.createActions(project, notification)
            actions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.blockCursorAlign.action.intellij"),
                HelixBundle.message("notification.upgrade.blockCursorAlign.action.settings"),
            )
            val event = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) notification else null
            }
            actions.first().actionPerformed(event)
            settings.alignBlockCursorOnSelection.shouldBeFalse()
            notification.isExpired.shouldBeTrue()
        } finally {
            settings.alignBlockCursorOnSelection = previousAlign
            HelixUpgradeNotices.notificationDisplayer = null
        }
    }

    fun testGlobalSearchUpgradeNoticeGuardsAndLegacyAction() {
        val settings = HelixSettings.instance
        val previousMode = settings.globalSearchPickerMode
        val project = myFixture.project
        try {
            settings.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
            val notice = HelixUpgradeNotices.notices.first { it.id == "global-search-helix-native-0.14.0" }
            HelixUpgradeNotices.collectApplicable("0.13.0", "0.14.0").any { it.id == notice.id }.shouldBeTrue()
            HelixUpgradeNotices.collectApplicable("0.14.0", "0.15.0").any { it.id == notice.id }.shouldBeFalse()

            // Default: HELIX_NATIVE and space / mapped to global_search
            notice.shouldShow(project).shouldBeTrue()

            // Opted out to IDE Find in Files
            settings.globalSearchPickerMode = HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            notice.shouldShow(project).shouldBeFalse()
            settings.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE

            // Remapped space /
            HelixKeymapManager.bind(HelixMode.NORMAL, "space /", "file_picker")
            notice.shouldShow(project).shouldBeFalse()
            HelixKeymapManager.resetToDefaults()
            notice.shouldShow(project).shouldBeTrue()

            // Trigger primary action -> switches to IDE_FIND_IN_PATH and expires notification
            val notification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                notice.title(),
                notice.content(),
                NotificationType.INFORMATION,
            )
            val actions = notice.createActions(project, notification)
            actions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.globalSearch.action.ide"),
                HelixBundle.message("notification.upgrade.globalSearch.action.settings"),
            )
            val event = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) notification else null
            }
            actions.first().actionPerformed(event)
            settings.globalSearchPickerMode shouldBe HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            notification.isExpired.shouldBeTrue()
        } finally {
            settings.globalSearchPickerMode = previousMode
            HelixKeymapManager.resetToDefaults()
            HelixUpgradeNotices.notificationDisplayer = null
        }
    }

    fun testSelectAfterPasteUpgradeNoticeRevertsToLegacyAndExpires() {
        val settings = HelixSettings.instance
        val previous = settings.selectAfterPaste
        val project = myFixture.project
        try {
            settings.selectAfterPaste = true
            val notice = HelixUpgradeNotices.notices.first { it.id == "select-after-paste-helix-0.14.0" }
            HelixUpgradeNotices.collectApplicable("0.13.0", "0.14.0").any { it.id == notice.id }.shouldBeTrue()
            HelixUpgradeNotices.collectApplicable("0.14.0", "0.15.0").any { it.id == notice.id }.shouldBeFalse()

            notice.shouldShow(project).shouldBeTrue()
            settings.selectAfterPaste = false
            notice.shouldShow(project).shouldBeFalse()
            settings.selectAfterPaste = true

            val notification = Notification(
                HelixUpgradeNotices.NOTIFICATION_GROUP_ID,
                notice.title(),
                notice.content(),
                NotificationType.INFORMATION,
            )
            val actions = notice.createActions(project, notification)
            actions.map { it.templatePresentation.text } shouldBe listOf(
                HelixBundle.message("notification.upgrade.selectAfterPaste.action.legacy"),
                HelixBundle.message("notification.upgrade.selectAfterPaste.action.settings"),
            )
            val event = TestActionEvent.createTestEvent { dataId ->
                if (Notification.KEY.`is`(dataId)) notification else null
            }
            actions.first().actionPerformed(event)
            settings.selectAfterPaste.shouldBeFalse()
            notification.isExpired.shouldBeTrue()
        } finally {
            settings.selectAfterPaste = previous
            HelixUpgradeNotices.notificationDisplayer = null
        }
    }

    fun testSelectBehaviorTabBeforeAndAfterCreateComponent() {
        val configurable = HelixConfigurable()
        try {
            // ShowSettingsUtil invokes the configuration callback before createComponent()
            configurable.selectBehaviorTab()
            val tabs = configurable.createComponent() as com.intellij.ui.components.JBTabbedPane
            tabs.selectedIndex shouldBe 2

            tabs.selectedIndex = 0
            configurable.selectBehaviorTab()
            tabs.selectedIndex shouldBe 2
        } finally {
            configurable.disposeUIResources()
        }
    }

    fun testYankHistorySettingsClampingAndBehaviorPanel() {
        val settings = HelixSettings.instance
        settings.yankHistoryMaxEntries = 5
        settings.yankHistoryMaxEntries shouldBe HelixSettings.MIN_YANK_HISTORY_ENTRIES
        settings.yankHistoryMaxEntries = 500
        settings.yankHistoryMaxEntries shouldBe HelixSettings.MAX_YANK_HISTORY_ENTRIES
        settings.yankHistoryMaxEntries = 75
        settings.yankHistoryMaxEntries shouldBe 75

        val service = jp.titze.intellij.helix.register.HelixYankHistoryService.instance
        repeat(20) { i -> service.record(text = "yank-$i") }
        service.size() shouldBe 20

        val panel = HelixBehaviorPanel()
        try {
            panel.reset(settings)
            panel.isModified(settings).shouldBeFalse()
            panel.yankHistorySpinner?.number shouldBe 75
            panel.yankHistoryIncludeDeletesCheckBox?.isSelected shouldBe false
            panel.yankHistorySkipSecretsCheckBox?.isSelected shouldBe true
            panel.yankHistoryPersistToDiskCheckBox?.isSelected shouldBe false
            panel.pasteCycleEnabledCheckBox?.isSelected shouldBe true
            panel.selectAfterPasteCheckBox?.isSelected shouldBe true

            panel.yankHistorySpinner?.number = 12
            panel.yankHistoryIncludeDeletesCheckBox?.isSelected = true
            panel.yankHistorySkipSecretsCheckBox?.isSelected = false
            panel.yankHistoryPersistToDiskCheckBox?.isSelected = true
            panel.pasteCycleEnabledCheckBox?.isSelected = false
            panel.selectAfterPasteCheckBox?.isSelected = false
            panel.isModified(settings).shouldBeTrue()

            panel.apply(settings)
            settings.yankHistoryMaxEntries shouldBe 12
            settings.yankHistoryIncludeDeletes.shouldBeTrue()
            settings.yankHistorySkipSecrets.shouldBeFalse()
            settings.yankHistoryPersistToDisk.shouldBeTrue()
            settings.pasteCycleEnabled.shouldBeFalse()
            settings.selectAfterPaste.shouldBeFalse()
            service.size() shouldBe 12
            panel.isModified(settings).shouldBeFalse()
            panel.clearYankHistoryButton?.isEnabled shouldBe true

            // Re-enabling skipSecrets scrubs sensitive entries recorded while disabled on apply()
            service.record(text = "from-env", sourceFileName = ".env")
            service.size() shouldBe 12
            panel.yankHistorySkipSecretsCheckBox?.isSelected = true
            panel.apply(settings)
            service.getEntries().none { it.sourceFileName == ".env" }.shouldBeTrue()

            // Clear button empties the ring immediately and disables itself
            panel.clearYankHistoryButton?.doClick()
            service.isEmpty().shouldBeTrue()
            panel.clearYankHistoryButton?.isEnabled shouldBe false
            panel.yankHistoryStatusLabel?.text shouldBe HelixBundle.message("settings.yankHistory.clearedStatus")
        } finally {
            panel.disposeUIResources()
        }
    }

    fun testSettingsLabelsRenderQuotesAndAmpersandsCleanly() {
        fun renderHtml(key: String): String {
            val raw = HelixBundle.message(key)
            raw.contains('\u001b').shouldBeFalse()
            val label = com.intellij.ui.components.JBLabel(raw)
            val htmlView = label.getClientProperty("html") as javax.swing.text.View
            val doc = htmlView.document
            return doc.getText(0, doc.length)
        }

        val yankRendered = renderHtml("settings.yankHistory.help")
        yankRendered.shouldContain("yank into \" / \"0")
        yankRendered.shouldContain("Space+\"")
        yankRendered.contains("quot;").shouldBeFalse()
        yankRendered.contains("&amp;").shouldBeFalse()

        val macroRendered = renderHtml("settings.macroRecording.help")
        macroRendered.shouldContain("\"<reg>Q")
        macroRendered.contains("lt;").shouldBeFalse()
        macroRendered.contains("gt;").shouldBeFalse()

        val toolWindowRendered = renderHtml("settings.toolwindow.help")
        toolWindowRendered.shouldContain("/ & ?")
        toolWindowRendered.shouldContain("Settings \u2192 Keymap")
        toolWindowRendered.contains("amp;").shouldBeFalse()
        toolWindowRendered.contains("rarr;").shouldBeFalse()

        val keysWithAmpersands = listOf(
            "settings.theme.mode.darkNeutral",
            "settings.group.behavior",
            "settings.group.feedback",
            "settings.yankHistory.title",
            "notification.upgrade.pickers012.switched",
            "action.jp.titze.intellij.helix.alignSelections.description",
        )
        for (key in keysWithAmpersands) {
            val msg = HelixBundle.message(key)
            msg.contains('\u001b').shouldBeFalse()
            msg.contains("&").shouldBeTrue()
        }
    }
}
