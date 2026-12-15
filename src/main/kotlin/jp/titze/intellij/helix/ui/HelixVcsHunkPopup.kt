// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

@file:Suppress("UseJBColor")

package jp.titze.intellij.helix.ui

import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.awt.RelativePoint
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.vcs.HelixVcsHunk
import jp.titze.intellij.helix.vcs.HelixVcsHunkService
import jp.titze.intellij.helix.vcs.HunkChangeType
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.JPanel
import javax.swing.ScrollPaneConstants

object HelixVcsHunkPopup {

    private const val MAX_VISIBLE_DIFF_LINES = 18
    private const val POPUP_MAX_WIDTH = 680
    private const val POPUP_MIN_WIDTH = 380
    private const val POPUP_GAP_DP = 4
    private const val POPUP_MARGIN_DP = 8

    private var activePopup: JBPopup? = null

    @Volatile
    internal var isShowingInTest: Boolean = false

    @Volatile
    internal var currentHunkInTest: HelixVcsHunk? = null

    private val ADDED_BG: Color
        get() = if (HelixTheme.isDark) Color(0x1F, 0x3A, 0x2A) else Color(0xE6, 0xF7, 0xEC)
    private val ADDED_FG: Color
        get() = if (HelixTheme.isDark) Color(0x8E, 0xE2, 0xA2) else Color(0x11, 0x63, 0x29)
    private val REMOVED_BG: Color
        get() = if (HelixTheme.isDark) Color(0x3F, 0x22, 0x26) else Color(0xFF, 0xEB, 0xEB)
    private val REMOVED_FG: Color
        get() = if (HelixTheme.isDark) Color(0xF5, 0x98, 0xA0) else Color(0x9E, 0x1C, 0x23)

    fun isShowing(): Boolean {
        if (isShowingInTest) return true
        val popup = activePopup ?: return false
        return !popup.isDisposed && popup.isVisible
    }

