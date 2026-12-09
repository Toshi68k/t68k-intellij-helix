// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.macro

import jp.titze.intellij.helix.keymap.HelixKeyStroke
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.ui.HelixStatusBarWidget
import java.awt.event.KeyEvent
import java.util.concurrent.CopyOnWriteArrayList

data class HelixMacroRecordingStatus(val register: Char, val bufferPreview: String)

/**
 * Records modal Helix keystrokes and Insert-mode typed text into canonical `@...` strings
 * stored in `@` or named `"a`–`"z` registers.
 */
object HelixMacroRecorder {

    private const val ASCII_CTRL_MAX = 26

    @Volatile
    var isRecording: Boolean = false
        private set

    @Volatile
    var activeRegister: Char = '@'
        private set

    private val tokenBuffer = StringBuilder()
    private var suppressDepth = 0
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun getStatus(): HelixMacroRecordingStatus? =
        if (isRecording) HelixMacroRecordingStatus(activeRegister, tokenBuffer.toString()) else null

    fun getCurrentCanonicalMacro(): String? = if (isRecording) "@$tokenBuffer" else null

    fun startRecording(register: Char? = null) {
        val target = if (register != null && HelixRegisterManager.isMacroRegisterTarget(register)) {
            register
        } else {
            '@'
        }
        activeRegister = target
        tokenBuffer.clear()
        isRecording = true
        notifyListeners()
    }

    fun stopRecording(): String? {
        if (!isRecording) return null
        val raw = tokenBuffer.toString()
        val targetReg = activeRegister
        isRecording = false
        activeRegister = '@'
        tokenBuffer.clear()
        val saved = if (raw.isNotEmpty()) {
            val macroString = "@$raw"
            HelixRegisterManager.recordMacro(targetReg, macroString)
            macroString
        } else {
            null
        }
        notifyListeners()
        return saved
    }

    fun toggleRecording(register: Char? = null): Boolean {
        if (isRecording) {
            stopRecording()
        } else {
            startRecording(register)
        }
        return true
    }

    fun beginSuppress() {
        suppressDepth++
    }

    fun endSuppress() {
        if (suppressDepth > 0) {
            suppressDepth--
        }
    }

    inline fun <T> withoutRecording(block: () -> T): T {
        beginSuppress()
        return try {
            block()
        } finally {
            endSuppress()
        }
    }

    private fun canRecord(): Boolean = isRecording && !HelixMacroExecutor.isExecutingMacro && suppressDepth == 0

    fun recordTypedChar(charTyped: Char) {
        if (!canRecord()) return
        when {
            charTyped == '<' -> tokenBuffer.append("<lt>")

            charTyped == '>' -> tokenBuffer.append("<gt>")

            charTyped == '\n' || charTyped == '\r' -> tokenBuffer.append("<ret>")

            charTyped == '\t' -> tokenBuffer.append("<tab>")

            charTyped == '\b' -> tokenBuffer.append("<backspace>")

            charTyped == '\u001b' -> tokenBuffer.append("<esc>")

            charTyped.code in 1..ASCII_CTRL_MAX -> {
                tokenBuffer.append('<').append(HelixKeyStroke.fromChar(charTyped).toDisplayString()).append('>')
            }

            else -> tokenBuffer.append(charTyped)
        }
        notifyListeners()
    }

    fun recordEscape() {
        if (!canRecord()) return
        tokenBuffer.append("<esc>")
        notifyListeners()
    }

    fun recordKeyName(name: String) {
        if (!canRecord()) return
        tokenBuffer.append('<').append(name).append('>')
        notifyListeners()
    }

    fun recordStroke(stroke: HelixKeyStroke) {
        if (!canRecord()) return
        if (stroke.keyCode == KeyEvent.VK_ESCAPE || stroke.keyChar == '\u001b') {
            recordEscape()
            return
        }
        tokenBuffer.append('<').append(stroke.toDisplayString()).append('>')
        notifyListeners()
    }

    fun recordKeyEvent(e: KeyEvent) {
        if (!canRecord()) return
        recordStroke(normalizeKeyEvent(e))
    }

    private fun normalizeKeyEvent(e: KeyEvent): HelixKeyStroke {
        if (e.isAltDown && !e.isControlDown && !e.isMetaDown) {
            val altChar = resolveAltCharFromKeyCode(e) ?: resolveMacOptionChar(e.keyChar)
            if (altChar != null) {
                return HelixKeyStroke(
                    keyChar = altChar,
                    keyCode = e.keyCode,
                    isAlt = true,
                    isShift = false,
                )
            }
        }
        return HelixKeyStroke.fromKeyEvent(e)
    }

    private fun resolveAltCharFromKeyCode(e: KeyEvent): Char? {
        val code = e.keyCode
        if (code in KeyEvent.VK_A..KeyEvent.VK_Z) {
            val base = (code - KeyEvent.VK_A + 'a'.code).toChar()
            return if (e.isShiftDown) base.uppercaseChar() else base
        }
        return when (code) {
            KeyEvent.VK_BACK_QUOTE -> if (e.isShiftDown) '~' else '`'
            KeyEvent.VK_PERIOD -> '.'
            KeyEvent.VK_COMMA -> ','
            KeyEvent.VK_MINUS -> if (e.isShiftDown) '_' else '-'
            KeyEvent.VK_SEMICOLON -> if (e.isShiftDown) ':' else ';'
            KeyEvent.VK_8 -> if (e.isShiftDown) '*' else '8'
            KeyEvent.VK_9 -> if (e.isShiftDown) '(' else '9'
            KeyEvent.VK_0 -> if (e.isShiftDown) ')' else '0'
            KeyEvent.VK_1 -> if (e.isShiftDown) '!' else '1'
            KeyEvent.VK_BACK_SLASH -> if (e.isShiftDown) '|' else '\\'
            else -> null
        }
    }

    private fun resolveMacOptionChar(ch: Char): Char? = when (ch) {
        'Ç' -> 'C'
        'ß' -> 's'
        'ø' -> 'o'
        '≤' -> ','
        else -> null
    }

    fun reset() {
        isRecording = false
        activeRegister = '@'
        suppressDepth = 0
        tokenBuffer.clear()
        notifyListeners()
    }

    private fun notifyListeners() {
        for (listener in listeners) {
            listener()
        }
        HelixStatusBarWidget.updateAllWidgets()
    }
}
