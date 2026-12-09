// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.icons.AllIcons
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixDiagnosticActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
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
import javax.swing.Icon
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

data class FileDiagnosticItem(
    val severity: HighlightSeverity,
    val severityName: String,
    val message: String,
    val line: Int,
    val column: Int,
    val startOffset: Int,
    val endOffset: Int,
    val codePreview: String,
) {
    val severityLower: String = severityName.lowercase()
    val messageLower: String = message.lowercase()
    val locationStr: String = "$line:$column"
    val previewLower: String = codePreview.lowercase()

    fun matches(query: String): Boolean = matchesNormalized(query.trim().lowercase())

    internal fun matchesNormalized(q: String): Boolean {
        if (q.isEmpty()) return true
        val tokens = q.split(" ").filter { it.isNotEmpty() }
        if (tokens.size > 1) {
            return tokens.all { matchesSingleToken(it) }
        }
        return matchesSingleToken(q)
    }

    private fun matchesSingleToken(token: String): Boolean = messageLower.contains(token) ||
        severityLower.contains(token) ||
        locationStr.contains(token) ||
        previewLower.contains(token)
}

object HelixDiagnosticsPickerPopup {

    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR

    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG

    private val ITEM_TEXT_COLOR get() = HelixTheme.ITEM_TEXT_COLOR
    private val ITEM_SNIPPET_COLOR get() = HelixTheme.ITEM_SNIPPET_COLOR
    private val HOVER_BG get() = HelixTheme.HOVER_BG
    private val INPUT_BG get() = HelixTheme.INPUT_BG

    private const val POPUP_WIDTH = 660
    private const val VISIBLE_ROWS = 12
    private const val PAGE_STEP = 6
    private const val MESSAGE_MAX_CHARS = 58
    private const val PREVIEW_MAX_CHARS = 32

