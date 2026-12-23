// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

enum class HelixSearchUiMode(val displayName: String) {
    STOCK_HELIX("Stock Helix (Inline bottom bar with live search/select-as-you-type)"),
    POPUP("Popup Window (Floating dialog)"),
}

enum class HelixColorTheme(val displayName: String) {
    SYNC("Sync with IDE"),
    DARK("Dark (Classic Indigo)"),
    DARK_NEUTRAL("Dark (Neutral Charcoal)"),
    LIGHT("Light"),
}

enum class WhichKeyHintMode(val displayName: String) {
    HELIX_COMMAND("Helix Command (snake_case)"),
    INTELLIJ_ACTION("IntelliJ Action ID (PascalCase)"),
}

enum class WhichKeyColumnLayout(val displayName: String, val maxColumns: Int) {
    AUTO("Auto: Responsive to window width (Up to 4 columns)", 4),
    FOUR_COLUMNS("Up to 4 columns (Ultra-Compact / Shortest)", 4),
    THREE_COLUMNS("Up to 3 columns (Compact / Standard)", 3),
    TWO_COLUMNS("Up to 2 columns (Classic / Narrower)", 2),
    SINGLE_COLUMN("Single column (Vertical list)", 1),
}

enum class HelixLineNavigationMode(val displayName: String) {
    HELIX_STANDARD("Stock Helix (j/k: visual line, gj/gk: physical line)"),
    VIM_STANDARD("Vim Standard (j/k: physical line, gj/gk: visual line)"),
}

enum class HelixEscapeMode(val displayName: String, val tomlValue: String) {
    HELIX_STANDARD("Stock Helix (Esc preserves selections and carets; use ; / ,)", "helix"),
    PROGRESSIVE("Progressive (Vim-style: Esc collapses selections, then extra carets)", "progressive"),
    COLLAPSE_AND_KEEP_PRIMARY(
        "Collapse & Keep Primary (Esc collapses selections and drops extra carets)",
        "collapse-and-keep-primary",
    ),
    ;

    companion object {
        fun fromString(str: String): HelixEscapeMode? = when (str.trim().lowercase().replace('_', '-')) {
            "helix", "helix-standard", "stock", "stock-helix", "standard" -> HELIX_STANDARD
            "progressive", "vim", "vim-standard" -> PROGRESSIVE
            "collapse-and-keep-primary", "collapse", "clear", "all" -> COLLAPSE_AND_KEEP_PRIMARY
            else -> entries.firstOrNull { it.displayName.equals(str.trim(), ignoreCase = true) }
        }
    }
}

enum class HelixScratchSplitMode(val displayName: String) {
    INTERACTIVE("Interactive: Prompt for language / file type (NewScratchFile)"),
    EMPTY_BUFFER("Instant: Open empty plain-text buffer without prompt (NewScratchBuffer)"),
}

enum class HelixLineNumberMode(val displayName: String) {
    IDE_DEFAULT("Use IDE Default"),
    ABSOLUTE("Absolute: Standard line numbers (1, 2, 3...)"),
    RELATIVE("Relative: Current line is absolute, others relative (Helix default)"),
    HYBRID("Hybrid: Current line is absolute, others relative"),
    PURE_RELATIVE("Pure Relative: Distance from cursor line (0, 1, 2...)"),
    SMART("Smart: Relative in Normal/Select, Absolute in Insert"),
    OFF("Hidden: Do not show line numbers"),
}

enum class HelixCursorShape(val displayName: String, val tomlValue: String) {
    BLOCK("Block", "block"),
    BAR("Bar", "bar"),
    UNDERLINE("Underline", "underline"),
    HIDDEN("Hidden", "hidden"),
    ;

    companion object {
        fun fromString(str: String): HelixCursorShape? = entries.firstOrNull {
            it.name.equals(str.trim(), ignoreCase = true) ||
                it.tomlValue.equals(str.trim(), ignoreCase = true) ||
                it.displayName.equals(str.trim(), ignoreCase = true)
        }
    }
}

enum class HelixCliConfigFallbackMode(val displayName: String) {
    KEYMAPS_ONLY("Keymaps Only (Inherit keybindings; keep IDE editor options)"),
    FULL("Full (Inherit keybindings and [editor] options)"),
    DISABLED("Disabled (Never auto-load config.toml; use intellij.toml or custom path)"),
}

