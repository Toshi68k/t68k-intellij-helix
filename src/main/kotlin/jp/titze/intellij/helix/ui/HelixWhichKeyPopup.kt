// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.openapi.wm.WindowManager
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.macro.HelixMacroExecutor
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.settings.WhichKeyColumnLayout
import jp.titze.intellij.helix.settings.WhichKeyHintMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowGuard
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Cursor
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingUtilities

object HelixWhichKeyPopup {
    private var activePopup: JBPopup? = null
    private var currentPrefix: String? = null
    private var activeHost: WhichKeyHost? = null
    private var onToggleHintAction: (() -> Unit)? = null

    fun toggleHintMode(): Boolean {
        val action = onToggleHintAction ?: return false
        action.invoke()
        return true
    }

    // Theme-adaptive colors matching the modern keycap design
    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val DIVIDER_COLOR get() = HelixTheme.DIVIDER_COLOR
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR
    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG
    private val KEYCAP_SUBMENU_BG get() = HelixTheme.KEYCAP_SUBMENU_BG
    private val KEYCAP_SUBMENU_BORDER get() = HelixTheme.KEYCAP_SUBMENU_BORDER
    private val KEYCAP_SUBMENU_FG get() = HelixTheme.KEYCAP_SUBMENU_FG
    private val ITEM_TEXT_COLOR get() = HelixTheme.ITEM_TEXT_COLOR
    private val ITEM_DESC_COLOR get() = HelixTheme.ITEM_DESC_COLOR
    private val HOVER_BG get() = HelixTheme.HOVER_BG

    @Volatile
    internal var isShowingInTest: Boolean = false

    @Volatile
    internal var isHandlingSelection: Boolean = false

    fun isShowing(prefix: String? = null): Boolean {
        if (isShowingInTest) {
            return prefix == null || currentPrefix == prefix
        }
        val popup = activePopup ?: return false
        if (popup.isDisposed || !popup.isVisible) return false
        return prefix == null || currentPrefix == prefix
    }

    fun cancelActive(): Boolean {
        if (isShowingInTest) {
            val host = activeHost
            isShowingInTest = false
            currentPrefix = null
            activeHost = null
            onToggleHintAction = null
            host?.onExplicitCancel()
            return true
        }
        val popup = activePopup
        val host = activeHost
        if (popup != null && !popup.isDisposed) {
            popup.cancel()
            hide()
            host?.onExplicitCancel()
            return true
        }
        return false
    }

    fun hide() {
        val app = ApplicationManager.getApplication()
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { hide() }
            return
        }

