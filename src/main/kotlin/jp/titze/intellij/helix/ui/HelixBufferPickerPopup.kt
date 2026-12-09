// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.fileEditor.impl.EditorHistoryManager
import com.intellij.openapi.fileEditor.impl.EditorWindow
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.CollectionListModel
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixReadAction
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
import java.io.File
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListCellRenderer
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

data class BufferPickerItem(
    val file: VirtualFile,
    val fileName: String,
    val relativePath: String,
    val isOpen: Boolean,
    val isCurrent: Boolean,
    val isModified: Boolean,
    val splitLabel: String,
    val openWindows: List<EditorWindow> = emptyList(),
) {
    val nameLower: String = fileName.lowercase()
    val pathLower: String = relativePath.lowercase()
    val statusLower: String = splitLabel.lowercase()

    fun matches(query: String): Boolean = matchesNormalized(query.trim().lowercase())

    internal fun matchesNormalized(q: String): Boolean {
        if (q.isEmpty()) return true
        if (nameLower.contains(q) || pathLower.contains(q) || statusLower.contains(q)) return true
        val tokens = q.split(" ").filter { it.isNotEmpty() }
        if (tokens.size > 1) {
            return tokens.all { pathLower.contains(it) || nameLower.contains(it) }
        }
        return isFuzzyMatch(pathLower, q)
    }

    private fun isFuzzyMatch(target: String, pattern: String): Boolean {
        var patternIdx = 0
        for (i in target.indices) {
            if (target[i] == pattern[patternIdx]) {
                patternIdx++
                if (patternIdx == pattern.length) return true
            }
        }
        return false
    }
}

object HelixBufferPickerPopup {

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

    private const val POPUP_WIDTH = 620
    private const val VISIBLE_ROWS = 12
    private const val PAGE_STEP = 6
    private const val CELL_GAP = 10
    private const val TEXT_GAP = 8

    var fileOpener: ((Editor, VirtualFile) -> Unit)? = null
    var bufferCloser: ((Project, BufferPickerItem) -> Unit)? = null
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

    fun collectBuffers(project: Project, currentEditor: Editor? = null): List<BufferPickerItem> {
        if (project.isDisposed) return emptyList()
        val docManager = FileDocumentManager.getInstance()
        val currentFile = currentEditor?.document?.let { docManager.getFile(it) }
            ?: FileEditorManager.getInstance(project).selectedFiles.firstOrNull()

        val femEx = try {
            FileEditorManagerEx.getInstanceEx(project)
        } catch (_: Throwable) {
            null
        }
        val windows = femEx?.windows?.toList().orEmpty()
        val currentWindow = femEx?.currentWindow

        val windowMap = linkedMapOf<VirtualFile, MutableList<EditorWindow>>()
        val windowIndicesMap = linkedMapOf<VirtualFile, MutableList<Int>>()

        // Put active split first so active-window files surface ahead of secondary splits
        val orderedWindows = if (currentWindow != null && currentWindow in windows) {
            listOf(currentWindow) + windows.filter { it !== currentWindow }
        } else {
            windows
        }

        for (win in orderedWindows) {
            val splitNum = windows.indexOf(win) + 1
            for (vf in win.fileList) {
                if (!vf.isValid) continue
                windowMap.getOrPut(vf) { mutableListOf() }.add(win)
                windowIndicesMap.getOrPut(vf) { mutableListOf() }.add(splitNum)
            }
        }

        // Fallback if EditorWindow list is empty (e.g., light test fixtures)
        val fallbackOpenFiles = FileEditorManager.getInstance(project).openFiles.filter { it.isValid }
        for (vf in fallbackOpenFiles) {
            windowMap.getOrPut(vf) { mutableListOf() }
        }

        val items = mutableListOf<BufferPickerItem>()
        val seenFiles = HashSet<VirtualFile>()
        val openFilesOrdered = windowMap.keys.sortedByDescending { it == currentFile }

        for (vf in openFilesOrdered) {
            if (!seenFiles.add(vf)) continue
            val wins = windowMap[vf].orEmpty()
            val indices = windowIndicesMap[vf].orEmpty()
            val isCurrent = (vf == currentFile)
            val splitLabel = formatOpenStatus(isCurrent, windows.size, indices)
            items.add(
                BufferPickerItem(
                    file = vf,
                    fileName = vf.name,
                    relativePath = resolveRelativePath(project, vf),
                    isOpen = true,
                    isCurrent = isCurrent,
                    isModified = docManager.isFileModified(vf),
                    splitLabel = splitLabel,
                    openWindows = wins,
                ),
            )
        }

        val recentFiles = try {
            EditorHistoryManager.getInstance(project).fileList.asReversed()
        } catch (_: Throwable) {
            emptyList()
        }
        for (vf in recentFiles) {
            if (!vf.isValid || !seenFiles.add(vf)) continue
            items.add(
                BufferPickerItem(
                    file = vf,
                    fileName = vf.name,
                    relativePath = resolveRelativePath(project, vf),
                    isOpen = false,
                    isCurrent = false,
                    isModified = docManager.isFileModified(vf),
                    splitLabel = "recent",
                ),
            )
        }

        return items
    }

