// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.register.HelixYankHistoryEntry
import jp.titze.intellij.helix.register.HelixYankHistoryService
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
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ScrollPaneConstants
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

data class YankHistoryPickerItem(val index: Int, val entry: HelixYankHistoryEntry) {
    val indexLabel: String = "#${index + 1}"

    fun formatMetaText(nowMs: Long = System.currentTimeMillis()): String {
        val parts = mutableListOf<String>()
        entry.tagText?.let { parts.add(it) }
        entry.sourceFileName?.takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        parts.add(entry.formatRelativeAge(nowMs))
        return parts.joinToString(" • ")
    }

    fun formatPreview(): String = entry.formatPreviewText()
}

@Suppress("TooManyFunctions")
object HelixYankHistoryPopup {

    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR

    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_CURRENT_BG get() = HelixTheme.KEYCAP_CURRENT_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG
    private val KEYCAP_CURRENT_FG get() = HelixTheme.KEYCAP_CURRENT_FG

    private val ITEM_TEXT_COLOR get() = HelixTheme.ITEM_TEXT_COLOR
    private val ITEM_PATH_COLOR get() = HelixTheme.ITEM_PATH_COLOR
    private val ITEM_SNIPPET_COLOR get() = HelixTheme.ITEM_SNIPPET_COLOR
    private val HOVER_BG get() = HelixTheme.HOVER_BG
    private val INPUT_BG get() = HelixTheme.INPUT_BG

    private const val POPUP_WIDTH = 660
    private const val VISIBLE_ROWS = 9
    private const val PAGE_STEP = 5
    private const val CELL_GAP = 10
    private const val PREVIEW_MAX_CHARS = 58
    private const val PREVIEW_ROWS = 6

    var isShowing: Boolean = false
        internal set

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

    private class KeycapBadge : JPanel(BorderLayout()) {
        private var isHighlighted = false
        private val label = JBLabel("").apply {
            font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            foreground = KEYCAP_FG
            border = JBUI.Borders.empty(2, 6)
        }

        init {
            isOpaque = false
            add(label, BorderLayout.CENTER)
        }