enum class HelixMacroRecordingMode(val displayName: String) {
    HELIX_NATIVE("Helix Keystroke Macros (Default: records keystrokes into @ or \"a-\"z registers)"),
    IDE_ACTION_MACRO(
        "IDE ActionMacros (Legacy: delegates Q/q to IntelliJ StartStopMacroRecording / PlaybackLastMacro)",
    ),
}

enum class HelixBufferPickerMode(val displayName: String) {
    HELIX_NATIVE("Helix Buffer Picker (Default: lists open & recent buffers, Ctrl+d closes buffers)"),
    IDE_RECENT_FILES("IDE Recent Files (Legacy: delegates Space+b / :b to IntelliJ RecentFiles)"),
}

enum class HelixDiagnosticsPickerMode(val displayName: String) {
    HELIX_NATIVE("Helix File Diagnostics Picker (Default: lists all diagnostics in file; Enter jumps)"),
    IDE_ERROR_DESCRIPTION("IDE Error Description (Legacy: delegates Space+d to IntelliJ ShowErrorDescription)"),
}

enum class HelixGlobalSearchPickerMode(val displayName: String) {
    HELIX_NATIVE("Helix Global Search Picker (Default: live search card with preview, globs, and splits)"),
    IDE_FIND_IN_PATH("IDE Find in Files (Legacy: delegates Space+/ to IntelliJ FindInPath)"),
}

class HelixSettingsState {
    var searchUiMode: String = HelixSearchUiMode.STOCK_HELIX.name
    var lineNavigationMode: String = HelixLineNavigationMode.HELIX_STANDARD.name
    var escapeMode: String = HelixEscapeMode.HELIX_STANDARD.name
    var macroRecordingMode: String = HelixMacroRecordingMode.HELIX_NATIVE.name
    var bufferPickerMode: String = HelixBufferPickerMode.HELIX_NATIVE.name
    var diagnosticsPickerMode: String = HelixDiagnosticsPickerMode.HELIX_NATIVE.name
    var globalSearchPickerMode: String = HelixGlobalSearchPickerMode.HELIX_NATIVE.name
    var lineNumberMode: String = HelixLineNumberMode.IDE_DEFAULT.name
    var scratchSplitMode: String = HelixScratchSplitMode.INTERACTIVE.name
    var jumpListMaxEntries: Int = HelixSettings.DEFAULT_JUMP_LIST_MAX_ENTRIES
    var promptHistoryMaxEntries: Int = HelixSettings.DEFAULT_PROMPT_HISTORY_MAX_ENTRIES
    var colorTheme: String = HelixColorTheme.SYNC.name
    var colorModes: Boolean = true
    var cursorTint: Boolean = true
    var gitBlameLine: Boolean = false
    var cursorShapeNormal: String = HelixCursorShape.BLOCK.name
    var cursorShapeInsert: String = HelixCursorShape.BAR.name
    var cursorShapeSelect: String = HelixCursorShape.BLOCK.name
    var alignBlockCursorOnSelection: Boolean = true
    var searchSmartCase: Boolean = true
    var searchWrapAround: Boolean = true
    var jumpLabelAlphabet: String = "jfkdlsaurieowpqnvmcxz"
    var resetToNormalOnTabSwitch: Boolean = true
    var syncClipboardWithDefaultRegister: Boolean = true
    var yankHistoryMaxEntries: Int = HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES
    var yankHistoryIncludeDeletes: Boolean = false
    var yankHistoryPersistToDisk: Boolean = false
    var yankHistorySkipSecrets: Boolean = true
    var pasteCycleEnabled: Boolean = true
    var selectAfterPaste: Boolean = true
    var vimCompatCommands: Boolean = false
    var enableWhichKeyPopups: Boolean = true
    var whichKeyHintMode: String = WhichKeyHintMode.HELIX_COMMAND.name
    var whichKeyColumnLayout: String = WhichKeyColumnLayout.AUTO.name
    var whichKeyMaxRows: Int = 0
    var whichKeySnippetMaxLength: Int = HelixSettings.DEFAULT_WHICH_KEY_SNIPPET_MAX_LENGTH
    var searchHistory: MutableList<String> = mutableListOf()
    var regexHistory: MutableList<String> = mutableListOf()
    var shellHistory: MutableList<String> = mutableListOf()
    var enabled: Boolean = true
    var activateInDiff: Boolean = true
    var activateInReadOnlyViewers: Boolean = true
    var activateInConsole: Boolean = false
    var activateInCommitMessage: Boolean = false
    var activateInAiPrompt: Boolean = false
    var activateInOtherEditors: Boolean = false
    var toolWindowNavigationEnabled: Boolean = false
    var toolWindowEnabledTargets: MutableSet<String> = mutableSetOf(
        "Project",
        "Find",
        "Version Control",
        "Commit",
        "Problems View",
        "Structure",
    )
    var toolWindowOtherEnabled: Boolean = false
    var toolWindowSeamlessFocusJump: Boolean = true
    var toolWindowSearchConfirmOnEnter: Boolean = true
    var toolWindowSpaceSwitcher: Boolean = true
    var toolWindowCommitSpaceSwitcher: Boolean = true
    var ctrlKeyOverrides: MutableMap<String, String> = mutableMapOf()
    var customConfigPath: String = ""
    var cliConfigFallbackMode: String = HelixCliConfigFallbackMode.KEYMAPS_ONLY.name
    var lastSeenVersion: String = ""
}

