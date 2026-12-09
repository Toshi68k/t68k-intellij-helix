// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.ide.CopyPasteManager
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.macro.HelixMacroItem
import jp.titze.intellij.helix.macro.HelixMacroManager
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.datatransfer.StringSelection
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

object HelixMacrosPopup {

    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR

    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG

    private val ITEM_TEXT_COLOR get() = HelixTheme.ITEM_TEXT_COLOR
    private val ITEM_PATH_COLOR get() = HelixTheme.ITEM_PATH_COLOR
    private val ITEM_SNIPPET_COLOR get() = HelixTheme.ITEM_SNIPPET_COLOR
    private val HOVER_BG get() = HelixTheme.HOVER_BG
    private val INPUT_BG get() = HelixTheme.INPUT_BG

    private const val POPUP_WIDTH = 560
    private const val VISIBLE_ROWS = 7
    private const val PREVIEW_MAX_CHARS = 64
    private const val PAGE_STEP = 6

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
        val project = editor.project ?: return
        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) return
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor) }
            return
        }

        val allItems = HelixMacroManager.getAllMacros()
        val mainPanel = RoundedCardPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)
        }

        val textField = createSearchField()
        val northPanel = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false
            add(createHeaderPanel(allItems.size), BorderLayout.NORTH)
            add(createInputContainer(textField), BorderLayout.CENTER)
        }
        mainPanel.add(northPanel, BorderLayout.NORTH)

        val listModel = CollectionListModel(allItems)
        val list = createMacroList(listModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val scrollPane = HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 28),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )
        mainPanel.add(scrollPane, BorderLayout.CENTER)

        val feedbackLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont()
            foreground = TITLE_COLOR
        }
        val copyButton = JButton(HelixBundle.message("popup.macros.copyToml")).apply {
            isFocusable = false
            isEnabled = allItems.isNotEmpty()
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        }
        val footerPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
            isOpaque = false
            border = JBUI.Borders.empty(6, 6, 0, 6)
            add(feedbackLabel, BorderLayout.WEST)
            add(copyButton, BorderLayout.EAST)
        }
        mainPanel.add(footerPanel, BorderLayout.SOUTH)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(mainPanel, textField)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(false)
            .setResizable(false)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .createPopup()

        setupListeners(textField, list, listModel, allItems, copyButton, feedbackLabel, popup, editor)
        popup.showCenteredInCurrentWindow(project)
    }

    private fun createHeaderPanel(count: Int): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        val title = JBLabel(HelixBundle.message("popup.macros.title", count)).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
            foreground = TITLE_COLOR
        }
        val hint = JBLabel(HelixBundle.message("popup.macros.hint")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(title, BorderLayout.WEST)
        add(hint, BorderLayout.EAST)
    }

    private fun createSearchField(): JBTextField = JBTextField().apply {
        border = BorderFactory.createEmptyBorder()
        isOpaque = false
        background = HelixTheme.TRANSPARENT
        foreground = ITEM_TEXT_COLOR
        caretColor = ITEM_TEXT_COLOR
        emptyText.text = HelixBundle.message("popup.macros.placeholder")
    }

    private fun createInputContainer(textField: JBTextField): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        val inputPanel = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(2, 6)
            add(textField, BorderLayout.CENTER)
        }
        add(inputPanel, BorderLayout.CENTER)
    }

    internal fun createMacroList(listModel: CollectionListModel<HelixMacroItem>): JBList<HelixMacroItem> {
        val list = HelixPopupList(listModel)
        if (listModel.size > 0) {
            list.selectedIndex = 0
        }
        list.cellRenderer = createCellRenderer()
        return list
    }

    private fun createCellRenderer(): ListCellRenderer<HelixMacroItem> = object : ListCellRenderer<HelixMacroItem> {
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
        private val textContainer = JPanel(BorderLayout(0, JBUI.scale(2))).apply {
            isOpaque = false
        }

        private val topRow = JPanel(BorderLayout(JBUI.scale(8), 0)).apply { isOpaque = false }
        private val nameLabel = JBLabel().apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD)
            foreground = ITEM_TEXT_COLOR
            minimumSize = Dimension(0, 0)
        }
        private val tagLabel = JBLabel().apply {
            font = JBUI.Fonts.smallFont()
            foreground = ITEM_PATH_COLOR
        }

        private val bottomRow = JPanel(BorderLayout()).apply { isOpaque = false }
        private val snippetLabel = JBLabel().apply {
            font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
            foreground = ITEM_SNIPPET_COLOR
            minimumSize = Dimension(0, 0)
        }

        init {
            topRow.add(nameLabel, BorderLayout.CENTER)
            topRow.add(tagLabel, BorderLayout.EAST)
            bottomRow.add(snippetLabel, BorderLayout.CENTER)

            textContainer.add(topRow, BorderLayout.NORTH)
            textContainer.add(bottomRow, BorderLayout.CENTER)

            cellPanel.add(badge, BorderLayout.WEST)
            cellPanel.add(textContainer, BorderLayout.CENTER)
        }

        override fun getListCellRendererComponent(
            list: JList<out HelixMacroItem>?,
            value: HelixMacroItem?,
            index: Int,
            isSelected: Boolean,
            cellHasFocus: Boolean,
        ): Component {
            cellPanel.isSelectedRow = isSelected
            if (value != null) {
                badge.setText(value.badgeText)
                nameLabel.text = value.name
                tagLabel.text = if (value.isHelixMacro) {
                    "${value.actionCount} steps [Helix]"
                } else {
                    "${value.actionCount} actions"
                }
                val preview = value.previewText
                snippetLabel.text = if (preview.length > PREVIEW_MAX_CHARS) {
                    preview.take(PREVIEW_MAX_CHARS) + "..."
                } else {
                    preview
                }
                cellPanel.toolTipText = value.previewText
            } else {
                badge.setText("a")
                nameLabel.text = " "
                tagLabel.text = " "
                snippetLabel.text = " "
                cellPanel.toolTipText = null
            }
            return cellPanel
        }
    }

    @Suppress("LongParameterList")
    private fun setupListeners(
        textField: JBTextField,
        list: JBList<HelixMacroItem>,
        listModel: CollectionListModel<HelixMacroItem>,
        allItems: List<HelixMacroItem>,
        copyButton: JButton,
        feedbackLabel: JBLabel,
        popup: JBPopup,
        editor: Editor,
    ) {
        var lastQuery: String? = null
        val filterAction = {
            val q = textField.text.trim()
            if (q != lastQuery) {
                lastQuery = q
                val qLower = q.lowercase()
                val filtered = if (qLower.isEmpty()) allItems else allItems.filter { it.matchesNormalized(qLower) }
                listModel.replaceAll(filtered)
                if (listModel.size > 0) list.selectedIndex = 0
                copyButton.isEnabled = listModel.size > 0
            }
        }

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = filterAction()
            override fun removeUpdate(e: DocumentEvent?) = filterAction()
            override fun changedUpdate(e: DocumentEvent?) = filterAction()
        })

        val selectCurrent = {
            val selected = list.selectedValue
            popup.cancel()
            if (selected != null) {
                HelixReadAction.runWriteIntent {
                    HelixMacroManager.playMacro(selected, count = 1, editor = editor)
                }
            }
        }

        val openEditMacros = {
            popup.cancel()
            HelixReadAction.runWriteIntent {
                HelixActionDelegate.executeAction("EditMacros", editor)
            }
            Unit
        }

        val copySelectedAsToml = {
            val selected = list.selectedValue
            if (selected != null) {
                val snippet = selected.toTomlBindingSnippet()
                CopyPasteManager.getInstance().setContents(StringSelection(snippet))
                feedbackLabel.text = HelixBundle.message("popup.macros.copied")
            }
        }

        copyButton.addActionListener { copySelectedAsToml() }
        list.addListSelectionListener {
            copyButton.isEnabled = list.selectedValue != null
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                handleKeyNavigation(e, list, listModel, popup, selectCurrent, openEditMacros, copySelectedAsToml)
            }
        })

        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) selectCurrent()
            }
        })
    }

    @Suppress("LongParameterList")
    private fun handleKeyNavigation(
        e: KeyEvent,
        list: JBList<HelixMacroItem>,
        listModel: CollectionListModel<HelixMacroItem>,
        popup: JBPopup,
        selectCurrent: () -> Unit,
        openEditMacros: () -> Unit,
        copySelectedAsToml: () -> Unit,
    ) {
        if ((e.isAltDown || e.isControlDown) && e.keyCode == KeyEvent.VK_E) {
            openEditMacros()
            e.consume()
            return
        }
        if (isCopyTomlShortcut(e)) {
            copySelectedAsToml()
            e.consume()
            return
        }

        when (e.keyCode) {
            KeyEvent.VK_ENTER -> {
                selectCurrent()
                e.consume()
            }

            KeyEvent.VK_ESCAPE -> {
                popup.cancel()
                e.consume()
            }

            KeyEvent.VK_DOWN -> {
                moveSelection(list, listModel, 1)
                e.consume()
            }

            KeyEvent.VK_UP -> {
                moveSelection(list, listModel, -1)
                e.consume()
            }

            KeyEvent.VK_PAGE_DOWN -> {
                moveSelection(list, listModel, PAGE_STEP)
                e.consume()
            }

            KeyEvent.VK_PAGE_UP -> {
                moveSelection(list, listModel, -PAGE_STEP)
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
        }
    }

    private fun isCopyTomlShortcut(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.VK_C) return false
        return e.isAltDown || (e.isControlDown && e.isShiftDown)
    }

    private fun moveSelection(
        list: JBList<HelixMacroItem>,
        listModel: CollectionListModel<HelixMacroItem>,
        delta: Int,
    ) {
        if (listModel.size == 0) return
        val current = list.selectedIndex
        val next = (current + delta).coerceIn(0, listModel.size - 1)
        list.selectedIndex = next
        list.ensureIndexIsVisible(next)
    }
}