        fun update(text: String, highlighted: Boolean) {
            label.text = text
            isHighlighted = highlighted
            label.foreground = if (highlighted) KEYCAP_CURRENT_FG else KEYCAP_FG
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (isHighlighted) KEYCAP_CURRENT_BG else KEYCAP_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(4), JBUI.scale(4))
            g2.color = KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(4), JBUI.scale(4))
            g2.dispose()
        }
    }

    fun collectItems(query: String = ""): List<YankHistoryPickerItem> {
        val service = HelixYankHistoryService.instanceOrNull() ?: return emptyList()
        return service.filter(query).map { (idx, entry) -> YankHistoryPickerItem(idx, entry) }
    }

    fun deleteItem(item: YankHistoryPickerItem): Boolean {
        val service = HelixYankHistoryService.instanceOrNull() ?: return false
        return service.removeAt(item.index)
    }

    fun copyItemToClipboard(item: YankHistoryPickerItem) {
        HelixRegisterManager.setClipboard(item.entry.text)
    }

    fun show(editor: Editor) {
        val project = editor.project ?: return
        if (project.isDisposed) return
        val initialItems = collectItems()
        isShowing = true

        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
            return
        }
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor) }
            return
        }

        val mainPanel = RoundedCardPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)
        }

        val titleLabel = JBLabel(HelixBundle.message("popup.yankHistory.title", initialItems.size)).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
            foreground = TITLE_COLOR
        }
        val textField = createSearchField()
        val northPanel = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false
            add(createHeaderPanel(titleLabel), BorderLayout.NORTH)
            add(createInputContainer(textField), BorderLayout.CENTER)
        }
        mainPanel.add(northPanel, BorderLayout.NORTH)

        val listModel = CollectionListModel(initialItems)
        val list = createHistoryList(listModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val listScrollPane = HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 28),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )
        mainPanel.add(listScrollPane, BorderLayout.CENTER)

        val previewArea = createPreviewTextArea()
        val previewMetaLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont()
            foreground = ITEM_PATH_COLOR
        }
        val southPanel = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false
            add(createPreviewContainer(previewArea, previewMetaLabel), BorderLayout.CENTER)
            add(createFooterPanel(), BorderLayout.SOUTH)
        }
        mainPanel.add(southPanel, BorderLayout.SOUTH)

        updatePreview(list.selectedValue, previewArea, previewMetaLabel)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(mainPanel, textField)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(false)
            .setResizable(false)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .addListener(object : JBPopupListener {
                override fun onClosed(event: LightweightWindowEvent) {
                    isShowing = false
                }
            })
            .createPopup()

        setupListeners(
            editor = editor,
            textField = textField,
            titleLabel = titleLabel,
            list = list,
            listModel = listModel,
            previewArea = previewArea,
            previewMetaLabel = previewMetaLabel,
            popup = popup,
        )
        popup.showCenteredInCurrentWindow(project)
    }

    private fun createHeaderPanel(titleLabel: JBLabel): JPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
        isOpaque = false
        val hint = JBLabel(HelixBundle.message("popup.yankHistory.hint")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(titleLabel, BorderLayout.WEST)
        add(hint, BorderLayout.EAST)
    }

    private fun createSearchField(): JBTextField = JBTextField().apply {
        border = BorderFactory.createEmptyBorder()
        isOpaque = false
        background = HelixTheme.TRANSPARENT
        foreground = ITEM_TEXT_COLOR
        caretColor = ITEM_TEXT_COLOR
        emptyText.text = HelixBundle.message("popup.yankHistory.placeholder")
    }

    private fun createInputContainer(textField: JBTextField): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        val inputPanel = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(2, 6)
            add(textField, BorderLayout.CENTER)
        }
        add(inputPanel, BorderLayout.CENTER)
    }

    internal fun createHistoryList(
        listModel: CollectionListModel<YankHistoryPickerItem>,
    ): JBList<YankHistoryPickerItem> {
        val list = HelixPopupList(listModel)
        if (listModel.size > 0) {
            list.selectedIndex = 0
        }
        list.emptyText.text = HelixBundle.message("popup.yankHistory.empty")
        list.cellRenderer = createCellRenderer()
        return list
    }

    private fun createPreviewTextArea(): JBTextArea = JBTextArea(PREVIEW_ROWS, 40).apply {
        isEditable = false
        isFocusable = false
        isOpaque = false
        lineWrap = true
        wrapStyleWord = false
        font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
        foreground = ITEM_TEXT_COLOR
        background = HelixTheme.TRANSPARENT
        border = JBUI.Borders.empty(4, 6)
    }

    private fun createPreviewContainer(previewArea: JBTextArea, previewMetaLabel: JBLabel): JPanel {
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(0, 2, 4, 2)
            val label = JBLabel(HelixBundle.message("popup.yankHistory.preview")).apply {
                font = JBUI.Fonts.smallFont().deriveFont(Font.BOLD)
                foreground = TITLE_COLOR
            }
            add(label, BorderLayout.WEST)
            add(previewMetaLabel, BorderLayout.EAST)
        }

        val previewScroll = JBScrollPane(previewArea).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            preferredSize = Dimension(JBUI.scale(POPUP_WIDTH - 32), JBUI.scale(104))
        }
        HelixScrollBarUI.apply(previewScroll)

        val box = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4, 6)
            add(previewScroll, BorderLayout.CENTER)
        }

        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(6, 4, 0, 4)
            add(header, BorderLayout.NORTH)
            add(box, BorderLayout.CENTER)
        }
    }

    private fun createFooterPanel(): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.empty(8, 4, 2, 4)
        val instructions = JBLabel(HelixBundle.message("popup.yankHistory.footer")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(instructions, BorderLayout.WEST)
    }

    private fun updatePreview(item: YankHistoryPickerItem?, previewArea: JBTextArea, previewMetaLabel: JBLabel) {
        if (item == null) {
            previewArea.text = ""
            previewMetaLabel.text = ""
            return
        }
        previewArea.text = item.formatPreview()
        previewArea.caretPosition = 0
        previewMetaLabel.text = item.formatMetaText()
    }

    private fun createCellRenderer(): ListCellRenderer<YankHistoryPickerItem> =
        object : ListCellRenderer<YankHistoryPickerItem> {
            private val cellPanel = object : JPanel(BorderLayout(JBUI.scale(CELL_GAP), 0)) {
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
            private val textPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply { isOpaque = false }
            private val snippetLabel = JBLabel().apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(12f))
                foreground = ITEM_TEXT_COLOR
                minimumSize = Dimension(0, 0)
            }
            private val metaLabel = JBLabel().apply {
                font = JBUI.Fonts.smallFont()
                foreground = ITEM_PATH_COLOR
                horizontalAlignment = SwingConstants.RIGHT
            }
            private val rightDetails = JPanel().apply {
                layout = BoxLayout(this, BoxLayout.X_AXIS)
                isOpaque = false
                add(Box.createHorizontalStrut(JBUI.scale(6)))
                add(metaLabel)
            }

            init {
                cellPanel.add(badge, BorderLayout.WEST)
                textPanel.add(snippetLabel, BorderLayout.CENTER)
                textPanel.add(rightDetails, BorderLayout.EAST)
                cellPanel.add(textPanel, BorderLayout.CENTER)
            }

            override fun getListCellRendererComponent(
                list: JList<out YankHistoryPickerItem>?,
                value: YankHistoryPickerItem?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                cellPanel.isSelectedRow = isSelected
                if (value != null) {
                    badge.update(value.indexLabel, value.index == 0)
                    val preview = value.entry.previewText
                    snippetLabel.text = if (preview.length > PREVIEW_MAX_CHARS) {
                        preview.take(PREVIEW_MAX_CHARS) + "…"
                    } else {
                        preview
                    }
                    metaLabel.text = value.formatMetaText()
                    metaLabel.foreground = if (isSelected) ITEM_SNIPPET_COLOR else ITEM_PATH_COLOR
                    cellPanel.toolTipText = value.entry.previewText
                } else {
                    badge.update("#1", false)
                    snippetLabel.text = " "
                    metaLabel.text = ""
                    cellPanel.toolTipText = null
                }
                return cellPanel
            }
        }

    private fun setupListeners(
        editor: Editor,
        textField: JBTextField,
        titleLabel: JBLabel,
        list: JBList<YankHistoryPickerItem>,
        listModel: CollectionListModel<YankHistoryPickerItem>,
        previewArea: JBTextArea,
        previewMetaLabel: JBLabel,
        popup: JBPopup,
    ) {
        var lastQuery: String? = null

        fun applyFilter(force: Boolean = false) {
            val q = textField.text.trim()
            if (!force && q == lastQuery) return
            lastQuery = q
            val filtered = collectItems(q)
            listModel.replaceAll(filtered)
            if (listModel.size > 0) {
                list.selectedIndex = 0
                list.ensureIndexIsVisible(0)
            }
            updatePreview(list.selectedValue, previewArea, previewMetaLabel)
        }

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = applyFilter(force = false)
            override fun removeUpdate(e: DocumentEvent?) = applyFilter(force = false)
            override fun changedUpdate(e: DocumentEvent?) = applyFilter(force = false)
        })

        list.addListSelectionListener {
            updatePreview(list.selectedValue, previewArea, previewMetaLabel)
        }

        val pasteSelected: (Boolean, Boolean) -> Unit = { after, isReplace ->
            val selected = list.selectedValue
            popup.cancel()
            if (selected != null) {
                HelixReadAction.runWriteSafe(editor) {
                    HelixActions.pasteFromHistory(editor, selected.index, after = after, isReplace = isReplace)
                }
            }
        }

        val deleteSelected = {
            val selected = list.selectedValue
            val prevIndex = list.selectedIndex
            if (selected != null && deleteItem(selected)) {
                val totalCount = HelixYankHistoryService.instanceOrNull()?.size() ?: 0
                titleLabel.text = HelixBundle.message("popup.yankHistory.title", totalCount)
                applyFilter(force = true)
                if (listModel.size > 0) {
                    val targetIdx = prevIndex.coerceIn(0, listModel.size - 1)
                    list.selectedIndex = targetIdx
                    list.ensureIndexIsVisible(targetIdx)
                    updatePreview(list.selectedValue, previewArea, previewMetaLabel)
                }
            }
        }

        val copySelected = {
            val selected = list.selectedValue
            popup.cancel()
            if (selected != null) {
                copyItemToClipboard(selected)
            }
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                handlePopupKeyEvent(e, list, listModel, popup, pasteSelected, deleteSelected, copySelected)
            }
        })

        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    pasteSelected(true, false)
                }
            }
        })
    }

    private fun handlePopupKeyEvent(
        e: KeyEvent,
        list: JBList<YankHistoryPickerItem>,
        listModel: CollectionListModel<YankHistoryPickerItem>,
        popup: JBPopup,
        pasteSelected: (after: Boolean, isReplace: Boolean) -> Unit,
        deleteSelected: () -> Unit,
        copySelected: () -> Unit,
    ) {
        if (handleActionShortcut(e, pasteSelected, deleteSelected, copySelected)) {
            e.consume()
            return
        }
        if (isDownKey(e)) {
            navigateList(list, listModel, 1)
            e.consume()
            return
        }
        if (isUpKey(e)) {
            navigateList(list, listModel, -1)
            e.consume()
            return
        }
        handleNavigationKeyCode(e, list, listModel, popup, pasteSelected)
    }

    private fun handleActionShortcut(
        e: KeyEvent,
        pasteSelected: (after: Boolean, isReplace: Boolean) -> Unit,
        deleteSelected: () -> Unit,
        copySelected: () -> Unit,
    ): Boolean {
        if (e.isControlDown && e.keyCode == KeyEvent.VK_D) {
            deleteSelected()
            return true
        }
        if (e.isControlDown && e.keyCode == KeyEvent.VK_Y) {
            copySelected()
            return true
        }
        if (e.isAltDown && e.keyCode == KeyEvent.VK_P) {
            pasteSelected(false, false)
            return true
        }
        if (e.isAltDown && e.keyCode == KeyEvent.VK_R) {
            pasteSelected(false, true)
            return true
        }
        return false
    }

    private fun handleNavigationKeyCode(
        e: KeyEvent,
        list: JBList<YankHistoryPickerItem>,
        listModel: CollectionListModel<YankHistoryPickerItem>,
        popup: JBPopup,
        pasteSelected: (after: Boolean, isReplace: Boolean) -> Unit,
    ) {
        when (e.keyCode) {
            KeyEvent.VK_ENTER -> {
                pasteSelected(true, false)
                e.consume()
            }

            KeyEvent.VK_ESCAPE -> {
                popup.cancel()
                e.consume()
            }

            KeyEvent.VK_PAGE_DOWN -> {
                navigateList(list, listModel, PAGE_STEP)
                e.consume()
            }

            KeyEvent.VK_PAGE_UP -> {
                navigateList(list, listModel, -PAGE_STEP)
                e.consume()
            }
        }
    }

    private fun isDownKey(e: KeyEvent): Boolean = e.keyCode == KeyEvent.VK_DOWN ||
        (e.isControlDown && (e.keyCode == KeyEvent.VK_N || e.keyCode == KeyEvent.VK_J))

    private fun isUpKey(e: KeyEvent): Boolean = e.keyCode == KeyEvent.VK_UP ||
        (e.isControlDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_K))

    private fun navigateList(
        list: JBList<YankHistoryPickerItem>,
        listModel: CollectionListModel<YankHistoryPickerItem>,
        delta: Int,
    ) {
        if (listModel.size == 0) return
        val next = (list.selectedIndex + delta).coerceIn(0, listModel.size - 1)
        list.selectedIndex = next
        list.ensureIndexIsVisible(next)
    }
}
