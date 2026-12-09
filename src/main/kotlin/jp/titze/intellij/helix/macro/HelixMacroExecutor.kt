// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.macro

import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.command.CommandProcessor
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.actionSystem.EditorActionManager
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.editor.HelixEscapeHandler
import jp.titze.intellij.helix.editor.HelixInsertTracker
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeyStroke
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixKeymapResult
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup
import java.awt.event.KeyEvent

sealed class HelixMacroToken {
    data class TypedChar(val char: Char) : HelixMacroToken()
    data class SpecialStroke(val stroke: HelixKeyStroke) : HelixMacroToken()
}

/**
 * Executes Helix inline macros defined with '@...' syntax (e.g., '@f"lmi"').
 */
object HelixMacroExecutor {

    private const val MAX_MACRO_DEPTH = 10
    private var executionDepth = 0

    var isExecutingMacro: Boolean = false
        private set

    fun parseMacro(macroText: String): List<HelixMacroToken> {
        val clean = macroText.removePrefix("@")
        if (clean.isEmpty()) return emptyList()

        val tokens = mutableListOf<HelixMacroToken>()
        var i = 0
        while (i < clean.length) {
            val c = clean[i]
            if (c == '<') {
                val closeIdx = clean.indexOf('>', i + 1)
                if (closeIdx != -1) {
                    val rawName = clean.substring(i + 1, closeIdx).trim()
                    tokens.add(parseSpecialToken(rawName))
                    i = closeIdx + 1
                    continue
                }
            }
            tokens.add(HelixMacroToken.TypedChar(c))
            i++
        }
        return tokens
    }

    private fun parseSpecialToken(name: String): HelixMacroToken {
        val lower = name.lowercase()
        return when (lower) {
            "lt" -> HelixMacroToken.TypedChar('<')
            "gt" -> HelixMacroToken.TypedChar('>')
            else -> HelixMacroToken.SpecialStroke(HelixKeyStroke.fromString(name))
        }
    }

    fun execute(macroString: String, editor: Editor, count: Int = 1): Boolean {
        if (executionDepth >= MAX_MACRO_DEPTH) return false
        val tokens = parseMacro(macroString)
        if (tokens.isEmpty()) return true

        val outerExecution = executionDepth == 0
        executionDepth++
        isExecutingMacro = true
        try {
            val runTokens = {
                repeat(count.coerceAtLeast(1)) {
                    for (token in tokens) {
                        executeToken(token, editor)
                    }
                }
            }
            val project = editor.project
            if (outerExecution && project != null) {
                CommandProcessor.getInstance().executeCommand(
                    project,
                    { runTokens() },
                    "Helix Macro",
                    null,
                )
            } else {
                runTokens()
            }
            return true
        } finally {
            executionDepth--
            if (executionDepth == 0) {
                isExecutingMacro = false
                HelixWhichKeyPopup.hide()
            }
        }
    }

    private fun executeToken(token: HelixMacroToken, editor: Editor) {
        when (token) {
            is HelixMacroToken.TypedChar -> executeTypedChar(token.char, editor)
            is HelixMacroToken.SpecialStroke -> executeSpecialStroke(token.stroke, editor)
        }
    }

