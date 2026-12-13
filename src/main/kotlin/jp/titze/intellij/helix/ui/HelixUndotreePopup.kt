// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

@file:Suppress("UseJBColor")

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.history.DiffLineKind
import jp.titze.intellij.helix.history.DiffMode
import jp.titze.intellij.helix.history.HelixDiffLine
import jp.titze.intellij.helix.history.HelixRevisionEntry
import jp.titze.intellij.helix.history.HelixUndoTimelineService
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.ListSelectionModel
import javax.swing.ScrollPaneConstants
import javax.swing.SwingUtilities

@Suppress("TooManyFunctions")
object HelixUndotreePopup {

    private const val POPUP_WIDTH = 880
    private const val LIST_WIDTH = 310
    private const val DIFF_WIDTH = 540
    private const val DIFF_HEIGHT = 360
    private const val VISIBLE_ROWS = 12
    private const val PAGE_STEP = 5
    private const val DIFF_SCROLL_STEP = 54

    private val ADDED_BG: Color
        get() = if (HelixTheme.isDark) Color(0x1F, 0x3A, 0x2A) else Color(0xE6, 0xF7, 0xEC)
    private val ADDED_FG: Color
        get() = if (HelixTheme.isDark) Color(0x8E, 0xE2, 0xA2) else Color(0x11, 0x63, 0x29)
    private val REMOVED_BG: Color
        get() = if (HelixTheme.isDark) Color(0x3F, 0x22, 0x26) else Color(0xFF, 0xEB, 0xEB)
    private val REMOVED_FG: Color
        get() = if (HelixTheme.isDark) Color(0xF5, 0x98, 0xA0) else Color(0x9E, 0x1C, 0x23)

    private var activePopup: JBPopup? = null

    @Volatile
    internal var isShowingInTest: Boolean = false

    @Volatile
    internal var currentItemsInTest: List<HelixRevisionEntry> = emptyList()

    @Volatile
    internal var selectedIndexInTest: Int = 0

    @Volatile
    internal var diffModeInTest: DiffMode = DiffMode.VS_CURRENT

    fun isShowing(): Boolean {
        if (isShowingInTest) return true
        val popup = activePopup ?: return false
        return !popup.isDisposed && popup.isVisible
    }

    fun cancelActive(): Boolean {
        if (isShowingInTest) {
            isShowingInTest = false
            currentItemsInTest = emptyList()
            selectedIndexInTest = 0
            diffModeInTest = DiffMode.VS_CURRENT
            return true
        }
        val popup = activePopup ?: return false
        if (!popup.isDisposed) {
            popup.cancel()
            activePopup = null
            return true
        }
        activePopup = null
        return false
    }

