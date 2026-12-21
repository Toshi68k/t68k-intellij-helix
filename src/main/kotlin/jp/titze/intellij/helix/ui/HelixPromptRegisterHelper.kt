// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.ui

import com.intellij.openapi.editor.Editor
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.register.HelixRegisterManager
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent

/**
 * Shared `Ctrl+r <reg>` register-insertion helper for single-line prompt inputs
 * (`HelixPromptBar` and `HelixCommandPopup`).
 */
class HelixPromptRegisterHelper {

    var isPending: Boolean = false
        private set

    fun shouldSkipIdeKeyDispatcher(e: KeyEvent): Boolean = isPending || isCtrlR(e)

    fun reset(statusLabel: JBLabel? = null, onStatusRestore: (() -> Unit)? = null) {
        if (!isPending) return
        isPending = false
        if (onStatusRestore != null) {
            onStatusRestore()
        } else {
            statusLabel?.text = ""
        }
    }

    fun attach(
        textField: JBTextField,
        statusLabel: JBLabel,
        editorProvider: () -> Editor?,
        onStatusRestore: () -> Unit,
    ) {
        textField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (!isPending) {
                    if (isCtrlR(e)) {
                        arm(statusLabel)
                        e.consume()
                    }
                    return
                }

                if (isModifierOnlyKey(e.keyCode)) return

                if (isCancelKey(e) || isNonRegisterActionKey(e.keyCode)) {
                    disarm(onStatusRestore)
                    e.consume()
                    return
                }

                // Consume printable KEY_PRESSED while armed; KEY_TYPED resolves the actual char (including Shift).
                e.consume()
            }

            override fun keyTyped(e: KeyEvent) {
                if (!isPending) return
                if (hasNonShiftModifier(e)) {
                    e.consume()
                    return
                }
                val ch = e.keyChar
                if (ch == KeyEvent.CHAR_UNDEFINED || ch.isISOControl()) {
                    e.consume()
                    return
                }
                disarm(onStatusRestore)
                insertRegister(textField, ch, editorProvider())
                e.consume()
            }
        })
    }

    private fun arm(statusLabel: JBLabel) {
        isPending = true
        statusLabel.text = HelixBundle.message("prompt.register.pending")
        statusLabel.foreground = HelixTheme.HINT_FG
    }

    private fun disarm(onStatusRestore: () -> Unit) {
        isPending = false
        onStatusRestore()
    }

    private fun insertRegister(textField: JBTextField, register: Char, editor: Editor?) {
        val raw = HelixRegisterManager.get(register, editor)?.text ?: return
        val normalized = normalizeForSingleLinePrompt(raw)
        if (normalized.isEmpty()) return
        textField.replaceSelection(normalized)
    }

    companion object {
        private val MODIFIER_KEY_CODES = setOf(
            KeyEvent.VK_SHIFT,
            KeyEvent.VK_CONTROL,
            KeyEvent.VK_ALT,
            KeyEvent.VK_META,
            KeyEvent.VK_CAPS_LOCK,
        )

        private val NON_REGISTER_ACTION_KEYS = setOf(
            KeyEvent.VK_ENTER,
            KeyEvent.VK_BACK_SPACE,
            KeyEvent.VK_TAB,
            KeyEvent.VK_DELETE,
            KeyEvent.VK_LEFT,
            KeyEvent.VK_RIGHT,
            KeyEvent.VK_UP,
            KeyEvent.VK_DOWN,
            KeyEvent.VK_HOME,
            KeyEvent.VK_END,
            KeyEvent.VK_PAGE_UP,
            KeyEvent.VK_PAGE_DOWN,
        )

        fun normalizeForSingleLinePrompt(text: String): String =
            text.trimEnd('\r', '\n').replace(Regex("\\r\\n|\\r|\\n"), " ")

        fun isCtrlR(e: KeyEvent): Boolean = isPureCtrl(e) && (e.keyCode == KeyEvent.VK_R || e.keyChar == '\u0012')

        private fun isPureCtrl(e: KeyEvent): Boolean = e.isControlDown && !e.isMetaDown && !e.isAltDown

        private fun hasNonShiftModifier(e: KeyEvent): Boolean = e.isControlDown || e.isMetaDown || e.isAltDown

        private fun isModifierOnlyKey(keyCode: Int): Boolean = keyCode in MODIFIER_KEY_CODES

        private fun isNonRegisterActionKey(keyCode: Int): Boolean = keyCode in NON_REGISTER_ACTION_KEYS

        private fun isCtrlCKey(e: KeyEvent): Boolean =
            e.keyCode == KeyEvent.VK_C || e.keyChar == 'c' || e.keyChar == 'C' || e.keyChar.code == 3

        private fun isCancelKey(e: KeyEvent): Boolean {
            val isCtrl = isPureCtrl(e)
            val isEscape = e.keyCode == KeyEvent.VK_ESCAPE
            val isCtrlC = isCtrl && isCtrlCKey(e)
            val isCtrlBracket = isCtrl && e.keyCode == KeyEvent.VK_OPEN_BRACKET
            return isEscape || isCtrlC || isCtrlBracket
        }
    }
}
