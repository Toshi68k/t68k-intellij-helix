// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.actionSystem.EditorActionHandler
import com.intellij.openapi.editor.actionSystem.EditorActionManager
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.macro.HelixMacroRecorder
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.state.HelixStateManager

class HelixEditorActionHandler(private val actionId: String, private val originalHandler: EditorActionHandler?) :
    EditorActionHandler(false) {

    override fun doExecute(editor: Editor, caret: Caret?, dataContext: DataContext?) {
        if (!HelixEditorEligibility.isActive(editor) || bypassNonInsertableGuard) {
            originalHandler?.execute(editor, caret, dataContext)
            return
        }

        if (actionId == IdeActions.ACTION_EDITOR_ESCAPE) {
            val lookup = com.intellij.codeInsight.lookup.LookupManager.getActiveLookup(editor)
            if (lookup != null) {
                originalHandler?.execute(editor, caret, dataContext)
                return
            }
            HelixEscapeHandler.handleEscape(editor)
            return
        }

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (HelixEditorEligibility.isReadOnly(editor)) {
                HelixActions.enterNormalMode(editor)
                HelixEditorEligibility.notifyReadOnly(editor)
                return
            }
            originalHandler?.execute(editor, caret, dataContext)
            recordInsertEditorAction(actionId)
            return
        }

        // Non-insertable mode: do NOT modify buffer text
        when (actionId) {
            IdeActions.ACTION_EDITOR_BACKSPACE -> {
                if (HelixJumpToWord.isActive(editor)) {
                    HelixJumpToWord.handleBackspace(editor)
                    return
                }
                if (state.pendingSequence.isNotEmpty()) {
                    state.clearPendingSequence()
                    HelixMacroRecorder.recordKeyName("backspace")
                } else if (state.hasCount) {
                    state.removeLastCountDigit()
                    HelixMacroRecorder.recordKeyName("backspace")
                }
            }

            IdeActions.ACTION_EDITOR_ENTER -> {
                if (HelixJumpToWord.cancel(editor)) {
                    return
                }
                if (state.pendingSequence in listOf("f", "t", "F", "T", "r")) {
                    HelixKeyHandler.handleKey('\n', editor)
                    return
                }
                if (caret != null) {
                    caret.removeSelection()
                } else {
                    // In Helix, <ret> collapses selection to a single cursor
                    HelixMotions.collapseSelection(editor)
                }
                HelixMacroRecorder.recordKeyName("ret")
            }
            // For Delete or other editing actions in normal mode, do nothing
        }
    }

    private fun recordInsertEditorAction(id: String) {
        when (id) {
            IdeActions.ACTION_EDITOR_ENTER -> HelixMacroRecorder.recordKeyName("ret")
            IdeActions.ACTION_EDITOR_TAB -> HelixMacroRecorder.recordKeyName("tab")
            IdeActions.ACTION_EDITOR_BACKSPACE -> HelixMacroRecorder.recordKeyName("backspace")
            IdeActions.ACTION_EDITOR_DELETE -> HelixMacroRecorder.recordKeyName("del")
        }
    }

    override fun isEnabledForCaret(editor: Editor, caret: Caret, dataContext: DataContext?): Boolean {
        if (!HelixEditorEligibility.isActive(editor)) {
            return originalHandler?.isEnabled(editor, caret, dataContext) ?: true
        }

        if (actionId == IdeActions.ACTION_EDITOR_ESCAPE) {
            return true
        }

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (HelixEditorEligibility.isReadOnly(editor)) return false
            return originalHandler?.isEnabled(editor, caret, dataContext) ?: true
        }

        return when (actionId) {
            IdeActions.ACTION_EDITOR_BACKSPACE -> HelixJumpToWord.isActive(editor) ||
                state.hasCount || state.pendingSequence.isNotEmpty()

            IdeActions.ACTION_EDITOR_ENTER -> true

            IdeActions.ACTION_EDITOR_DELETE -> false

            else -> false
        }
    }

    companion object {
        @Volatile
        var bypassNonInsertableGuard: Boolean = false
        private var installed = false
        private val originalHandlers = mutableMapOf<String, EditorActionHandler?>()

        @Synchronized
        fun install() {
            if (installed) return
            installed = true

            val actionManager = EditorActionManager.getInstance()
            val actionsToWrap = listOf(
                IdeActions.ACTION_EDITOR_BACKSPACE,
                IdeActions.ACTION_EDITOR_DELETE,
                IdeActions.ACTION_EDITOR_ENTER,
                IdeActions.ACTION_EDITOR_TAB,
                IdeActions.ACTION_EDITOR_ESCAPE,
            )

            for (actionId in actionsToWrap) {
                val orig = actionManager.getActionHandler(actionId)
                originalHandlers[actionId] = orig
                actionManager.setActionHandler(actionId, HelixEditorActionHandler(actionId, orig))
            }
        }

        @Synchronized
        fun uninstall() {
            if (!installed) return
            val actionManager = EditorActionManager.getInstance()
            for ((actionId, orig) in originalHandlers) {
                val current = actionManager.getActionHandler(actionId)
                if (current is HelixEditorActionHandler) {
                    val fallback = orig ?: current.originalHandler
                    if (fallback != null) {
                        actionManager.setActionHandler(actionId, fallback)
                    }
                }
            }
            originalHandlers.clear()
            installed = false
        }
    }
}
