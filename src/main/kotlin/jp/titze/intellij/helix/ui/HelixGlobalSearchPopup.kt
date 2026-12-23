// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.ide.KeyboardAwareFocusOwner
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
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
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.search.GlobalSearchBatch
import jp.titze.intellij.helix.search.GlobalSearchContextSnippet
import jp.titze.intellij.helix.search.GlobalSearchMatch
import jp.titze.intellij.helix.search.GlobalSearchOptions
import jp.titze.intellij.helix.search.HelixProjectSearchService
import jp.titze.intellij.helix.search.SearchCaseMode
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ScrollPaneConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.text.BadLocationException
import javax.swing.text.DefaultHighlighter
import javax.swing.text.Highlighter
import javax.swing.text.JTextComponent

private enum class SearchOpenTarget {
    CURRENT,
    VERTICAL_SPLIT,
    HORIZONTAL_SPLIT,
}

object HelixGlobalSearchPopup {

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
    private val INPUT_BORDER get() = HelixTheme.INPUT_BORDER
    private val INPUT_FOCUS_BORDER get() = HelixTheme.INPUT_FOCUS_BORDER

    private const val POPUP_WIDTH = 760
    private const val VISIBLE_ROWS = 10
    private const val PREVIEW_ROWS = 10
    private const val PREVIEW_HEIGHT = 168
    private const val DEBOUNCE_MS = 120
    private const val PAGE_STEP = 5
    private const val SNIPPET_MAX_CHARS = 70
    private const val CELL_GAP = 8

    var fileOpener: ((Editor, GlobalSearchMatch, Boolean, Boolean) -> Unit)? = null
    var isShowing: Boolean = false
        internal set

    private class RoundedCardPanel(layout: java.awt.LayoutManager) : JPanel(layout) {
        init {
            isOpaque = false
        }

