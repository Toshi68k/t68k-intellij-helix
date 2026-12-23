// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.settings

import com.intellij.openapi.project.ProjectManager
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.TitledSeparator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBRadioButton
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.register.HelixYankHistoryService
import jp.titze.intellij.helix.ui.HelixPromptHistory
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.GridLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.ButtonGroup
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Settings panel for editor behavior, vertical line navigation, search prompt UI, scratch splits, and jump list.
 */
class HelixBehaviorPanel {

    private var stockLineNavRadio: JBRadioButton? = null
    private var vimLineNavRadio: JBRadioButton? = null

    internal var helixEscapeRadio: JBRadioButton? = null
    internal var progressiveEscapeRadio: JBRadioButton? = null
    internal var collapseAllEscapeRadio: JBRadioButton? = null
    internal var escapeModeNotice: HelixOverrideNoticePanel? = null

    internal var helixNativeMacroRadio: JBRadioButton? = null
    internal var ideActionMacroRadio: JBRadioButton? = null

    internal var helixBufferPickerRadio: JBRadioButton? = null
    internal var ideRecentFilesPickerRadio: JBRadioButton? = null

    internal var helixDiagnosticsPickerRadio: JBRadioButton? = null
    internal var ideErrorDescriptionPickerRadio: JBRadioButton? = null

    internal var helixGlobalSearchPickerRadio: JBRadioButton? = null
    internal var ideFindInPathPickerRadio: JBRadioButton? = null

    private var stockHelixRadio: JBRadioButton? = null
    private var popupRadio: JBRadioButton? = null
    private var promptHistorySpinner: JBIntSpinner? = null
    internal var searchSmartCaseCheckBox: JBCheckBox? = null
    internal var searchWrapAroundCheckBox: JBCheckBox? = null
    internal var searchSmartCaseNotice: HelixOverrideNoticePanel? = null
    internal var searchWrapAroundNotice: HelixOverrideNoticePanel? = null

    private var scratchInteractiveRadio: JBRadioButton? = null
    private var scratchBufferRadio: JBRadioButton? = null

    private var jumpListSpinner: JBIntSpinner? = null

    internal var yankHistorySpinner: JBIntSpinner? = null
    internal var yankHistoryIncludeDeletesCheckBox: JBCheckBox? = null
    internal var yankHistorySkipSecretsCheckBox: JBCheckBox? = null
    internal var yankHistoryPersistToDiskCheckBox: JBCheckBox? = null
    internal var pasteCycleEnabledCheckBox: JBCheckBox? = null
    internal var selectAfterPasteCheckBox: JBCheckBox? = null
    internal var clearYankHistoryButton: JButton? = null
    internal var yankHistoryStatusLabel: JBLabel? = null

    internal var vimCompatCommandsCheckBox: JBCheckBox? = null

    private val overridesChangeListener: () -> Unit = {
        reset()
    }

    init {
        HelixEffectiveSettings.addChangeListener(overridesChangeListener)
    }

    val panel: JComponent = createMainPanel()

    private fun createMainPanel(): JComponent {
        val contentBox = JPanel()
        contentBox.layout = BoxLayout(contentBox, BoxLayout.Y_AXIS)
        contentBox.border = JBUI.Borders.empty(16)

        contentBox.add(createLineNavigationGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createEscapeModeGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createMacroRecordingGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createBufferPickerGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createDiagnosticsPickerGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createGlobalSearchPickerGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createSearchGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createScratchSplitGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createJumpListGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createYankHistoryGroup())
        contentBox.add(Box.createVerticalStrut(JBUI.scale(20)))
        contentBox.add(createVimCompatGroup())

        val wrapper = JPanel(BorderLayout())
        wrapper.add(contentBox, BorderLayout.NORTH)
        return wrapper
    }

    private fun createLineNavigationGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.lineNav.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val stock = JBRadioButton(HelixBundle.message("settings.lineNav.mode.stock"))
        val vim = JBRadioButton(HelixBundle.message("settings.lineNav.mode.vim"))
        stockLineNavRadio = stock
        vimLineNavRadio = vim
        radioGroup.add(stock)
        radioGroup.add(vim)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(stock)
        optionsPanel.add(vim)