@Service(Service.Level.APP)
@State(
    name = "jp.titze.intellij.helix.settings.HelixSettings",
    storages = [Storage("helix_settings.xml")],
)
class HelixSettings : PersistentStateComponent<HelixSettingsState> {
    private var myState = HelixSettingsState()
    private val pendingUpgradeNotices = mutableListOf<HelixUpgradeNotice>()

    var lastSeenVersion: String
        get() = myState.lastSeenVersion
        set(value) {
            myState.lastSeenVersion = value
        }

    var searchUiMode: HelixSearchUiMode
        get() = try {
            HelixSearchUiMode.valueOf(myState.searchUiMode)
        } catch (_: Exception) {
            HelixSearchUiMode.STOCK_HELIX
        }
        set(value) {
            myState.searchUiMode = value.name
        }

    var lineNavigationMode: HelixLineNavigationMode
        get() = try {
            HelixLineNavigationMode.valueOf(myState.lineNavigationMode)
        } catch (_: Exception) {
            HelixLineNavigationMode.HELIX_STANDARD
        }
        set(value) {
            myState.lineNavigationMode = value.name
        }

    var escapeMode: HelixEscapeMode
        get() = try {
            HelixEscapeMode.valueOf(myState.escapeMode)
        } catch (_: Exception) {
            HelixEscapeMode.HELIX_STANDARD
        }
        set(value) {
            myState.escapeMode = value.name
        }

    var macroRecordingMode: HelixMacroRecordingMode
        get() = try {
            HelixMacroRecordingMode.valueOf(myState.macroRecordingMode)
        } catch (_: Exception) {
            HelixMacroRecordingMode.HELIX_NATIVE
        }
        set(value) {
            myState.macroRecordingMode = value.name
        }

    var bufferPickerMode: HelixBufferPickerMode
        get() = try {
            HelixBufferPickerMode.valueOf(myState.bufferPickerMode)
        } catch (_: Exception) {
            HelixBufferPickerMode.HELIX_NATIVE
        }
        set(value) {
            myState.bufferPickerMode = value.name
        }

    var diagnosticsPickerMode: HelixDiagnosticsPickerMode
        get() = try {
            HelixDiagnosticsPickerMode.valueOf(myState.diagnosticsPickerMode)
        } catch (_: Exception) {
            HelixDiagnosticsPickerMode.HELIX_NATIVE
        }
        set(value) {
            myState.diagnosticsPickerMode = value.name
        }

    var globalSearchPickerMode: HelixGlobalSearchPickerMode
        get() = try {
            HelixGlobalSearchPickerMode.valueOf(myState.globalSearchPickerMode)
        } catch (_: Exception) {
            HelixGlobalSearchPickerMode.HELIX_NATIVE
        }
        set(value) {
            myState.globalSearchPickerMode = value.name
        }

    var scratchSplitMode: HelixScratchSplitMode
        get() = try {
            HelixScratchSplitMode.valueOf(myState.scratchSplitMode)
        } catch (_: Exception) {
            HelixScratchSplitMode.INTERACTIVE
        }
        set(value) {
            myState.scratchSplitMode = value.name
        }

    var lineNumberMode: HelixLineNumberMode
        get() = try {
            HelixLineNumberMode.valueOf(myState.lineNumberMode)
        } catch (_: Exception) {
            HelixLineNumberMode.IDE_DEFAULT
        }
        set(value) {
            myState.lineNumberMode = value.name
        }