    var diagnosticJumper: ((Editor, FileDiagnosticItem) -> Unit)? = null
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
        private val label = JBLabel("").apply {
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

    fun collectDiagnostics(editor: Editor): List<FileDiagnosticItem> {
        if (editor.isDisposed) return emptyList()
        val doc = editor.document
        val collected = HelixDiagnosticActions.collectRangeDiagnostics(
            editor = editor,
            startOffset = 0,
            endOffset = doc.textLength,
            dedupByDescriptionOnly = false,
        )
        val rawItems = collected.map { diag ->
            val start = diag.range.startOffset.coerceIn(0, doc.textLength)
            val end = diag.range.endOffset.coerceIn(start, doc.textLength)
            val lineIdx = doc.getLineNumber(start)
            val lineStart = doc.getLineStartOffset(lineIdx)
            val lineEnd = doc.getLineEndOffset(lineIdx)
            val codePreview = doc.charsSequence.subSequence(lineStart, lineEnd).toString().trim()
            val message = diag.description.replace(Regex("\\s+"), " ").trim()
            FileDiagnosticItem(
                severity = diag.severity,
                severityName = resolveSeverityName(diag.severity),
                message = message,
                line = lineIdx + 1,
                column = (start - lineStart) + 1,
                startOffset = start,
                endOffset = end,
                codePreview = codePreview,
            )
        }
        return rawItems
            .distinctBy { Triple(it.line, it.column, it.message) }
            .sortedWith(
                compareByDescending<FileDiagnosticItem> { it.severity.myVal }
                    .thenBy { it.startOffset },
            )
    }

    private fun resolveSeverityName(severity: HighlightSeverity): String = when {
        severity >= HighlightSeverity.ERROR -> "error"
        severity >= HighlightSeverity.WARNING -> "warning"
        severity >= HighlightSeverity.WEAK_WARNING -> "weak warning"
        else -> "info"
    }

    private fun resolveSeverityIcon(severity: HighlightSeverity): Icon = when {
        severity >= HighlightSeverity.ERROR -> AllIcons.General.Error
        severity >= HighlightSeverity.WARNING -> AllIcons.General.Warning
        else -> AllIcons.General.Information
    }

    fun jumpToDiagnostic(editor: Editor, item: FileDiagnosticItem) {
        val jumper = diagnosticJumper
        if (jumper != null) {
            jumper(editor, item)
            return
        }
        if (editor.isDisposed) return
        HelixKeyHandler.recordJump(editor)
        val offset = item.startOffset.coerceIn(0, editor.document.textLength)
        editor.caretModel.removeSecondaryCarets()
        editor.caretModel.moveToOffset(offset)
        editor.selectionModel.removeSelection()
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
    }

    fun show(editor: Editor) {
        if (editor.isDisposed) return
        val allItems = collectDiagnostics(editor)

        isShowing = true

        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
            return
        }
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor) }
            return
        }

        val fileName = FileDocumentManager.getInstance().getFile(editor.document)?.name ?: "current file"
        val mainPanel = RoundedCardPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)
        }

        val textField = createSearchField()
        val northPanel = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false
            add(createHeaderPanel(fileName, allItems.size), BorderLayout.NORTH)
            add(createInputContainer(textField), BorderLayout.CENTER)
        }
        mainPanel.add(northPanel, BorderLayout.NORTH)

        val listModel = CollectionListModel(allItems)
        val list = createDiagnosticsList(listModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val scrollPane = HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 28),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )
        mainPanel.add(scrollPane, BorderLayout.CENTER)
        mainPanel.add(createFooterPanel(), BorderLayout.SOUTH)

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

        setupListeners(textField, list, listModel, allItems, popup, editor)
        val project = editor.project
        if (project != null) {
            popup.showCenteredInCurrentWindow(project)
        } else {
            popup.showInBestPositionFor(editor)
        }
    }

    private fun createHeaderPanel(fileName: String, count: Int): JPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
        isOpaque = false
        val title = JBLabel(HelixBundle.message("popup.diagnosticsPicker.title", fileName, count)).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
            foreground = TITLE_COLOR
            minimumSize = Dimension(0, 0)
        }
        val hint = JBLabel(HelixBundle.message("popup.diagnosticsPicker.hint")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(title, BorderLayout.CENTER)
        add(hint, BorderLayout.EAST)
    }

    private fun createSearchField(): JBTextField = JBTextField().apply {
        border = BorderFactory.createEmptyBorder()
        isOpaque = false
        background = HelixTheme.TRANSPARENT
        foreground = ITEM_TEXT_COLOR
        caretColor = ITEM_TEXT_COLOR
        emptyText.text = HelixBundle.message("popup.diagnosticsPicker.placeholder")
    }

    private fun createInputContainer(textField: JBTextField): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        val inputPanel = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(2, 6)
            add(textField, BorderLayout.CENTER)
        }
        add(inputPanel, BorderLayout.CENTER)
    }

    internal fun createDiagnosticsList(listModel: CollectionListModel<FileDiagnosticItem>): JBList<FileDiagnosticItem> {
        val list = HelixPopupList(listModel)
        if (listModel.size > 0) {
            list.selectedIndex = 0
        }
        list.emptyText.text = HelixBundle.message("popup.diagnosticsPicker.empty")
        list.cellRenderer = createCellRenderer()
        return list
    }

    private fun createCellRenderer(): ListCellRenderer<FileDiagnosticItem> =
        object : ListCellRenderer<FileDiagnosticItem> {
            private val cellPanel = object : JPanel(BorderLayout(JBUI.scale(8), 0)) {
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

            private val iconLabel = JBLabel()
            private val badge = KeycapBadge()
            private val textPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply { isOpaque = false }
            private val messageLabel = JBLabel().apply {
                font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(12f).toFloat())
                foreground = ITEM_TEXT_COLOR
                minimumSize = Dimension(0, 0)
            }
            private val snippetLabel = JBLabel().apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
                foreground = ITEM_SNIPPET_COLOR
            }

            init {
                val leftMeta = JPanel().apply {
                    layout = BoxLayout(this, BoxLayout.X_AXIS)
                    isOpaque = false
                    add(iconLabel)
                    add(Box.createHorizontalStrut(JBUI.scale(6)))
                    add(badge)
                }
                cellPanel.add(leftMeta, BorderLayout.WEST)
                textPanel.add(messageLabel, BorderLayout.CENTER)
                textPanel.add(snippetLabel, BorderLayout.EAST)
                cellPanel.add(textPanel, BorderLayout.CENTER)
            }

            override fun getListCellRendererComponent(
                list: JList<out FileDiagnosticItem>?,
                value: FileDiagnosticItem?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                cellPanel.isSelectedRow = isSelected
                if (value != null) {
                    iconLabel.icon = resolveSeverityIcon(value.severity)
                    badge.setText(value.locationStr)
                    messageLabel.text = truncate(value.message, MESSAGE_MAX_CHARS)
                    snippetLabel.text = truncate(value.codePreview, PREVIEW_MAX_CHARS)
                    cellPanel.toolTipText = "${value.severityName} (${value.locationStr}): ${value.message}"
                } else {
                    iconLabel.icon = AllIcons.General.Warning
                    badge.setText("1:1")
                    messageLabel.text = " "
                    snippetLabel.text = " "
                    cellPanel.toolTipText = null
                }
                return cellPanel
            }
        }

    private fun truncate(text: String, maxChars: Int): String = if (text.length > maxChars) {
        text.take(maxChars - 1).trimEnd() + "…"
    } else {
        text
    }

    private fun createFooterPanel(): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.empty(8, 4, 4, 4)
        val instructions = JBLabel(HelixBundle.message("popup.diagnosticsPicker.footer")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(instructions, BorderLayout.WEST)
    }

    private fun setupListeners(
        textField: JBTextField,
        list: JBList<FileDiagnosticItem>,
        listModel: CollectionListModel<FileDiagnosticItem>,
        allItems: List<FileDiagnosticItem>,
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
                if (listModel.size > 0) {
                    list.selectedIndex = 0
                    list.ensureIndexIsVisible(0)
                }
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
                    jumpToDiagnostic(editor, selected)
                }
            }
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                handleKeyNavigation(e, list, listModel, popup, selectCurrent)
            }
        })

        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) selectCurrent()
            }
        })
    }

    private fun handleKeyNavigation(
        e: KeyEvent,
        list: JBList<FileDiagnosticItem>,
        listModel: CollectionListModel<FileDiagnosticItem>,
        popup: JBPopup,
        selectCurrent: () -> Unit,
    ) {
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
        when (e.keyCode) {
            KeyEvent.VK_ENTER -> {
                selectCurrent()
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

    private fun isDownKey(e: KeyEvent): Boolean = e.keyCode == KeyEvent.VK_DOWN ||
        (e.isControlDown && (e.keyCode == KeyEvent.VK_N || e.keyCode == KeyEvent.VK_J))

    private fun isUpKey(e: KeyEvent): Boolean = e.keyCode == KeyEvent.VK_UP ||
        (e.isControlDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_K))

    private fun navigateList(
        list: JBList<FileDiagnosticItem>,
        listModel: CollectionListModel<FileDiagnosticItem>,
        delta: Int,
    ) {
        if (listModel.size == 0) return
        val next = (list.selectedIndex + delta).coerceIn(0, listModel.size - 1)
        list.selectedIndex = next
        list.ensureIndexIsVisible(next)
    }
}
