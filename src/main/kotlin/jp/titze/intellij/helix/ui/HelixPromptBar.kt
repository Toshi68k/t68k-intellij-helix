// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.ide.KeyboardAwareFocusOwner
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.UiDataProvider
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.util.Key
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixCaretSnapshot
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixRegexActions
import jp.titze.intellij.helix.action.HelixRegexPreviewKind
import jp.titze.intellij.helix.action.HelixShellActions
import jp.titze.intellij.helix.editor.HelixEventDispatcher
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.BorderFactory
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

enum class HelixPromptType(val badge: String) {
    SEARCH("search"),
    RSEARCH("rsearch"),
    SELECT("select"),
    SPLIT("split"),
    KEEP("keep"),
    REMOVE("remove"),
    PIPE("pipe"),
    INSERT_OUTPUT("insert-output"),
    APPEND_OUTPUT("append-output"),
    KEEP_PIPE("keep-pipe"),
    PIPE_TO("pipe-to"),
    ;

    val isShellType: Boolean
        get() = this in setOf(PIPE, INSERT_OUTPUT, APPEND_OUTPUT, KEEP_PIPE, PIPE_TO)

    val isRegexSelectionType: Boolean
        get() = this in setOf(SELECT, SPLIT, KEEP, REMOVE)
}

