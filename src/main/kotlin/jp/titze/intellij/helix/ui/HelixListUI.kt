// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.ui.JBColor
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FontMetrics
import java.awt.Rectangle
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.ListModel
import javax.swing.ListSelectionModel
import javax.swing.ScrollPaneConstants
import javax.swing.SwingConstants
import javax.swing.plaf.basic.BasicListUI
import kotlin.math.max

/**
 * Custom ListUI for [JBList] instances within Helix floating card popups
 * (Command Palette, File Picker, Buffer Picker, Diagnostics Picker, Jumplist, Registers, Macros).
 *
 * Background:
 * By default, [JBList.setUI] detects standard [BasicListUI] and replaces it with
 * `com.intellij.ui.components.WideSelectionListUI`. In `WideSelectionListUI.paintCell`,
 * the entire bounding rectangle of any selected row is filled with the active IDE theme's
 * selection background (`RenderingUtil.getSelectionBackground(list)` - which is light gray / white
 * on Light IDE themes) before invoking the cell renderer.
 *
 * When the Helix custom row renderer renders its rounded selection pill ([java.awt.Graphics2D.fillRoundRect]),
 * the sharp 90-degree corners of the underlying `WideSelectionListUI` fill peek out past the 6px rounded
 * corners, creating four unwanted white / light dot artifacts.
 *
 * Subclassing [BasicListUI] bypasses `JBList`'s `WideSelectionListUI` substitution because
 * `ui.javaClass != BasicListUI::class.java`. Standard [BasicListUI] does not paint an opaque
 * rectangular background behind the renderer, allowing the renderer's own smooth rounded selection
 * pill to render cleanly with zero corner artifacts—using 100% public Java SE Swing API and no
 * internal JetBrains APIs.
 */
class HelixListUI : BasicListUI() {

    companion object {
        val TRANSPARENT: JBColor = HelixTheme.TRANSPARENT

        fun install(list: JBList<*>) {
            list.setUI(HelixListUI())
            list.selectionBackground = TRANSPARENT
            list.setExpandableItemsEnabled(false)
            list.border = JBUI.Borders.empty()
        }

        /**
         * Measures a uniform cell height for [list] using [sampleItem] (or the first model element)
         * and configures `fixedCellHeight` and `visibleRowCount` so the scroll viewport always fits an
         * exact integer number of rows without clipping the bottom row.
         */
        fun <T> configureFixedRowSizing(
            list: JBList<T>,
            visibleRows: Int,
            sampleItem: T? = if (list.model.size > 0) list.model.getElementAt(0) else null,
            minRowHeight: Int = JBUI.scale(26),
        ): Int {
            val renderer = list.cellRenderer
            val measuredHeight = if (renderer != null) {
                renderer.getListCellRendererComponent(list, sampleItem, 0, false, false).preferredSize.height
            } else {
                minRowHeight
            }
            val rowHeight = max(measuredHeight, minRowHeight)
            list.fixedCellHeight = rowHeight
            list.visibleRowCount = visibleRows
            return rowHeight
        }

        /**
         * Creates a transparent [JBScrollPane] whose preferred height fits [visibleRows] * [rowHeight]
         * cleanly inside [borderInsets], keeping horizontal scrolling disabled.
         */
        fun createSizedScrollPane(
            list: JBList<*>,
            viewportWidth: Int,
            visibleRows: Int,
            rowHeight: Int,
            verticalPad: Int = 4,
            horizontalPad: Int = 6,
        ): JBScrollPane {
            val scrollPane = JBScrollPane(list).apply {
                border = JBUI.Borders.empty(verticalPad, horizontalPad)
                horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            }
            val insets = scrollPane.insets
            val viewportHeight = rowHeight * visibleRows
            scrollPane.preferredSize = Dimension(
                viewportWidth + insets.left + insets.right,
                viewportHeight + insets.top + insets.bottom,
            )
            HelixScrollBarUI.apply(scrollPane, list)
            return scrollPane
        }

        fun extractParentDirectory(relativePath: String): String {
            val slashIdx = relativePath.lastIndexOf('/')
            return if (slashIdx > 0) relativePath.substring(0, slashIdx) else ""
        }

        fun computeTrailingWidth(list: JList<*>?, cellPanel: JComponent, occupiedLeftPx: Int, gapPx: Int): Int {
            if (list == null || list.width <= 0) return -1
            val listInsets = list.insets
            val cellInsets = cellPanel.insets
            val rowWidth = list.width - listInsets.left - listInsets.right
            return (rowWidth - cellInsets.left - cellInsets.right - occupiedLeftPx - gapPx).coerceAtLeast(0)
        }

        fun fitDirectoryTail(dir: String, maxWidthPx: Int, fm: FontMetrics): String {
            if (dir.isEmpty()) return ""
            if (maxWidthPx < 0) return dir
            if (maxWidthPx == 0) return ""
            if (fm.stringWidth(dir) <= maxWidthPx) return dir

            val ellipsis = "…/"
            val segments = dir.split('/').filter { it.isNotEmpty() }
            for (start in 1 until segments.size) {
                val candidate = ellipsis + segments.subList(start, segments.size).joinToString("/")
                if (fm.stringWidth(candidate) <= maxWidthPx) return candidate
            }

            val last = segments.lastOrNull() ?: dir
            var trimmed = last
            while (trimmed.length > 1 && fm.stringWidth("…$trimmed") > maxWidthPx) {
                trimmed = trimmed.drop(1)
            }
            val candidate = "…$trimmed"
            return if (fm.stringWidth(candidate) <= maxWidthPx) candidate else ""
        }
    }
}

/**
 * Viewport-tracking [JBList] for Helix floating picker popups.
 * Forces the list width to track the enclosing viewport so wide rows never overflow horizontally,
 * disables IntelliJ's external `ExpandableItemsHandler` hover box, and scrolls by whole-row units.
 */
class HelixPopupList<T>(model: ListModel<T>) : JBList<T>(model) {

    init {
        selectionMode = ListSelectionModel.SINGLE_SELECTION
        isOpaque = false
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        HelixListUI.install(this)
    }

    override fun getScrollableTracksViewportWidth(): Boolean = true

    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int): Int {
        if (orientation == SwingConstants.VERTICAL && fixedCellHeight > 0) {
            return fixedCellHeight
        }
        return super.getScrollableUnitIncrement(visibleRect, orientation, direction)
    }
}
