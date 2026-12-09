// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.JBPopupListener
import com.intellij.openapi.ui.popup.LightweightWindowEvent
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBUI
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixRegexActions
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridBagLayout
import java.awt.RenderingHints
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.KeyStroke
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

object HelixSearchPopup {

    private var activePopup: JBPopup? = null

    fun isShowing(): Boolean {
        val popup = activePopup ?: return false
        val app = ApplicationManager.getApplication()
        val isHeadless = app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)
        return !popup.isDisposed && (isHeadless || popup.isVisible)
    }

    fun cancelActive(): Boolean {
        val popup = activePopup ?: return false
        activePopup = null
        if (!popup.isDisposed) {
            val app = ApplicationManager.getApplication()
            val isHeadless = app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)
            if (isHeadless) {
                com.intellij.openapi.util.Disposer.dispose(popup)
            } else {
                popup.cancel()
            }
            return true
        }
        return false
    }

    private fun isCtrlCKey(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.VK_C || e.keyChar == 'c' || e.keyChar == 'C' || e.keyChar.code == 3

    private fun isCancelKey(e: KeyEvent): Boolean {
        val isCtrl = e.isControlDown && !e.isMetaDown && !e.isAltDown
        val isEscape = e.keyCode == KeyEvent.VK_ESCAPE
        val isCtrlC = isCtrl && isCtrlCKey(e)
        val isCtrlBracket = isCtrl && e.keyCode == KeyEvent.VK_OPEN_BRACKET
        return isEscape || isCtrlC || isCtrlBracket
    }

    private val CARD_BG get() = HelixTheme.CARD_BG
    private val CARD_BORDER get() = HelixTheme.CARD_BORDER
    private val DIVIDER_COLOR get() = HelixTheme.DIVIDER_COLOR
    private val TITLE_COLOR get() = HelixTheme.TITLE_COLOR
    private val CANCEL_COLOR get() = HelixTheme.CANCEL_COLOR

    private val KEYCAP_BG get() = HelixTheme.KEYCAP_BG
    private val KEYCAP_BORDER get() = HelixTheme.KEYCAP_BORDER
    private val KEYCAP_FG get() = HelixTheme.KEYCAP_FG

    private val INPUT_BG get() = HelixTheme.INPUT_BG
    private val INPUT_BORDER get() = HelixTheme.INPUT_BORDER
    private val INPUT_FOCUS_BORDER get() = HelixTheme.INPUT_FOCUS_BORDER

    private val HINT_FG get() = HelixTheme.HINT_FG
    private val MATCH_SUCCESS_FG get() = HelixTheme.MATCH_SUCCESS_FG
    private val MATCH_WARN_FG get() = HelixTheme.MATCH_WARN_FG

    private class RoundedCardPanel(private val cornerRadius: Int = 12) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val arc = JBUI.scale(cornerRadius)
            g2.color = CARD_BG
            g2.fillRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.color = CARD_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private class KeycapBadge(
        keyText: String,
        private val minWidth: Int = 22,
        private val height: Int = 22,
        fontSize: Float = 11.5f,
    ) : JPanel(BorderLayout()) {
        private val label = JBLabel(keyText, SwingConstants.CENTER)

        init {
            isOpaque = false
            label.font = Font(Font.MONOSPACED, Font.BOLD, JBUI.scaleFontSize(fontSize))
            label.foreground = KEYCAP_FG
            add(label, BorderLayout.CENTER)
            border = JBUI.Borders.empty(0, 5, 2, 5)
        }

        override fun getPreferredSize(): Dimension {
            val pref = super.getPreferredSize()
            val w = maxOf(pref.width, JBUI.scale(minWidth))
            val h = maxOf(pref.height, JBUI.scale(height))
            return Dimension(w, h)
        }

        override fun getMinimumSize(): Dimension = preferredSize
        override fun getMaximumSize(): Dimension = preferredSize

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

    private class InputBoxPanel : JPanel(BorderLayout(JBUI.scale(8), 0)) {
        var isFocused: Boolean = false

        init {
            isOpaque = false
            border = JBUI.Borders.empty(5, 8)
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val arc = JBUI.scale(8)
            g2.color = INPUT_BG
            g2.fillRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.color = if (isFocused) INPUT_FOCUS_BORDER else INPUT_BORDER
            g2.drawRoundRect(0, 0, width - 1, height - 1, arc, arc)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private class DividerPanel : JPanel() {
        init {
            isOpaque = true
            background = DIVIDER_COLOR
            preferredSize = Dimension(Short.MAX_VALUE.toInt(), 1)
            maximumSize = Dimension(Short.MAX_VALUE.toInt(), 1)
        }
    }

    fun show(editor: Editor, backward: Boolean = false, count: Int = 1) {
        val app = ApplicationManager.getApplication()
        if (app != null && !app.isDispatchThread) {
            SwingUtilities.invokeLater { show(editor, backward, count) }
            return
        }

        val cardPanel = RoundedCardPanel(cornerRadius = 12)
        cardPanel.border = JBUI.Borders.empty(10, 14)
        cardPanel.preferredSize = Dimension(JBUI.scale(460), JBUI.scale(136))

        val headerRow = createHeaderRow(backward)

        // 2. Input Box
        val inputBox = InputBoxPanel()
        val badge = KeycapBadge(if (backward) "?" else "/", minWidth = 24, height = 24, fontSize = 12f)
        val badgeWrapper = JPanel(GridBagLayout()).apply {
            isOpaque = false
            add(badge)
        }
        inputBox.add(badgeWrapper, BorderLayout.WEST)

        val textField = JBTextField()
        textField.font = Font(Font.MONOSPACED, Font.PLAIN, JBUI.scaleFontSize(13f))
        textField.foreground = HelixTheme.ITEM_TEXT_COLOR
        textField.caretColor = HelixTheme.ITEM_TEXT_COLOR
        textField.emptyText.text = if (backward) {
            HelixBundle.message("popup.search.placeholder.backward")
        } else {
            HelixBundle.message("popup.search.placeholder.forward")
        }
        textField.border = BorderFactory.createEmptyBorder()
        textField.isOpaque = false
        inputBox.add(textField, BorderLayout.CENTER)

        textField.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) {
                inputBox.isFocused = true
                inputBox.repaint()
            }
            override fun focusLost(e: FocusEvent?) {
                inputBox.isFocused = false
                inputBox.repaint()
            }
        })

        // 3. Footer Row
        val (footerRow, statusLabel) = createFooterRow()

        // Assemble Content Panel
        val contentPanel = JPanel()
        contentPanel.isOpaque = false
        contentPanel.layout = BoxLayout(contentPanel, BoxLayout.Y_AXIS)
        contentPanel.add(headerRow)
        contentPanel.add(DividerPanel())
        contentPanel.add(Box.createVerticalStrut(JBUI.scale(8)))
        contentPanel.add(inputBox)
        contentPanel.add(Box.createVerticalStrut(JBUI.scale(8)))
        contentPanel.add(DividerPanel())
        contentPanel.add(footerRow)

        cardPanel.add(contentPanel, BorderLayout.CENTER)

        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(cardPanel, textField)
            .setRequestFocus(true)
            .setFocusable(true)
            .setCancelOnClickOutside(true)
            .setCancelKeyEnabled(false)
            .setShowBorder(false)
            .setShowShadow(true)
            .createPopup()

        var lastQuery: String? = null
        fun updateStatus() {
            val query = textField.text
            if (query == lastQuery) return
            lastQuery = query
            if (query.isEmpty()) {
                statusLabel.text = HelixBundle.message("popup.search.hint.typePattern")
                statusLabel.foreground = HINT_FG
            } else {
                try {
                    val matches = HelixReadAction.compute {
                        HelixActions.countDocumentRegexMatches(editor, query)
                    }
                    val displayMatches = if (matches >=
                        HelixRegexActions.MAX_MATCH_COUNT
                    ) {
                        "${HelixRegexActions.MAX_MATCH_COUNT}+"
                    } else {
                        matches.toString()
                    }
                    statusLabel.text = when {
                        matches == 1 -> HelixBundle.message("popup.search.matches.one")
                        matches > 1 -> HelixBundle.message("popup.search.matches.found", displayMatches)
                        else -> HelixBundle.message("popup.search.matches.zero")
                    }
                    statusLabel.foreground = if (matches > 0) MATCH_SUCCESS_FG else MATCH_WARN_FG
                } catch (_: Exception) {
                    statusLabel.text = HelixBundle.message("prompt.regex.invalid")
                    statusLabel.foreground = MATCH_WARN_FG
                }
            }
        }

        textField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = updateStatus()
            override fun removeUpdate(e: DocumentEvent?) = updateStatus()
            override fun changedUpdate(e: DocumentEvent?) = updateStatus()
        })

        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when {
                    e.keyCode == KeyEvent.VK_ENTER -> {
                        val pattern = textField.text
                        popup.cancel()
                        if (pattern.isNotEmpty()) {
                            HelixReadAction.runWriteIntent {
                                val state = HelixStateManager.getOrCreate(editor)
                                if (state.mode == HelixMode.SELECT) {
                                    HelixActions.lastSearchPattern = pattern
                                    HelixActions.lastSearchBackward = backward
                                    HelixSearchActions.searchNext(editor, count = count)
                                } else {
                                    HelixActions.search(editor, pattern, backward = backward, count = count)
                                }
                            }
                        }
                        e.consume()
                    }

                    isCancelKey(e) -> {
                        popup.cancel()
                        e.consume()
                    }
                }
            }
        })

        val cancelAction = Runnable { popup.cancel() }
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_C, KeyEvent.CTRL_DOWN_MASK),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )
        textField.registerKeyboardAction(
            { cancelAction.run() },
            KeyStroke.getKeyStroke(KeyEvent.VK_OPEN_BRACKET, KeyEvent.CTRL_DOWN_MASK),
            JComponent.WHEN_IN_FOCUSED_WINDOW,
        )

        popup.addListener(object : JBPopupListener {
            override fun onClosed(event: LightweightWindowEvent) {
                if (activePopup === popup) {
                    activePopup = null
                }
            }
        })
        activePopup = popup

        if (app != null && (app.isUnitTestMode || app.isHeadlessEnvironment)) {
            return
        }

        val project = editor.project
        if (project != null) {
            popup.showCenteredInCurrentWindow(project)
        } else {
            popup.showInBestPositionFor(editor)
        }
    }

    private fun createHeaderRow(backward: Boolean): JPanel {
        val headerRow = JPanel(BorderLayout())
        headerRow.isOpaque = false

        val titleText = if (backward) {
            HelixBundle.message("popup.search.title.backward")
        } else {
            HelixBundle.message("popup.search.title.forward")
        }
        val titleLabel = JBLabel(titleText)
        titleLabel.font = Font(Font.SANS_SERIF, Font.BOLD, JBUI.scaleFontSize(10.5f))
        titleLabel.foreground = TITLE_COLOR

        val cancelLabel = JBLabel(HelixBundle.message("popup.hint.escToCancel"))
        cancelLabel.font = Font(Font.SANS_SERIF, Font.BOLD, JBUI.scaleFontSize(9.5f))
        cancelLabel.foreground = CANCEL_COLOR

        headerRow.add(titleLabel, BorderLayout.WEST)
        headerRow.add(cancelLabel, BorderLayout.EAST)
        headerRow.border = JBUI.Borders.empty(2, 2, 8, 2)
        return headerRow
    }

    private fun createFooterRow(): Pair<JPanel, JBLabel> {
        val footerRow = JPanel(BorderLayout())
        footerRow.isOpaque = false
        footerRow.border = JBUI.Borders.empty(6, 2, 2, 2)

        val statusLabel = JBLabel(HelixBundle.message("popup.search.hint.typePattern"))
        statusLabel.font = Font(Font.SANS_SERIF, Font.PLAIN, JBUI.scaleFontSize(11f))
        statusLabel.foreground = HINT_FG
        footerRow.add(statusLabel, BorderLayout.WEST)

        val shortcutsHint = JPanel()
        shortcutsHint.isOpaque = false
        shortcutsHint.layout = BoxLayout(shortcutsHint, BoxLayout.X_AXIS)

        fun createKeyHint(key: String, desc: String): JPanel {
            val p = JPanel()
            p.isOpaque = false
            p.layout = BoxLayout(p, BoxLayout.X_AXIS)
            val kb = KeycapBadge(key, minWidth = 20, height = 20, fontSize = 10.5f)
            val d = JBLabel(" $desc")
            d.font = Font(Font.SANS_SERIF, Font.PLAIN, JBUI.scaleFontSize(10.5f))
            d.foreground = HINT_FG
            p.add(kb)
            p.add(d)
            return p
        }

        shortcutsHint.add(createKeyHint("Enter", HelixBundle.message("popup.hint.search")))
        shortcutsHint.add(Box.createHorizontalStrut(JBUI.scale(10)))
        shortcutsHint.add(createKeyHint("Esc", HelixBundle.message("popup.hint.cancel")))
        footerRow.add(shortcutsHint, BorderLayout.EAST)
        return Pair(footerRow, statusLabel)
    }
}
