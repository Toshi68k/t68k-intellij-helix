// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.codeInsight.daemon.impl.DaemonCodeAnalyzerEx
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixVisualFeedback

internal data class CollectedDiagnostic(val description: String, val severity: HighlightSeverity, val range: TextRange)

object HelixDiagnosticActions {

    fun yankDiagnostic(editor: Editor): Boolean {
        val doc = editor.document
        val caretOffset = editor.caretModel.offset
        val line = doc.getLineNumber(caretOffset)
        val lineStart = doc.getLineStartOffset(line)
        val lineEnd = doc.getLineEndOffset(line)

        val items = collectRangeDiagnostics(
            editor = editor,
            startOffset = lineStart,
            endOffset = lineEnd,
            dedupByDescriptionOnly = true,
        )
        if (items.isEmpty()) return false

        val caretItems = items.filter { caretOffset in it.range.startOffset..it.range.endOffset }
        val candidates = caretItems.ifEmpty { items }
        val sorted = candidates.sortedByDescending { it.severity.myVal }
        val combinedText = sorted.map { it.description }.distinct().joinToString("\n")

        val state = HelixStateManager.getOrCreate(editor)
        val targetRegister = state.selectedRegister
        state.clearSelectedRegister()

        HelixRegisterManager.setClipboard(combinedText)
        HelixRegisterManager.recordYank(
            text = combinedText,
            isLinewise = false,
            pieces = listOf(combinedText),
            register = targetRegister,
            fileName = editor.virtualFile?.name,
        )

        val flashRanges = sorted.map { it.range }
        HelixVisualFeedback.flashYank(editor, flashRanges)
        return true
    }

    internal fun collectRangeDiagnostics(
        editor: Editor,
        startOffset: Int,
        endOffset: Int,
        dedupByDescriptionOnly: Boolean = false,
    ): List<CollectedDiagnostic> = HelixReadAction.compute {
        val project = editor.project ?: return@compute emptyList()
        val doc = editor.document
        val items = mutableListOf<CollectedDiagnostic>()
        val seenKeys = mutableSetOf<String>()

        fun makeKey(desc: String, range: TextRange): String =
            if (dedupByDescriptionOnly) desc else "${range.startOffset}:$desc"

        try {
            DaemonCodeAnalyzerEx.processHighlights(
                doc,
                project,
                HighlightSeverity.INFORMATION,
                startOffset,
                endOffset,
            ) { info ->
                val desc = (info.description ?: cleanHtml(info.toolTip))?.trim()
                val range = TextRange(info.actualStartOffset, info.actualEndOffset)
                if (!desc.isNullOrBlank() && seenKeys.add(makeKey(desc, range))) {
                    items.add(CollectedDiagnostic(desc, info.severity, range))
                }
                true
            }
        } catch (_: Throwable) {
            // Fall back to collectHighlighters if DaemonCodeAnalyzerEx is unavailable
        }

        collectHighlighters(editor, startOffset, endOffset, items, seenKeys, dedupByDescriptionOnly)
        items
    }

    private fun collectHighlighters(
        editor: Editor,
        startOffset: Int,
        endOffset: Int,
        items: MutableList<CollectedDiagnostic>,
        seenKeys: MutableSet<String>,
        dedupByDescriptionOnly: Boolean,
    ) {
        val project = editor.project ?: return
        val doc = editor.document
        val highlighters = mutableListOf<RangeHighlighter>()
        highlighters.addAll(editor.markupModel.allHighlighters)
        try {
            DocumentMarkupModel.forDocument(doc, project, false)?.let {
                highlighters.addAll(it.allHighlighters)
            }
        } catch (_: Throwable) {
            // Ignore if DocumentMarkupModel unavailable
        }

        for (highlighter in highlighters) {
            processHighlighter(highlighter, startOffset, endOffset, items, seenKeys, dedupByDescriptionOnly)
        }
    }

    private fun processHighlighter(
        highlighter: RangeHighlighter,
        startOffset: Int,
        endOffset: Int,
        items: MutableList<CollectedDiagnostic>,
        seenKeys: MutableSet<String>,
        dedupByDescriptionOnly: Boolean,
    ) {
        if (highlighter.endOffset < startOffset || highlighter.startOffset > endOffset) return
        val info = HighlightInfo.fromRangeHighlighter(highlighter)
        if (info != null && info.severity < HighlightSeverity.INFORMATION) return
        val desc = (info?.description ?: extractTooltip(highlighter.errorStripeTooltip))?.trim()
        val range = TextRange(highlighter.startOffset, highlighter.endOffset)
        val key = if (dedupByDescriptionOnly) desc else "${range.startOffset}:$desc"
        if (!desc.isNullOrBlank() && key != null && seenKeys.add(key)) {
            val severity = info?.severity ?: HighlightSeverity.WARNING
            items.add(CollectedDiagnostic(desc, severity, range))
        }
    }

    internal fun extractTooltip(tooltip: Any?): String? = when (tooltip) {
        null -> null
        is HighlightInfo -> tooltip.description ?: cleanHtml(tooltip.toolTip)
        is String -> cleanHtml(tooltip)
        else -> cleanHtml(tooltip.toString())
    }

    internal fun cleanHtml(html: String?): String? {
        if (html == null) return null
        return html
            .replace(Regex("<[^>]*>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .trim()
    }
}
