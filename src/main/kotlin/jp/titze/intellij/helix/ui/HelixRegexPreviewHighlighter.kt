// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.markup.CustomHighlighterRenderer
import com.intellij.openapi.editor.markup.EffectType
import com.intellij.openapi.editor.markup.HighlighterLayer
import com.intellij.openapi.editor.markup.HighlighterTargetArea
import com.intellij.openapi.editor.markup.MarkupModel
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.action.HelixRegexPreviewKind
import jp.titze.intellij.helix.action.HelixRegexPreviewResult
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point

object HelixRegexPreviewHighlighter {

    private val HIGHLIGHTERS_KEY = Key.create<List<RangeHighlighter>>("HelixRegexPreviewHighlighters")
    private const val ZERO_WIDTH_MARKER_PX = 2

    fun update(editor: Editor, result: HelixRegexPreviewResult) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        if (hostEditor.isDisposed) return

        clear(hostEditor, repaint = false)
        if (!result.isValidRegex || (result.keepRanges.isEmpty() && result.secondaryRanges.isEmpty())) {
            hostEditor.contentComponent.repaint()
            return
        }

        val markupModel = try {
            hostEditor.markupModel
        } catch (_: UnsupportedOperationException) {
            return
        }

        val docLength = hostEditor.document.textLength
        if (docLength == 0) return

        val created = mutableListOf<RangeHighlighter>()
        addKeepHighlighters(markupModel, docLength, result.keepRanges, created)
        addSecondaryHighlighters(markupModel, docLength, result.kind, result.secondaryRanges, created)

