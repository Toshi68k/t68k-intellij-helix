// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.VisualPosition
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.ex.util.EditorUtil
import com.intellij.openapi.editor.markup.CustomHighlighterRenderer
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.util.Key
import com.intellij.ui.ColorUtil
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.Color
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D

/**
 * Renders a vertical column highlight at the primary caret's visual column when `[editor].cursorcolumn = true`.
 */
object HelixCursorColumnHighlighter {

    private data class ColumnEntry(val highlighter: RangeHighlighter, val visualColumn: Int, val docLength: Int)

    private val HIGHLIGHT_KEY = Key.create<ColumnEntry>("HelixCursorColumnHighlighter")
    private const val CARET_ROW_ALPHA_RATIO = 135.0 / 255.0

    fun update(editor: Editor) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        if (hostEditor.isDisposed) return

        val enabled = HelixEffectiveSettings.getEffectiveCursorcolumn(hostEditor.project) == true
        if (!enabled || !HelixEditorEligibility.isActive(hostEditor)) {
            clear(hostEditor)
            return
        }

        val doc = hostEditor.document
        val docLength = doc.textLength
        val visualCol = hostEditor.caretModel.primaryCaret.visualPosition.column.coerceAtLeast(0)

        val existing = hostEditor.getUserData(HIGHLIGHT_KEY)
        if (isUpToDate(existing, visualCol, docLength)) {
            return
        }

        clear(hostEditor, repaint = false)

        val markupModel = try {
            hostEditor.markupModel
        } catch (_: UnsupportedOperationException) {
            return
        }

        val highlighter = markupModel.addRangeHighlighter(
            0,
            docLength,
            HighlighterLayer.CARET_ROW - 1,
            null,
            HighlighterTargetArea.LINES_IN_RANGE,
        ).apply {
            isGreedyToLeft = true
            isGreedyToRight = true
        }
        highlighter.customRenderer = CustomHighlighterRenderer { ed, _, g ->
            paintColumn(ed, g)
        }
        hostEditor.putUserData(HIGHLIGHT_KEY, ColumnEntry(highlighter, visualCol, docLength))
        hostEditor.contentComponent.repaint()
    }

    fun clear(editor: Editor, repaint: Boolean = true) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return
        hostEditor.putUserData(HIGHLIGHT_KEY, null)
        if (!hostEditor.isDisposed) {
            try {
                hostEditor.markupModel.removeHighlighter(entry.highlighter)
            } catch (_: Exception) {
                // Highlighter or document may already be disposed
            }
            if (repaint) {
                hostEditor.contentComponent.repaint()
            }
        }
    }

    private fun isUpToDate(entry: ColumnEntry?, visualCol: Int, docLength: Int): Boolean {
        if (entry == null || !entry.highlighter.isValid) return false
        return entry.visualColumn == visualCol && entry.highlighter.endOffset >= docLength
    }

    fun hasActiveHighlight(editor: Editor): Boolean {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return false
        return entry.highlighter.isValid
    }

    fun getActiveVisualColumn(editor: Editor): Int? {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val entry = hostEditor.getUserData(HIGHLIGHT_KEY) ?: return null
        return if (entry.highlighter.isValid) entry.visualColumn else null
    }

    private fun paintColumn(editor: Editor, g: Graphics) {
        if (editor.isDisposed) return
        val g2d = g.create() as? Graphics2D ?: return
        try {
            val column = editor.caretModel.primaryCaret.visualPosition.column.coerceAtLeast(0)
            val point = editor.visualPositionToXY(VisualPosition(0, column))
            val fallbackWidth = (editor.lineHeight / 2).coerceAtLeast(6)
            val colWidth = try {
                EditorUtil.getSpaceWidth(Font.PLAIN, editor).coerceAtLeast(fallbackWidth)
            } catch (_: Throwable) {
                fallbackWidth
            }
            val visible = g2d.clipBounds ?: editor.scrollingModel.visibleArea
            g2d.color = resolveColumnColor(editor)
            g2d.fillRect(point.x, visible.y, colWidth, visible.height)
        } finally {
            g2d.dispose()
        }
    }

    private fun resolveColumnColor(editor: Editor): Color {
        val caretRow = try {
            editor.colorsScheme.getColor(EditorColors.CARET_ROW_COLOR)
        } catch (_: UnsupportedOperationException) {
            null
        }
        return if (caretRow != null) {
            ColorUtil.withAlpha(caretRow, CARET_ROW_ALPHA_RATIO)
        } else {
            HelixTheme.CURSOR_COLUMN_FALLBACK
        }
    }
}