    var jumpListMaxEntries: Int
        get() {
            val entries = myState.jumpListMaxEntries
            return if (entries <= 0) {
                DEFAULT_JUMP_LIST_MAX_ENTRIES
            } else {
                entries.coerceIn(MIN_JUMP_LIST_ENTRIES, MAX_JUMP_LIST_ENTRIES)
            }
        }
        set(value) {
            myState.jumpListMaxEntries = value.coerceIn(MIN_JUMP_LIST_ENTRIES, MAX_JUMP_LIST_ENTRIES)
        }

    var promptHistoryMaxEntries: Int
        get() {
            val entries = myState.promptHistoryMaxEntries
            return if (entries <= 0) {
                DEFAULT_PROMPT_HISTORY_MAX_ENTRIES
            } else {
                entries.coerceIn(MIN_PROMPT_HISTORY_ENTRIES, MAX_PROMPT_HISTORY_ENTRIES)
            }
        }
        set(value) {
            myState.promptHistoryMaxEntries =
                value.coerceIn(MIN_PROMPT_HISTORY_ENTRIES, MAX_PROMPT_HISTORY_ENTRIES)
        }

    fun getPromptHistoryList(category: jp.titze.intellij.helix.ui.HelixPromptCategory): MutableList<String> =
        when (category) {
            jp.titze.intellij.helix.ui.HelixPromptCategory.SEARCH -> myState.searchHistory
            jp.titze.intellij.helix.ui.HelixPromptCategory.REGEX -> myState.regexHistory
            jp.titze.intellij.helix.ui.HelixPromptCategory.SHELL -> myState.shellHistory
        }

    var colorTheme: HelixColorTheme
        get() = try {
            HelixColorTheme.valueOf(myState.colorTheme)
        } catch (_: Exception) {
            HelixColorTheme.SYNC
        }
        set(value) {
            myState.colorTheme = value.name
        }

    var colorModes: Boolean
        get() = myState.colorModes
        set(value) {
            myState.colorModes = value
        }

    var cursorTint: Boolean
        get() = myState.cursorTint
        set(value) {
            myState.cursorTint = value
        }

    var gitBlameLine: Boolean
        get() = myState.gitBlameLine
        set(value) {
            myState.gitBlameLine = value
        }

    var cursorShapeNormal: HelixCursorShape
        get() = try {
            HelixCursorShape.valueOf(myState.cursorShapeNormal)
        } catch (_: Exception) {
            HelixCursorShape.BLOCK
        }
        set(value) {
            myState.cursorShapeNormal = value.name
        }

    var cursorShapeInsert: HelixCursorShape
        get() = try {
            HelixCursorShape.valueOf(myState.cursorShapeInsert)
        } catch (_: Exception) {
            HelixCursorShape.BAR
        }
        set(value) {
            myState.cursorShapeInsert = value.name
        }

    var cursorShapeSelect: HelixCursorShape
        get() = try {
            HelixCursorShape.valueOf(myState.cursorShapeSelect)
        } catch (_: Exception) {
            HelixCursorShape.BLOCK
        }
        set(value) {
            myState.cursorShapeSelect = value.name
        }

    var alignBlockCursorOnSelection: Boolean
        get() = myState.alignBlockCursorOnSelection
        set(value) {
            myState.alignBlockCursorOnSelection = value
        }

    var searchSmartCase: Boolean
        get() = myState.searchSmartCase
        set(value) {
            myState.searchSmartCase = value
        }

    var searchWrapAround: Boolean
        get() = myState.searchWrapAround
        set(value) {
            myState.searchWrapAround = value
        }

    var jumpLabelAlphabet: String
        get() = myState.jumpLabelAlphabet.ifEmpty { "jfkdlsaurieowpqnvmcxz" }
        set(value) {
            myState.jumpLabelAlphabet = value
        }

    var resetToNormalOnTabSwitch: Boolean
        get() = myState.resetToNormalOnTabSwitch
        set(value) {
            myState.resetToNormalOnTabSwitch = value
        }

    var syncClipboardWithDefaultRegister: Boolean
        get() = myState.syncClipboardWithDefaultRegister
        set(value) {
            myState.syncClipboardWithDefaultRegister = value
        }

    var yankHistoryMaxEntries: Int
        get() {
            val entries = myState.yankHistoryMaxEntries
            return if (entries <= 0) {
                DEFAULT_YANK_HISTORY_MAX_ENTRIES
            } else {
                entries.coerceIn(MIN_YANK_HISTORY_ENTRIES, MAX_YANK_HISTORY_ENTRIES)
            }
        }
        set(value) {
            myState.yankHistoryMaxEntries = value.coerceIn(MIN_YANK_HISTORY_ENTRIES, MAX_YANK_HISTORY_ENTRIES)
        }