        isShowingInTest = false
        currentPrefix = null
        activeHost = null
        onToggleHintAction = null
        val popup = activePopup
        activePopup = null
        popup?.cancel()
    }

    fun show(editor: Editor, prefix: String) {
        val mode = HelixStateManager.getOrCreate(editor).mode
        val (title, items) = HelixWhichKeyMenus.getMenu(prefix, mode, editor) ?: return
        showWithHost(prefix, title, items, EditorHost(editor))
    }

    fun showForComponent(
        anchorComponent: JComponent,
        prefix: String,
        title: String,
        items: List<WhichKeyItem>,
        onSelectChar: (Char) -> Boolean,
        onCancel: () -> Unit = {},
    ) {
        val host = ComponentHost(anchorComponent, onSelectChar, onCancel)
        showWithHost(prefix, title, items, host)
    }

    private fun showWithHost(prefix: String, title: String, items: List<WhichKeyItem>, host: WhichKeyHost) {
        val settings = HelixSettings.instance
        if (!settings.enableWhichKeyPopups || HelixMacroExecutor.isExecutingMacro) {
            return
        }

        val app = ApplicationManager.getApplication()
        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
            isShowingInTest = true
            currentPrefix = prefix
            activeHost = host
            return
        }

        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { showWithHost(prefix, title, items, host) }
            return
        }

        if (isShowing(prefix)) {
            return
        }

        hide()
        currentPrefix = prefix
        activeHost = host

        val posComp = host.positionComponent
        val visibleRect = (posComp as? JComponent)?.visibleRect
            ?: Rectangle(0, 0, posComp.width, posComp.height)
        val viewWidth = if (visibleRect.width > 0) visibleRect.width else posComp.width
        val viewHeight = if (visibleRect.height > 0) visibleRect.height else posComp.height

        val maxAvailableHeight = if (viewHeight > 0) viewHeight - JBUI.scale(40) else 600
        val panel = createWhichKeyPanelInternal(title, items, host, maxAvailableHeight, viewWidth)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(panel, panel)
            .setRequestFocus(true)
            .setFocusable(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(true)
            .setShowBorder(false)
            .setShowShadow(true)
            .createPopup()

        activePopup = popup

        popup.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                if (activePopup === popup) {
                    activePopup = null
                    currentPrefix = null
                    activeHost = null
                    onToggleHintAction = null
                }
                if (!isHandlingSelection) {
                    HelixReadAction.runWriteIntent {
                        host.onClosedWithoutSelection()
                    }
                }
            }
        })

        if (posComp.isShowing && viewWidth > 0 && viewHeight > 0) {
            val prefSize = panel.preferredSize
            val pos = calculatePopupPosition(
                viewWidth = viewWidth,
                viewHeight = viewHeight,
                prefWidth = prefSize.width,
                prefHeight = prefSize.height,
                visibleX = visibleRect.x,
                visibleY = visibleRect.y,
            )
            popup.show(RelativePoint(posComp, pos))
        } else {
            host.showInBestPosition(popup)
        }
    }

    internal fun calculatePopupPosition(
        viewWidth: Int,
        viewHeight: Int,
        prefWidth: Int,
        prefHeight: Int,
        visibleX: Int,
        visibleY: Int,
        marginX: Int = 20,
        marginY: Int = 20,
    ): Point {
        val scaledMarginX = JBUI.scale(marginX)
        val scaledMarginY = JBUI.scale(marginY)
        val targetX = visibleX + (viewWidth - prefWidth - scaledMarginX).coerceAtLeast(0)
        val targetY = visibleY + (viewHeight - prefHeight - scaledMarginY).coerceAtLeast(0)
        return Point(targetX, targetY)
    }

    internal fun createWhichKeyPanel(
        title: String,
        items: List<WhichKeyItem>,
        editor: Editor,
        maxHeight: Int = 600,
        maxWidth: Int = 0,
    ): JPanel = createWhichKeyPanelInternal(title, items, EditorHost(editor), maxHeight, maxWidth)

    private fun createWhichKeyPanelInternal(
        title: String,
        items: List<WhichKeyItem>,
        host: WhichKeyHost,
        maxHeight: Int = 600,
        maxWidth: Int = 0,
    ): JPanel {
        val settings = HelixSettings.instance
        val effectiveWidth = resolveEffectiveWidth(maxWidth, host.positionComponent)
        val (numColumns, cardMinWidth) = computeColumnAllocationForWidth(settings, items.size, effectiveWidth)
        val mainPanel = RoundedCardPanel(BorderLayout(), minWidth = cardMinWidth).apply {
            isFocusable = true
            focusTraversalKeysEnabled = false
        }

        var activeHintMode = settings.whichKeyHintMode

        val headerPanel = JPanel(BorderLayout(JBUI.scale(12), 0)).apply {
            isOpaque = false
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, DIVIDER_COLOR),
                JBUI.Borders.empty(8, 12, 6, 12),
            )
        }

        val titleLabel = JBLabel(title).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(11.5f).toFloat())
            foreground = TITLE_COLOR
        }
        headerPanel.add(titleLabel, BorderLayout.WEST)

        fun hintBadgeText(mode: WhichKeyHintMode) = if (mode == WhichKeyHintMode.HELIX_COMMAND) {
            HelixBundle.message("whichKey.badge.helix")
        } else {
            HelixBundle.message("whichKey.badge.intellij")
        }

        val toggleModeLabel = JBLabel(hintBadgeText(activeHintMode)).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(9.5f).toFloat())
            foreground = TITLE_COLOR
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            toolTipText = HelixBundle.message("whichKey.tooltip.toggleMode")
        }

        val cancelLabel = JBLabel(HelixBundle.message("popup.hint.escToCancel")).apply {
            font = JBUI.Fonts.label().deriveFont(Font.BOLD, JBUI.scaleFontSize(9.5f).toFloat())
            foreground = CANCEL_COLOR
        }

        val rightHeaderPanel = JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(10), 0)).apply {
            isOpaque = false
            add(toggleModeLabel)
            add(cancelLabel)
        }
        headerPanel.add(rightHeaderPanel, BorderLayout.EAST)
        mainPanel.add(headerPanel, BorderLayout.NORTH)

        val allRows = mutableListOf<WhichKeyRow>()

        fun toggleHintMode() {
            activeHintMode = if (activeHintMode == WhichKeyHintMode.HELIX_COMMAND) {
                WhichKeyHintMode.INTELLIJ_ACTION
            } else {
                WhichKeyHintMode.HELIX_COMMAND
            }
            toggleModeLabel.text = hintBadgeText(activeHintMode)
            allRows.forEach { it.updateHintMode(activeHintMode) }
            mainPanel.revalidate()
            mainPanel.repaint()
        }

        onToggleHintAction = { toggleHintMode() }

        mainPanel.registerKeyboardAction(
            { toggleHintMode() },
            javax.swing.KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )

        toggleModeLabel.addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                toggleHintMode()
            }
        })

        val itemsPanel = createItemsPanel(items, numColumns, activeHintMode, host, allRows)
        val scrollPane = com.intellij.ui.components.JBScrollPane(itemsPanel).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBar.unitIncrement = JBUI.scale(16)
            verticalScrollBar.blockIncrement = JBUI.scale(80)
        }
        HelixScrollBarUI.apply(scrollPane)

        val prefItemsHeight = itemsPanel.preferredSize.height
        val headerHeight = headerPanel.preferredSize.height
        val totalPreferredHeight = prefItemsHeight + headerHeight + JBUI.scale(10)

        if (totalPreferredHeight > maxHeight) {
            val footerPanel = createFooterPanel()
            val footerHeight = footerPanel.preferredSize.height
            val boundedScrollHeight = maxHeight - headerHeight - footerHeight - JBUI.scale(10)
            val scrollBarWidth = scrollPane.verticalScrollBar.preferredSize.width
            scrollPane.preferredSize = java.awt.Dimension(
                itemsPanel.preferredSize.width + scrollBarWidth,
                boundedScrollHeight.coerceAtLeast(JBUI.scale(150)),
            )
            mainPanel.add(footerPanel, BorderLayout.SOUTH)
        }

        mainPanel.add(scrollPane, BorderLayout.CENTER)

        mainPanel.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ESCAPE) {
                    HelixReadAction.runWriteIntent {
                        host.onEscPressed { hide() }
                    }
                    e.consume()
                    return
                }

                if (e.keyCode == KeyEvent.VK_TAB) {
                    toggleHintMode()
                    e.consume()
                    return
                }

                handleNavigationKeys(e, scrollPane)
                if (e.isConsumed) return

                if (e.isControlDown && isWindowPrefixActive()) {
                    handleWindowCtrlChords(e, host)
                }
            }

            override fun keyTyped(e: KeyEvent) {
                val ch = e.keyChar
                if (ch != KeyEvent.CHAR_UNDEFINED && ch != '\u001B' && ch != '\t') {
                    isHandlingSelection = true
                    try {
                        HelixReadAction.runWriteIntent {
                            host.handleTypedChar(ch) { hide() }
                        }
                    } finally {
                        isHandlingSelection = false
                    }
                    e.consume()
                }
            }
        })

        return mainPanel
    }

    private fun resolveEffectiveWidth(maxWidth: Int, component: Component): Int = if (maxWidth > 0) {
        maxWidth
    } else {
        val visibleRect = (component as? JComponent)?.visibleRect
            ?: Rectangle(0, 0, component.width, component.height)
        if (visibleRect.width > 0) visibleRect.width else component.width
    }

    private fun computeColumnAllocationForWidth(
        settings: HelixSettings,
        itemsSize: Int,
        effectiveWidth: Int,
    ): Pair<Int, Int> {
        val layoutPreference = settings.whichKeyColumnLayout
        val maxAllowedCols = layoutPreference.maxColumns

        val widthSupportedCols = if (effectiveWidth > 0) {
            when {
                effectiveWidth >= JBUI.scale(1160) -> 4
                effectiveWidth >= JBUI.scale(760) -> 3
                effectiveWidth >= JBUI.scale(520) -> 2
                else -> 1
            }
        } else {
            maxAllowedCols
        }

        val upperColBound = minOf(maxAllowedCols, widthSupportedCols)

        val prefRows = settings.whichKeyMaxRows
        val numColumns = if (prefRows > 0) {
            val needed = (itemsSize + prefRows - 1) / prefRows
            needed.coerceIn(1, upperColBound)
        } else if (layoutPreference == WhichKeyColumnLayout.FOUR_COLUMNS) {
            when {
                upperColBound >= 4 && itemsSize > 24 -> 4
                upperColBound >= 3 && itemsSize > 18 -> 3
                upperColBound >= 2 && itemsSize > 8 -> 2
                else -> 1
            }
        } else {
            val targetMax = minOf(upperColBound, 3)
            when {
                targetMax >= 3 && itemsSize > 18 -> 3
                targetMax >= 2 && itemsSize > 8 -> 2
                else -> 1
            }
        }
        val cardMinWidth = when (numColumns) {
            4 -> JBUI.scale(1080)
            3 -> JBUI.scale(760)
            2 -> JBUI.scale(520)
            else -> JBUI.scale(280)
        }
        return numColumns to cardMinWidth
    }

    private fun createItemsPanel(
        items: List<WhichKeyItem>,
        numColumns: Int,
        activeHintMode: WhichKeyHintMode,
        host: WhichKeyHost,
        allRows: MutableList<WhichKeyRow>,
    ): JPanel {
        fun createRow(item: WhichKeyItem): JPanel {
            val row = WhichKeyRow(item, activeHintMode) {
                if (item.key.contains("-")) return@WhichKeyRow
                isHandlingSelection = true
                try {
                    HelixReadAction.runWriteIntent {
                        host.handleItemClick(item) { hide() }
                    }
                } finally {
                    isHandlingSelection = false
                }
            }
            allRows.add(row)
            return row
        }

        val itemsPanel = JPanel().apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 6, 6, 6)
        }

        val rowsPerCol = (items.size + numColumns - 1) / numColumns
        if (numColumns == 1) {
            itemsPanel.layout = javax.swing.BoxLayout(itemsPanel, javax.swing.BoxLayout.Y_AXIS)
            for (item in items) {
                itemsPanel.add(createRow(item))
                itemsPanel.add(javax.swing.Box.createVerticalStrut(JBUI.scale(1)))
            }
        } else {
            itemsPanel.layout = java.awt.GridLayout(1, numColumns, JBUI.scale(10), 0)
            for (col in 0 until numColumns) {
                val colPanel = JPanel().apply {
                    layout = javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)
                    isOpaque = false
                }
                val start = col * rowsPerCol
                val end = minOf(start + rowsPerCol, items.size)
                if (start < items.size) {
                    for (item in items.subList(start, end)) {
                        colPanel.add(createRow(item))
                        colPanel.add(javax.swing.Box.createVerticalStrut(JBUI.scale(1)))
                    }
                }
                itemsPanel.add(colPanel)
            }
        }
        return itemsPanel
    }

    private fun createFooterPanel(): JPanel = JPanel(BorderLayout()).apply {
        isOpaque = false
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, DIVIDER_COLOR),
            JBUI.Borders.empty(6, 14),
        )
        val hint = JBLabel("Tab: toggle hint | ↑/↓: scroll | PgUp/PgDn: page").apply {
            font = JBUI.Fonts.smallFont()
            foreground = CANCEL_COLOR
        }
        add(hint, BorderLayout.WEST)
    }

    private fun handleNavigationKeys(e: KeyEvent, scrollPane: com.intellij.ui.components.JBScrollPane) {
        val scrollBar = scrollPane.verticalScrollBar
        when (e.keyCode) {
            KeyEvent.VK_DOWN -> {
                scrollBar.value = (scrollBar.value + scrollBar.unitIncrement * 2)
                    .coerceAtMost(scrollBar.maximum - scrollBar.visibleAmount)
                e.consume()
            }

            KeyEvent.VK_UP -> {
                scrollBar.value = (scrollBar.value - scrollBar.unitIncrement * 2).coerceAtLeast(0)
                e.consume()
            }

            KeyEvent.VK_PAGE_DOWN -> {
                scrollBar.value = (scrollBar.value + scrollBar.blockIncrement)
                    .coerceAtMost(scrollBar.maximum - scrollBar.visibleAmount)
                e.consume()
            }

            KeyEvent.VK_PAGE_UP -> {
                scrollBar.value = (scrollBar.value - scrollBar.blockIncrement).coerceAtLeast(0)
                e.consume()
            }

            KeyEvent.VK_HOME -> {
                scrollBar.value = 0
                e.consume()
            }

            KeyEvent.VK_END -> {
                scrollBar.value = scrollBar.maximum - scrollBar.visibleAmount
                e.consume()
            }
        }

        if (!e.isConsumed && e.isControlDown) {
            if (e.keyCode == KeyEvent.VK_D) {
                scrollBar.value = (scrollBar.value + scrollBar.blockIncrement / 2)
                    .coerceAtMost(scrollBar.maximum - scrollBar.visibleAmount)
                e.consume()
            } else if (e.keyCode == KeyEvent.VK_U) {
                scrollBar.value = (scrollBar.value - scrollBar.blockIncrement / 2).coerceAtLeast(0)
                e.consume()
            }
        }
    }

    private fun handleWindowCtrlChords(e: KeyEvent, host: WhichKeyHost) {
        val ch = when (e.keyCode) {
            KeyEvent.VK_V -> 'v'
            KeyEvent.VK_S -> 's'
            KeyEvent.VK_F -> if (e.isShiftDown) 'F' else 'f'
            KeyEvent.VK_T -> if (e.isShiftDown) 'T' else 't'
            KeyEvent.VK_H -> if (e.isShiftDown) 'H' else 'h'
            KeyEvent.VK_J -> if (e.isShiftDown) 'J' else 'j'
            KeyEvent.VK_K -> if (e.isShiftDown) 'K' else 'k'
            KeyEvent.VK_L -> if (e.isShiftDown) 'L' else 'l'
            KeyEvent.VK_W -> if (e.isShiftDown) 'W' else 'w'
            KeyEvent.VK_Q -> 'q'
            KeyEvent.VK_C -> 'c'
            KeyEvent.VK_O -> 'o'
            else -> null
        }
        if (ch != null) {
            isHandlingSelection = true
            try {
                HelixReadAction.runWriteIntent {
                    host.handleWindowCtrlChord(ch) { hide() }
                }
            } finally {
                isHandlingSelection = false
            }
            e.consume()
        }
    }

    private class RoundedCardPanel(layout: java.awt.LayoutManager, private val minWidth: Int = JBUI.scale(290)) :
        JPanel(layout) {
        init {
            isOpaque = false
        }

        override fun getPreferredSize(): java.awt.Dimension {
            val pref = super.getPreferredSize()
            return java.awt.Dimension(maxOf(pref.width, minWidth), pref.height)
        }

        override fun paintComponent(g: java.awt.Graphics) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            val arc = JBUI.scale(12)
            g2.color = CARD_BG
            g2.fillRoundRect(0, 0, width, height, arc, arc)
            g2.color = CARD_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private class KeycapBadge(key: String, private val isSubmenu: Boolean = false) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
            val label = JBLabel(key, javax.swing.SwingConstants.CENTER)
            label.font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(10.5f))
            label.foreground = if (isSubmenu) KEYCAP_SUBMENU_FG else KEYCAP_FG
            add(label, BorderLayout.CENTER)
            border = JBUI.Borders.empty(1, 4)
        }

        override fun getPreferredSize(): java.awt.Dimension {
            val pref = super.getPreferredSize()
            val minWidth = JBUI.scale(20)
            val h = JBUI.scale(20)
            return java.awt.Dimension(maxOf(pref.width, minWidth), h)
        }

        override fun paintComponent(g: java.awt.Graphics) {
            val g2 = g.create() as java.awt.Graphics2D
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
            val arc = JBUI.scale(6)
            g2.color = if (isSubmenu) KEYCAP_SUBMENU_BG else KEYCAP_BG
            g2.fillRoundRect(0, 0, width, height, arc, arc)
            g2.color = if (isSubmenu) KEYCAP_SUBMENU_BORDER else KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private class WhichKeyRow(val item: WhichKeyItem, initialMode: WhichKeyHintMode, val onClick: () -> Unit) :
        JPanel(BorderLayout(JBUI.scale(8), 0)) {
        private var isHovered = false
        private val descLabel = JBLabel().apply {
            font = if (item.snippet != null) {
                Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11f))
            } else {
                JBUI.Fonts.smallFont()
            }
            foreground = if (item.snippet != null) {
                if (item.snippet.startsWith("(") && item.snippet.endsWith(")")) {
                    CANCEL_COLOR
                } else {
                    HelixTheme.ITEM_SNIPPET_COLOR
                }
            } else {
                ITEM_DESC_COLOR
            }
            border = JBUI.Borders.emptyLeft(6)
        }

        init {
            isOpaque = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            border = JBUI.Borders.empty(2, 6)

            val badge = KeycapBadge(item.key, isSubmenu = item.isSubmenu)
            add(badge, BorderLayout.WEST)

            val textPanel = JPanel(BorderLayout())
            textPanel.isOpaque = false

            val label = JBLabel(item.label)
            label.font = JBUI.Fonts.label().deriveFont(Font.PLAIN, JBUI.scaleFontSize(11.5f).toFloat())
            label.foreground = ITEM_TEXT_COLOR
            textPanel.add(label, BorderLayout.WEST)
            textPanel.add(descLabel, BorderLayout.EAST)

            add(textPanel, BorderLayout.CENTER)
            updateHintMode(initialMode)

            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) {
                    isHovered = true
                    repaint()
                }

                override fun mouseExited(e: MouseEvent) {
                    isHovered = false
                    repaint()
                }

                override fun mouseClicked(e: MouseEvent) {
                    onClick()
                }
            })
        }

        fun updateHintMode(mode: WhichKeyHintMode) {
            val text = when {
                item.snippet != null -> item.snippet
                mode == WhichKeyHintMode.HELIX_COMMAND -> item.helixCommand
                else -> item.intelliJAction.ifEmpty { item.helixCommand }
            }
            descLabel.text = text
            descLabel.isVisible = text.isNotEmpty() && text != item.label
            if (item.snippet != null) {
                descLabel.font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(11f))
                descLabel.foreground = if (item.snippet.startsWith("(") && item.snippet.endsWith(")")) {
                    CANCEL_COLOR
                } else {
                    HelixTheme.ITEM_SNIPPET_COLOR
                }
            }

            toolTipText = when {
                item.snippet != null -> "${item.label}: ${item.snippet}"
                item.intelliJAction.isNotEmpty() -> "IntelliJ Action: ${item.intelliJAction} (${item.helixCommand})"
                item.helixCommand.isNotEmpty() -> "Helix Command: ${item.helixCommand}"
                else -> item.label
            }
            revalidate()
            repaint()
        }

        override fun paintComponent(g: java.awt.Graphics) {
            if (isHovered) {
                val g2 = g.create() as java.awt.Graphics2D
                g2.setRenderingHint(
                    java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON,
                )
                g2.color = HOVER_BG
                g2.fillRoundRect(0, 0, width, height, JBUI.scale(6), JBUI.scale(6))
                g2.dispose()
            }
            super.paintComponent(g)
        }
    }

    private sealed interface WhichKeyHost {
        val project: Project?
        val positionComponent: Component

        fun showInBestPosition(popup: JBPopup)

        fun onClosedWithoutSelection()

        fun onExplicitCancel()

        fun onEscPressed(hidePopup: () -> Unit)

        fun handleWindowCtrlChord(ch: Char, hidePopup: () -> Unit)

        fun handleTypedChar(ch: Char, hidePopup: () -> Unit)

        fun handleItemClick(item: WhichKeyItem, hidePopup: () -> Unit)
    }

    private class EditorHost(val editor: Editor) : WhichKeyHost {
        override val project: Project? get() = editor.project
        override val positionComponent: Component get() = editor.component

        override fun showInBestPosition(popup: JBPopup) {
            val proj = project
            if (proj != null) {
                popup.showCenteredInCurrentWindow(proj)
            } else {
                popup.showInBestPositionFor(editor)
            }
        }

        override fun onClosedWithoutSelection() {
            clearEditorState()
        }

        override fun onExplicitCancel() {
            clearEditorState()
            if (!editor.isDisposed) {
                editor.contentComponent.requestFocusInWindow()
            }
        }

        override fun onEscPressed(hidePopup: () -> Unit) {
            clearEditorState()
            hidePopup()
        }

        override fun handleWindowCtrlChord(ch: Char, hidePopup: () -> Unit) {
            hidePopup()
            HelixKeyHandler.handleKey(ch, editor)
        }

        override fun handleTypedChar(ch: Char, hidePopup: () -> Unit) {
            executeEditorKey(ch, hidePopup)
        }

        override fun handleItemClick(item: WhichKeyItem, hidePopup: () -> Unit) {
            if (item.key.contains("-")) return
            val triggerChar = if (item.key.equals("Space", ignoreCase = true)) ' ' else item.key[0]
            executeEditorKey(triggerChar, hidePopup)
        }

        private fun executeEditorKey(ch: Char, hidePopup: () -> Unit) {
            val state = HelixStateManager.getOrCreate(editor)
            val inStickyView = state.pendingSequence == "Z"
            if (!inStickyView) {
                hidePopup()
            }
            val handled = HelixKeyHandler.handleKey(ch, editor)
            if (inStickyView && (!handled || state.pendingSequence != "Z")) {
                hidePopup()
            }
        }

        private fun clearEditorState() {
            if (editor.isDisposed) return
            val state = HelixStateManager.getOrCreate(editor)
            state.clearPendingSequence()
            state.clearCount()
        }
    }

    private class ComponentHost(
        private val anchorComponent: JComponent,
        private val onSelectChar: (Char) -> Boolean,
        private val onCancel: () -> Unit,
    ) : WhichKeyHost {
        override val project: Project?
            get() = HelixToolWindowGuard.findProjectForComponent(anchorComponent)

        override val positionComponent: Component
            get() {
                val rootPane = SwingUtilities.getRootPane(anchorComponent)
                if (rootPane != null && rootPane.isShowing) return rootPane
                val proj = project
                val frame = if (proj != null && !proj.isDisposed) {
                    WindowManager.getInstance().getFrame(proj)
                } else {
                    null
                }
                return frame?.rootPane ?: anchorComponent
            }

        override fun showInBestPosition(popup: JBPopup) {
            val proj = project
            if (proj != null && !proj.isDisposed) {
                popup.showCenteredInCurrentWindow(proj)
            } else {
                val win = SwingUtilities.getWindowAncestor(anchorComponent)
                if (win != null) {
                    popup.showInCenterOf(win)
                } else {
                    popup.showInCenterOf(anchorComponent)
                }
            }
        }

        override fun onClosedWithoutSelection() {
            onCancel()
        }

        override fun onExplicitCancel() {
            onCancel()
            anchorComponent.requestFocusInWindow()
        }

        override fun onEscPressed(hidePopup: () -> Unit) {
            onCancel()
            hidePopup()
            anchorComponent.requestFocusInWindow()
        }

        override fun handleWindowCtrlChord(ch: Char, hidePopup: () -> Unit) {
            hidePopup()
            onSelectChar(ch)
        }

        override fun handleTypedChar(ch: Char, hidePopup: () -> Unit) {
            hidePopup()
            onSelectChar(ch)
        }

        override fun handleItemClick(item: WhichKeyItem, hidePopup: () -> Unit) {
            if (item.key.contains("-")) return
            val triggerChar = if (item.key.equals("Space", ignoreCase = true)) ' ' else item.key[0]
            hidePopup()
            onSelectChar(triggerChar)
        }
    }

    private fun isWindowPrefixActive(): Boolean =
        currentPrefix == "C-w" || currentPrefix == HelixToolWindowSwitcher.WINDOW_PREFIX
}
