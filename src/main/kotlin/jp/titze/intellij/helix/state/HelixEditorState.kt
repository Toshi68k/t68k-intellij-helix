// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.state

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.RangeMarker

data class HelixPasteSpan(
    val marker: RangeMarker,
    val leadingNewline: Boolean = false,
    val trailingNewline: Boolean = false,
    val charAnchor: RangeMarker? = null,
)

class HelixPasteSession(
    val after: Boolean,
    val isReplace: Boolean,
    val cyclePieces: Boolean,
    var ringIndex: Int,
    var wasLinewise: Boolean,
    var spans: List<HelixPasteSpan>,
    val undoGroupId: String? = null,
) {
    fun dispose() {
        for (span in spans) {
            if (span.marker.isValid) {
                span.marker.dispose()
            }
            if (span.charAnchor?.isValid == true) {
                span.charAnchor.dispose()
            }
        }
        spans = emptyList()
    }
}

class HelixEditorState(val editor: Editor) {
    var mode: HelixMode = HelixMode.NORMAL
        private set

    private val pendingBuffer = StringBuilder()
    private val countBuffer = StringBuilder()
    private val listeners = mutableListOf<(HelixEditorState) -> Unit>()

    var yankRegister: String? = null
    var selectedRegister: Char? = null
        private set
    var pasteSession: HelixPasteSession? = null
    var isApplyingPasteMutation: Boolean = false

    val pendingSequence: String
        get() = pendingBuffer.toString()

    val count: Int?
        get() = countBuffer.toString().toIntOrNull()

    val hasCount: Boolean
        get() = countBuffer.isNotEmpty()

    fun clearPasteSession() {
        val current = pasteSession ?: return
        pasteSession = null
        current.dispose()
    }

    fun setMode(newMode: HelixMode) {
        if (mode != newMode) {
            val oldMode = mode
            mode = newMode
            if (newMode == HelixMode.INSERT) {
                jp.titze.intellij.helix.editor.HelixInsertTracker.startInsert(editor)
            } else if (oldMode == HelixMode.INSERT) {
                jp.titze.intellij.helix.editor.HelixInsertTracker.finishInsert(editor)
            }
            clearPasteSession()
            clearPendingSequence()
            clearCount()
            clearSelectedRegister()
            notifyListeners()
        }
    }

    fun setSelectedRegister(reg: Char?) {
        selectedRegister = reg
        notifyListeners()
    }

    fun clearSelectedRegister() {
        if (selectedRegister != null) {
            selectedRegister = null
            notifyListeners()
        }
    }

    fun appendKey(ch: Char) {
        pendingBuffer.append(ch)
        notifyListeners()
    }

    fun setPendingSequence(seq: String) {
        pendingBuffer.clear()
        pendingBuffer.append(seq)
        notifyListeners()
    }

    fun clearPendingSequence() {
        if (pendingBuffer.isNotEmpty()) {
            pendingBuffer.clear()
            notifyListeners()
        }
    }

    fun appendCountDigit(digit: Char) {
        countBuffer.append(digit)
        notifyListeners()
    }

    fun setCount(value: Int) {
        countBuffer.clear()
        if (value > 0) {
            countBuffer.append(value)
        }
        notifyListeners()
    }

    fun removeLastCountDigit() {
        if (countBuffer.isNotEmpty()) {
            countBuffer.deleteCharAt(countBuffer.length - 1)
            notifyListeners()
        }
    }

    fun takeCount(): Int? {
        val currentCount = count
        clearCount()
        return currentCount
    }

    fun clearCount() {
        if (countBuffer.isNotEmpty()) {
            countBuffer.clear()
            notifyListeners()
        }
    }

    fun addListener(listener: (HelixEditorState) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (HelixEditorState) -> Unit) {
        listeners.remove(listener)
    }

    fun notifyListeners() {
        for (listener in listeners) {
            listener(this)
        }
    }
}