    var yankHistoryIncludeDeletes: Boolean
        get() = myState.yankHistoryIncludeDeletes
        set(value) {
            myState.yankHistoryIncludeDeletes = value
        }

    var yankHistoryPersistToDisk: Boolean
        get() = myState.yankHistoryPersistToDisk
        set(value) {
            myState.yankHistoryPersistToDisk = value
        }

    var yankHistorySkipSecrets: Boolean
        get() = myState.yankHistorySkipSecrets
        set(value) {
            myState.yankHistorySkipSecrets = value
        }

    var pasteCycleEnabled: Boolean
        get() = myState.pasteCycleEnabled
        set(value) {
            myState.pasteCycleEnabled = value
        }

    var selectAfterPaste: Boolean
        get() = myState.selectAfterPaste
        set(value) {
            myState.selectAfterPaste = value
        }

    var vimCompatCommands: Boolean
        get() = myState.vimCompatCommands
        set(value) {
            myState.vimCompatCommands = value
        }

    var enableWhichKeyPopups: Boolean
        get() = myState.enableWhichKeyPopups
        set(value) {
            myState.enableWhichKeyPopups = value
        }

    var whichKeyHintMode: WhichKeyHintMode
        get() = try {
            WhichKeyHintMode.valueOf(myState.whichKeyHintMode)
        } catch (_: Exception) {
            WhichKeyHintMode.HELIX_COMMAND
        }
        set(value) {
            myState.whichKeyHintMode = value.name
        }

    var whichKeyColumnLayout: WhichKeyColumnLayout
        get() = try {
            WhichKeyColumnLayout.valueOf(myState.whichKeyColumnLayout)
        } catch (_: Exception) {
            WhichKeyColumnLayout.AUTO
        }
        set(value) {
            myState.whichKeyColumnLayout = value.name
        }

    var whichKeyMaxRows: Int
        get() = myState.whichKeyMaxRows.coerceIn(0, 50)
        set(value) {
            myState.whichKeyMaxRows = value.coerceIn(0, 50)
        }

    var enabled: Boolean
        get() = myState.enabled
        set(value) {
            myState.enabled = value
        }

    var activateInDiff: Boolean
        get() = myState.activateInDiff
        set(value) {
            myState.activateInDiff = value
        }

    var activateInReadOnlyViewers: Boolean
        get() = myState.activateInReadOnlyViewers
        set(value) {
            myState.activateInReadOnlyViewers = value
        }

    var activateInConsole: Boolean
        get() = myState.activateInConsole
        set(value) {
            myState.activateInConsole = value
        }

    var activateInCommitMessage: Boolean
        get() = myState.activateInCommitMessage
        set(value) {
            myState.activateInCommitMessage = value
        }

    var activateInAiPrompt: Boolean
        get() = myState.activateInAiPrompt
        set(value) {
            myState.activateInAiPrompt = value
        }

    var activateInOtherEditors: Boolean
        get() = myState.activateInOtherEditors
        set(value) {
            myState.activateInOtherEditors = value
        }

    var toolWindowNavigationEnabled: Boolean
        get() = myState.toolWindowNavigationEnabled
        set(value) {
            myState.toolWindowNavigationEnabled = value
        }

    var toolWindowEnabledTargets: Set<String>
        get() = myState.toolWindowEnabledTargets
        set(value) {
            myState.toolWindowEnabledTargets = value.toMutableSet()
        }

    var toolWindowOtherEnabled: Boolean
        get() = myState.toolWindowOtherEnabled
        set(value) {
            myState.toolWindowOtherEnabled = value
        }

    var toolWindowSeamlessFocusJump: Boolean
        get() = myState.toolWindowSeamlessFocusJump
        set(value) {
            myState.toolWindowSeamlessFocusJump = value
        }

    var toolWindowSearchConfirmOnEnter: Boolean
        get() = myState.toolWindowSearchConfirmOnEnter
        set(value) {
            myState.toolWindowSearchConfirmOnEnter = value
        }

    var toolWindowSpaceSwitcher: Boolean
        get() = myState.toolWindowSpaceSwitcher
        set(value) {
            myState.toolWindowSpaceSwitcher = value
        }

