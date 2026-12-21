// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import com.intellij.ide.KeyboardAwareFocusOwner
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixRegexSubstitutionEngine
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.ui.HelixListUI
import jp.titze.intellij.helix.ui.HelixPopupList
import jp.titze.intellij.helix.ui.HelixPromptRegisterHelper
import jp.titze.intellij.helix.ui.HelixRegexPreviewHighlighter
import jp.titze.intellij.helix.ui.HelixTheme
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

object HelixCommandPopup {

    val COMMANDS get() = HelixCommands.COMMANDS

    private const val POPUP_WIDTH = 520
    private const val VISIBLE_ROWS = 10

    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val DIVIDER_COLOR get() = HelixTheme.DIVIDER_COLOR
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR
    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG
    private val ITEM_TEXT_COLOR get() = HelixTheme.ITEM_TEXT_COLOR
    private val ITEM_DESC_COLOR get() = HelixTheme.ITEM_DESC_COLOR
    private val HOVER_BG get() = HelixTheme.HOVER_BG
    private val INPUT_BG get() = HelixTheme.INPUT_BG

    private class RoundedCardPanel(layout: java.awt.LayoutManager, private val targetWidth: Int = POPUP_WIDTH) :
        JPanel(layout) {
        init {
            isOpaque = false
        }

        override fun getPreferredSize(): Dimension {
            val d = super.getPreferredSize()
            return Dimension(JBUI.scale(targetWidth), d.height)
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = CARD_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(12), JBUI.scale(12))
            g2.color = CARD_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(12), JBUI.scale(12))
            g2.dispose()
        }
    }

    private class InputBoxPanel(layout: java.awt.LayoutManager) : JPanel(layout) {
        init {
            isOpaque = false
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = INPUT_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(6), JBUI.scale(6))
            g2.dispose()
        }
    }

    private class KeycapBadge(initialText: String = "") : JPanel(BorderLayout()) {
        private val label = JBLabel(initialText).apply {
            font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            foreground = KEYCAP_FG
            border = JBUI.Borders.empty(2, 6)
        }

        init {
            isOpaque = false
            add(label, BorderLayout.CENTER)
        }

        fun setText(text: String) {
            label.text = text
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = KEYCAP_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(4), JBUI.scale(4))
            g2.color = KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(4), JBUI.scale(4))
            g2.dispose()
        }
    }

    fun show(editor: Editor) {
        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) return
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor) }
            return
        }

        val mainPanel = RoundedCardPanel(BorderLayout())

        val northPanel = JPanel(BorderLayout())
        northPanel.isOpaque = false

        val headerPanel = JPanel(BorderLayout(JBUI.scale(12), 0))
        headerPanel.isOpaque = false
        headerPanel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, DIVIDER_COLOR),
            JBUI.Borders.empty(12, 14, 10, 14),
        )

        val titleLabel = JBLabel(HelixBundle.message("popup.command.title"))
        titleLabel.font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(11.5f).toFloat())
        titleLabel.foreground = TITLE_COLOR
        headerPanel.add(titleLabel, BorderLayout.WEST)

        val cancelLabel = JBLabel(HelixBundle.message("popup.hint.escToCancel"))
        cancelLabel.font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(9.5f).toFloat())
        cancelLabel.foreground = CANCEL_COLOR
        headerPanel.add(cancelLabel, BorderLayout.EAST)
        northPanel.add(headerPanel, BorderLayout.NORTH)

        val inputContainer = JPanel(BorderLayout())
        inputContainer.isOpaque = false
        inputContainer.border = JBUI.Borders.empty(8, 12, 6, 12)

        val inputPanel = InputBoxPanel(BorderLayout(JBUI.scale(8), 0))
        inputPanel.border = JBUI.Borders.empty(4, 6)

        val promptBadge = KeycapBadge(":")
        inputPanel.add(promptBadge, BorderLayout.WEST)

        val registerHelper = HelixPromptRegisterHelper()
        val textField = createCommandInputField(registerHelper)
        inputPanel.add(textField, BorderLayout.CENTER)
        val statusLabel = createCommandStatusLabel()
        inputPanel.add(statusLabel, BorderLayout.EAST)
        inputContainer.add(inputPanel, BorderLayout.CENTER)
        northPanel.add(inputContainer, BorderLayout.CENTER)

        mainPanel.add(northPanel, BorderLayout.NORTH)

        val listModel = CollectionListModel(COMMANDS)
        val list = createCommandList(listModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val scrollPane = HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 12),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
            verticalPad = 0,
            horizontalPad = 6,
        )
        mainPanel.add(scrollPane, BorderLayout.CENTER)

        val footerPanel = JPanel(BorderLayout())
        footerPanel.isOpaque = false
        footerPanel.border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, DIVIDER_COLOR),
            JBUI.Borders.empty(8, 14, 10, 14),
        )
        val footerLabel = JBLabel(HelixBundle.message("popup.command.footer"))
        footerLabel.font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(9.5f).toFloat())
        footerLabel.foreground = CANCEL_COLOR
        footerPanel.add(footerLabel, BorderLayout.WEST)
        mainPanel.add(footerPanel, BorderLayout.SOUTH)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(mainPanel, textField)
            .setRequestFocus(true)
            .setFocusable(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(false)
            .setShowBorder(false)
            .setShowShadow(true)
            .createPopup()

        popup.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                if (!editor.isDisposed) {
                    HelixRegexPreviewHighlighter.clear(editor)
                }
            }
        })

        var lastQuery: String? = null

        fun updateSubstitutionPreview(query: String) {
            if (!HelixSettings.instance.vimCompatCommands ||
                !HelixRegexSubstitutionEngine.isSubstitutionPrefix(query)
            ) {
                HelixRegexPreviewHighlighter.clear(editor)
                statusLabel.text = ""
                return
            }
            val sub = HelixRegexSubstitutionEngine.parse(query, allowIncomplete = true)
            if (sub == null) {
                HelixRegexPreviewHighlighter.clear(editor)
                statusLabel.text = ""
                return
            }
            val preview = HelixRegexSubstitutionEngine.computePreview(editor, sub)
            HelixRegexPreviewHighlighter.update(editor, preview)
            statusLabel.text = if (preview.isValidRegex) "${preview.matchCount} match(es)" else "invalid regex"
        }

        fun updateFilter() {
            val query = textField.text.trim().removePrefix(":")
            if (query == lastQuery) return
            lastQuery = query
            listModel.replaceAll(HelixCommands.filterCommands(query))
            if (!listModel.isEmpty) {
                list.selectedIndex = 0
            }
            updateSubstitutionPreview(query)
        }

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = updateFilter()
            override fun removeUpdate(e: DocumentEvent?) = updateFilter()
            override fun changedUpdate(e: DocumentEvent?) = updateFilter()
        })

        fun shouldExecuteDirectly(query: String): Boolean = query.contains(' ') ||
            query.startsWith('!') ||
            (HelixSettings.instance.vimCompatCommands && HelixRegexSubstitutionEngine.isSubstitutionPrefix(query))

        fun runChosenCommand() {
            val query = textField.text.trim().removePrefix(":")
            val selected = list.selectedValue
            popup.cancel()
            val task = Runnable {
                HelixReadAction.runWriteIntent {
                    if (editor.isDisposed) return@runWriteIntent
                    if (!shouldExecuteDirectly(query) && selected != null && selected.matches(query)) {
                        selected.action(editor)
                    } else if (query.isNotEmpty()) {
                        executeCommand(query, editor)
                    }
                }
            }
            val app = ApplicationManager.getApplication()
            if (app != null) {
                app.invokeLater(task, ModalityState.nonModal())
            } else {
                task.run()
            }
        }

        registerHelper.attach(textField, statusLabel, { editor }) {
            statusLabel.text = ""
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.isConsumed) return
                when (e.keyCode) {
                    KeyEvent.VK_ENTER -> {
                        runChosenCommand()
                        e.consume()
                    }

                    KeyEvent.VK_ESCAPE -> {
                        popup.cancel()
                        e.consume()
                    }

                    KeyEvent.VK_DOWN -> {
                        if (listModel.size > 0) {
                            val next = (list.selectedIndex + 1).coerceAtMost(listModel.size - 1)
                            list.selectedIndex = next
                            list.ensureIndexIsVisible(next)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_UP -> {
                        if (listModel.size > 0) {
                            val prev = (list.selectedIndex - 1).coerceAtLeast(0)
                            list.selectedIndex = prev
                            list.ensureIndexIsVisible(prev)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_PAGE_DOWN -> {
                        if (listModel.size > 0) {
                            val next = (list.selectedIndex + 6).coerceAtMost(listModel.size - 1)
                            list.selectedIndex = next
                            list.ensureIndexIsVisible(next)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_PAGE_UP -> {
                        if (listModel.size > 0) {
                            val prev = (list.selectedIndex - 6).coerceAtLeast(0)
                            list.selectedIndex = prev
                            list.ensureIndexIsVisible(prev)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_HOME -> {
                        if (listModel.size > 0) {
                            list.selectedIndex = 0
                            list.ensureIndexIsVisible(0)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_END -> {
                        if (listModel.size > 0) {
                            val last = listModel.size - 1
                            list.selectedIndex = last
                            list.ensureIndexIsVisible(last)
                        }
                        e.consume()
                    }

                    KeyEvent.VK_TAB -> {
                        val completed = completeSelectedCommand(textField.text, list.selectedValue)
                        if (completed != null) {
                            textField.text = completed
                            textField.caretPosition = completed.length
                        }
                        e.consume()
                    }

                    KeyEvent.VK_N -> {
                        if (e.isControlDown && listModel.size > 0) {
                            val next = (list.selectedIndex + 1).coerceAtMost(listModel.size - 1)
                            list.selectedIndex = next
                            list.ensureIndexIsVisible(next)
                            e.consume()
                        }
                    }

                    KeyEvent.VK_P -> {
                        if (e.isControlDown && listModel.size > 0) {
                            val prev = (list.selectedIndex - 1).coerceAtLeast(0)
                            list.selectedIndex = prev
                            list.ensureIndexIsVisible(prev)
                            e.consume()
                        }
                    }

                    KeyEvent.VK_D -> {
                        if (e.isControlDown && listModel.size > 0) {
                            val next = (list.selectedIndex + 6).coerceAtMost(listModel.size - 1)
                            list.selectedIndex = next
                            list.ensureIndexIsVisible(next)
                            e.consume()
                        }
                    }

                    KeyEvent.VK_U -> {
                        if (e.isControlDown && listModel.size > 0) {
                            val prev = (list.selectedIndex - 6).coerceAtLeast(0)
                            list.selectedIndex = prev
                            list.ensureIndexIsVisible(prev)
                            e.consume()
                        }
                    }
                }
            }
        })

        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                val selected = list.selectedValue ?: return
                if (e.clickCount >= 1) {
                    popup.cancel()
                    val task = Runnable {
                        HelixReadAction.runWriteIntent {
                            if (!editor.isDisposed) {
                                selected.action(editor)
                            }
                        }
                    }
                    val app = ApplicationManager.getApplication()
                    if (app != null) {
                        app.invokeLater(task, ModalityState.nonModal())
                    } else {
                        task.run()
                    }
                }
            }
        })

        val project = editor.project
        if (project != null) {
            popup.showCenteredInCurrentWindow(project)
        } else {
            popup.showInBestPositionFor(editor)
        }
    }

    internal fun createCommandInputField(registerHelper: HelixPromptRegisterHelper? = null): JBTextField =
        object : JBTextField(), KeyboardAwareFocusOwner {
            override fun skipKeyEventDispatcher(event: KeyEvent): Boolean =
                registerHelper?.shouldSkipIdeKeyDispatcher(event) == true
        }.apply {
            focusTraversalKeysEnabled = false
            isOpaque = false
            border = JBUI.Borders.empty(0, 4)
            font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(13f))
            foreground = ITEM_TEXT_COLOR
            caretColor = TITLE_COLOR
            emptyText.text = HelixBundle.message("popup.command.placeholder")
        }

    internal fun createCommandStatusLabel(): JBLabel = JBLabel().apply {
        font = Font(Font.SANS_SERIF, Font.PLAIN, JBUI.scaleFontSize(11f))
        foreground = HelixTheme.HINT_FG
        border = JBUI.Borders.empty(0, 6, 0, 2)
    }

    internal fun completeSelectedCommand(currentText: String, selected: HelixCommandItem?): String? {
        if (selected == null) return null
        val normalized = currentText.removePrefix(":").trimStart()
        if (normalized.contains(' ')) return null
        return "${selected.name} "
    }

    internal fun createCommandList(listModel: CollectionListModel<HelixCommandItem>): JBList<HelixCommandItem> {
        val list = HelixPopupList(listModel)
        if (listModel.size > 0) {
            list.selectedIndex = 0
        }
        list.cellRenderer = createCellRenderer()
        return list
    }

    private fun createCellRenderer(): ListCellRenderer<HelixCommandItem> = object : ListCellRenderer<HelixCommandItem> {
        private val cellPanel = object : JPanel(BorderLayout(JBUI.scale(10), 0)) {
            var isSelectedRow = false

            init {
                isOpaque = false
                border = JBUI.Borders.empty(4, 8, 4, 14)
            }

            override fun paintComponent(g: Graphics) {
                if (isSelectedRow) {
                    val g2 = g.create() as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.color = HOVER_BG
                    g2.fillRoundRect(0, 0, width, height, JBUI.scale(6), JBUI.scale(6))
                    g2.dispose()
                }
                super.paintComponent(g)
            }
        }

        private val badge = KeycapBadge()
        private val textPanel = JPanel(BorderLayout(JBUI.scale(6), 0)).apply { isOpaque = false }
        private val descLabel = JBLabel().apply {
            font = JBUI.Fonts.label().deriveFont(Font.PLAIN, JBUI.scaleFontSize(12.5f).toFloat())
            foreground = ITEM_TEXT_COLOR
            minimumSize = Dimension(0, 0)
        }
        private val aliasLabel = JBLabel().apply {
            font = JBUI.Fonts.smallFont()
            foreground = ITEM_DESC_COLOR
        }

        init {
            cellPanel.add(badge, BorderLayout.WEST)
            textPanel.add(descLabel, BorderLayout.CENTER)
            textPanel.add(aliasLabel, BorderLayout.EAST)
            cellPanel.add(textPanel, BorderLayout.CENTER)
        }

        override fun getListCellRendererComponent(
            list: JList<out HelixCommandItem>?,
            value: HelixCommandItem?,
            index: Int,
            isSelected: Boolean,
            cellHasFocus: Boolean,
        ): Component {
            cellPanel.isSelectedRow = isSelected
            val cmdName = value?.name ?: "w"
            badge.setText(":$cmdName")

            descLabel.text = value?.description ?: " "
            aliasLabel.text = if (value != null && value.aliases.isNotEmpty()) {
                HelixBundle.message("popup.command.aliasPrefix", value.aliases.joinToString(", :"))
            } else {
                ""
            }
            cellPanel.toolTipText = value?.let { "${it.displayCommand} — ${it.description}" }
            cellPanel.accessibleContext.accessibleName =
                value?.let { "${it.displayCommand}: ${it.description}" } ?: ""
            return cellPanel
        }
    }

    fun executeCommand(cmd: String, editor: Editor) = HelixCommands.execute(cmd, editor)
}
