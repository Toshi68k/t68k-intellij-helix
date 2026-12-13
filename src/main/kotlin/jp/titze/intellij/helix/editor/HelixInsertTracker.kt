// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.ide.DataManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.command.CommandProcessor
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.RangeMarker
import com.intellij.openapi.editor.actionSystem.EditorActionManager
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.lang.ref.WeakReference

enum class HelixInsertEntryMode {
    STANDARD,
    OPEN_BELOW,
    OPEN_ABOVE,
}

object HelixInsertTracker {

    private val currentBuffer = StringBuilder()
    var lastInsertedText: String? = null
        private set
    var lastInsertEntryMode: HelixInsertEntryMode = HelixInsertEntryMode.STANDARD
        private set
    private var isRecording = false
    private var currentEntryMode = HelixInsertEntryMode.STANDARD
    private var pendingEntryMode: HelixInsertEntryMode? = null
    private var activeEditorRef: WeakReference<Editor>? = null
    private var insertMarker: RangeMarker? = null
    private var listenerDisposable: Disposable? = null
    private var hasDocumentChanges = false

    fun prepareEntryMode(mode: HelixInsertEntryMode) {
        pendingEntryMode = mode
    }

    fun startInsert(editor: Editor? = null) {
        cleanupTrackingSession()
        currentBuffer.clear()
        currentEntryMode = pendingEntryMode ?: HelixInsertEntryMode.STANDARD
        pendingEntryMode = null
        isRecording = true
        hasDocumentChanges = false
        if (editor != null && !editor.isDisposed) {
            attachDocumentTracker(editor)
        }
    }

    fun markBaseline(editor: Editor) {
        if (!isRecording || editor.isDisposed) return
        cleanupTrackingSession()
        currentBuffer.clear()
        hasDocumentChanges = false
        attachDocumentTracker(editor)
    }

    fun recordChar(c: Char) {
        if (isRecording) {
            currentBuffer.append(c)
        }
    }

    fun recordText(text: String) {
        if (isRecording) {
            currentBuffer.append(text)
        }
    }

    fun finishInsert(editor: Editor? = null) {
        if (!isRecording) return
        val trackedText = resolveTrackedText(editor)
        if (trackedText.isNotEmpty() || currentEntryMode != HelixInsertEntryMode.STANDARD) {
            lastInsertedText = trackedText
            lastInsertEntryMode = currentEntryMode
        }
        isRecording = false
        currentEntryMode = HelixInsertEntryMode.STANDARD
        currentBuffer.clear()
        cleanupTrackingSession()
    }

    fun reset() {
        cleanupTrackingSession()
        currentBuffer.clear()
        lastInsertedText = null
        lastInsertEntryMode = HelixInsertEntryMode.STANDARD
        currentEntryMode = HelixInsertEntryMode.STANDARD
        pendingEntryMode = null
        isRecording = false
        hasDocumentChanges = false
    }

    fun repeatLastInsert(editor: Editor, count: Int = 1): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        if (lastInsertEntryMode != HelixInsertEntryMode.STANDARD) {
            return repeatLineOpenInsert(editor, count)
        }
        val text = lastInsertedText ?: return false
        if (text.isEmpty()) return false
        val fullText = if (count > 1) text.repeat(count) else text