        override fun getPreferredSize(): Dimension {
            val d = super.getPreferredSize()
            return Dimension(JBUI.scale(POPUP_WIDTH), d.height)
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
        var isFocusedInput: Boolean = false
            set(value) {
                if (field != value) {
                    field = value
                    repaint()
                }
            }

        init {
            isOpaque = false
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = INPUT_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(6), JBUI.scale(6))
            g2.color = if (isFocusedInput) INPUT_FOCUS_BORDER else INPUT_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(6), JBUI.scale(6))
            g2.dispose()
        }
    }

    internal class ToggleChip(text: String, tooltip: String, private val onClick: () -> Unit) :
        JPanel(BorderLayout()) {
        internal var isActive: Boolean = false
            private set
        private val label = JBLabel(text).apply {
            font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            border = JBUI.Borders.empty(2, 6)
        }
        internal val displayText: String
            get() = label.text

        init {
            isOpaque = false
            toolTipText = tooltip
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            add(label, BorderLayout.CENTER)
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    onClick()
                }
            })
        }

        fun update(text: String? = null, isActive: Boolean, tooltip: String? = null) {
            if (text != null) label.text = text
            if (tooltip != null) toolTipText = tooltip
            this.isActive = isActive
            label.foreground = if (this.isActive) KEYCAP_CURRENT_FG else KEYCAP_FG
            repaint()
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (isActive) KEYCAP_CURRENT_BG else KEYCAP_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(4), JBUI.scale(4))
            g2.color = KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(4), JBUI.scale(4))
            g2.dispose()
        }
    }

    internal class SearchControls(
        val queryField: JBTextField,
        val globField: JBTextField,
        val statusLabel: JBLabel,
        val caseChip: ToggleChip,
        val regexChip: ToggleChip,
        val wordChip: ToggleChip,
        val list: JBList<GlobalSearchMatch>,
        val listModel: CollectionListModel<GlobalSearchMatch>,
        val previewArea: JBTextArea,
        val previewScroll: JBScrollPane,
        val previewMetaLabel: JBLabel,
    )

    internal class SearchState(initial: GlobalSearchOptions) {
        var caseMode: SearchCaseMode = initial.caseMode
        var isRegex: Boolean = initial.isRegex
        var wholeWord: Boolean = initial.wholeWord
        var activeGeneration: Long = 0L
        var isTruncated: Boolean = false
        var debounceTimer: Timer? = null
        val registerHelper: HelixPromptRegisterHelper = HelixPromptRegisterHelper()
    }

    internal fun buildInteractiveControls(
        initial: GlobalSearchOptions,
        onSearchRequested: () -> Unit,
    ): Pair<SearchControls, SearchState> {
        val state = SearchState(initial)
        lateinit var controls: SearchControls
        val triggerToggle = {
            updateChips(controls, state)
            onSearchRequested()
        }
        controls = createControls(initial, state, triggerToggle)
        updateChips(controls, state)
        return controls to state
    }

    fun show(editor: Editor) {
        val project = editor.project ?: return
        if (project.isDisposed || editor.isDisposed) return

        val initial = HelixProjectSearchService.lastOptions
        lateinit var runSearchNow: () -> Unit
        val (controls, state) = buildInteractiveControls(initial) { runSearchNow() }

        val panel = buildCardPanel(controls)
        val popup = createPopup(panel, controls.queryField, state)

        runSearchNow = { executeSearch(project, controls, state) }
        wireListeners(project, editor, controls, state, popup, runSearchNow)

        isShowing = true
        popup.showCenteredInCurrentWindow(project)
        SwingUtilities.invokeLater {
            controls.queryField.requestFocusInWindow()
            if (initial.query.isNotEmpty()) {
                controls.queryField.selectAll()
                runSearchNow()
            }
        }
    }

    internal fun createRegisterAwareField(
        initialText: String,
        registerHelper: HelixPromptRegisterHelper,
    ): JBTextField = object : JBTextField(initialText), KeyboardAwareFocusOwner {
        override fun skipKeyEventDispatcher(event: KeyEvent): Boolean = registerHelper.shouldSkipIdeKeyDispatcher(event)
    }.apply {
        focusTraversalKeysEnabled = false
    }

    private fun createControls(
        initial: GlobalSearchOptions,
        state: SearchState,
        onToggle: () -> Unit,
    ): SearchControls {
        val queryField = createRegisterAwareField(initial.query, state.registerHelper).apply {
            isOpaque = false
            border = JBUI.Borders.empty(6, 8)
            font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(13f))
            foreground = ITEM_TEXT_COLOR
            caretColor = ITEM_TEXT_COLOR
            emptyText.text = HelixBundle.message("popup.globalSearch.placeholder")
        }
        val globField = createRegisterAwareField(initial.fileGlob, state.registerHelper).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 8)
            font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
            foreground = ITEM_PATH_COLOR
            caretColor = ITEM_TEXT_COLOR
            emptyText.text = HelixBundle.message("popup.globalSearch.globPlaceholder")
        }
        val statusLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        val listModel = CollectionListModel<GlobalSearchMatch>()
        val list = HelixPopupList(listModel).apply {
            focusTraversalKeysEnabled = false
            cellRenderer = createMatchRenderer()
            emptyText.text = HelixBundle.message("popup.globalSearch.empty")
        }
        val previewArea = JBTextArea(PREVIEW_ROWS, 40).apply {
            isEditable = false
            isFocusable = false
            isOpaque = false
            lineWrap = false
            font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
            foreground = ITEM_TEXT_COLOR
            background = HelixTheme.TRANSPARENT
            border = JBUI.Borders.empty(4, 6)
        }
        val previewScroll = JBScrollPane(previewArea).apply {
            border = JBUI.Borders.empty()
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED
            preferredSize = Dimension(JBUI.scale(POPUP_WIDTH - 32), JBUI.scale(PREVIEW_HEIGHT))
        }
        HelixScrollBarUI.apply(previewScroll)
        val previewMetaLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        val caseChip = ToggleChip(state.caseMode.chipLabel, state.caseMode.tooltip) {
            state.caseMode = state.caseMode.next()
            onToggle()
        }
        val regexChip = ToggleChip(".*", "Toggle regex (Alt+r)") {
            state.isRegex = !state.isRegex
            onToggle()
        }
        val wordChip = ToggleChip("W", "Toggle whole word (Alt+w)") {
            state.wholeWord = !state.wholeWord
            onToggle()
        }
        return SearchControls(
            queryField = queryField,
            globField = globField,
            statusLabel = statusLabel,
            caseChip = caseChip,
            regexChip = regexChip,
            wordChip = wordChip,
            list = list,
            listModel = listModel,
            previewArea = previewArea,
            previewScroll = previewScroll,
            previewMetaLabel = previewMetaLabel,
        )
    }

    private fun buildCardPanel(c: SearchControls): JPanel {
        val header = createHeaderPanel(c)
        val inputs = createInputsPanel(c)
        val top = JPanel(BorderLayout(0, 6)).apply {
            isOpaque = false
            add(header, BorderLayout.NORTH)
            add(inputs, BorderLayout.CENTER)
        }

        val rowHeight = HelixListUI.configureFixedRowSizing(c.list, VISIBLE_ROWS)
        val scrollPane = HelixListUI.createSizedScrollPane(
            list = c.list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 28),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )
        val previewPanel = createPreviewContainer(c.previewScroll, c.previewMetaLabel)
        val footer = createFooterPanel()

        val bottom = JPanel(BorderLayout(0, 4)).apply {
            isOpaque = false
            add(previewPanel, BorderLayout.CENTER)
            add(footer, BorderLayout.SOUTH)
        }

        return RoundedCardPanel(BorderLayout(0, 6)).apply {
            border = JBUI.Borders.empty(12, 14, 10, 14)
            add(top, BorderLayout.NORTH)
            add(scrollPane, BorderLayout.CENTER)
            add(bottom, BorderLayout.SOUTH)
        }
    }

    private fun createHeaderPanel(c: SearchControls): JPanel {
        val titleLabel = JBLabel(HelixBundle.message("popup.globalSearch.title")).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
            foreground = TITLE_COLOR
        }
        val left = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(10), 0)).apply {
            isOpaque = false
            add(titleLabel)
            add(c.statusLabel)
        }
        val right = JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(4), 0)).apply {
            isOpaque = false
            add(c.caseChip)
            add(c.regexChip)
            add(c.wordChip)
        }
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            add(left, BorderLayout.WEST)
            add(right, BorderLayout.EAST)
        }
    }

    private fun createInputsPanel(c: SearchControls): JPanel {
        val queryBox = InputBoxPanel(BorderLayout()).apply {
            add(c.queryField, BorderLayout.CENTER)
        }
        val globBox = InputBoxPanel(BorderLayout()).apply {
            add(c.globField, BorderLayout.CENTER)
        }
        installFocusBorderSync(c.queryField, queryBox)
        installFocusBorderSync(c.globField, globBox)
        return JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(queryBox)
            add(Box.createVerticalStrut(JBUI.scale(4)))
            add(globBox)
        }
    }

    private fun installFocusBorderSync(field: JComponent, box: InputBoxPanel) {
        field.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) {
                box.isFocusedInput = true
            }

            override fun focusLost(e: FocusEvent?) {
                box.isFocusedInput = false
            }
        })
    }

    private fun createPreviewContainer(previewScroll: JBScrollPane, previewMetaLabel: JBLabel): JPanel {
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(0, 2, 4, 2)
            val label = JBLabel(HelixBundle.message("popup.globalSearch.preview")).apply {
                font = JBUI.Fonts.smallFont().deriveFont(Font.BOLD)
                foreground = TITLE_COLOR
            }
            add(label, BorderLayout.WEST)
            add(previewMetaLabel, BorderLayout.EAST)
        }

        val box = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(2, 4)
            add(previewScroll, BorderLayout.CENTER)
        }
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 2, 0, 2)
            add(header, BorderLayout.NORTH)
            add(box, BorderLayout.CENTER)
        }
    }

    private fun createFooterPanel(): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, CARD_BORDER),
            JBUI.Borders.empty(6, 2, 0, 2),
        )
        val instructions = JBLabel(HelixBundle.message("popup.globalSearch.footer")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(instructions, BorderLayout.WEST)
    }

    private fun createPopup(panel: JPanel, focusTarget: JComponent, state: SearchState): JBPopup {
        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(panel, focusTarget)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(false)
            .setResizable(false)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .createPopup()
        popup.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                state.debounceTimer?.stop()
                state.registerHelper.reset()
                HelixProjectSearchService.cancelActiveSearch()
                isShowing = false
            }
        })
        return popup
    }

    private fun createMatchRenderer(): ListCellRenderer<GlobalSearchMatch> =
        object : ListCellRenderer<GlobalSearchMatch> {
            private var selected = false
            private val fileLabel = JBLabel("").apply {
                font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(12f))
                foreground = ITEM_TEXT_COLOR
            }
            private val locLabel = JBLabel("").apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11f))
                foreground = TITLE_COLOR
            }
            private val snippetLabel = JBLabel("").apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11.5f))
                foreground = ITEM_SNIPPET_COLOR
            }
            private val dirLabel = JBLabel("").apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(10.5f))
                foreground = ITEM_PATH_COLOR
            }
            private val cellPanel = object : JPanel(BorderLayout(JBUI.scale(CELL_GAP), 0)) {
                override fun paintComponent(g: Graphics) {
                    if (selected) {
                        val g2 = g.create() as Graphics2D
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        g2.color = HOVER_BG
                        g2.fillRoundRect(0, 1, width, height - 2, JBUI.scale(6), JBUI.scale(6))
                        g2.dispose()
                    }
                    super.paintComponent(g)
                }
            }.apply {
                isOpaque = false
                border = JBUI.Borders.empty(4, 8)
                val left = JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.X_AXIS)
                    add(fileLabel)
                    add(Box.createHorizontalStrut(JBUI.scale(4)))
                    add(locLabel)
                    add(Box.createHorizontalStrut(JBUI.scale(8)))
                    add(dirLabel)
                }
                add(left, BorderLayout.WEST)
                add(snippetLabel, BorderLayout.CENTER)
            }

            override fun getListCellRendererComponent(
                list: JList<out GlobalSearchMatch>?,
                value: GlobalSearchMatch?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                selected = isSelected
                if (value == null) {
                    fileLabel.text = " "
                    locLabel.text = ""
                    dirLabel.text = ""
                    snippetLabel.text = ""
                    return cellPanel
                }
                fileLabel.text = value.fileName
                locLabel.text = ":${value.lineNumber}:${value.column}"
                val dir = HelixListUI.extractParentDirectory(value.relativePath)
                dirLabel.text = if (dir.isNotEmpty()) "($dir)" else ""
                snippetLabel.text = formatSnippet(value.lineText)
                cellPanel.toolTipText = "${value.relativePath}:${value.lineNumber}:${value.column}"
                return cellPanel
            }
        }

    private fun formatSnippet(line: String): String {
        val trimmed = line.trim()
        return if (trimmed.length > SNIPPET_MAX_CHARS) {
            trimmed.take(SNIPPET_MAX_CHARS - 1) + "…"
        } else {
            trimmed
        }
    }

    private fun updateChips(c: SearchControls, state: SearchState) {
        c.caseChip.update(
            text = state.caseMode.chipLabel,
            isActive = state.caseMode != SearchCaseMode.INSENSITIVE,
            tooltip = state.caseMode.tooltip,
        )
        c.regexChip.update(isActive = state.isRegex)
        c.wordChip.update(isActive = state.wholeWord)
    }

    private fun currentOptions(c: SearchControls, state: SearchState): GlobalSearchOptions = GlobalSearchOptions(
        query = c.queryField.text,
        fileGlob = c.globField.text.trim(),
        isRegex = state.isRegex,
        wholeWord = state.wholeWord,
        caseMode = state.caseMode,
    )

    private fun executeSearch(project: Project, c: SearchControls, state: SearchState) {
        val options = currentOptions(c, state)
        c.listModel.removeAll()
        state.isTruncated = false
        updatePreview(null, c)

        if (options.query.isEmpty()) {
            HelixProjectSearchService.cancelActiveSearch()
            c.statusLabel.text = ""
            c.list.emptyText.text = HelixBundle.message("popup.globalSearch.empty")
            return
        }

        c.statusLabel.text = HelixBundle.message("popup.globalSearch.searching")
        c.list.emptyText.text = HelixBundle.message("popup.globalSearch.searching")

        state.activeGeneration = HelixProjectSearchService.startSearch(project, options) { batch ->
            val apply = { applyBatch(batch, c, state) }
            val app = ApplicationManager.getApplication()
            if (app == null || app.isDispatchThread) {
                apply()
            } else {
                app.invokeLater(apply)
            }
        }
    }

    private fun applyBatch(batch: GlobalSearchBatch, c: SearchControls, state: SearchState) {
        if (batch.generation != state.activeGeneration) return
        if (batch.errorMessage != null) {
            c.statusLabel.text = batch.errorMessage
            c.list.emptyText.text = batch.errorMessage
            return
        }
        val wasEmpty = c.listModel.size == 0
        if (batch.matches.isNotEmpty()) {
            c.listModel.addAll(c.listModel.size, batch.matches)
        }
        if (wasEmpty && c.listModel.size > 0) {
            c.list.selectedIndex = 0
            c.list.ensureIndexIsVisible(0)
            updatePreview(c.list.selectedValue, c)
        }
        if (batch.isTruncated) {
            state.isTruncated = true
        }
        updateStatusLabel(c, state, batch.isDone)
        if (batch.isDone && c.listModel.size == 0) {
            c.list.emptyText.text = HelixBundle.message("popup.globalSearch.noMatches")
        }
    }

    private fun updateStatusLabel(c: SearchControls, state: SearchState, isDone: Boolean) {
        val count = c.listModel.size
        c.statusLabel.text = when {
            state.isTruncated -> HelixBundle.message("popup.globalSearch.matchCountTruncated", count)
            !isDone -> "${HelixBundle.message("popup.globalSearch.searching")} ($count)"
            count == 1 -> HelixBundle.message("popup.globalSearch.matchCountOne")
            else -> HelixBundle.message("popup.globalSearch.matchCount", count)
        }
    }

    internal data class PreviewHighlightRanges(
        val lineStartOffset: Int,
        val lineEndOffset: Int,
        val matchStartOffset: Int?,
        val matchEndOffset: Int?,
    )

    private class FullLineHighlightPainter(private val colorProvider: () -> java.awt.Color) :
        Highlighter.HighlightPainter {
        override fun paint(g: Graphics, p0: Int, p1: Int, bounds: Shape, c: JTextComponent) {
            try {
                val rect = c.modelToView2D(p0) ?: return
                val g2 = g.create() as Graphics2D
                g2.color = colorProvider()
                g2.fillRect(0, rect.y.toInt(), c.width, rect.height.toInt().coerceAtLeast(1))
                g2.dispose()
            } catch (_: BadLocationException) {
                // Ignore transient highlight offsets during document updates.
            }
        }
    }

    internal fun buildFormattedPreview(
        snippet: GlobalSearchContextSnippet,
        match: GlobalSearchMatch,
    ): Pair<String, PreviewHighlightRanges?> {
        if (snippet.lines.isEmpty()) {
            val text = match.lineText
            val span = clampMatchSpan(
                lineStart = 0,
                contentLength = text.length,
                prefixLength = 0,
                matchStartInLine = match.matchStartInLine,
                matchEndInLine = match.matchEndInLine,
            )
            return text to PreviewHighlightRanges(0, text.length, span?.first, span?.second)
        }
        val lastLineNum = snippet.startLine + snippet.lines.size - 1
        val gutterWidth = lastLineNum.toString().length
        var ranges: PreviewHighlightRanges? = null
        val formatted = buildString {
            snippet.lines.forEachIndexed { idx, line ->
                val lineStart = length
                val lineNum = (snippet.startLine + idx).toString().padStart(gutterWidth, ' ')
                val marker = if (idx == snippet.matchLineIndex) ">" else " "
                val prefix = "$marker $lineNum | "
                append(prefix).append(line)
                if (idx == snippet.matchLineIndex) {
                    val span = clampMatchSpan(
                        lineStart = lineStart,
                        contentLength = line.length,
                        prefixLength = prefix.length,
                        matchStartInLine = match.matchStartInLine,
                        matchEndInLine = match.matchEndInLine,
                    )
                    ranges = PreviewHighlightRanges(lineStart, length, span?.first, span?.second)
                }
                if (idx < snippet.lines.lastIndex) append('\n')
            }
        }
        return formatted to ranges
    }

    private fun clampMatchSpan(
        lineStart: Int,
        contentLength: Int,
        prefixLength: Int,
        matchStartInLine: Int,
        matchEndInLine: Int,
    ): Pair<Int, Int>? {
        val start = matchStartInLine.coerceIn(0, contentLength)
        val end = matchEndInLine.coerceIn(0, contentLength)
        if (end <= start) return null
        return (lineStart + prefixLength + start) to (lineStart + prefixLength + end)
    }

    internal fun resolveCenteredScrollY(lineY: Int, lineHeight: Int, viewportHeight: Int, contentHeight: Int): Int {
        val maxY = (contentHeight - viewportHeight).coerceAtLeast(0)
        val idealY = lineY + (lineHeight / 2) - (viewportHeight / 2)
        return idealY.coerceIn(0, maxY)
    }

    internal fun resolvePreviewScrollY(currentY: Int, viewportHeight: Int, contentHeight: Int, down: Boolean): Int {
        val maxY = (contentHeight - viewportHeight).coerceAtLeast(0)
        val step = (viewportHeight / 2).coerceAtLeast(1)
        val target = if (down) currentY + step else currentY - step
        return target.coerceIn(0, maxY)
    }

    private fun scrollPreviewToMatchLine(previewArea: JBTextArea, previewScroll: JBScrollPane, lineStartOffset: Int) {
        SwingUtilities.invokeLater {
            try {
                val rect = previewArea.modelToView2D(
                    lineStartOffset.coerceIn(0, previewArea.document.length),
                ) ?: return@invokeLater
                val viewport = previewScroll.viewport
                val targetY = resolveCenteredScrollY(
                    lineY = rect.y.toInt(),
                    lineHeight = rect.height.toInt().coerceAtLeast(1),
                    viewportHeight = viewport.extentSize.height,
                    contentHeight = previewArea.height,
                )
                viewport.viewPosition = java.awt.Point(0, targetY)
            } catch (_: BadLocationException) {
                // Ignore transient layout offsets during document updates.
            }
        }
    }

    private fun scrollPreviewByHalfPage(previewScroll: JBScrollPane, down: Boolean) {
        val viewport = previewScroll.viewport
        val view = viewport.view ?: return
        val nextY = resolvePreviewScrollY(
            currentY = viewport.viewPosition.y,
            viewportHeight = viewport.extentSize.height,
            contentHeight = view.height,
            down = down,
        )
        viewport.viewPosition = java.awt.Point(viewport.viewPosition.x, nextY)
    }

    private fun updatePreview(match: GlobalSearchMatch?, c: SearchControls) {
        val highlighter = c.previewArea.highlighter
        highlighter.removeAllHighlights()
        if (match == null) {
            c.previewArea.text = ""
            c.previewMetaLabel.text = ""
            return
        }
        val snippet = HelixProjectSearchService.loadContextSnippet(match.file, match.lineNumber)
        val (formatted, ranges) = buildFormattedPreview(snippet, match)
        c.previewArea.text = formatted
        c.previewMetaLabel.text = "${match.relativePath}:${match.lineNumber}:${match.column}"
        if (ranges != null) {
            applyPreviewHighlights(highlighter, ranges, formatted.length)
            scrollPreviewToMatchLine(c.previewArea, c.previewScroll, ranges.lineStartOffset)
        } else {
            c.previewArea.caretPosition = 0
        }
    }

    private fun applyPreviewHighlights(highlighter: Highlighter, ranges: PreviewHighlightRanges, docLength: Int) {
        try {
            val lineStart = ranges.lineStartOffset.coerceIn(0, docLength)
            val lineEnd = ranges.lineEndOffset.coerceIn(lineStart, docLength)
            highlighter.addHighlight(lineStart, lineEnd, FullLineHighlightPainter { HOVER_BG })
            val mStart = ranges.matchStartOffset ?: return
            val mEnd = ranges.matchEndOffset ?: return
            if (mEnd in (mStart + 1)..docLength) {
                highlighter.addHighlight(
                    mStart,
                    mEnd,
                    DefaultHighlighter.DefaultHighlightPainter(KEYCAP_CURRENT_BG),
                )
            }
        } catch (_: BadLocationException) {
            // Ignore transient highlight offsets during document updates.
        }
    }

    private fun wireListeners(
        project: Project,
        editor: Editor,
        c: SearchControls,
        state: SearchState,
        popup: JBPopup,
        runSearchNow: () -> Unit,
    ) {
        val scheduleSearch = {
            state.debounceTimer?.stop()
            val timer = Timer(DEBOUNCE_MS) { runSearchNow() }.apply {
                isRepeats = false
                start()
            }
            state.debounceTimer = timer
        }
        val docListener = object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = scheduleSearch()
            override fun removeUpdate(e: DocumentEvent?) = scheduleSearch()
            override fun changedUpdate(e: DocumentEvent?) = scheduleSearch()
        }
        c.queryField.document.addDocumentListener(docListener)
        c.globField.document.addDocumentListener(docListener)

        val openSelected = { target: SearchOpenTarget ->
            val selected = c.list.selectedValue
            popup.cancel()
            if (selected != null) {
                HelixReadAction.runWriteIntent {
                    openMatch(project, editor, selected, target)
                }
            }
        }
        val exportToFindWindow = {
            val opts = currentOptions(c, state)
            popup.cancel()
            if (opts.query.isNotEmpty()) {
                HelixReadAction.runWriteIntent {
                    HelixProjectSearchService.openInFindToolWindow(project, opts)
                }
            }
        }
        val restoreStatus = {
            c.statusLabel.foreground = CANCEL_COLOR
            if (c.queryField.text.isEmpty()) {
                c.statusLabel.text = ""
            } else {
                updateStatusLabel(c, state, isDone = true)
            }
        }
        state.registerHelper.attach(c.queryField, c.statusLabel, { editor }, restoreStatus)
        state.registerHelper.attach(c.globField, c.statusLabel, { editor }, restoreStatus)
        val focusResetListener = object : FocusAdapter() {
            override fun focusLost(e: FocusEvent?) {
                state.registerHelper.reset(c.statusLabel, restoreStatus)
            }
        }
        c.queryField.addFocusListener(focusResetListener)
        c.globField.addFocusListener(focusResetListener)

        val keyListener = object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                handleKeyPress(e, c, state, popup, openSelected, exportToFindWindow, runSearchNow)
            }

            override fun keyTyped(e: KeyEvent) {
                if (e.source === c.list && isListNavigationTypedChar(e)) {
                    e.consume()
                }
            }
        }
        c.queryField.addKeyListener(keyListener)
        c.globField.addKeyListener(keyListener)
        c.list.addKeyListener(keyListener)
        c.list.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) = c.list.repaint()
            override fun focusLost(e: FocusEvent?) = c.list.repaint()
        })

        c.list.addListSelectionListener {
            if (!it.valueIsAdjusting) {
                updatePreview(c.list.selectedValue, c)
            }
        }
        c.list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) openSelected(SearchOpenTarget.CURRENT)
            }
        })
    }

    private fun handleKeyPress(
        e: KeyEvent,
        c: SearchControls,
        state: SearchState,
        popup: JBPopup,
        openSelected: (SearchOpenTarget) -> Unit,
        exportToFindWindow: () -> Unit,
        runSearchNow: () -> Unit,
    ) {
        if (e.isConsumed || state.registerHelper.isPending) return
        if (handleAltToggle(e, c, state, runSearchNow)) return
        if (handleActionKey(e, c, popup, openSelected, exportToFindWindow)) return
        if (handleNavigationKey(e, c)) return
    }

    private fun handleAltToggle(
        e: KeyEvent,
        c: SearchControls,
        state: SearchState,
        runSearchNow: () -> Unit,
    ): Boolean {
        if (!e.isAltDown) return false
        val toggled = when (e.keyCode) {
            KeyEvent.VK_C -> {
                state.caseMode = state.caseMode.next()
                true
            }

            KeyEvent.VK_R -> {
                state.isRegex = !state.isRegex
                true
            }

            KeyEvent.VK_W -> {
                state.wholeWord = !state.wholeWord
                true
            }

            else -> false
        }
        if (toggled) {
            updateChips(c, state)
            runSearchNow()
            e.consume()
        }
        return toggled
    }

    private fun handleActionKey(
        e: KeyEvent,
        c: SearchControls,
        popup: JBPopup,
        openSelected: (SearchOpenTarget) -> Unit,
        exportToFindWindow: () -> Unit,
    ): Boolean = when {
        e.keyCode == KeyEvent.VK_TAB && !hasNonShiftModifier(e) -> {
            cycleFocus(e.source, c, reverse = e.isShiftDown)
            e.consume()
            true
        }

        e.keyCode == KeyEvent.VK_ENTER -> {
            openSelected(SearchOpenTarget.CURRENT)
            e.consume()
            true
        }

        e.keyCode == KeyEvent.VK_ESCAPE -> {
            popup.cancel()
            e.consume()
            true
        }

        e.isControlDown && e.keyCode == KeyEvent.VK_V -> {
            openSelected(SearchOpenTarget.VERTICAL_SPLIT)
            e.consume()
            true
        }

        e.isControlDown && e.keyCode == KeyEvent.VK_S -> {
            openSelected(SearchOpenTarget.HORIZONTAL_SPLIT)
            e.consume()
            true
        }

        e.isControlDown && e.keyCode == KeyEvent.VK_G -> {
            exportToFindWindow()
            e.consume()
            true
        }

        else -> false
    }

    internal fun resolveNextFocusIndex(currentIndex: Int, count: Int, reverse: Boolean): Int {
        if (count <= 0) return 0
        val step = if (reverse) -1 else 1
        return (currentIndex + step + count) % count
    }

    internal fun isListNavigationTypedChar(e: KeyEvent): Boolean {
        if (hasNonShiftModifier(e)) return false
        return e.keyChar == 'j' || e.keyChar == 'k' || e.keyChar == 'g' || e.keyChar == 'G'
    }

    internal fun isListNavigationKeyPressed(e: KeyEvent): Boolean {
        if (hasNonShiftModifier(e)) return false
        return when (e.keyCode) {
            KeyEvent.VK_J, KeyEvent.VK_K -> !e.isShiftDown
            KeyEvent.VK_G -> true
            else -> false
        }
    }

    private fun hasNonShiftModifier(e: KeyEvent): Boolean = e.isControlDown || e.isAltDown || e.isMetaDown

    private fun cycleFocus(source: Any?, c: SearchControls, reverse: Boolean) {
        val ring = if (c.listModel.size > 0) {
            listOf(c.queryField, c.globField, c.list)
        } else {
            listOf(c.queryField, c.globField)
        }
        val currentIdx = ring.indexOfFirst { it === source }.coerceAtLeast(0)
        val next = ring[resolveNextFocusIndex(currentIdx, ring.size, reverse)]
        next.requestFocusInWindow()
        if (next === c.list && c.list.selectedIndex < 0 && c.listModel.size > 0) {
            setSelection(c, 0)
        }
    }

    private fun handleNavigationKey(e: KeyEvent, c: SearchControls): Boolean {
        if (e.source === c.list && handleListVimKey(e, c)) return true
        if (e.isControlDown && e.keyCode == KeyEvent.VK_D) {
            scrollPreviewByHalfPage(c.previewScroll, down = true)
            e.consume()
            return true
        }
        if (e.isControlDown && e.keyCode == KeyEvent.VK_U) {
            scrollPreviewByHalfPage(c.previewScroll, down = false)
            e.consume()
            return true
        }
        val isDown = e.keyCode == KeyEvent.VK_DOWN ||
            (e.isControlDown && (e.keyCode == KeyEvent.VK_N || e.keyCode == KeyEvent.VK_J))
        val isUp = e.keyCode == KeyEvent.VK_UP ||
            (e.isControlDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_K))
        return when {
            isDown -> {
                moveSelection(c, 1)
                e.consume()
                true
            }

            isUp -> {
                moveSelection(c, -1)
                e.consume()
                true
            }

            e.keyCode == KeyEvent.VK_PAGE_DOWN -> {
                moveSelection(c, PAGE_STEP)
                e.consume()
                true
            }

            e.keyCode == KeyEvent.VK_PAGE_UP -> {
                moveSelection(c, -PAGE_STEP)
                e.consume()
                true
            }

            e.keyCode == KeyEvent.VK_HOME -> {
                setSelection(c, 0)
                e.consume()
                true
            }

            e.keyCode == KeyEvent.VK_END -> {
                setSelection(c, c.listModel.size - 1)
                e.consume()
                true
            }

            else -> false
        }
    }

    private fun handleListVimKey(e: KeyEvent, c: SearchControls): Boolean {
        if (!isListNavigationKeyPressed(e)) return false
        when (e.keyCode) {
            KeyEvent.VK_J -> moveSelection(c, 1)
            KeyEvent.VK_K -> moveSelection(c, -1)
            KeyEvent.VK_G -> if (e.isShiftDown) setSelection(c, c.listModel.size - 1) else setSelection(c, 0)
            else -> return false
        }
        e.consume()
        return true
    }

    private fun moveSelection(c: SearchControls, delta: Int) {
        if (c.listModel.size == 0) return
        setSelection(c, c.list.selectedIndex + delta)
    }

    private fun setSelection(c: SearchControls, index: Int) {
        if (c.listModel.size == 0) return
        val bounded = index.coerceIn(0, c.listModel.size - 1)
        c.list.selectedIndex = bounded
        c.list.ensureIndexIsVisible(bounded)
        updatePreview(c.list.selectedValue, c)
    }

    private fun openMatch(project: Project, editor: Editor, match: GlobalSearchMatch, target: SearchOpenTarget) {
        val vertical = target == SearchOpenTarget.VERTICAL_SPLIT
        val split = target != SearchOpenTarget.CURRENT
        val opener = fileOpener
        if (opener != null) {
            opener(editor, match, split, vertical)
            return
        }
        HelixKeyHandler.recordJump(editor)
        val line = (match.lineNumber - 1).coerceAtLeast(0)
        val col = (match.column - 1).coerceAtLeast(0)
        if (!split) {
            OpenFileDescriptor(project, match.file, line, col).navigate(true)
            return
        }
        val splitAction = if (vertical) "SplitVertically" else "SplitHorizontally"
        HelixActionDelegate.executeAction(splitAction, editor)
        ApplicationManager.getApplication().invokeLater {
            if (!project.isDisposed && match.file.isValid) {
                OpenFileDescriptor(project, match.file, line, col).navigate(true)
                FileEditorManager.getInstance(project).selectedTextEditor
            }
        }
    }
}