    fun show(editor: Editor): Boolean {
        val project = editor.project ?: return false
        if (project.isDisposed || editor.isDisposed) return false

        val items = HelixUndoTimelineService.collectRevisions(editor)
        cancelActive()

        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
            isShowingInTest = true
            currentItemsInTest = items
            selectedIndexInTest = if (items.size > 1) 1 else 0
            diffModeInTest = DiffMode.VS_CURRENT
            return true
        }
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor) }
            return true
        }

        showSwingPopup(editor, items)
        return true
    }

    internal fun stepSelectionInTest(delta: Int): Int {
        if (currentItemsInTest.isEmpty()) return 0
        val next = (selectedIndexInTest + delta).coerceIn(0, currentItemsInTest.lastIndex)
        selectedIndexInTest = next
        return next
    }

    internal fun toggleDiffModeInTest(): DiffMode {
        diffModeInTest = if (diffModeInTest == DiffMode.VS_CURRENT) {
            DiffMode.VS_PARENT
        } else {
            DiffMode.VS_CURRENT
        }
        return diffModeInTest
    }

    internal fun computePreviewDiff(
        items: List<HelixRevisionEntry>,
        selectedIndex: Int,
        mode: DiffMode,
    ): Pair<String, List<HelixDiffLine>> {
        val selected = items.getOrNull(selectedIndex) ?: return "No revision selected" to emptyList()
        val selectedContent = selected.content
            ?: return "${selected.label}: content unavailable (in-memory UndoManager step)" to emptyList()

        return when (mode) {
            DiffMode.VS_CURRENT -> {
                val current = items.firstOrNull { it.isCurrent } ?: items.first()
                val currentContent = current.content ?: ""
                val header = if (selected.isCurrent) {
                    "Current Buffer (no changes)"
                } else {
                    "Diff: Current → ${selected.badgeLabel()} (${selected.formatRelativeAge()})"
                }
                header to HelixUndoTimelineService.computeDiff(currentContent, selectedContent)
            }

            DiffMode.VS_PARENT -> {
                val older = items.getOrNull(selectedIndex + 1)
                if (older == null || older.content == null) {
                    "Diff: ${selected.badgeLabel()} (oldest available snapshot)" to emptyList()
                } else {
                    val header = "Diff: ${older.badgeLabel()} (${older.formatRelativeAge()}) → ${selected.badgeLabel()}"
                    header to HelixUndoTimelineService.computeDiff(older.content, selectedContent)
                }
            }
        }
    }

    private fun showSwingPopup(editor: Editor, items: List<HelixRevisionEntry>) {
        val project = editor.project ?: return
        val fileName = FileDocumentManager.getInstance().getFile(editor.document)?.name ?: "Buffer"
        var diffMode = DiffMode.VS_CURRENT

        val mainPanel = RoundedCardPanel().apply {
            border = JBUI.Borders.empty(10)
        }

        val modeLabel = JBLabel(diffMode.label).apply {
            font = JBUI.Fonts.smallFont().deriveFont(Font.BOLD)
            foreground = HelixTheme.TITLE_COLOR
        }
        mainPanel.add(buildHeader(fileName, items.size, modeLabel), BorderLayout.NORTH)

        val listModel = CollectionListModel(items)
        val list = createRevisionList(listModel)
        if (items.size > 1) {
            list.selectedIndex = 1
        } else if (items.isNotEmpty()) {
            list.selectedIndex = 0
        }

        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val listScroll = HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(LIST_WIDTH),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )

        val diffHeaderLabel = JBLabel("").apply {
            font = JBUI.Fonts.smallFont().deriveFont(Font.BOLD)
            foreground = HelixTheme.ITEM_PATH_COLOR
            border = JBUI.Borders.emptyBottom(4)
        }
        val diffLinesPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = HelixTheme.INPUT_BG
            border = JBUI.Borders.empty(4, 0)
        }
        val diffScroll = JBScrollPane(
            diffLinesPanel,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED,
        ).apply {
            border = BorderFactory.createLineBorder(HelixTheme.DIVIDER_COLOR, 1)
            viewport.background = HelixTheme.INPUT_BG
            background = HelixTheme.INPUT_BG
            preferredSize = Dimension(JBUI.scale(DIFF_WIDTH), JBUI.scale(DIFF_HEIGHT))
            verticalScrollBar.setUI(HelixScrollBarUI())
            horizontalScrollBar.setUI(HelixScrollBarUI())
        }

        val rightPane = JPanel(BorderLayout(0, JBUI.scale(4))).apply {
            isOpaque = false
            add(diffHeaderLabel, BorderLayout.NORTH)
            add(diffScroll, BorderLayout.CENTER)
        }

        val bodyPanel = JPanel(BorderLayout(JBUI.scale(10), 0)).apply {
            isOpaque = false
            border = JBUI.Borders.empty(8, 0)
            add(listScroll, BorderLayout.WEST)
            add(rightPane, BorderLayout.CENTER)
        }
        mainPanel.add(bodyPanel, BorderLayout.CENTER)
        mainPanel.add(buildFooter(), BorderLayout.SOUTH)

        val refreshDiff = {
            val (headerText, diffLines) = computePreviewDiff(items, list.selectedIndex, diffMode)
            diffHeaderLabel.text = headerText
            renderDiffLines(diffLinesPanel, diffLines)
            SwingUtilities.invokeLater {
                diffScroll.verticalScrollBar.value = 0
                diffScroll.horizontalScrollBar.value = 0
            }
        }
        refreshDiff()

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(mainPanel, list)
            .setFocusable(true)
            .setRequestFocus(true)
            .setMovable(false)
            .setResizable(false)
            .setCancelOnClickOutside(true)
            .setCancelOnWindowDeactivation(true)
            .addListener(object : JBPopupListener {
                override fun onClosed(event: LightweightWindowEvent) {
                    activePopup = null
                }
            })
            .createPopup()

        activePopup = popup
        list.addListSelectionListener {
            if (!it.valueIsAdjusting) refreshDiff()
        }
        list.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 2) {
                    val selected = list.selectedValue ?: return
                    if (!selected.isCurrent) {
                        popup.cancel()
                        HelixUndoTimelineService.restoreRevision(editor, selected)
                    }
                }
            }
        })
        list.addKeyListener(
            createKeyListener(
                editor = editor,
                list = list,
                diffScroll = diffScroll,
                popup = popup,
                onToggleDiffMode = {
                    diffMode = if (diffMode == DiffMode.VS_CURRENT) DiffMode.VS_PARENT else DiffMode.VS_CURRENT
                    modeLabel.text = diffMode.label
                    refreshDiff()
                },
            ),
        )
        popup.showCenteredInCurrentWindow(project)
    }

    private fun buildHeader(fileName: String, count: Int, modeLabel: JBLabel): JPanel =
        JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
            isOpaque = false
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, HelixTheme.DIVIDER_COLOR),
                JBUI.Borders.emptyBottom(6),
            )
            val title = JBLabel(HelixBundle.message("popup.undotree.title", fileName, count)).apply {
                font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
                foreground = HelixTheme.TITLE_COLOR
            }
            val rightBox = JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(8), 0)).apply {
                isOpaque = false
                add(
                    JBLabel("Mode:").apply {
                        font = JBUI.Fonts.smallFont()
                        foreground = HelixTheme.CANCEL_COLOR
                    },
                )
                add(modeLabel)
            }
            add(title, BorderLayout.WEST)
            add(rightBox, BorderLayout.EAST)
        }

    private fun createRevisionList(model: CollectionListModel<HelixRevisionEntry>): JBList<HelixRevisionEntry> =
        JBList(model).apply {
            selectionMode = ListSelectionModel.SINGLE_SELECTION
            isOpaque = false
            background = HelixTheme.TRANSPARENT
            cellRenderer = createCellRenderer()
        }

    private fun renderDiffLines(container: JPanel, lines: List<HelixDiffLine>) {
        container.removeAll()
        val scheme = EditorColorsManager.getInstance().globalScheme
        val monoFont = Font(scheme.editorFontName, Font.PLAIN, (scheme.editorFontSize - 1).coerceAtLeast(11))

        if (lines.isEmpty()) {
            container.add(
                JBLabel("  (no differences)").apply {
                    foreground = HelixTheme.ITEM_DESC_COLOR
                    font = monoFont
                    border = JBUI.Borders.empty(6)
                },
            )
        } else {
            val maxLine = lines.maxOfOrNull { maxOf(it.oldLineNum ?: 0, it.newLineNum ?: 0) } ?: 1
            val numWidth = maxLine.toString().length.coerceAtLeast(2)
            for (line in lines) {
                container.add(createDiffRow(line, numWidth, monoFont))
            }
        }
        container.revalidate()
        container.repaint()
    }

    private fun createDiffRow(line: HelixDiffLine, numWidth: Int, monoFont: Font): JPanel {
        val (bg, fg) = when (line.kind) {
            DiffLineKind.ADDED -> ADDED_BG to ADDED_FG
            DiffLineKind.REMOVED -> REMOVED_BG to REMOVED_FG
            DiffLineKind.HUNK_HEADER -> HelixTheme.KEYCAP_BG to HelixTheme.TITLE_COLOR
            DiffLineKind.CONTEXT -> HelixTheme.INPUT_BG to HelixTheme.ITEM_TEXT_COLOR
        }
        val numText = when (line.kind) {
            DiffLineKind.HUNK_HEADER -> "".padStart(numWidth)
            DiffLineKind.REMOVED -> (line.oldLineNum?.toString() ?: "").padStart(numWidth)
            DiffLineKind.ADDED, DiffLineKind.CONTEXT -> (line.newLineNum?.toString() ?: "").padStart(numWidth)
        }
        val text = if (line.kind == DiffLineKind.HUNK_HEADER) {
            line.text
        } else {
            "${line.prefix} ${line.text}"
        }

        return JPanel(BorderLayout()).apply {
            background = bg
            border = JBUI.Borders.empty(1, 6)
            maximumSize = Dimension(Int.MAX_VALUE, JBUI.scale(20))
            val content = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0)).apply {
                isOpaque = false
                add(
                    JBLabel(numText).apply {
                        foreground = HelixTheme.ITEM_DESC_COLOR
                        font = monoFont
                    },
                )
                add(
                    JBLabel(text).apply {
                        putClientProperty("html.disable", true)
                        foreground = fg
                        font = monoFont
                    },
                )
            }
            add(content, BorderLayout.WEST)
        }
    }

    private fun buildFooter(): JPanel = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(10), 0)).apply {
        isOpaque = false
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, HelixTheme.DIVIDER_COLOR),
            JBUI.Borders.emptyTop(6),
        )
        val hints = listOf(
            "j/k" to "walk",
            "J/K" to "scroll diff",
            "d" to "diff mode",
            "g/G" to "top/bottom",
            "Enter" to "restore",
            "Esc/q" to "close",
        )
        for ((key, desc) in hints) {
            add(createKeyHint(key, desc))
        }
    }

    private fun createKeyHint(key: String, desc: String): JPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
        isOpaque = false
        add(
            JBLabel(key).apply {
                isOpaque = true
                background = HelixTheme.KEYCAP_BG
                foreground = HelixTheme.KEYCAP_FG
                font = font.deriveFont(Font.BOLD, 10f)
                border = BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(HelixTheme.KEYCAP_BORDER, 1),
                    JBUI.Borders.empty(1, 4),
                )
            },
        )
        add(
            JBLabel(desc).apply {
                foreground = HelixTheme.ITEM_DESC_COLOR
                font = font.deriveFont(11f)
            },
        )
    }

    private fun createKeyListener(
        editor: Editor,
        list: JBList<HelixRevisionEntry>,
        diffScroll: JBScrollPane,
        popup: JBPopup,
        onToggleDiffMode: () -> Unit,
    ): KeyAdapter = object : KeyAdapter() {
        override fun keyPressed(e: KeyEvent) {
            if (handleNavigationKeyPressed(e, list, diffScroll, popup, editor, onToggleDiffMode)) {
                e.consume()
            }
        }

        override fun keyTyped(e: KeyEvent) {
            if (e.keyChar in charArrayOf('j', 'k', 'J', 'K', 'g', 'G', 'd', 'q')) {
                e.consume()
            }
        }
    }

    private fun handleNavigationKeyPressed(
        e: KeyEvent,
        list: JBList<HelixRevisionEntry>,
        diffScroll: JBScrollPane,
        popup: JBPopup,
        editor: Editor,
        onToggleDiffMode: () -> Unit,
    ): Boolean {
        val isCtrl = e.isControlDown
        val isShift = e.isShiftDown
        return when {
            e.keyCode == KeyEvent.VK_ESCAPE || (!isCtrl && e.keyCode == KeyEvent.VK_Q) -> {
                popup.cancel()
                true
            }

            e.keyCode == KeyEvent.VK_ENTER -> {
                val selected = list.selectedValue
                popup.cancel()
                if (selected != null && !selected.isCurrent) {
                    HelixUndoTimelineService.restoreRevision(editor, selected)
                }
                true
            }

            e.keyCode == KeyEvent.VK_D && isCtrl -> moveList(list, PAGE_STEP)

            e.keyCode == KeyEvent.VK_U && isCtrl -> moveList(list, -PAGE_STEP)

            e.keyCode == KeyEvent.VK_D && !isCtrl -> {
                onToggleDiffMode()
                true
            }

            e.keyCode == KeyEvent.VK_J && isShift -> scrollDiff(diffScroll, DIFF_SCROLL_STEP)

            e.keyCode == KeyEvent.VK_K && isShift -> scrollDiff(diffScroll, -DIFF_SCROLL_STEP)

            e.keyCode == KeyEvent.VK_DOWN || (e.keyCode == KeyEvent.VK_J && !isShift) -> moveList(list, 1)

            e.keyCode == KeyEvent.VK_UP || (e.keyCode == KeyEvent.VK_K && !isShift) -> moveList(list, -1)

            e.keyCode == KeyEvent.VK_HOME || (e.keyCode == KeyEvent.VK_G && !isShift) -> {
                if (list.model.size > 0) {
                    list.selectedIndex = 0
                    list.ensureIndexIsVisible(0)
                }
                true
            }

            e.keyCode == KeyEvent.VK_END || (e.keyCode == KeyEvent.VK_G && isShift) -> {
                val last = list.model.size - 1
                if (last >= 0) {
                    list.selectedIndex = last
                    list.ensureIndexIsVisible(last)
                }
                true
            }

            else -> false
        }
    }

    private fun moveList(list: JBList<HelixRevisionEntry>, delta: Int): Boolean {
        val size = list.model.size
        if (size == 0) return true
        val next = (list.selectedIndex + delta).coerceIn(0, size - 1)
        list.selectedIndex = next
        list.ensureIndexIsVisible(next)
        return true
    }

    private fun scrollDiff(diffScroll: JBScrollPane, deltaPx: Int): Boolean {
        val bar = diffScroll.verticalScrollBar
        val next = (bar.value + deltaPx).coerceIn(bar.minimum, bar.maximum)
        bar.value = next
        return true
    }

    private fun createCellRenderer(): ListCellRenderer<HelixRevisionEntry> =
        object : ListCellRenderer<HelixRevisionEntry> {
            private val cellPanel = object : JPanel(BorderLayout(JBUI.scale(8), 0)) {
                var isSelectedRow = false

                init {
                    isOpaque = false
                    border = JBUI.Borders.empty(4, 8, 4, 10)
                }

                override fun paintComponent(g: Graphics) {
                    if (isSelectedRow) {
                        val g2 = g.create() as Graphics2D
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                        g2.color = HelixTheme.HOVER_BG
                        g2.fillRoundRect(0, 0, width, height, JBUI.scale(6), JBUI.scale(6))
                        g2.dispose()
                    }
                    super.paintComponent(g)
                }
            }

            private val badge = KeycapBadge()
            private val titleLabel = JBLabel().apply {
                font = JBUI.Fonts.label()
                foreground = HelixTheme.ITEM_TEXT_COLOR
            }
            private val metaLabel = JBLabel().apply {
                font = JBUI.Fonts.smallFont()
                foreground = HelixTheme.ITEM_PATH_COLOR
            }
            private val textStack = JPanel().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                isOpaque = false
                add(titleLabel)
                add(metaLabel)
            }

            init {
                cellPanel.add(badge, BorderLayout.WEST)
                cellPanel.add(textStack, BorderLayout.CENTER)
            }

            override fun getListCellRendererComponent(
                list: JList<out HelixRevisionEntry>?,
                value: HelixRevisionEntry?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean,
            ): Component {
                cellPanel.isSelectedRow = isSelected
                if (value != null) {
                    badge.update(value.badgeLabel(), value.isCurrent)
                    titleLabel.text = value.label
                    metaLabel.text = "${value.formatRelativeAge()} • ${value.formatTimestamp()}"
                }
                return cellPanel
            }
        }

    private class RoundedCardPanel : JPanel(BorderLayout()) {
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
            g2.color = HelixTheme.CARD_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(12), JBUI.scale(12))
            g2.color = HelixTheme.CARD_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(12), JBUI.scale(12))
            g2.dispose()
        }
    }

    private class KeycapBadge : JPanel(BorderLayout()) {
        private var isHighlighted = false
        private val label = JBLabel("").apply {
            font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            foreground = HelixTheme.KEYCAP_FG
            border = JBUI.Borders.empty(2, 6)
        }

        init {
            isOpaque = false
            add(label, BorderLayout.CENTER)
        }

        fun update(text: String, highlighted: Boolean) {
            label.text = text
            isHighlighted = highlighted
            label.foreground = if (highlighted) HelixTheme.KEYCAP_CURRENT_FG else HelixTheme.KEYCAP_FG
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = if (isHighlighted) HelixTheme.KEYCAP_CURRENT_BG else HelixTheme.KEYCAP_BG
            g2.fillRoundRect(0, 0, width, height, JBUI.scale(4), JBUI.scale(4))
            g2.color = HelixTheme.KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, JBUI.scale(4), JBUI.scale(4))
            g2.dispose()
        }
    }
}