class HelixPromptBar(private val editor: Editor) :
    JPanel(BorderLayout(JBUI.scale(8), 0)),
    UiDataProvider {

    private val badgeBadge = KeycapBadge("search")
    private val textField = object : JBTextField(), KeyboardAwareFocusOwner {
        override fun skipKeyEventDispatcher(event: KeyEvent): Boolean = shouldSkipIdeKeyDispatcher(event)
    }

    internal val inputField: JBTextField
        get() = textField
    private val statusLabel = JBLabel()
    internal val statusText: String
        get() = statusLabel.text
    private val registerHelper = HelixPromptRegisterHelper()
    internal val isRegisterPromptPending: Boolean
        get() = registerHelper.isPending

    private var currentType: HelixPromptType = HelixPromptType.SEARCH
    private var currentCount: Int = 1
    private var baseSnapshot: List<HelixCaretSnapshot> = emptyList()
    private var isUpdatingPreview = false
    private var lastPreviewQuery: String? = null
    private var previewTimer: Timer? = null
    private var historyNavigator = HelixPromptHistoryNavigator(HelixPromptCategory.SEARCH)

    private class KeycapBadge(keyText: String) : JPanel(BorderLayout()) {
        private val label = JBLabel(keyText, SwingConstants.CENTER)

        init {
            isOpaque = false
            label.font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(11f))
            label.foreground = KEYCAP_FG
            add(label, BorderLayout.CENTER)
            border = JBUI.Borders.empty(1, 8)
        }

        fun setText(text: String) {
            label.text = text
            revalidate()
            repaint()
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val arc = JBUI.scale(6)
            g2.color = KEYCAP_BG
            g2.fillRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.color = KEYCAP_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    init {
        isOpaque = true
        background = CARD_BG
        border = BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, CARD_BORDER),
            JBUI.Borders.empty(4, 10),
        )
        preferredSize = Dimension(Short.MAX_VALUE.toInt(), JBUI.scale(32))

        add(badgeBadge, BorderLayout.WEST)

        textField.font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(12.5f))
        textField.border = BorderFactory.createEmptyBorder()
        textField.isOpaque = false
        textField.foreground = HelixTheme.ITEM_TEXT_COLOR
        textField.caretColor = HelixTheme.ITEM_TEXT_COLOR
        add(textField, BorderLayout.CENTER)

        statusLabel.font = Font(Font.SANS_SERIF, Font.PLAIN, JBUI.scaleFontSize(11f))
        statusLabel.foreground = HINT_FG
        add(statusLabel, BorderLayout.EAST)

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = onInputChanged()
            override fun removeUpdate(e: DocumentEvent?) = onInputChanged()
            override fun changedUpdate(e: DocumentEvent?) = onInputChanged()
        })

        registerHelper.attach(textField, statusLabel, { editor }) {
            restoreStatusAfterRegisterPrompt()
        }

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.isConsumed) return
                when {
                    e.keyCode == KeyEvent.VK_ENTER -> {
                        HelixEventDispatcher.markEnterKeyTypedConsumed()
                        commitAndClose()
                        e.consume()
                    }

                    isCancelKey(e) -> {
                        cancelAndClose()
                        e.consume()
                    }

                    e.keyCode == KeyEvent.VK_BACK_SPACE -> {
                        if (textField.text.isEmpty()) {
                            cancelAndClose()
                            e.consume()
                        }
                    }

                    isHistoryUp(e) -> {
                        val prev = historyNavigator.onUp(textField.text)
                        if (prev != null) {
                            setTextFromHistory(prev)
                        }
                        e.consume()
                    }

                    isHistoryDown(e) -> {
                        val next = historyNavigator.onDown()
                        if (next != null) {
                            setTextFromHistory(next)
                        }
                        e.consume()
                    }
                }
            }
        })

        val cancelAction = Runnable { cancelAndClose() }
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            WHEN_FOCUSED,
        )
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_C, KeyEvent.CTRL_DOWN_MASK),
            WHEN_FOCUSED,
        )
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_OPEN_BRACKET, KeyEvent.CTRL_DOWN_MASK),
            WHEN_FOCUSED,
        )

        textField.addFocusListener(object : FocusAdapter() {
            override fun focusLost(e: FocusEvent?) {
                // If focus moves away from prompt bar and editor, keep state or allow cancel
            }
        })
    }

    override fun uiDataSnapshot(sink: DataSink) {
        sink.setNull(CommonDataKeys.EDITOR)
        sink.setNull(CommonDataKeys.EDITOR_EVEN_IF_INACTIVE)
        sink.setNull(CommonDataKeys.HOST_EDITOR)
        sink.setNull(CommonDataKeys.CARET)
    }

    private fun isPureCtrl(e: KeyEvent): Boolean = e.isControlDown && !e.isMetaDown && !e.isAltDown

    private fun shouldSkipIdeKeyDispatcher(e: KeyEvent): Boolean {
        if (registerHelper.shouldSkipIdeKeyDispatcher(e)) return true
        if (isCancelKey(e) || isHistoryUp(e) || isHistoryDown(e)) return true
        return !e.isMetaDown && e.keyCode in PROMPT_TEXT_EDIT_KEYS
    }

    private fun isCtrlCKey(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.VK_C || e.keyChar == 'c' || e.keyChar == 'C' || e.keyChar.code == 3

    private fun isCancelKey(e: KeyEvent): Boolean {
        val isCtrl = isPureCtrl(e)
        val isEscape = e.keyCode == KeyEvent.VK_ESCAPE
        val isCtrlC = isCtrl && isCtrlCKey(e)
        val isCtrlBracket = isCtrl && e.keyCode == KeyEvent.VK_OPEN_BRACKET
        return isEscape || isCtrlC || isCtrlBracket
    }

    fun show(type: HelixPromptType, count: Int = 1) {
        stopPreviewTimer()
        HelixRegexPreviewHighlighter.clear(editor)

        currentType = type
        currentCount = count
        baseSnapshot = HelixActions.captureCarets(editor)
        badgeBadge.setText(type.badge)
        historyNavigator = HelixPromptHistoryNavigator(type.toCategory())

        isUpdatingPreview = true
        lastPreviewQuery = null
        registerHelper.reset(statusLabel)
        textField.text = ""
        statusLabel.text = ""
        isUpdatingPreview = false

        isVisible = true
        revalidate()
        repaint()

        SwingUtilities.invokeLater {
            textField.requestFocusInWindow()
        }
    }

    private fun onInputChanged() {
        if (isUpdatingPreview) return
        val app = ApplicationManager.getApplication()
        val isHeadless = app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)
        if (isHeadless || !currentType.isRegexSelectionType) {
            updatePreview()
            return
        }
        stopPreviewTimer()
        previewTimer = Timer(PREVIEW_DEBOUNCE_MS) {
            if (isVisible && !editor.isDisposed) {
                updatePreview()
            }
        }.apply {
            isRepeats = false
            start()
        }
    }

    private fun stopPreviewTimer() {
        previewTimer?.stop()
        previewTimer = null
    }

    private fun updatePreview() {
        if (isUpdatingPreview) return
        val query = textField.text
        if (query == lastPreviewQuery) return
        lastPreviewQuery = query

        if (currentType.isShellType) {
            statusLabel.text = if (query.isEmpty()) "" else HelixBundle.message("prompt.shell.pressEnter")
            statusLabel.foreground = HINT_FG
            return
        }

        if (query.isEmpty()) {
            HelixRegexPreviewHighlighter.clear(editor)
            if (currentType == HelixPromptType.SEARCH || currentType == HelixPromptType.RSEARCH) {
                HelixActions.restoreCarets(editor, baseSnapshot)
            }
            statusLabel.text = ""
            statusLabel.foreground = HINT_FG
            return
        }

        try {
            HelixReadAction.runWriteIntent {
                when (currentType) {
                    HelixPromptType.SEARCH -> {
                        HelixActions.previewSearch(
                            editor,
                            query,
                            backward = false,
                            count = currentCount,
                            baseSnapshot = baseSnapshot,
                        )
                        val matches = HelixActions.countDocumentRegexMatches(editor, query)
                        updateStatusText(matches)
                    }

                    HelixPromptType.RSEARCH -> {
                        HelixActions.previewSearch(
                            editor,
                            query,
                            backward = true,
                            count = currentCount,
                            baseSnapshot = baseSnapshot,
                        )
                        val matches = HelixActions.countDocumentRegexMatches(editor, query)
                        updateStatusText(matches)
                    }

                    HelixPromptType.SELECT -> applyRegexSelectionPreview(query, HelixRegexPreviewKind.SELECT)

                    HelixPromptType.SPLIT -> applyRegexSelectionPreview(query, HelixRegexPreviewKind.SPLIT)

                    HelixPromptType.KEEP -> applyRegexSelectionPreview(query, HelixRegexPreviewKind.KEEP)

                    HelixPromptType.REMOVE -> applyRegexSelectionPreview(query, HelixRegexPreviewKind.REMOVE)

                    else -> Unit
                }
            }
        } catch (_: Exception) {
            HelixRegexPreviewHighlighter.clear(editor)
            statusLabel.text = HelixBundle.message("prompt.regex.invalid")
            statusLabel.foreground = MATCH_WARN_FG
        }
    }

    private fun applyRegexSelectionPreview(query: String, kind: HelixRegexPreviewKind) {
        val result = HelixRegexActions.computeRegexPreview(editor, query, kind, baseSnapshot)
        if (!result.isValidRegex) {
            HelixRegexPreviewHighlighter.clear(editor)
            statusLabel.text = HelixBundle.message("prompt.regex.invalid")
            statusLabel.foreground = MATCH_WARN_FG
            return
        }
        HelixRegexPreviewHighlighter.update(editor, result)
        when (kind) {
            HelixRegexPreviewKind.SELECT,
            HelixRegexPreviewKind.SPLIT,
            HelixRegexPreviewKind.SUBSTITUTE,
            -> updateStatusText(result.matchCount)

            HelixRegexPreviewKind.KEEP, HelixRegexPreviewKind.REMOVE -> updateStatusSelectionCount(result.matchCount)
        }
    }

    private fun updateStatusSelectionCount(count: Int) {
        val displayCount = if (count >=
            HelixRegexActions.MAX_MATCH_COUNT
        ) {
            "${HelixRegexActions.MAX_MATCH_COUNT}+"
        } else {
            count.toString()
        }
        statusLabel.text = when {
            count == 1 -> HelixBundle.message("prompt.selections.one")
            count > 1 -> HelixBundle.message("prompt.selections.count", displayCount)
            else -> HelixBundle.message("prompt.selections.zero")
        }
        statusLabel.foreground = if (count > 0) MATCH_SUCCESS_FG else MATCH_WARN_FG
    }

    private fun updateStatusText(matches: Int) {
        val displayCount = if (matches >=
            HelixRegexActions.MAX_MATCH_COUNT
        ) {
            "${HelixRegexActions.MAX_MATCH_COUNT}+"
        } else {
            matches.toString()
        }
        statusLabel.text = when {
            matches == 1 -> HelixBundle.message("prompt.matches.one")
            matches > 1 -> HelixBundle.message("prompt.matches.count", displayCount)
            else -> HelixBundle.message("prompt.matches.zero")
        }
        statusLabel.foreground = if (matches > 0) MATCH_SUCCESS_FG else MATCH_WARN_FG
    }

    private fun restoreStatusAfterRegisterPrompt() {
        lastPreviewQuery = null
        updatePreview()
    }

    fun commitAndClose() {
        stopPreviewTimer()
        registerHelper.reset(statusLabel)
        HelixRegexPreviewHighlighter.clear(editor)
        val query = textField.text
        val type = currentType
        val snapshot = baseSnapshot
        hideBar()

        if (query.isNotEmpty() && !editor.isDisposed) {
            HelixPromptHistory.add(type.toCategory(), query)
            HelixReadAction.runWriteIntent {
                when (type) {
                    HelixPromptType.SEARCH -> {
                        HelixActions.lastSearchPattern = query
                        HelixActions.lastSearchBackward = false
                    }

                    HelixPromptType.RSEARCH -> {
                        HelixActions.lastSearchPattern = query
                        HelixActions.lastSearchBackward = true
                    }

                    HelixPromptType.SELECT -> HelixActions.selectRegex(editor, query)

                    HelixPromptType.SPLIT -> HelixActions.splitSelection(editor, query)

                    HelixPromptType.KEEP -> HelixActions.filterSelections(editor, query, keepMatching = true)

                    HelixPromptType.REMOVE -> HelixActions.filterSelections(editor, query, keepMatching = false)

                    else -> if (type.isShellType) {
                        HelixShellActions.executePromptCommand(editor, type, query, snapshot)
                    }
                }
            }
        }
    }

    fun cancelAndClose() {
        stopPreviewTimer()
        registerHelper.reset(statusLabel)
        HelixRegexPreviewHighlighter.clear(editor)
        historyNavigator.reset()
        if (!editor.isDisposed) {
            if (currentType == HelixPromptType.SEARCH || currentType == HelixPromptType.RSEARCH) {
                HelixReadAction.runWriteIntent {
                    HelixActions.restoreCarets(editor, baseSnapshot)
                }
            }
        }
        hideBar()
    }

    private fun isHistoryUp(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.VK_UP || (isPureCtrl(e) && e.keyCode == KeyEvent.VK_P)

    private fun isHistoryDown(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.VK_DOWN || (isPureCtrl(e) && e.keyCode == KeyEvent.VK_N)

    private fun setTextFromHistory(text: String) {
        textField.text = text
        textField.caretPosition = text.length
    }

    private fun hideBar() {
        isVisible = false
        if (!editor.isDisposed) {
            editor.component.revalidate()
            editor.component.repaint()
            editor.contentComponent.requestFocusInWindow()
        }
    }

    companion object {
        private const val PREVIEW_DEBOUNCE_MS = 60

        private val PROMPT_TEXT_EDIT_KEYS = setOf(
            KeyEvent.VK_ENTER,
            KeyEvent.VK_BACK_SPACE,
            KeyEvent.VK_DELETE,
            KeyEvent.VK_LEFT,
            KeyEvent.VK_RIGHT,
            KeyEvent.VK_UP,
            KeyEvent.VK_DOWN,
            KeyEvent.VK_HOME,
            KeyEvent.VK_END,
        )

        private val CARD_BG get() = HelixTheme.CARD_BG
        private val CARD_BORDER get() = HelixTheme.CARD_BORDER
        private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
        private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
        private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG
        private val MATCH_SUCCESS_FG get() = HelixTheme.MATCH_SUCCESS_FG
        private val MATCH_WARN_FG get() = HelixTheme.MATCH_WARN_FG
        private val HINT_FG get() = HelixTheme.HINT_FG

        private val PROMPT_BAR_KEY = Key.create<HelixPromptBar>("HelixPromptBar")

        fun getOrCreate(editor: Editor): HelixPromptBar {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            var bar = hostEditor.getUserData(PROMPT_BAR_KEY)
            if (bar == null) {
                bar = HelixPromptBar(hostEditor)
                hostEditor.putUserData(PROMPT_BAR_KEY, bar)
                hostEditor.component.add(bar, BorderLayout.SOUTH)
                hostEditor.component.revalidate()
            }
            return bar
        }

        var lastShownType: HelixPromptType? = null

        fun show(editor: Editor, type: HelixPromptType, count: Int = 1) {
            lastShownType = type
            val app = ApplicationManager.getApplication()
            if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
                return
            }

            if (app != null && !app.isDispatchThread) {
                SwingUtilities.invokeLater { show(editor, type, count) }
                return
            }

            val bar = getOrCreate(editor)
            bar.show(type, count)
        }

        fun cancelRegisterPrompt(editor: Editor): Boolean {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            if (hostEditor.isDisposed) return false
            val bar = hostEditor.getUserData(PROMPT_BAR_KEY) ?: return false
            if (!bar.isVisible || !bar.isRegisterPromptPending) return false
            bar.registerHelper.reset(bar.statusLabel) { bar.restoreStatusAfterRegisterPrompt() }
            return true
        }

        fun commitActivePrompt(editor: Editor): Boolean {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            if (hostEditor.isDisposed) return false
            val bar = hostEditor.getUserData(PROMPT_BAR_KEY)
            if (bar != null && bar.isVisible) {
                bar.commitAndClose()
                return true
            }
            return false
        }

        fun cancelActivePrompt(editor: Editor): Boolean {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            if (hostEditor.isDisposed) return false
            val bar = hostEditor.getUserData(PROMPT_BAR_KEY)
            if (bar != null && bar.isVisible) {
                bar.cancelAndClose()
                return true
            }
            return false
        }

        fun isPromptActive(editor: Editor): Boolean {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            val bar = hostEditor.getUserData(PROMPT_BAR_KEY)
            return bar != null && bar.isVisible
        }

        fun isPromptComponent(editor: Editor, component: Component): Boolean {
            val hostEditor = HelixStateManager.resolveHostEditor(editor)
            val bar = hostEditor.getUserData(PROMPT_BAR_KEY) ?: return false
            return bar.isVisible && (bar == component || SwingUtilities.isDescendingFrom(component, bar))
        }
    }
}
