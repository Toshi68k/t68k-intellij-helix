// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.settings

import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.WindowManager
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.keymap.HelixKeyStroke
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixKeymapResult
import jp.titze.intellij.helix.state.HelixMode

/**
 * Declarative definition for a one-time upgrade notice shown when upgrading from a plugin version
 * strictly lower than [showIfLowerThan].
 */
data class HelixUpgradeNotice(
    val id: String,
    val showIfLowerThan: String,
    val title: () -> String,
    val content: () -> String,
    val shouldShow: (Project) -> Boolean = { true },
    val createActions: (Project, Notification) -> List<AnAction> = { _, _ -> emptyList() },
)

/**
 * Registry and dispatcher for version-gated plugin upgrade notifications.
 */
object HelixUpgradeNotices {

    const val NOTIFICATION_GROUP_ID = "Helix Keymap"
    private const val ESCAPE_NOTICE_TARGET_VERSION = "0.11.0"
    private const val HELIX_NATIVE_012_VERSION = "0.12.0"
    private const val VIM_COMPAT_014_VERSION = "0.14.0"
    private val ESC_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("esc") }
    private val UPPER_Q_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("Q") }
    private val LOWER_Q_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("q") }
    private val SPACE_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("space") }
    private val LOWER_B_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("b") }
    private val LOWER_D_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("d") }
    private val SLASH_STROKE: HelixKeyStroke by lazy { HelixKeyStroke.fromString("/") }

    internal var notificationDisplayer: ((Project, HelixUpgradeNotice) -> Boolean)? = null

    val notices: List<HelixUpgradeNotice> = listOf(
        HelixUpgradeNotice(
            id = "escape-mode-stock-helix-0.11.0",
            showIfLowerThan = ESCAPE_NOTICE_TARGET_VERSION,
            title = { HelixBundle.message("notification.upgrade.escapeMode.title") },
            content = { HelixBundle.message("notification.upgrade.escapeMode.content") },
            shouldShow = ::shouldShowEscapeModeNotice,
            createActions = ::createEscapeModeActions,
        ),
        HelixUpgradeNotice(
            id = "macro-recording-helix-native-0.12.0",
            showIfLowerThan = HELIX_NATIVE_012_VERSION,
            title = { HelixBundle.message("notification.upgrade.macroRecording.title") },
            content = { HelixBundle.message("notification.upgrade.macroRecording.content") },
            shouldShow = ::shouldShowMacroRecordingNotice,
            createActions = ::createMacroRecordingActions,
        ),
        HelixUpgradeNotice(
            id = "pickers-helix-native-0.12.0",
            showIfLowerThan = HELIX_NATIVE_012_VERSION,
            title = { HelixBundle.message("notification.upgrade.pickers012.title") },
            content = { HelixBundle.message("notification.upgrade.pickers012.content") },
            shouldShow = ::shouldShowPickersNotice,
            createActions = ::createPickersActions,
        ),
        HelixUpgradeNotice(
            id = "vim-compat-commands-off-0.14.0",
            showIfLowerThan = VIM_COMPAT_014_VERSION,
            title = { HelixBundle.message("notification.upgrade.vimCompat.title") },
            content = { HelixBundle.message("notification.upgrade.vimCompat.content") },
            shouldShow = { !HelixSettings.instance.vimCompatCommands },
            createActions = ::createVimCompatActions,
        ),
        HelixUpgradeNotice(
            id = "block-cursor-alignment-helix-0.14.0",
            showIfLowerThan = VIM_COMPAT_014_VERSION,
            title = { HelixBundle.message("notification.upgrade.blockCursorAlign.title") },
            content = { HelixBundle.message("notification.upgrade.blockCursorAlign.content") },
            shouldShow = { HelixSettings.instance.alignBlockCursorOnSelection },
            createActions = ::createBlockCursorAlignActions,
        ),
        HelixUpgradeNotice(
            id = "global-search-helix-native-0.14.0",
            showIfLowerThan = VIM_COMPAT_014_VERSION,
            title = { HelixBundle.message("notification.upgrade.globalSearch.title") },
            content = { HelixBundle.message("notification.upgrade.globalSearch.content") },
            shouldShow = ::shouldShowGlobalSearchNotice,
            createActions = ::createGlobalSearchActions,
        ),
        HelixUpgradeNotice(
            id = "select-after-paste-helix-0.14.0",
            showIfLowerThan = VIM_COMPAT_014_VERSION,
            title = { HelixBundle.message("notification.upgrade.selectAfterPaste.title") },
            content = { HelixBundle.message("notification.upgrade.selectAfterPaste.content") },
            shouldShow = { HelixSettings.instance.selectAfterPaste },
            createActions = ::createSelectAfterPasteActions,
        ),
    )

    private fun shouldShowEscapeModeNotice(project: Project): Boolean {
        val settings = HelixSettings.instance
        if (settings.escapeMode != HelixEscapeMode.HELIX_STANDARD) return false
        if (HelixEffectiveSettings.isOverridden("escape-mode", project)) return false
        val normalEsc = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(ESC_STROKE), project)
        return normalEsc !is HelixKeymapResult.Leaf
    }

    private fun shouldShowMacroRecordingNotice(project: Project): Boolean {
        val settings = HelixSettings.instance
        if (settings.macroRecordingMode != HelixMacroRecordingMode.HELIX_NATIVE) return false
        val recordLeaf = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(UPPER_Q_STROKE), project)
        val replayLeaf = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(LOWER_Q_STROKE), project)
        val usesRecord = recordLeaf is HelixKeymapResult.Leaf && recordLeaf.command == "record_macro"
        val usesReplay = replayLeaf is HelixKeymapResult.Leaf && replayLeaf.command == "replay_macro"
        return usesRecord && usesReplay
    }

    private fun isBufferPickerEligible(project: Project): Boolean {
        if (HelixSettings.instance.bufferPickerMode != HelixBufferPickerMode.HELIX_NATIVE) return false
        val leaf = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(SPACE_STROKE, LOWER_B_STROKE), project)
        return leaf is HelixKeymapResult.Leaf && leaf.command == "buffer_picker"
    }

    private fun isDiagnosticsPickerEligible(project: Project): Boolean {
        if (HelixSettings.instance.diagnosticsPickerMode != HelixDiagnosticsPickerMode.HELIX_NATIVE) return false
        val leaf = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(SPACE_STROKE, LOWER_D_STROKE), project)
        return leaf is HelixKeymapResult.Leaf && leaf.command == "diagnostics_picker"
    }

    private fun shouldShowPickersNotice(project: Project): Boolean =
        isBufferPickerEligible(project) || isDiagnosticsPickerEligible(project)

    private fun shouldShowGlobalSearchNotice(project: Project): Boolean {
        if (HelixSettings.instance.globalSearchPickerMode != HelixGlobalSearchPickerMode.HELIX_NATIVE) return false
        val leaf = HelixKeymapManager.resolve(HelixMode.NORMAL, listOf(SPACE_STROKE, SLASH_STROKE), project)
        return leaf is HelixKeymapResult.Leaf && leaf.command == "global_search"
    }

    private fun createEscapeModeActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.escapeMode.action.progressive"),
        ) {
            HelixSettings.instance.escapeMode = HelixEscapeMode.PROGRESSIVE
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.escapeMode.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.escapeMode.action.settings"),
            project,
            notification,
        ),
    )

    private fun createMacroRecordingActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.macroRecording.action.ide"),
        ) {
            HelixSettings.instance.macroRecordingMode = HelixMacroRecordingMode.IDE_ACTION_MACRO
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.macroRecording.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.macroRecording.action.settings"),
            project,
            notification,
        ),
    )

    private fun createPickersActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.pickers012.action.ide"),
        ) {
            if (isBufferPickerEligible(project)) {
                HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.IDE_RECENT_FILES
            }
            if (isDiagnosticsPickerEligible(project)) {
                HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
            }
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.pickers012.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.pickers012.action.settings"),
            project,
            notification,
        ),
    )

    private fun createVimCompatActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.vimCompat.action.enable"),
        ) {
            HelixSettings.instance.vimCompatCommands = true
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.vimCompat.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.vimCompat.action.settings"),
            project,
            notification,
        ),
    )

    private fun createBlockCursorAlignActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.blockCursorAlign.action.intellij"),
        ) {
            HelixSettings.instance.alignBlockCursorOnSelection = false
            HelixEditorEligibility.refreshAllEditors()
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.blockCursorAlign.switched")
            }
        },
        createOpenAppearanceSettingsAction(
            HelixBundle.message("notification.upgrade.blockCursorAlign.action.settings"),
            project,
            notification,
        ),
    )

    private fun createGlobalSearchActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.globalSearch.action.ide"),
        ) {
            HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.globalSearch.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.globalSearch.action.settings"),
            project,
            notification,
        ),
    )

    private fun createSelectAfterPasteActions(project: Project, notification: Notification): List<AnAction> = listOf(
        NotificationAction.createSimpleExpiring(
            HelixBundle.message("notification.upgrade.selectAfterPaste.action.legacy"),
        ) {
            HelixSettings.instance.selectAfterPaste = false
            notification.expire()
            if (!project.isDisposed) {
                WindowManager.getInstance().getStatusBar(project)?.info =
                    HelixBundle.message("notification.upgrade.selectAfterPaste.switched")
            }
        },
        createOpenBehaviorSettingsAction(
            HelixBundle.message("notification.upgrade.selectAfterPaste.action.settings"),
            project,
            notification,
        ),
    )

    private fun createOpenAppearanceSettingsAction(
        label: String,
        project: Project,
        notification: Notification,
    ): AnAction = NotificationAction.createSimpleExpiring(label) {
        notification.expire()
        if (!project.isDisposed) {
            ShowSettingsUtil.getInstance().showSettingsDialog(
                project,
                HelixConfigurable::class.java,
            ) { configurable ->
                configurable.selectAppearanceTab()
            }
        }
    }

    private fun createOpenBehaviorSettingsAction(
        label: String,
        project: Project,
        notification: Notification,
    ): AnAction = NotificationAction.createSimpleExpiring(label) {
        notification.expire()
        if (!project.isDisposed) {
            ShowSettingsUtil.getInstance().showSettingsDialog(
                project,
                HelixConfigurable::class.java,
            ) { configurable ->
                configurable.selectBehaviorTab()
            }
        }
    }

    /**
     * Returns all notices applicable when upgrading from [previousVersion] (blank means pre-tracking `0.0.0`)
     * into [currentVersion].
     */
    fun collectApplicable(
        previousVersion: String,
        currentVersion: String,
        catalog: List<HelixUpgradeNotice> = notices,
    ): List<HelixUpgradeNotice> {
        if (currentVersion.isBlank()) return emptyList()
        return catalog.filter { notice ->
            compareVersions(previousVersion, notice.showIfLowerThan) < 0 &&
                compareVersions(currentVersion, notice.showIfLowerThan) >= 0
        }
    }

    /**
     * Drains queued upgrade notices from [HelixSettings] and displays any whose [HelixUpgradeNotice.shouldShow]
     * guard passes for [project].
     */
    fun showPending(project: Project) {
        if (project.isDisposed) return
        val app = ApplicationManager.getApplication() ?: return
        if (app.isUnitTestMode && notificationDisplayer == null) {
            HelixSettings.instance.drainPendingUpgradeNotices()
            return
        }
        val pending = HelixSettings.instance.drainPendingUpgradeNotices()
        for (notice in pending) {
            if (!notice.shouldShow(project)) continue
            val customDisplayer = notificationDisplayer
            if (customDisplayer != null) {
                customDisplayer(project, notice)
            } else {
                displayBalloon(project, notice)
            }
        }
    }

    private fun displayBalloon(project: Project, notice: HelixUpgradeNotice) {
        val group = NotificationGroupManager.getInstance().getNotificationGroup(NOTIFICATION_GROUP_ID) ?: return
        val notification = group.createNotification(
            notice.title(),
            notice.content(),
            NotificationType.INFORMATION,
        )
        notice.createActions(project, notification).forEach { action ->
            notification.addAction(action)
        }
        notification.notify(project)
    }

    /**
     * Compares two semantic version strings (e.g., `"0.10.1"` vs `"0.11.0"`).
     * Blank strings are treated as `"0.0.0"` (pre-version-tracking installs).
     */
    fun compareVersions(a: String, b: String): Int {
        val partsA = parseVersionParts(a)
        val partsB = parseVersionParts(b)
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun parseVersionParts(version: String): List<Int> {
        val core = version.trim().substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return listOf(0)
        return core.split('.').map { it.toIntOrNull() ?: 0 }
    }
}