        insertTextAtAllCarets(editor, fullText)
        exitSelectModeIfNeeded(editor)
        return true
    }

    private fun repeatLineOpenInsert(editor: Editor, count: Int): Boolean {
        val text = lastInsertedText ?: ""
        val toSelectionEnd = lastInsertEntryMode == HelixInsertEntryMode.OPEN_BELOW
        val actionId = if (toSelectionEnd) "EditorStartNewLine" else "EditorStartNewLineBefore"
        val dataContext = DataManager.getInstance().getDataContext(editor.contentComponent)
        CommandProcessor.getInstance().executeCommand(
            editor.project,
            {
                repeat(count.coerceAtLeast(1)) {
                    HelixActions.collapseCaretsForLineOpen(editor, toSelectionEnd)
                    executeLineOpenAction(actionId, editor, dataContext)
                    if (text.isNotEmpty()) {
                        insertTextAtAllCarets(editor, text)
                    }
                }
            },
            "Repeat Insert",
            null,
        )
        exitSelectModeIfNeeded(editor)
        return true
    }

    private fun executeLineOpenAction(actionId: String, editor: Editor, dataContext: DataContext) {
        if (HelixActionDelegate.actionExecutor != null) {
            HelixActionDelegate.executeAction(actionId, editor)
            return
        }
        val handler = EditorActionManager.getInstance().getActionHandler(actionId)
        HelixEditorActionHandler.bypassNonInsertableGuard = true
        try {
            WriteCommandAction.runWriteCommandAction(editor.project) {
                handler.execute(editor, null, dataContext)
            }
        } finally {
            HelixEditorActionHandler.bypassNonInsertableGuard = false
        }
    }

    private fun insertTextAtAllCarets(editor: Editor, text: String) {
        val doc = editor.document
        WriteCommandAction.runWriteCommandAction(editor.project) {
            val carets = editor.caretModel.allCarets.sortedByDescending {
                if (it.hasSelection()) it.selectionStart else it.offset
            }
            for (caret in carets) {
                if (caret.hasSelection()) {
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    doc.replaceString(start, end, text)
                    caret.removeSelection()
                    caret.moveToOffset(start + text.length)
                } else {
                    val offset = caret.offset.coerceIn(0, doc.textLength)
                    doc.insertString(offset, text)
                    caret.moveToOffset(offset + text.length)
                }
            }
        }
    }

    private fun exitSelectModeIfNeeded(editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    private fun attachDocumentTracker(editor: Editor) {
        activeEditorRef = WeakReference(editor)
        val doc = editor.document
        val offset = editor.caretModel.primaryCaret.offset.coerceIn(0, doc.textLength)
        insertMarker = doc.createRangeMarker(offset, offset).apply {
            isGreedyToLeft = false
            isGreedyToRight = true
        }
        val disposable = Disposer.newDisposable("HelixInsertTracker")
        listenerDisposable = disposable
        doc.addDocumentListener(
            object : DocumentListener {
                override fun documentChanged(event: DocumentEvent) {
                    if (!hasDocumentChanges) {
                        reanchorMarkerOnFirstEdit(event)
                    }
                    hasDocumentChanges = true
                }
            },
            disposable,
        )
    }

    private fun reanchorMarkerOnFirstEdit(event: DocumentEvent) {
        val targetEditor = activeEditorRef?.get() ?: return
        if (targetEditor.isDisposed || targetEditor.caretModel.caretCount != 1) return
        val marker = insertMarker ?: return
        if (!marker.isValid) return
        val newStart = event.offset.coerceIn(0, event.document.textLength)
        val newEnd = (event.offset + event.newLength).coerceIn(newStart, event.document.textLength)
        if (newStart != marker.startOffset || newEnd != marker.endOffset) {
            marker.dispose()
            insertMarker = event.document.createRangeMarker(newStart, newEnd).apply {
                isGreedyToLeft = false
                isGreedyToRight = true
            }
        }
    }

    private fun resolveTrackedText(editor: Editor?): String {
        if (!hasDocumentChanges) return currentBuffer.toString()
        val targetEditor = editor ?: activeEditorRef?.get() ?: return currentBuffer.toString()
        val marker = insertMarker ?: return currentBuffer.toString()
        if (targetEditor.isDisposed || !marker.isValid) return currentBuffer.toString()

        val doc = targetEditor.document
        val start = marker.startOffset.coerceIn(0, doc.textLength)
        val end = marker.endOffset.coerceIn(start, doc.textLength)
        return doc.getText(TextRange(start, end))
    }

    private fun cleanupTrackingSession() {
        listenerDisposable?.let { Disposer.dispose(it) }
        listenerDisposable = null
        insertMarker?.let {
            if (it.isValid) {
                it.dispose()
            }
        }
        insertMarker = null
        activeEditorRef = null
    }
}