    fun cancelActive(): Boolean {
        if (isShowingInTest) {
            isShowingInTest = false
            currentHunkInTest = null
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

    fun show(editor: Editor, hunk: HelixVcsHunk? = null): Boolean {
        val targetHunk = hunk ?: resolveTargetHunk(editor)
        if (targetHunk == null) {
            if (ApplicationManager.getApplication()?.isUnitTestMode != true && !editor.isDisposed) {
                HintManager.getInstance().showInformationHint(editor, "No VCS changes in file")
            }
            return true
        }

        cancelActive()

        if (ApplicationManager.getApplication()?.isUnitTestMode == true) {
            isShowingInTest = true
            currentHunkInTest = targetHunk
            return true
        }

        showSwingPopup(editor, targetHunk)
        return true
    }

    private fun resolveTargetHunk(editor: Editor): HelixVcsHunk? {
        HelixVcsHunkService.findHunkAtCaret(editor)?.let { return it }
        val hunks = HelixVcsHunkService.extractHunks(editor)
        if (hunks.isEmpty()) return null
        val caretLine = editor.caretModel.primaryCaret.logicalPosition.line
        val fallback = hunks.firstOrNull { it.line1 >= caretLine } ?: hunks.first()
        jumpToHunk(editor, fallback)
        return fallback
    }

    internal fun stepHunk(editor: Editor, current: HelixVcsHunk, delta: Int): HelixVcsHunk? {
        val hunks = HelixVcsHunkService.extractHunks(editor)
        if (hunks.isEmpty()) return null
        val nextIndex = (current.index + delta).mod(hunks.size)
        val nextHunk = hunks[nextIndex]
        jumpToHunk(editor, nextHunk)
        return nextHunk
    }

    private fun jumpToHunk(editor: Editor, hunk: HelixVcsHunk) {
        val doc = editor.document
        if (doc.lineCount == 0) return
        val targetLine = hunk.line1.coerceIn(0, doc.lineCount - 1)
        val offset = doc.getLineStartOffset(targetLine)
        editor.caretModel.primaryCaret.moveToOffset(offset)
        val scrollingModel = editor.scrollingModel
        scrollingModel.disableAnimation()
        try {
            scrollingModel.scrollToCaret(ScrollType.CENTER)
        } finally {
            scrollingModel.enableAnimation()
        }
    }

    private fun showSwingPopup(editor: Editor, hunk: HelixVcsHunk) {
        val contentComp = editor.contentComponent
        val visibleArea = editor.scrollingModel.visibleArea
        val cardWidth = calculateCardWidth(visibleArea.width)
        val rootPanel = buildCardPanel(hunk, cardWidth)
        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(rootPanel, rootPanel)
            .setRequestFocus(true)
            .setFocusable(true)
            .setCancelOnClickOutside(true)
            .setCancelOnWindowDeactivation(true)
            .setCancelKeyEnabled(true)
            .setShowBorder(false)
            .addListener(object : JBPopupListener {
                override fun onClosed(event: LightweightWindowEvent) {
                    activePopup = null
                }
            })
            .createPopup()

        activePopup = popup
        rootPanel.addKeyListener(createKeyListener(editor, hunk, popup))

        if (contentComp.isShowing && visibleArea.width > 0 && visibleArea.height > 0) {
            val anchorPoint = editor.visualPositionToXY(editor.caretModel.primaryCaret.visualPosition)
            val pos = calculatePopupPosition(
                anchorPoint = anchorPoint,
                lineHeight = editor.lineHeight,
                popupSize = rootPanel.preferredSize,
                visibleArea = visibleArea,
            )
            popup.show(RelativePoint(contentComp, pos))
        } else {
            popup.showInBestPositionFor(editor)
        }
    }

    internal fun calculateCardWidth(visibleWidth: Int, margin: Int = JBUI.scale(POPUP_MARGIN_DP)): Int {
        if (visibleWidth <= 0) return POPUP_MAX_WIDTH
        val available = (visibleWidth - margin * 2).coerceAtLeast(1)
        return POPUP_MAX_WIDTH.coerceAtMost(available)
    }

    internal fun calculatePopupPosition(
        anchorPoint: Point,
        lineHeight: Int,
        popupSize: Dimension,
        visibleArea: Rectangle,
        gap: Int = JBUI.scale(POPUP_GAP_DP),
        margin: Int = JBUI.scale(POPUP_MARGIN_DP),
    ): Point {
        val visibleLeft = visibleArea.x + margin
        val visibleRight = visibleArea.x + visibleArea.width - margin
        val maxX = (visibleRight - popupSize.width).coerceAtLeast(visibleLeft)
        val targetX = anchorPoint.x.coerceIn(visibleLeft, maxX)

        val visibleTop = visibleArea.y + margin
        val visibleBottom = visibleArea.y + visibleArea.height - margin
        val belowY = anchorPoint.y + lineHeight + gap
        val aboveY = anchorPoint.y - popupSize.height - gap

        val targetY = when {
            belowY + popupSize.height <= visibleBottom -> belowY

            aboveY >= visibleTop -> aboveY

            else -> {
                val spaceBelow = visibleBottom - belowY
                val spaceAbove = anchorPoint.y - gap - visibleTop
                val preferredY = if (spaceBelow >= spaceAbove) belowY else aboveY
                val maxY = (visibleBottom - popupSize.height).coerceAtLeast(visibleTop)
                preferredY.coerceIn(visibleTop, maxY)
            }
        }
        return Point(targetX, targetY)
    }

    private fun buildCardPanel(hunk: HelixVcsHunk, cardWidth: Int = POPUP_MAX_WIDTH): JPanel {
        val card = JPanel(BorderLayout()).apply {
            background = HelixTheme.CARD_BG
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(HelixTheme.CARD_BORDER, 1),
                JBUI.Borders.empty(8, 10),
            )
            isFocusable = true
        }

        card.add(buildHeader(hunk), BorderLayout.NORTH)
        card.add(buildDiffScrollPane(hunk, cardWidth), BorderLayout.CENTER)
        card.add(buildFooter(), BorderLayout.SOUTH)
        return card
    }

    private fun buildHeader(hunk: HelixVcsHunk): JPanel {
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, HelixTheme.DIVIDER_COLOR),
                JBUI.Borders.emptyBottom(6),
            )
        }

        val title = JBLabel("${hunk.type.label}  ${hunk.headerSummary()}").apply {
            foreground = badgeColor(hunk.type)
            font = font.deriveFont(Font.BOLD, 12f)
        }
        val counter = JBLabel("Hunk ${hunk.index + 1}/${hunk.totalCount}").apply {
            foreground = HelixTheme.ITEM_DESC_COLOR
            font = font.deriveFont(11f)
        }
        header.add(title, BorderLayout.WEST)
        header.add(counter, BorderLayout.EAST)
        return header
    }

    private fun buildDiffScrollPane(hunk: HelixVcsHunk, cardWidth: Int): JBScrollPane {
        val linesPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = HelixTheme.CARD_BG
            border = JBUI.Borders.empty(6, 0)
        }

        val scheme = EditorColorsManager.getInstance().globalScheme
        val monoFont = Font(scheme.editorFontName, Font.PLAIN, (scheme.editorFontSize - 1).coerceAtLeast(11))
        val maxLineNum = maxOf(hunk.vcsLine2, hunk.line2, 1)
        val lineNumWidth = maxLineNum.toString().length

        hunk.removedLines.forEachIndexed { idx, line ->
            val lineLabel = (hunk.vcsLine1 + idx + 1).toString().padStart(lineNumWidth)
            linesPanel.add(createDiffLinePanel(lineLabel, "-", line, REMOVED_BG, REMOVED_FG, monoFont))
        }
        hunk.addedLines.forEachIndexed { idx, line ->
            val lineLabel = (hunk.line1 + idx + 1).toString().padStart(lineNumWidth)
            linesPanel.add(createDiffLinePanel(lineLabel, "+", line, ADDED_BG, ADDED_FG, monoFont))
        }
        if (hunk.removedLines.isEmpty() && hunk.addedLines.isEmpty()) {
            linesPanel.add(
                JBLabel("(empty hunk)").apply {
                    foreground = HelixTheme.ITEM_DESC_COLOR
                    font = monoFont
                },
            )
        }

        val totalLines = (hunk.removedLines.size + hunk.addedLines.size).coerceIn(1, MAX_VISIBLE_DIFF_LINES)
        val estimatedHeight = (totalLines * 19 + 14).coerceAtLeast(36)
        val scroll = JBScrollPane(
            linesPanel,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED,
        ).apply {
            border = JBUI.Borders.empty()
            viewport.background = HelixTheme.CARD_BG
            background = HelixTheme.CARD_BG
            preferredSize = Dimension(cardWidth.coerceAtLeast(POPUP_MIN_WIDTH.coerceAtMost(cardWidth)), estimatedHeight)
            verticalScrollBar.setUI(HelixScrollBarUI())
            horizontalScrollBar.setUI(HelixScrollBarUI())
        }
        return scroll
    }

    private fun createDiffLinePanel(
        lineNum: String,
        prefix: String,
        text: String,
        bg: Color,
        fg: Color,
        monoFont: Font,
    ): JPanel {
        val display = if (text.isEmpty()) "$prefix " else "$prefix $text"
        return JPanel(BorderLayout()).apply {
            background = bg
            border = JBUI.Borders.empty(1, 6)
            maximumSize = Dimension(Int.MAX_VALUE, 22)
            val content = JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
                isOpaque = false
                add(
                    JBLabel(lineNum).apply {
                        foreground = HelixTheme.ITEM_DESC_COLOR
                        font = monoFont
                    },
                )
                add(
                    JBLabel(display).apply {
                        putClientProperty("html.disable", true)
                        foreground = fg
                        font = monoFont
                    },
                )
            }
            add(content, BorderLayout.WEST)
        }
    }

    private fun buildFooter(): JPanel {
        val footer = JPanel(FlowLayout(FlowLayout.LEFT, 10, 0)).apply {
            isOpaque = false
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, HelixTheme.DIVIDER_COLOR),
                JBUI.Borders.emptyTop(6),
            )
        }
        val hints = listOf(
            "j/k" to "next/prev",
            "s" to "stage",
            "y" to "yank",
            "r" to "rollback",
            "d" to "diff",
            "Esc" to "close",
        )
        for ((key, desc) in hints) {
            footer.add(createKeyHint(key, desc))
        }
        return footer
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

    private fun badgeColor(type: HunkChangeType): Color = when (type) {
        HunkChangeType.INSERTED -> ADDED_FG
        HunkChangeType.DELETED -> REMOVED_FG
        HunkChangeType.MODIFIED -> HelixTheme.TITLE_COLOR
    }

    private fun createKeyListener(editor: Editor, hunk: HelixVcsHunk, popup: JBPopup): KeyAdapter =
        object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_ESCAPE -> {
                        e.consume()
                        popup.cancel()
                    }

                    KeyEvent.VK_DOWN, KeyEvent.VK_J -> {
                        e.consume()
                        stepHunk(editor, hunk, 1)?.let { show(editor, it) }
                    }

                    KeyEvent.VK_UP, KeyEvent.VK_K -> {
                        e.consume()
                        stepHunk(editor, hunk, -1)?.let { show(editor, it) }
                    }
                }
            }

            override fun keyTyped(e: KeyEvent) {
                when (e.keyChar) {
                    'q' -> {
                        e.consume()
                        popup.cancel()
                    }

                    's', 'a' -> {
                        e.consume()
                        popup.cancel()
                        HelixVcsHunkService.stageOrUnstageHunk(editor, hunk)
                    }

                    'y' -> {
                        e.consume()
                        popup.cancel()
                        yankHunk(editor, hunk)
                    }

                    'r' -> {
                        e.consume()
                        popup.cancel()
                        if (HelixEditorEligibility.ensureWritable(editor)) {
                            HelixActionDelegate.executeAction("Vcs.RollbackChangedLines", editor)
                        }
                    }

                    'd' -> {
                        e.consume()
                        popup.cancel()
                        HelixActionDelegate.executeAction("Compare.SameVersion", editor) ||
                            HelixActionDelegate.executeAction("Diff.ShowDiff", editor)
                    }
                }
            }
        }

    internal fun yankHunk(editor: Editor, hunk: HelixVcsHunk) {
        val lines = buildList {
            add(hunk.headerSummary())
            hunk.removedLines.forEach { add("-$it") }
            hunk.addedLines.forEach { add("+$it") }
        }
        val text = lines.joinToString("\n")
        HelixRegisterManager.set('"', HelixRegisterEntry(text = text))
        if (ApplicationManager.getApplication()?.isUnitTestMode != true && !editor.isDisposed) {
            HintManager.getInstance().showInformationHint(editor, "Yanked hunk diff")
        }
    }
}