        if (created.isNotEmpty()) {
            hostEditor.putUserData(HIGHLIGHTERS_KEY, created)
        }
        hostEditor.contentComponent.repaint()
    }

    fun clear(editor: Editor, repaint: Boolean = true) {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val existing = hostEditor.getUserData(HIGHLIGHTERS_KEY) ?: return
        hostEditor.putUserData(HIGHLIGHTERS_KEY, null)
        if (!hostEditor.isDisposed) {
            val markupModel = try {
                hostEditor.markupModel
            } catch (_: UnsupportedOperationException) {
                null
            }
            if (markupModel != null) {
                for (highlighter in existing) {
                    try {
                        markupModel.removeHighlighter(highlighter)
                    } catch (_: Exception) {
                        // Document or highlighter may already be disposed
                    }
                }
            }
            if (repaint) {
                hostEditor.contentComponent.repaint()
            }
        }
    }

    fun hasActiveHighlighters(editor: Editor): Boolean = getActiveHighlighters(editor).isNotEmpty()

    fun getActiveHighlighters(editor: Editor): List<RangeHighlighter> {
        val hostEditor = HelixStateManager.resolveHostEditor(editor)
        val existing = hostEditor.getUserData(HIGHLIGHTERS_KEY) ?: return emptyList()
        return existing.filter { it.isValid }
    }

    private fun addKeepHighlighters(
        markupModel: MarkupModel,
        docLength: Int,
        ranges: List<TextRange>,
        out: MutableList<RangeHighlighter>,
    ) {
        val fill = HelixTheme.REGEX_PREVIEW_KEEP_BG
        val border = HelixTheme.REGEX_PREVIEW_KEEP_BORDER
        for (range in ranges) {
            val start = range.startOffset.coerceIn(0, docLength)
            val end = range.endOffset.coerceIn(start, docLength)
            if (start >= end) continue

            val highlighter = markupModel.addRangeHighlighter(
                start,
                end,
                HighlighterLayer.SELECTION + 10,
                null,
                HighlighterTargetArea.EXACT_RANGE,
            )
            highlighter.customRenderer = CustomHighlighterRenderer { ed, hl, g ->
                paintBoxRange(ed, hl.startOffset, hl.endOffset, fill, border, g)
            }
            out.add(highlighter)
        }
    }

    private fun addSecondaryHighlighters(
        markupModel: MarkupModel,
        docLength: Int,
        kind: HelixRegexPreviewKind,
        ranges: List<TextRange>,
        out: MutableList<RangeHighlighter>,
    ) {
        if (ranges.isEmpty()) return

        when (kind) {
            HelixRegexPreviewKind.SPLIT -> addSplitDelimiterHighlighters(markupModel, docLength, ranges, out)

            HelixRegexPreviewKind.KEEP, HelixRegexPreviewKind.REMOVE, HelixRegexPreviewKind.SUBSTITUTE ->
                addDiscardHighlighters(markupModel, docLength, ranges, out)

            HelixRegexPreviewKind.SELECT -> Unit
        }
    }

    private fun addSplitDelimiterHighlighters(
        markupModel: MarkupModel,
        docLength: Int,
        ranges: List<TextRange>,
        out: MutableList<RangeHighlighter>,
    ) {
        val fill = HelixTheme.REGEX_PREVIEW_SPLIT_BG
        val border = HelixTheme.REGEX_PREVIEW_SPLIT_BORDER
        for (range in ranges) {
            val start = range.startOffset.coerceIn(0, docLength)
            val end = range.endOffset.coerceIn(start, docLength)
            if (start < end) {
                val highlighter = markupModel.addRangeHighlighter(
                    start,
                    end,
                    HighlighterLayer.SELECTION + 10,
                    null,
                    HighlighterTargetArea.EXACT_RANGE,
                )
                highlighter.customRenderer = CustomHighlighterRenderer { ed, hl, g ->
                    paintBoxRange(ed, hl.startOffset, hl.endOffset, fill, border, g)
                }
                out.add(highlighter)
            } else {
                val hlStart = if (start < docLength) start else (docLength - 1).coerceAtLeast(0)
                val hlEnd = (hlStart + 1).coerceAtMost(docLength)
                if (hlStart < hlEnd) {
                    val highlighter = markupModel.addRangeHighlighter(
                        hlStart,
                        hlEnd,
                        HighlighterLayer.SELECTION + 10,
                        null,
                        HighlighterTargetArea.EXACT_RANGE,
                    )
                    highlighter.customRenderer = CustomHighlighterRenderer { ed, _, g ->
                        paintZeroWidthSplit(ed, start, border, g)
                    }
                    out.add(highlighter)
                }
            }
        }
    }

    private fun addDiscardHighlighters(
        markupModel: MarkupModel,
        docLength: Int,
        ranges: List<TextRange>,
        out: MutableList<RangeHighlighter>,
    ) {
        val removeAttrs = TextAttributes().apply {
            foregroundColor = HelixTheme.REGEX_PREVIEW_REMOVE_FG
            backgroundColor = HelixTheme.REGEX_PREVIEW_REMOVE_BG
            effectColor = HelixTheme.REGEX_PREVIEW_REMOVE_FG
            effectType = EffectType.STRIKEOUT
        }
        for (range in ranges) {
            val start = range.startOffset.coerceIn(0, docLength)
            val end = range.endOffset.coerceIn(start, docLength)
            if (start >= end) continue

            val highlighter = markupModel.addRangeHighlighter(
                start,
                end,
                HighlighterLayer.SELECTION + 10,
                removeAttrs,
                HighlighterTargetArea.EXACT_RANGE,
            )
            out.add(highlighter)
        }
    }

    private fun paintBoxRange(
        editor: Editor,
        startOffset: Int,
        endOffset: Int,
        fill: Color,
        border: Color,
        g: Graphics,
    ) {
        val doc = editor.document
        if (doc.textLength == 0 || editor.isDisposed) return
        val clampedStart = startOffset.coerceIn(0, doc.textLength)
        val clampedEnd = endOffset.coerceIn(clampedStart, doc.textLength)
        if (clampedStart >= clampedEnd) return

        val g2d = g.create() as? Graphics2D ?: return
        try {
            val startLine = doc.getLineNumber(clampedStart)
            val endLine = doc.getLineNumber(clampedEnd)
            val lineHeight = editor.lineHeight
            val charWidth = (lineHeight / 2).coerceAtLeast(6)

            for (line in startLine..endLine) {
                val lineStart = doc.getLineStartOffset(line)
                val lineEnd = doc.getLineEndOffset(line)
                val segStart = clampedStart.coerceAtLeast(lineStart)
                val segEnd = clampedEnd.coerceAtMost(lineEnd)
                if (segEnd <= segStart && line > startLine) continue

                val pStart = editor.visualPositionToXY(editor.offsetToVisualPosition(segStart))
                val pEnd = if (segEnd > segStart) {
                    editor.visualPositionToXY(editor.offsetToVisualPosition(segEnd))
                } else {
                    Point(pStart.x + charWidth / 2, pStart.y)
                }
                val width = (pEnd.x - pStart.x).coerceAtLeast(charWidth / 2)

                g2d.color = fill
                g2d.fillRect(pStart.x, pStart.y, width, lineHeight)
                g2d.color = border
                g2d.drawRect(pStart.x, pStart.y, (width - 1).coerceAtLeast(1), (lineHeight - 1).coerceAtLeast(1))
            }
        } finally {
            g2d.dispose()
        }
    }

    private fun paintZeroWidthSplit(editor: Editor, offset: Int, color: Color, g: Graphics) {
        val doc = editor.document
        if (doc.textLength == 0 || editor.isDisposed) return
        val clamped = offset.coerceIn(0, doc.textLength)
        val g2d = g.create() as? Graphics2D ?: return
        try {
            val pos = editor.visualPositionToXY(editor.offsetToVisualPosition(clamped))
            g2d.color = color
            g2d.fillRect(pos.x, pos.y, ZERO_WIDTH_MARKER_PX, editor.lineHeight)
        } finally {
            g2d.dispose()
        }
    }
}