    var toolWindowCommitSpaceSwitcher: Boolean
        get() = myState.toolWindowCommitSpaceSwitcher
        set(value) {
            myState.toolWindowCommitSpaceSwitcher = value
        }

    var ctrlKeyOverrides: Map<String, String>
        get() = myState.ctrlKeyOverrides
        set(value) {
            myState.ctrlKeyOverrides = value.toMutableMap()
        }

    override fun getState(): HelixSettingsState = myState

    override fun noStateLoaded() {
        myState = HelixSettingsState()
        val currentVersion = pluginVersionProvider()?.trim().orEmpty()
        if (currentVersion.isNotEmpty()) {
            myState.lastSeenVersion = currentVersion
        }
        synchronized(pendingUpgradeNotices) {
            pendingUpgradeNotices.clear()
        }
    }

    override fun loadState(state: HelixSettingsState) {
        val previousVersion = state.lastSeenVersion
        myState = state
        val currentVersion = pluginVersionProvider()?.trim().orEmpty()
        if (currentVersion.isNotEmpty()) {
            val applicable = HelixUpgradeNotices.collectApplicable(previousVersion, currentVersion)
            synchronized(pendingUpgradeNotices) {
                pendingUpgradeNotices.clear()
                pendingUpgradeNotices.addAll(applicable)
            }
            myState.lastSeenVersion = currentVersion
        }
    }

    fun drainPendingUpgradeNotices(): List<HelixUpgradeNotice> = synchronized(pendingUpgradeNotices) {
        val drained = pendingUpgradeNotices.toList()
        pendingUpgradeNotices.clear()
        drained
    }

    var customConfigPath: String
        get() = myState.customConfigPath
        set(value) {
            myState.customConfigPath = value
        }

    var cliConfigFallbackMode: HelixCliConfigFallbackMode
        get() = try {
            HelixCliConfigFallbackMode.valueOf(myState.cliConfigFallbackMode)
        } catch (_: Exception) {
            HelixCliConfigFallbackMode.KEYMAPS_ONLY
        }
        set(value) {
            myState.cliConfigFallbackMode = value.name
        }

    var whichKeySnippetMaxLength: Int
        get() = myState.whichKeySnippetMaxLength.coerceIn(0, 100)
        set(value) {
            myState.whichKeySnippetMaxLength = value.coerceIn(0, 100)
        }

    companion object {
        const val PLUGIN_ID = "jp.titze.helix"
        const val DEFAULT_WHICH_KEY_SNIPPET_MAX_LENGTH = 32
        const val DEFAULT_JUMP_LIST_MAX_ENTRIES = 100
        const val MIN_JUMP_LIST_ENTRIES = 10
        const val MAX_JUMP_LIST_ENTRIES = 1000

        const val DEFAULT_PROMPT_HISTORY_MAX_ENTRIES = 100
        const val MIN_PROMPT_HISTORY_ENTRIES = 10
        const val MAX_PROMPT_HISTORY_ENTRIES = 500

        const val DEFAULT_YANK_HISTORY_MAX_ENTRIES = 50
        const val MIN_YANK_HISTORY_ENTRIES = 10
        const val MAX_YANK_HISTORY_ENTRIES = 200

        private const val PLUGIN_ID_TAG = "<id>$PLUGIN_ID</id>"
        private val CDATA_SECTION_REGEX = Regex("<(description|change-notes)>[\\s\\S]*?</\\1>")
        private val VERSION_TAG_REGEX = Regex("<version>([^<]+)</version>")

        private val cachedInstalledVersion: String? by lazy { readInstalledPluginVersion() }

        internal var pluginVersionProvider: () -> String? = { cachedInstalledVersion }

        internal fun readInstalledPluginVersion(): String? {
            val urls = HelixSettings::class.java.classLoader?.getResources("META-INF/plugin.xml") ?: return null
            while (urls.hasMoreElements()) {
                val raw = try {
                    urls.nextElement().openStream().use { it.bufferedReader().readText() }
                } catch (_: Exception) {
                    continue
                }
                val stripped = CDATA_SECTION_REGEX.replace(raw, "")
                if (stripped.contains(PLUGIN_ID_TAG)) {
                    return VERSION_TAG_REGEX.find(stripped)?.groupValues?.get(1)?.trim()
                }
            }
            return null
        }

        val instance: HelixSettings
            get() {
                val app = ApplicationManager.getApplication()
                return app?.getService(HelixSettings::class.java) ?: HelixSettings()
            }
    }
}