    private fun executeTypedChar(charTyped: Char, editor: Editor) {
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (state.pendingSequence == "C-r") {
                HelixKeyHandler.handleKey(charTyped, editor)
                return
            }
            if (HelixKeyHandler.handleKey(charTyped, editor)) {
                return
            }
            insertCharInInsertMode(editor, charTyped)
            return
        }
        HelixKeyHandler.handleKey(charTyped, editor)
    }

    private fun insertCharInInsertMode(editor: Editor, charTyped: Char) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project ?: return
        val doc = editor.document
        val text = charTyped.toString()

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending {
                if (it.hasSelection()) it.selectionStart else it.offset
            }
            for (caret in carets) {
                if (caret.hasSelection()) {
                    val start = caret.selectionStart
                    val end = caret.selectionEnd
                    doc.replaceString(start, end, text)
                    caret.removeSelection()
                    caret.moveToOffset(start + 1)
                } else {
                    val offset = caret.offset.coerceIn(0, doc.textLength)
                    doc.insertString(offset, text)
                    caret.moveToOffset(offset + 1)
                }
            }
        }
        HelixInsertTracker.recordChar(charTyped)
    }

    private fun isEscapeStroke(stroke: HelixKeyStroke): Boolean =
        stroke.keyChar == '\u001b' || stroke.keyCode == KeyEvent.VK_ESCAPE

    private fun hasNoModifiers(stroke: HelixKeyStroke): Boolean = !stroke.isCtrl && !stroke.isAlt && !stroke.isMeta

    private fun isPrintableWithoutModifiers(stroke: HelixKeyStroke): Boolean {
        val ch = stroke.keyChar ?: return false
        return hasNoModifiers(stroke) && !ch.isISOControl()
    }

    private fun executeSpecialStroke(stroke: HelixKeyStroke, editor: Editor) {
        if (isEscapeStroke(stroke)) {
            HelixEscapeHandler.handleEscape(editor)
            return
        }

        if (isPrintableWithoutModifiers(stroke)) {
            executeTypedChar(stroke.keyChar!!, editor)
            return
        }

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable && executeInsertSpecialStroke(stroke, editor)) {
            return
        }

        val pending = state.pendingSequence
        when (val trieResult = HelixKeymapManager.resolveStep(state.mode, pending, stroke, editor.project)) {
            is HelixKeymapResult.Leaf -> {
                val count = state.takeCount() ?: 1
                state.clearPendingSequence()
                HelixCommandRegistry.execute(trieResult.command, editor, count)
                return
            }

            is HelixKeymapResult.Branch -> {
                val strokeStr = stroke.toDisplayString()
                val nextPrefix = when (pending) {
                    "" -> strokeStr
                    " " -> " $strokeStr"
                    else -> "$pending $strokeStr"
                }
                state.setPendingSequence(nextPrefix)
                return
            }

            HelixKeymapResult.None -> Unit
        }

        executeStandardSpecialKey(stroke, editor)
    }

    private fun executeInsertSpecialStroke(stroke: HelixKeyStroke, editor: Editor): Boolean {
        val noMods = !stroke.isCtrl && !stroke.isAlt && !stroke.isMeta && !stroke.isShift
        if (noMods) {
            return executeInsertPlainSpecialKey(stroke.keyCode, editor)
        }
        if (stroke.isAlt && !stroke.isCtrl && !stroke.isMeta) {
            return executeInsertAltKey(stroke, editor)
        }
        return false
    }

    private fun executeInsertPlainSpecialKey(keyCode: Int, editor: Editor): Boolean = when (keyCode) {
        KeyEvent.VK_ENTER -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_ENTER)
            HelixInsertTracker.recordChar('\n')
            true
        }

        KeyEvent.VK_TAB -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_TAB)
            HelixInsertTracker.recordChar('\t')
            true
        }

        KeyEvent.VK_BACK_SPACE -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_BACKSPACE)
            true
        }

        KeyEvent.VK_DELETE -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_DELETE)
            true
        }

        KeyEvent.VK_LEFT -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_LEFT)
            true
        }

        KeyEvent.VK_RIGHT -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_RIGHT)
            true
        }

        KeyEvent.VK_UP -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_UP)
            true
        }

        KeyEvent.VK_DOWN -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_DOWN)
            true
        }

        KeyEvent.VK_HOME -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_LINE_START)
            true
        }

        KeyEvent.VK_END -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_LINE_END)
            true
        }

        KeyEvent.VK_PAGE_UP -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_PAGE_UP)
            true
        }

        KeyEvent.VK_PAGE_DOWN -> {
            runEditorAction(editor, IdeActions.ACTION_EDITOR_MOVE_CARET_PAGE_DOWN)
            true
        }

        else -> false
    }

    private fun executeInsertAltKey(stroke: HelixKeyStroke, editor: Editor): Boolean = when {
        stroke.keyCode == KeyEvent.VK_BACK_SPACE -> {
            HelixActions.deleteWordBackward(editor)
            true
        }

        stroke.keyCode == KeyEvent.VK_DELETE || (!stroke.isShift && stroke.keyChar == 'd') -> {
            HelixActions.deleteWordForward(editor)
            true
        }

        else -> false
    }

    private fun runEditorAction(editor: Editor, actionId: String) {
        val handler = EditorActionManager.getInstance().getActionHandler(actionId)
        val dataContext = SimpleDataContext.builder()
            .add(CommonDataKeys.EDITOR, editor)
            .add(CommonDataKeys.PROJECT, editor.project)
            .build()
        WriteCommandAction.runWriteCommandAction(editor.project) {
            handler.execute(editor, editor.caretModel.primaryCaret, dataContext)
        }
    }

    private fun isAltOnly(stroke: HelixKeyStroke): Boolean = stroke.isAlt && !stroke.isCtrl && !stroke.isMeta

    private fun executeStandardSpecialKey(stroke: HelixKeyStroke, editor: Editor) {
        if (isAltOnly(stroke) && executeNormalAltFallback(stroke, editor)) {
            return
        }

        when (stroke.keyCode) {
            KeyEvent.VK_ENTER -> HelixKeyHandler.handleKey('\n', editor)

            KeyEvent.VK_TAB -> HelixKeyHandler.handleKey('\t', editor)

            KeyEvent.VK_BACK_SPACE -> HelixKeyHandler.handleKey('\b', editor)

            KeyEvent.VK_LEFT -> HelixMotions.moveLeft(editor, 1)

            KeyEvent.VK_RIGHT -> HelixMotions.moveRight(editor, 1)

            KeyEvent.VK_UP -> HelixMotions.moveUp(editor, 1)

            KeyEvent.VK_DOWN -> HelixMotions.moveDown(editor, 1)

            KeyEvent.VK_HOME -> HelixMotions.moveLineStart(editor)

            KeyEvent.VK_END -> HelixMotions.moveLineEnd(editor)

            KeyEvent.VK_PAGE_UP -> HelixMotions.pageUp(editor, 1)

            KeyEvent.VK_PAGE_DOWN -> HelixMotions.pageDown(editor, 1)

            else -> {
                val actionName = stroke.toDisplayString()
                HelixActionDelegate.executeAction(actionName, editor)
            }
        }
    }

    private fun executeNormalAltFallback(stroke: HelixKeyStroke, editor: Editor): Boolean = when {
        stroke.keyCode == KeyEvent.VK_BACK_QUOTE || stroke.keyChar == '`' -> {
            HelixActions.toUpperCase(editor, 1)
            true
        }

        stroke.keyChar == 'J' -> {
            HelixActions.joinLines(editor, 1, selectSpace = true)
            true
        }

        stroke.keyChar == '*' -> {
            HelixKeyHandler.recordJump(editor)
            HelixActions.searchSelection(editor, detectWordBoundaries = false)
            true
        }

        stroke.keyChar == '(' -> {
            HelixActions.rotateSelectionsContents(editor, forward = false)
            true
        }

        stroke.keyChar == ')' -> {
            HelixActions.rotateSelectionsContents(editor, forward = true)
            true
        }

        else -> false
    }
}