    private fun formatOpenStatus(isCurrent: Boolean, totalWindows: Int, windowIndices: List<Int>): String = when {
        isCurrent && totalWindows > 1 && windowIndices.isNotEmpty() ->
            "active • split ${windowIndices.joinToString(",")}"

        isCurrent -> "active"

        totalWindows > 1 && windowIndices.isNotEmpty() ->
            "split ${windowIndices.joinToString(",")}"

        else -> "open"
    }

    private fun resolveRelativePath(project: Project, file: VirtualFile): String {
        val basePath = project.basePath
        val filePath = file.path
        if (!basePath.isNullOrBlank()) {
            val normalizedBase = basePath.trimEnd('/', File.separatorChar)
            val prefix = "$normalizedBase/"
            if (filePath.startsWith(prefix)) {
                return filePath.removePrefix(prefix)
            }
        }
        val parentName = file.parent?.name
        return if (!parentName.isNullOrBlank()) "$parentName/${file.name}" else file.name
    }

    fun closeBuffer(project: Project, item: BufferPickerItem): Boolean {
        if (project.isDisposed || !item.isOpen) return false
        val closer = bufferCloser
        if (closer != null) {
            closer(project, item)
            return true
        }
        if (item.openWindows.isNotEmpty()) {
            for (win in item.openWindows) {
                if (win.isFileOpen(item.file)) {
                    win.closeFile(item.file)
                }
            }
        } else {
            FileEditorManager.getInstance(project).closeFile(item.file)
        }
        return true
    }

    fun openSelectedBuffer(editor: Editor, file: VirtualFile) {
        val opener = fileOpener
        if (opener != null) {
            opener(editor, file)
        } else {
            val project = editor.project ?: return
            if (!project.isDisposed && file.isValid) {
                OpenFileDescriptor(project, file).navigate(true)
            }
        }
    }