        val helpLabel = JBLabel(HelixBundle.message("settings.lineNav.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createEscapeModeGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.escapeMode.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val helix = JBRadioButton(HelixBundle.message("settings.escapeMode.mode.helix"))
        val progressive = JBRadioButton(HelixBundle.message("settings.escapeMode.mode.progressive"))
        val collapseAll = JBRadioButton(HelixBundle.message("settings.escapeMode.mode.collapseAll"))
        helixEscapeRadio = helix
        progressiveEscapeRadio = progressive
        collapseAllEscapeRadio = collapseAll
        radioGroup.add(helix)
        radioGroup.add(progressive)
        radioGroup.add(collapseAll)

        val notice = HelixOverrideNoticePanel("escape-mode")
        escapeModeNotice = notice

        val controlsPanel = JPanel(GridBagLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyLeft(12)
            val gbc = GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 1.0
                insets = JBUI.insets(2, 0)
            }
            add(helix, gbc)
            gbc.gridy = 1
            add(progressive, gbc)
            gbc.gridy = 2
            add(collapseAll, gbc)
            gbc.gridy = 3
            gbc.insets = JBUI.insets(4, 0, 2, 0)
            add(notice, gbc)
        }

        val helpLabel = JBLabel(HelixBundle.message("settings.escapeMode.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(controlsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createMacroRecordingGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.macroRecording.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val helixNative = JBRadioButton(HelixBundle.message("settings.macroRecording.mode.helix"))
        val ideMacro = JBRadioButton(HelixBundle.message("settings.macroRecording.mode.ide"))
        helixNativeMacroRadio = helixNative
        ideActionMacroRadio = ideMacro
        radioGroup.add(helixNative)
        radioGroup.add(ideMacro)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(helixNative)
        optionsPanel.add(ideMacro)

        val helpLabel = JBLabel(HelixBundle.message("settings.macroRecording.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createBufferPickerGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.bufferPicker.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val helixNative = JBRadioButton(HelixBundle.message("settings.bufferPicker.mode.helix"))
        val ideRecentFiles = JBRadioButton(HelixBundle.message("settings.bufferPicker.mode.ide"))
        helixBufferPickerRadio = helixNative
        ideRecentFilesPickerRadio = ideRecentFiles
        radioGroup.add(helixNative)
        radioGroup.add(ideRecentFiles)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(helixNative)
        optionsPanel.add(ideRecentFiles)

        val helpLabel = JBLabel(HelixBundle.message("settings.bufferPicker.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createDiagnosticsPickerGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.diagnosticsPicker.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val helixNative = JBRadioButton(HelixBundle.message("settings.diagnosticsPicker.mode.helix"))
        val ideErrorDesc = JBRadioButton(HelixBundle.message("settings.diagnosticsPicker.mode.ide"))
        helixDiagnosticsPickerRadio = helixNative
        ideErrorDescriptionPickerRadio = ideErrorDesc
        radioGroup.add(helixNative)
        radioGroup.add(ideErrorDesc)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(helixNative)
        optionsPanel.add(ideErrorDesc)

        val helpLabel = JBLabel(HelixBundle.message("settings.diagnosticsPicker.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createGlobalSearchPickerGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.globalSearchPicker.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val helixNative = JBRadioButton(HelixBundle.message("settings.globalSearchPicker.mode.helix"))
        val ideFindInPath = JBRadioButton(HelixBundle.message("settings.globalSearchPicker.mode.ide"))
        helixGlobalSearchPickerRadio = helixNative
        ideFindInPathPickerRadio = ideFindInPath
        radioGroup.add(helixNative)
        radioGroup.add(ideFindInPath)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(helixNative)
        optionsPanel.add(ideFindInPath)

        val helpLabel = JBLabel(HelixBundle.message("settings.globalSearchPicker.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createSearchGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.search.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val stock = JBRadioButton(HelixBundle.message("settings.search.mode.stock"))
        val popup = JBRadioButton(HelixBundle.message("settings.search.mode.popup"))
        stockHelixRadio = stock
        popupRadio = popup
        radioGroup.add(stock)
        radioGroup.add(popup)

        val smartCaseCb = JBCheckBox(HelixBundle.message("settings.search.smartCase"))
        val wrapAroundCb = JBCheckBox(HelixBundle.message("settings.search.wrapAround"))
        searchSmartCaseCheckBox = smartCaseCb
        searchWrapAroundCheckBox = wrapAroundCb

        val scNotice = HelixOverrideNoticePanel("search.smart-case")
        val waNotice = HelixOverrideNoticePanel("search.wrap-around")
        searchSmartCaseNotice = scNotice
        searchWrapAroundNotice = waNotice

        val spinner = JBIntSpinner(
            HelixSettings.DEFAULT_PROMPT_HISTORY_MAX_ENTRIES,
            HelixSettings.MIN_PROMPT_HISTORY_ENTRIES,
            HelixSettings.MAX_PROMPT_HISTORY_ENTRIES,
        )
        promptHistorySpinner = spinner

        val spinnerPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            isOpaque = false
            add(JBLabel(HelixBundle.message("settings.search.history.label")))
            add(Box.createHorizontalStrut(JBUI.scale(8)))
            add(spinner)
        }

        val controlsPanel = JPanel(GridBagLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyLeft(12)
            val gbc = GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 1.0
                insets = JBUI.insets(2, 0)
            }
            add(stock, gbc)
            gbc.gridy = 1
            add(popup, gbc)
            gbc.gridy = 2
            gbc.insets = JBUI.insets(6, 0, 2, 0)
            add(smartCaseCb, gbc)
            gbc.gridy = 3
            gbc.insets = JBUI.insetsBottom(2)
            add(scNotice, gbc)
            gbc.gridy = 4
            gbc.insets = JBUI.insets(4, 0, 2, 0)
            add(wrapAroundCb, gbc)
            gbc.gridy = 5
            gbc.insets = JBUI.insetsBottom(2)
            add(waNotice, gbc)
            gbc.gridy = 6
            gbc.insets = JBUI.insets(6, 0, 2, 0)
            add(spinnerPanel, gbc)
        }

        val helpLabel = JBLabel(HelixBundle.message("settings.search.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(controlsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createScratchSplitGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.scratchSplit.title")), BorderLayout.NORTH)

        val radioGroup = ButtonGroup()
        val interactive = JBRadioButton(HelixBundle.message("settings.scratchSplit.mode.interactive"))
        val buffer = JBRadioButton(HelixBundle.message("settings.scratchSplit.mode.buffer"))
        scratchInteractiveRadio = interactive
        scratchBufferRadio = buffer
        radioGroup.add(interactive)
        radioGroup.add(buffer)

        val optionsPanel = JPanel(GridLayout(2, 1, 0, 6))
        optionsPanel.border = JBUI.Borders.emptyLeft(12)
        optionsPanel.add(interactive)
        optionsPanel.add(buffer)

        val helpLabel = JBLabel(HelixBundle.message("settings.scratchSplit.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(optionsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createJumpListGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.jumpList.title")), BorderLayout.NORTH)

        val spinner = JBIntSpinner(
            HelixSettings.DEFAULT_JUMP_LIST_MAX_ENTRIES,
            HelixSettings.MIN_JUMP_LIST_ENTRIES,
            HelixSettings.MAX_JUMP_LIST_ENTRIES,
        )
        jumpListSpinner = spinner

        val spinnerPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0))
        spinnerPanel.border = JBUI.Borders.empty(6, 12, 0, 0)
        spinnerPanel.add(JBLabel(HelixBundle.message("settings.jumpList.history.label")))
        spinnerPanel.add(Box.createHorizontalStrut(JBUI.scale(8)))
        spinnerPanel.add(spinner)

        val helpLabel = JBLabel(HelixBundle.message("settings.jumpList.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(spinnerPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createYankHistoryGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.yankHistory.title")), BorderLayout.NORTH)

        val spinner = JBIntSpinner(
            HelixSettings.DEFAULT_YANK_HISTORY_MAX_ENTRIES,
            HelixSettings.MIN_YANK_HISTORY_ENTRIES,
            HelixSettings.MAX_YANK_HISTORY_ENTRIES,
        )
        yankHistorySpinner = spinner

        val spinnerPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            isOpaque = false
            add(JBLabel(HelixBundle.message("settings.yankHistory.history.label")))
            add(Box.createHorizontalStrut(JBUI.scale(8)))
            add(spinner)
        }

        val includeDeletesCb = JBCheckBox(HelixBundle.message("settings.yankHistory.includeDeletes"))
        val skipSecretsCb = JBCheckBox(HelixBundle.message("settings.yankHistory.skipSecrets"))
        val persistToDiskCb = JBCheckBox(HelixBundle.message("settings.yankHistory.persistToDisk"))
        val pasteCycleCb = JBCheckBox(HelixBundle.message("settings.yankHistory.pasteCycleEnabled"))
        val selectAfterPasteCb = JBCheckBox(HelixBundle.message("settings.yankHistory.selectAfterPaste"))
        yankHistoryIncludeDeletesCheckBox = includeDeletesCb
        yankHistorySkipSecretsCheckBox = skipSecretsCb
        yankHistoryPersistToDiskCheckBox = persistToDiskCb
        pasteCycleEnabledCheckBox = pasteCycleCb
        selectAfterPasteCheckBox = selectAfterPasteCb

        val statusLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont()
            foreground = UIUtil.getContextHelpForeground()
        }
        val clearButton = JButton(HelixBundle.message("settings.yankHistory.clearBtn")).apply {
            addActionListener {
                HelixYankHistoryService.instanceOrNull()?.clear()
                updateYankHistoryStatus(cleared = true)
            }
        }
        clearYankHistoryButton = clearButton
        yankHistoryStatusLabel = statusLabel

        val clearPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            isOpaque = false
            add(clearButton)
            add(Box.createHorizontalStrut(JBUI.scale(8)))
            add(statusLabel)
        }

        val controlsPanel = JPanel(GridBagLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyLeft(12)
            val gbc = GridBagConstraints().apply {
                gridx = 0
                gridy = 0
                anchor = GridBagConstraints.WEST
                fill = GridBagConstraints.NONE
                weightx = 1.0
                insets = JBUI.insets(4, 0)
            }
            add(spinnerPanel, gbc)
            gbc.gridy = 1
            gbc.insets = JBUI.insets(2, 0)
            add(includeDeletesCb, gbc)
            gbc.gridy = 2
            add(skipSecretsCb, gbc)
            gbc.gridy = 3
            add(persistToDiskCb, gbc)
            gbc.gridy = 4
            add(pasteCycleCb, gbc)
            gbc.gridy = 5
            add(selectAfterPasteCb, gbc)
            gbc.gridy = 6
            gbc.insets = JBUI.insets(6, 0, 2, 0)
            add(clearPanel, gbc)
        }

        val helpLabel = JBLabel(HelixBundle.message("settings.yankHistory.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(8, 12, 0, 0)

        val inner = JPanel(BorderLayout(0, 6))
        inner.border = JBUI.Borders.emptyLeft(8)
        inner.add(controlsPanel, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun createVimCompatGroup(): JPanel {
        val group = JPanel(BorderLayout(0, 10))
        group.add(TitledSeparator(HelixBundle.message("settings.vimCompat.title")), BorderLayout.NORTH)

        val checkBox = JBCheckBox(HelixBundle.message("settings.vimCompat.enable"))
        vimCompatCommandsCheckBox = checkBox

        val helpLabel = JBLabel(HelixBundle.message("settings.vimCompat.help"))
        helpLabel.font = JBUI.Fonts.smallFont()
        helpLabel.foreground = UIUtil.getContextHelpForeground()
        helpLabel.border = JBUI.Borders.empty(6, 22, 0, 0)

        val inner = JPanel(BorderLayout(0, 4))
        inner.border = JBUI.Borders.emptyLeft(12)
        inner.add(checkBox, BorderLayout.NORTH)
        inner.add(helpLabel, BorderLayout.CENTER)

        group.add(inner, BorderLayout.CENTER)
        return group
    }

    private fun getSelectedScratchSplitMode(): HelixScratchSplitMode = if (scratchBufferRadio?.isSelected == true) {
        HelixScratchSplitMode.EMPTY_BUFFER
    } else {
        HelixScratchSplitMode.INTERACTIVE
    }

    private fun getSelectedSearchUiMode(): HelixSearchUiMode = if (stockHelixRadio?.isSelected == true) {
        HelixSearchUiMode.STOCK_HELIX
    } else {
        HelixSearchUiMode.POPUP
    }

    private fun getSelectedLineNavigationMode(): HelixLineNavigationMode = if (vimLineNavRadio?.isSelected == true) {
        HelixLineNavigationMode.VIM_STANDARD
    } else {
        HelixLineNavigationMode.HELIX_STANDARD
    }

    private fun getSelectedEscapeMode(): HelixEscapeMode = when {
        progressiveEscapeRadio?.isSelected == true -> HelixEscapeMode.PROGRESSIVE
        collapseAllEscapeRadio?.isSelected == true -> HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY
        else -> HelixEscapeMode.HELIX_STANDARD
    }

    private fun getSelectedMacroRecordingMode(): HelixMacroRecordingMode =
        if (ideActionMacroRadio?.isSelected == true) {
            HelixMacroRecordingMode.IDE_ACTION_MACRO
        } else {
            HelixMacroRecordingMode.HELIX_NATIVE
        }

    private fun getSelectedBufferPickerMode(): HelixBufferPickerMode =
        if (ideRecentFilesPickerRadio?.isSelected == true) {
            HelixBufferPickerMode.IDE_RECENT_FILES
        } else {
            HelixBufferPickerMode.HELIX_NATIVE
        }

    private fun getSelectedDiagnosticsPickerMode(): HelixDiagnosticsPickerMode =
        if (ideErrorDescriptionPickerRadio?.isSelected == true) {
            HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
        } else {
            HelixDiagnosticsPickerMode.HELIX_NATIVE
        }

    private fun getSelectedGlobalSearchPickerMode(): HelixGlobalSearchPickerMode =
        if (ideFindInPathPickerRadio?.isSelected == true) {
            HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
        } else {
            HelixGlobalSearchPickerMode.HELIX_NATIVE
        }

    fun isModified(settings: HelixSettings = HelixSettings.instance): Boolean {
        val lineNavModified = getSelectedLineNavigationMode() != settings.lineNavigationMode
        val escapeModeModified = !HelixEffectiveSettings.isOverridden("escape-mode") &&
            getSelectedEscapeMode() != settings.escapeMode
        val macroModeModified = getSelectedMacroRecordingMode() != settings.macroRecordingMode
        val pickerModesModified = getSelectedBufferPickerMode() != settings.bufferPickerMode ||
            getSelectedDiagnosticsPickerMode() != settings.diagnosticsPickerMode ||
            getSelectedGlobalSearchPickerMode() != settings.globalSearchPickerMode
        val searchModified = isSearchModified(settings)
        val scratchOrJumpModified = getSelectedScratchSplitMode() != settings.scratchSplitMode ||
            jumpListSpinner?.number != settings.jumpListMaxEntries
        val yankHistoryModified = isYankHistoryModified(settings)
        val vimCompatModified = vimCompatCommandsCheckBox?.isSelected != settings.vimCompatCommands
        return listOf(
            lineNavModified,
            escapeModeModified,
            macroModeModified,
            pickerModesModified,
            searchModified,
            scratchOrJumpModified,
            yankHistoryModified,
            vimCompatModified,
        ).any { it }
    }

    private fun isYankHistoryModified(settings: HelixSettings): Boolean = listOf(
        yankHistorySpinner?.number != settings.yankHistoryMaxEntries,
        yankHistoryIncludeDeletesCheckBox?.isSelected != settings.yankHistoryIncludeDeletes,
        yankHistorySkipSecretsCheckBox?.isSelected != settings.yankHistorySkipSecrets,
        yankHistoryPersistToDiskCheckBox?.isSelected != settings.yankHistoryPersistToDisk,
        pasteCycleEnabledCheckBox?.isSelected != settings.pasteCycleEnabled,
        selectAfterPasteCheckBox?.isSelected != settings.selectAfterPaste,
    ).any { it }

    private fun isSearchModified(settings: HelixSettings): Boolean {
        val smartCaseChanged = !HelixEffectiveSettings.isOverridden("search.smart-case") &&
            searchSmartCaseCheckBox?.isSelected != settings.searchSmartCase
        val wrapChanged = !HelixEffectiveSettings.isOverridden("search.wrap-around") &&
            searchWrapAroundCheckBox?.isSelected != settings.searchWrapAround
        return getSelectedSearchUiMode() != settings.searchUiMode ||
            promptHistorySpinner?.number != settings.promptHistoryMaxEntries ||
            smartCaseChanged ||
            wrapChanged
    }

    fun apply(settings: HelixSettings = HelixSettings.instance) {
        settings.lineNavigationMode = getSelectedLineNavigationMode()
        if (!HelixEffectiveSettings.isOverridden("escape-mode")) {
            settings.escapeMode = getSelectedEscapeMode()
        }
        settings.macroRecordingMode = getSelectedMacroRecordingMode()
        settings.bufferPickerMode = getSelectedBufferPickerMode()
        settings.diagnosticsPickerMode = getSelectedDiagnosticsPickerMode()
        settings.globalSearchPickerMode = getSelectedGlobalSearchPickerMode()
        settings.searchUiMode = getSelectedSearchUiMode()
        promptHistorySpinner?.let {
            settings.promptHistoryMaxEntries = it.number
            HelixPromptHistory.trimToCapacity()
        }
        if (!HelixEffectiveSettings.isOverridden("search.smart-case")) {
            searchSmartCaseCheckBox?.let { settings.searchSmartCase = it.isSelected }
        }
        if (!HelixEffectiveSettings.isOverridden("search.wrap-around")) {
            searchWrapAroundCheckBox?.let { settings.searchWrapAround = it.isSelected }
        }
        settings.scratchSplitMode = getSelectedScratchSplitMode()
        jumpListSpinner?.let { settings.jumpListMaxEntries = it.number }
        yankHistorySpinner?.let { settings.yankHistoryMaxEntries = it.number }
        yankHistoryIncludeDeletesCheckBox?.let { settings.yankHistoryIncludeDeletes = it.isSelected }
        yankHistorySkipSecretsCheckBox?.let { settings.yankHistorySkipSecrets = it.isSelected }
        yankHistoryPersistToDiskCheckBox?.let { settings.yankHistoryPersistToDisk = it.isSelected }
        pasteCycleEnabledCheckBox?.let { settings.pasteCycleEnabled = it.isSelected }
        selectAfterPasteCheckBox?.let { settings.selectAfterPaste = it.isSelected }
        vimCompatCommandsCheckBox?.let { settings.vimCompatCommands = it.isSelected }
        HelixYankHistoryService.instanceOrNull()?.apply {
            if (settings.yankHistorySkipSecrets) {
                purgeSkippedEntries()
            }
            trimToCapacity()
        }
        updateYankHistoryStatus()

        ProjectManager.getInstance().openProjects.forEach { project ->
            project.getService(HelixJumpListService::class.java)?.trimToCapacity()
        }
    }

    fun reset(settings: HelixSettings = HelixSettings.instance) {
        stockLineNavRadio?.isSelected = (settings.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD)
        vimLineNavRadio?.isSelected = (settings.lineNavigationMode == HelixLineNavigationMode.VIM_STANDARD)

        val escapeOverridden = escapeModeNotice?.update() == true
        val effectiveEscapeMode = HelixEffectiveSettings.escapeMode
        helixEscapeRadio?.isEnabled = !escapeOverridden
        progressiveEscapeRadio?.isEnabled = !escapeOverridden
        collapseAllEscapeRadio?.isEnabled = !escapeOverridden
        helixEscapeRadio?.isSelected = (effectiveEscapeMode == HelixEscapeMode.HELIX_STANDARD)
        progressiveEscapeRadio?.isSelected = (effectiveEscapeMode == HelixEscapeMode.PROGRESSIVE)
        collapseAllEscapeRadio?.isSelected = (effectiveEscapeMode == HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY)

        helixNativeMacroRadio?.isSelected = (settings.macroRecordingMode == HelixMacroRecordingMode.HELIX_NATIVE)
        ideActionMacroRadio?.isSelected = (settings.macroRecordingMode == HelixMacroRecordingMode.IDE_ACTION_MACRO)

        helixBufferPickerRadio?.isSelected = (settings.bufferPickerMode == HelixBufferPickerMode.HELIX_NATIVE)
        ideRecentFilesPickerRadio?.isSelected = (settings.bufferPickerMode == HelixBufferPickerMode.IDE_RECENT_FILES)

        helixDiagnosticsPickerRadio?.isSelected =
            (settings.diagnosticsPickerMode == HelixDiagnosticsPickerMode.HELIX_NATIVE)
        ideErrorDescriptionPickerRadio?.isSelected =
            (settings.diagnosticsPickerMode == HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION)

        helixGlobalSearchPickerRadio?.isSelected =
            (settings.globalSearchPickerMode == HelixGlobalSearchPickerMode.HELIX_NATIVE)
        ideFindInPathPickerRadio?.isSelected =
            (settings.globalSearchPickerMode == HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH)

        stockHelixRadio?.isSelected = (settings.searchUiMode == HelixSearchUiMode.STOCK_HELIX)
        popupRadio?.isSelected = (settings.searchUiMode == HelixSearchUiMode.POPUP)
        promptHistorySpinner?.value = settings.promptHistoryMaxEntries

        val scOverridden = searchSmartCaseNotice?.update() == true
        searchSmartCaseCheckBox?.isEnabled = !scOverridden
        searchSmartCaseCheckBox?.isSelected = HelixEffectiveSettings.searchSmartCase

        val waOverridden = searchWrapAroundNotice?.update() == true
        searchWrapAroundCheckBox?.isEnabled = !waOverridden
        searchWrapAroundCheckBox?.isSelected = HelixEffectiveSettings.searchWrapAround

        scratchInteractiveRadio?.isSelected = (settings.scratchSplitMode == HelixScratchSplitMode.INTERACTIVE)
        scratchBufferRadio?.isSelected = (settings.scratchSplitMode == HelixScratchSplitMode.EMPTY_BUFFER)
        jumpListSpinner?.value = settings.jumpListMaxEntries
        yankHistorySpinner?.value = settings.yankHistoryMaxEntries
        yankHistoryIncludeDeletesCheckBox?.isSelected = settings.yankHistoryIncludeDeletes
        yankHistorySkipSecretsCheckBox?.isSelected = settings.yankHistorySkipSecrets
        yankHistoryPersistToDiskCheckBox?.isSelected = settings.yankHistoryPersistToDisk
        pasteCycleEnabledCheckBox?.isSelected = settings.pasteCycleEnabled
        selectAfterPasteCheckBox?.isSelected = settings.selectAfterPaste
        vimCompatCommandsCheckBox?.isSelected = settings.vimCompatCommands
        updateYankHistoryStatus()
    }

    private fun updateYankHistoryStatus(cleared: Boolean = false) {
        val count = HelixYankHistoryService.instanceOrNull()?.size() ?: 0
        clearYankHistoryButton?.isEnabled = count > 0
        yankHistoryStatusLabel?.text = if (cleared && count == 0) {
            HelixBundle.message("settings.yankHistory.clearedStatus")
        } else {
            HelixBundle.message("settings.yankHistory.countStatus", count)
        }
    }

    fun disposeUIResources() {
        stockLineNavRadio = null
        vimLineNavRadio = null
        helixEscapeRadio = null
        progressiveEscapeRadio = null
        collapseAllEscapeRadio = null
        escapeModeNotice = null
        helixNativeMacroRadio = null
        ideActionMacroRadio = null
        helixBufferPickerRadio = null
        ideRecentFilesPickerRadio = null
        helixDiagnosticsPickerRadio = null
        ideErrorDescriptionPickerRadio = null
        helixGlobalSearchPickerRadio = null
        ideFindInPathPickerRadio = null
        stockHelixRadio = null
        popupRadio = null
        promptHistorySpinner = null
        searchSmartCaseCheckBox = null
        searchWrapAroundCheckBox = null
        searchSmartCaseNotice = null
        searchWrapAroundNotice = null
        scratchInteractiveRadio = null
        scratchBufferRadio = null
        jumpListSpinner = null
        yankHistorySpinner = null
        yankHistoryIncludeDeletesCheckBox = null
        yankHistorySkipSecretsCheckBox = null
        yankHistoryPersistToDiskCheckBox = null
        pasteCycleEnabledCheckBox = null
        selectAfterPasteCheckBox = null
        clearYankHistoryButton = null
        yankHistoryStatusLabel = null
        vimCompatCommandsCheckBox = null
        HelixEffectiveSettings.removeChangeListener(overridesChangeListener)
    }
}