    fun show(editor: Editor) {
        val project = editor.project ?: return
        if (project.isDisposed) return
        val initialItems = collectBuffers(project, editor)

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

        val titleLabel = JBLabel(formatHeaderTitle(initialItems)).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(13f).toFloat())
            foreground = TITLE_COLOR
            minimumSize = Dimension(0, 0)
        }
        val textField = createSearchField()
        val northPanel = JPanel(BorderLayout(0, JBUI.scale(6))).apply {
            isOpaque = false
            add(createHeaderPanel(titleLabel), BorderLayout.NORTH)
            add(createInputContainer(textField), BorderLayout.CENTER)
        }
        mainPanel.add(northPanel, BorderLayout.NORTH)

        val listModel = CollectionListModel(initialItems)
        val list = createBufferList(listModel)
        val rowHeight = HelixListUI.configureFixedRowSizing(list, VISIBLE_ROWS)
        val scrollPane = createBufferScrollPane(list, rowHeight)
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

        setupListeners(project, editor, textField, titleLabel, list, listModel, initialItems, popup)
        popup.showCenteredInCurrentWindow(project)
    }

    private fun formatHeaderTitle(items: List<BufferPickerItem>): String {
        val openCount = items.count { it.isOpen }
        return HelixBundle.message("popup.bufferPicker.title", openCount, items.size)
    }

    private fun createHeaderPanel(titleLabel: JBLabel): JPanel = JPanel(BorderLayout(JBUI.scale(8), 0)).apply {
        isOpaque = false
        val hint = JBLabel(HelixBundle.message("popup.bufferPicker.hint")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(titleLabel, BorderLayout.CENTER)
        add(hint, BorderLayout.EAST)
    }

    private fun createSearchField(): JBTextField = JBTextField().apply {
        border = BorderFactory.createEmptyBorder()
        isOpaque = false
        background = HelixTheme.TRANSPARENT
        foreground = ITEM_TEXT_COLOR
        caretColor = ITEM_TEXT_COLOR
        emptyText.text = HelixBundle.message("popup.bufferPicker.placeholder")
    }

    private fun createInputContainer(textField: JBTextField): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        val inputPanel = InputBoxPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(2, 6)
            add(textField, BorderLayout.CENTER)
        }
        add(inputPanel, BorderLayout.CENTER)
    }

    internal fun createBufferList(listModel: CollectionListModel<BufferPickerItem>): JBList<BufferPickerItem> {
        val list = HelixPopupList(listModel)
        if (listModel.size > 0) {
            list.selectedIndex = 0
        }
        list.emptyText.text = HelixBundle.message("popup.bufferPicker.empty")
        list.cellRenderer = createCellRenderer()
        return list
    }

    internal fun createBufferScrollPane(list: JBList<BufferPickerItem>, rowHeight: Int): JBScrollPane =
        HelixListUI.createSizedScrollPane(
            list = list,
            viewportWidth = JBUI.scale(POPUP_WIDTH - 28),
            visibleRows = VISIBLE_ROWS,
            rowHeight = rowHeight,
        )

    private fun createCellRenderer(): ListCellRenderer<BufferPickerItem> = object : ListCellRenderer<BufferPickerItem> {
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
        private val textPanel = JPanel(BorderLayout(JBUI.scale(TEXT_GAP), 0)).apply { isOpaque = false }
        private val nameLabel = JBLabel().apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(12f).toFloat())
            foreground = ITEM_TEXT_COLOR
        }
        private val modifiedLabel = JBLabel().apply {
            font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            foreground = TITLE_COLOR
        }
        private val westDetails = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            isOpaque = false
            minimumSize = Dimension(0, 0)
            add(nameLabel)
            add(Box.createHorizontalStrut(JBUI.scale(4)))
            add(modifiedLabel)
        }
        private val pathLabel = JBLabel().apply {
            font = JBUI.Fonts.smallFont()
            foreground = ITEM_PATH_COLOR
            horizontalAlignment = SwingConstants.RIGHT
            minimumSize = Dimension(0, 0)
        }

        init {
            cellPanel.add(badge, BorderLayout.WEST)
            textPanel.add(westDetails, BorderLayout.WEST)
            textPanel.add(pathLabel, BorderLayout.CENTER)
            cellPanel.add(textPanel, BorderLayout.CENTER)
        }

        override fun getListCellRendererComponent(
            list: JList<out BufferPickerItem>?,
            value: BufferPickerItem?,
            index: Int,
            isSelected: Boolean,
            cellHasFocus: Boolean,
        ): Component {
            cellPanel.isSelectedRow = isSelected
            if (value != null) {
                val badgeText = when {
                    value.isCurrent -> "* ${value.splitLabel}"
                    value.isOpen -> value.splitLabel
                    else -> "recent"
                }
                badge.update(badgeText, value.isCurrent)
                nameLabel.text = value.fileName
                nameLabel.foreground = if (value.isOpen) ITEM_TEXT_COLOR else ITEM_SNIPPET_COLOR
                modifiedLabel.text = if (value.isModified) "[+]" else ""

                val dir = HelixListUI.extractParentDirectory(value.relativePath)
                val occupiedLeft = badge.preferredSize.width +
                    JBUI.scale(CELL_GAP) +
                    westDetails.preferredSize.width +
                    JBUI.scale(TEXT_GAP)
                val availablePathWidth = HelixListUI.computeTrailingWidth(list, cellPanel, occupiedLeft, gapPx = 0)
                pathLabel.text = HelixListUI.fitDirectoryTail(
                    dir,
                    availablePathWidth,
                    pathLabel.getFontMetrics(pathLabel.font),
                )
                cellPanel.toolTipText = "${value.relativePath} (${value.splitLabel})"
            } else {
                badge.update("open", false)
                nameLabel.text = " "
                modifiedLabel.text = ""
                pathLabel.text = " "
                cellPanel.toolTipText = null
            }
            return cellPanel
        }
    }

    private fun createFooterPanel(): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = JBUI.Borders.empty(8, 4, 4, 4)
        val instructions = JBLabel(HelixBundle.message("popup.bufferPicker.footer")).apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(instructions, BorderLayout.WEST)
    }

    private fun setupListeners(
        project: Project,
        editor: Editor,
        textField: JBTextField,
        titleLabel: JBLabel,
        list: JBList<BufferPickerItem>,
        listModel: CollectionListModel<BufferPickerItem>,
        initialItems: List<BufferPickerItem>,
        popup: JBPopup,
    ) {
        var allItems = initialItems
        var lastQuery: String? = null

        fun applyFilter(force: Boolean = false) {
            val q = textField.text.trim()
            if (!force && q == lastQuery) return
            lastQuery = q
            val qLower = q.lowercase()
            val filtered = if (qLower.isEmpty()) allItems else allItems.filter { it.matchesNormalized(qLower) }
            listModel.replaceAll(filtered)
            if (listModel.size > 0) {
                list.selectedIndex = 0
                list.ensureIndexIsVisible(0)
            }
        }

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = applyFilter(force = false)
            override fun removeUpdate(e: DocumentEvent?) = applyFilter(force = false)
            override fun changedUpdate(e: DocumentEvent?) = applyFilter(force = false)
        })

        val selectCurrent = {
            val selected = list.selectedValue
            popup.cancel()
            if (selected != null) {
                HelixReadAction.runWriteIntent {
                    openSelectedBuffer(editor, selected.file)
                }
            }
        }

        val closeSelected = {
            val selected = list.selectedValue
            val prevIndex = list.selectedIndex
            if (selected != null) {
                HelixReadAction.runWriteIntent {
                    if (closeBuffer(project, selected)) {
                        allItems = collectBuffers(project, editor)
                        titleLabel.text = formatHeaderTitle(allItems)
                        applyFilter(force = true)
                        if (listModel.size > 0) {
                            val targetIdx = prevIndex.coerceIn(0, listModel.size - 1)
                            list.selectedIndex = targetIdx
                            list.ensureIndexIsVisible(targetIdx)
                        }
                    }
                }
            }
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.isControlDown && e.keyCode == KeyEvent.VK_D) {
                    closeSelected()
                    e.consume()
                    return
                }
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
        list: JBList<BufferPickerItem>,
        listModel: CollectionListModel<BufferPickerItem>,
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
        list: JBList<BufferPickerItem>,
        listModel: CollectionListModel<BufferPickerItem>,
        delta: Int,
    ) {
        if (listModel.size == 0) return
        val next = (list.selectedIndex + delta).coerceIn(0, listModel.size - 1)
        list.selectedIndex = next
        list.ensureIndexIsVisible(next)
    }
}
