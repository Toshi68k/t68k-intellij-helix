// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.ide.IdeEventQueue
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.KeyboardShortcut
import com.intellij.openapi.actionSystem.Shortcut
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.keymap.KeymapManager
import com.intellij.openapi.util.Disposer
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.keymap.HelixCommandRegistry
import jp.titze.intellij.helix.keymap.HelixKeyContext
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.keymap.HelixKeyStroke
import jp.titze.intellij.helix.keymap.HelixKeymapManager
import jp.titze.intellij.helix.keymap.HelixKeymapResult
import jp.titze.intellij.helix.keymap.HelixShortcutPolicy
import jp.titze.intellij.helix.keymap.HelixWindowKeymap
import jp.titze.intellij.helix.macro.HelixMacroManager
import jp.titze.intellij.helix.macro.HelixMacroRecorder
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixEditorState
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowGuard
import jp.titze.intellij.helix.toolwindow.HelixToolWindowNavigator
import jp.titze.intellij.helix.toolwindow.HelixToolWindowState
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.ui.HelixPromptBar
import jp.titze.intellij.helix.ui.HelixSearchManager
import jp.titze.intellij.helix.ui.HelixSearchPopup
import jp.titze.intellij.helix.ui.HelixSelectRegexPopup
import jp.titze.intellij.helix.ui.HelixWhichKeyPopup
import java.awt.AWTEvent
import java.awt.Component
import java.awt.KeyboardFocusManager
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import javax.swing.SwingUtilities

class HelixEventDispatcher : IdeEventQueue.EventDispatcher {

    override fun dispatch(e: AWTEvent): Boolean {
        if (e !is KeyEvent) return false
        if (handleWhichKeyPopupEvent(e) || handleSearchPopupEvent(e)) return true
        if (handleJumpToWordTabEvent(e)) return true

        val preHandled = handlePreDispatch(e)
        if (preHandled != null) return preHandled

        if (HelixToolWindowNavigator.handleActiveSpeedSearchEnter(e)) {
            return true
        }

        val eligibleToolWindow = HelixToolWindowGuard.findEligibleTarget(e.component)
        if (eligibleToolWindow != null) {
            return HelixToolWindowNavigator.dispatch(e, eligibleToolWindow)
        }

        if (handleTerminalToolWindowSwitcher(e)) {
            return true
        }

        val editor = findFocusedEditor(e)
        return if (editor != null && HelixEditorEligibility.isActive(editor)) {
            dispatchToEditor(e, editor)
        } else {
            false
        }
    }

    private fun handleTerminalToolWindowSwitcher(e: KeyEvent): Boolean {
        val shortcuts = resolveTerminalSwitcherShortcuts()
        if (shortcuts.isEmpty() || !matchesAnySingleStrokeShortcut(e, shortcuts)) return false

        val terminalComponent = HelixToolWindowGuard.findTerminalComponent(e.component) ?: return false
        if (!e.isControlDown && !e.isMetaDown) {
            HelixToolWindowState.markInterceptedKey(e.keyCode, e.keyChar, e.isShiftDown)
        }
        e.consume()
        HelixToolWindowSwitcher.startSpaceMenu(
            component = terminalComponent,
            toolWindowId = "Terminal",
            includeEditorTargets = true,
        )
        return true
    }

    private fun resolveTerminalSwitcherShortcuts(): Array<Shortcut> {
        terminalShortcutsProvider?.let { return it() }
        val keymap = try {
            KeymapManager.getInstance()?.activeKeymap
        } catch (_: Throwable) {
            null
        } ?: return emptyArray()
        return keymap.getShortcuts(TOOL_WINDOW_SWITCHER_ACTION_ID)
    }

    private fun matchesAnySingleStrokeShortcut(e: KeyEvent, shortcuts: Array<Shortcut>): Boolean {
        val eventMods = e.modifiersEx and RELEVANT_MODIFIER_MASK
        return shortcuts.any { shortcut ->
            if (shortcut !is KeyboardShortcut || shortcut.secondKeyStroke != null) return@any false
            val first = shortcut.firstKeyStroke
            val strokeMods = first.modifiers and RELEVANT_MODIFIER_MASK
            first.keyCode == e.keyCode && strokeMods == eventMods && !first.isOnKeyRelease
        }
    }

    private fun handlePreDispatch(e: KeyEvent): Boolean? {
        if (HelixToolWindowState.isDispatchingSynthetic) return false
        if (e.id == KeyEvent.KEY_TYPED) {
            val consumed = HelixToolWindowState.consumeInterceptedKey(e.keyChar)
            if (consumed) e.consume()
            return consumed
        }
        if (e.id != KeyEvent.KEY_PRESSED) return false
        return null
    }

    private fun dispatchToEditor(e: KeyEvent, editor: Editor): Boolean {
        if (HelixPromptBar.isPromptActive(editor)) {
            if (isPromptCancelKey(e)) {
                return HelixReadAction.runWriteIntent {
                    if (!HelixPromptBar.cancelRegisterPrompt(editor)) {
                        HelixPromptBar.cancelActivePrompt(editor)
                    }
                    e.consume()
                    true
                }
            }
            if (isInsideActivePromptBar(e, editor)) return false
            if (isPromptCommitKey(e)) {
                return HelixReadAction.runWriteIntent {
                    markEnterKeyTypedConsumed()
                    HelixPromptBar.commitActivePrompt(editor)
                    e.consume()
                    true
                }
            }
        }

        return HelixReadAction.runWriteIntent {
            dispatchToActiveEditor(e, editor)
        }
    }

    private fun dispatchToActiveEditor(e: KeyEvent, editor: Editor): Boolean {
        val isCtrl = e.isControlDown && !e.isMetaDown && !e.isAltDown
        val isAlt = e.isAltDown && !e.isControlDown && !e.isMetaDown
        val isNoModifiers = !e.isControlDown && !e.isMetaDown && !e.isAltDown && !e.isShiftDown

        if (handleEscapeEvent(e, editor, isNoModifiers, isCtrl)) return true

        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable && HelixEditorEligibility.isReadOnly(editor)) {
            HelixActions.enterNormalMode(editor)
            HelixEditorEligibility.notifyReadOnly(editor)
            e.consume()
            return true
        }
        val wasRecording = HelixMacroRecorder.isRecording
        val fnHandled = HelixMacroRecorder.withoutRecording {
            handleFunctionKey(e, editor, state)
        }
        if (fnHandled) {
            if (wasRecording && HelixMacroRecorder.isRecording) {
                HelixMacroRecorder.recordKeyEvent(e)
            }
            e.consume()
            return true
        }

        if (state.mode.isInsertable) {
            val handled = HelixMacroRecorder.withoutRecording {
                handleInsertShortcut(e, editor, state, isCtrl, isAlt)
            }
            if (handled) {
                if (wasRecording && HelixMacroRecorder.isRecording) {
                    HelixMacroRecorder.recordKeyEvent(e)
                }
                e.consume()
                return true
            }
            if (shouldRecordInsertNavigation(wasRecording, isNoModifiers, e, editor)) {
                HelixMacroRecorder.recordKeyEvent(e)
            }
            return false
        }

        if (handleMacroShortcut(e, editor, state)) {
            e.consume()
            return true
        }

        val handled = HelixMacroRecorder.withoutRecording {
            handleNormalShortcut(e, editor, state, isCtrl, isAlt, isNoModifiers)
        }

        if (handled) {
            if (wasRecording && HelixMacroRecorder.isRecording) {
                HelixMacroRecorder.recordKeyEvent(e)
            }
            e.consume()
            return true
        }

        return false
    }

    private fun shouldRecordInsertNavigation(
        wasRecording: Boolean,
        isNoModifiers: Boolean,
        e: KeyEvent,
        editor: Editor,
    ): Boolean {
        if (!wasRecording || !isNoModifiers || e.keyCode !in NAVIGATION_KEY_CODES) {
            return false
        }
        return com.intellij.codeInsight.lookup.LookupManager.getActiveLookup(editor) == null
    }

    private fun handleFunctionKey(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (!HelixKeyStroke.isFunctionKey(e.keyCode)) return false
        val stroke = HelixKeyStroke.fromKeyEvent(e)
        return when (
            val step = HelixKeymapManager.resolveStep(state.mode, state.pendingSequence, stroke, editor.project)
        ) {
            is HelixKeymapResult.Leaf -> {
                val count = state.takeCount() ?: 1
                state.clearPendingSequence()
                HelixWhichKeyPopup.hide()
                if (!isPasteCycleCommand(step.command)) {
                    state.clearPasteSession()
                }
                HelixReadAction.runWriteSafe(editor) {
                    HelixCommandRegistry.execute(step.command, editor, count)
                }
                true
            }

            is HelixKeymapResult.Branch -> {
                val nextPrefix = if (state.pendingSequence.isEmpty()) {
                    stroke.toDisplayString()
                } else {
                    "${state.pendingSequence} ${stroke.toDisplayString()}"
                }
                state.clearPasteSession()
                state.setPendingSequence(nextPrefix)
                HelixWhichKeyPopup.show(editor, nextPrefix)
                true
            }

            HelixKeymapResult.None -> {
                if (state.pendingSequence.isNotEmpty()) {
                    state.clearPendingSequence()
                    HelixWhichKeyPopup.hide()
                }
                false
            }
        }
    }

    private fun handleInsertShortcut(
        e: KeyEvent,
        editor: Editor,
        state: HelixEditorState,
        isCtrl: Boolean,
        isAlt: Boolean,
    ): Boolean = when {
        isCtrl -> handleCtrlInsertShortcut(e, editor, state)
        isAlt -> handleAltInsertShortcut(e, editor, state)
        else -> false
    }

    private fun handleNormalShortcut(
        e: KeyEvent,
        editor: Editor,
        state: HelixEditorState,
        isCtrl: Boolean,
        isAlt: Boolean,
        isNoModifiers: Boolean,
    ): Boolean = when {
        isCtrl -> handleCtrlShortcut(e, editor, state)

        isNoModifiers -> handleNoModifiersShortcut(e, editor, state).also { handled ->
            if (handled) state.clearPasteSession()
        }

        isAlt -> handleAltShortcut(e, editor, state).also { handled ->
            if (handled) state.clearPasteSession()
        }

        else -> false
    }

    private fun handleMacroShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (state.pendingSequence.isNotEmpty()) return false
        val stroke = HelixKeyStroke.fromKeyEvent(e)
        val step = HelixKeymapManager.resolveStep(state.mode, "", stroke, editor.project)
        if (step is HelixKeymapResult.Leaf && step.command == "record_macro") {
            state.takeCount()
            val targetRegister = state.selectedRegister
            lastConsumedMacroChar = stroke.keyChar ?: 'Q'
            return HelixMacroManager.toggleMacroRecording(editor, targetRegister, e)
        }
        return false
    }

    private fun handleWhichKeyPopupEvent(e: KeyEvent): Boolean {
        if (!HelixWhichKeyPopup.isShowing()) return false
        if (e.id == KeyEvent.KEY_PRESSED) {
            if (e.keyCode == KeyEvent.VK_TAB) {
                HelixWhichKeyPopup.toggleHintMode()
                e.consume()
                return true
            }
            if (isPromptCancelKey(e)) {
                val cancelled = HelixReadAction.runWriteIntent {
                    HelixWhichKeyPopup.cancelActive()
                }
                if (cancelled) {
                    e.consume()
                    return true
                }
            }
        }
        if (e.id == KeyEvent.KEY_TYPED && e.keyChar == '\t') {
            e.consume()
            return true
        }
        return false
    }

    private fun handleJumpToWordTabEvent(e: KeyEvent): Boolean {
        val isPressed = isTabKeyPressed(e)
        if (!isPressed && !isTabKeyTyped(e)) return false

        val editor = findFocusedEditor(e) ?: return false
        if (!HelixEditorEligibility.isActive(editor) || HelixPromptBar.isPromptActive(editor)) return false
        if (!HelixJumpToWord.isActive(editor)) return false

        if (isPressed) {
            HelixReadAction.runWriteIntent {
                HelixJumpToWord.cycleTargetKind(editor, backward = e.isShiftDown)
            }
        }
        e.consume()
        return true
    }

    private fun isTabKeyPressed(e: KeyEvent): Boolean =
        e.id == KeyEvent.KEY_PRESSED && e.keyCode == KeyEvent.VK_TAB && !hasNonShiftModifier(e)

    private fun isTabKeyTyped(e: KeyEvent): Boolean =
        e.id == KeyEvent.KEY_TYPED && e.keyChar == '\t' && !hasNonShiftModifier(e)

    private fun hasNonShiftModifier(e: KeyEvent): Boolean = e.isControlDown || e.isMetaDown || e.isAltDown

    private fun handleSearchPopupEvent(e: KeyEvent): Boolean {
        if (e.id != KeyEvent.KEY_PRESSED) return false
        val isPopupOpen = HelixSearchPopup.isShowing() || HelixSelectRegexPopup.isShowing()
        if (!isPopupOpen) return false
        if (isPromptCancelKey(e)) {
            val cancelled = HelixSearchPopup.cancelActive() || HelixSelectRegexPopup.cancelActive()
            if (cancelled) {
                e.consume()
                return true
            }
        }
        return false
    }

    private fun isCtrlCKey(e: KeyEvent): Boolean =
        e.keyCode == KeyEvent.VK_C || e.keyChar == 'c' || e.keyChar == 'C' || e.keyChar.code == 3

    private fun isPromptCancelKey(e: KeyEvent): Boolean {
        val isCtrl = e.isControlDown && !e.isMetaDown && !e.isAltDown
        val isNoModifiers = !e.isControlDown && !e.isMetaDown && !e.isAltDown && !e.isShiftDown
        val isEscape = isNoModifiers && e.keyCode == KeyEvent.VK_ESCAPE
        val isCtrlC = isCtrl && isCtrlCKey(e)
        val isCtrlBracket = isCtrl && e.keyCode == KeyEvent.VK_OPEN_BRACKET
        return isEscape || isCtrlC || isCtrlBracket
    }

    private fun isPromptCommitKey(e: KeyEvent): Boolean {
        val isNoModifiers = !e.isControlDown && !e.isMetaDown && !e.isAltDown && !e.isShiftDown
        return isNoModifiers && e.keyCode == KeyEvent.VK_ENTER
    }

    private fun isInsideActivePromptBar(e: KeyEvent, editor: Editor): Boolean {
        if (!HelixPromptBar.isPromptActive(editor)) return false
        val focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
        val component = e.component ?: focusOwner ?: return false
        return HelixPromptBar.isPromptComponent(editor, component)
    }

    private fun handleEscapeEvent(e: KeyEvent, editor: Editor, isNoModifiers: Boolean, isCtrl: Boolean): Boolean {
        val isEscape = (isNoModifiers && e.keyCode == KeyEvent.VK_ESCAPE) ||
            (isCtrl && e.keyCode == KeyEvent.VK_OPEN_BRACKET)
        if (!isEscape) return false
        val lookup = com.intellij.codeInsight.lookup.LookupManager.getActiveLookup(editor)
        if (lookup != null) return false
        HelixEscapeHandler.handleEscape(editor)
        e.consume()
        return true
    }

    private fun handleCtrlInsertShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean =
        dispatchCtrlTrieShortcut(e, editor, state, HelixKeyContext.INSERT)

    private fun handleAltInsertShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (dispatchCustomTrieShortcut(e, editor, state)) return true
        return when {
            e.keyCode == KeyEvent.VK_BACK_SPACE -> {
                HelixActions.deleteWordBackward(editor)
                true
            }

            isAltForwardDelete(e) -> {
                HelixActions.deleteWordForward(editor)
                true
            }

            else -> false
        }
    }

    private fun isAltForwardDelete(e: KeyEvent): Boolean = e.keyCode == KeyEvent.VK_DELETE || isAltD(e)

    private fun isAltD(e: KeyEvent): Boolean = !e.isShiftDown && (e.keyCode == KeyEvent.VK_D || e.keyChar == 'd')

    private fun handleCtrlShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (tryHandlePasteCycleShortcut(e, editor, state)) {
            return true
        }
        val windowHandled = handlePendingWindowCtrlChord(e, editor, state)
        if (windowHandled != null) {
            state.clearPasteSession()
            return windowHandled
        }
        return dispatchCtrlTrieShortcut(e, editor, state, HelixKeyContext.NORMAL)
    }

    private fun tryHandlePasteCycleShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (!isPasteCycleKeyEvent(e) || !canCyclePasteSession(state)) return false
        if (HelixShortcutPolicy.isExplicitlyIdeOwned(e.keyCode, HelixKeyContext.NORMAL)) return false
        val stroke = HelixKeyStroke.fromKeyEvent(e)
        if (HelixKeymapManager.isCustomStep(HelixMode.NORMAL, "", stroke, editor.project)) {
            return false
        }
        return HelixActions.cyclePaste(editor, older = (e.keyCode == KeyEvent.VK_P))
    }

    private fun isPasteCycleKeyEvent(e: KeyEvent): Boolean =
        !e.isShiftDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_N)

    private fun canCyclePasteSession(state: HelixEditorState): Boolean {
        val isNormalIdle = state.mode == HelixMode.NORMAL && state.pendingSequence.isEmpty()
        return isNormalIdle && state.pasteSession != null && HelixSettings.instance.pasteCycleEnabled
    }

    private fun isPasteCycleCommand(command: String): Boolean =
        command == "paste_history_prev" || command == "paste_history_next"

    private fun handlePendingWindowCtrlChord(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean? {
        if (state.pendingSequence == "C-w n") {
            val stroke = HelixKeyStroke.fromKeyEvent(e)
            if (HelixKeymapManager.isCustomStep(state.mode, "C-w n", stroke, editor.project)) {
                return null
            }
            state.clearPendingSequence()
            HelixWhichKeyPopup.hide()
            return when (e.keyCode) {
                KeyEvent.VK_S -> HelixWindowKeymap.handleNew('s', editor)
                KeyEvent.VK_V -> HelixWindowKeymap.handleNew('v', editor)
                else -> false
            }
        }

        if (state.pendingSequence != "C-w") {
            return null
        }

        val stroke = HelixKeyStroke.fromKeyEvent(e)
        if (HelixKeymapManager.isCustomStep(state.mode, "C-w", stroke, editor.project)) {
            return null
        }
        if (e.keyCode == KeyEvent.VK_N && !e.isShiftDown) {
            state.setPendingSequence("C-w n")
            return true
        }
        val ch = windowChordCharFromKeyEvent(e) ?: return null
        HelixWhichKeyPopup.hide()
        state.clearPendingSequence()
        val charStroke = HelixKeyStroke.fromChar(ch)
        if (HelixKeymapManager.isCustomStep(state.mode, "C-w", charStroke, editor.project)) {
            val customStep = HelixKeymapManager.resolveStep(state.mode, "C-w", charStroke, editor.project)
            if (customStep is HelixKeymapResult.Leaf) {
                HelixCommandRegistry.execute(customStep.command, editor, state.takeCount() ?: 1)
                return true
            }
        }
        return HelixWindowKeymap.handle(ch, editor)
    }

    private fun windowChordCharFromKeyEvent(e: KeyEvent): Char? = when (e.keyCode) {
        KeyEvent.VK_V -> 'v'
        KeyEvent.VK_S -> 's'
        KeyEvent.VK_F -> if (e.isShiftDown) 'F' else 'f'
        KeyEvent.VK_T -> if (e.isShiftDown) 'T' else 't'
        KeyEvent.VK_H -> if (e.isShiftDown) 'H' else 'h'
        KeyEvent.VK_J -> if (e.isShiftDown) 'J' else 'j'
        KeyEvent.VK_K -> if (e.isShiftDown) 'K' else 'k'
        KeyEvent.VK_L -> if (e.isShiftDown) 'L' else 'l'
        KeyEvent.VK_W -> if (e.isShiftDown) 'W' else 'w'
        KeyEvent.VK_Q -> 'q'
        KeyEvent.VK_C -> 'c'
        KeyEvent.VK_O -> 'o'
        else -> null
    }

    private fun dispatchCtrlTrieShortcut(
        e: KeyEvent,
        editor: Editor,
        state: HelixEditorState,
        context: HelixKeyContext,
    ): Boolean {
        if (HelixShortcutPolicy.isExplicitlyIdeOwned(e.keyCode, context)) {
            return false
        }

        val stroke = HelixKeyStroke.fromKeyEvent(e)
        val pending = state.pendingSequence
        val step = HelixKeymapManager.resolveStep(state.mode, pending, stroke, editor.project)
        val isCustom = HelixKeymapManager.isCustomStep(state.mode, pending, stroke, editor.project)

        if (step is HelixKeymapResult.None) {
            if (pending.isNotEmpty()) {
                state.clearPendingSequence()
                HelixWhichKeyPopup.hide()
            }
            return false
        }

        if (!isCustom && !HelixShortcutPolicy.isHelixOwned(e.keyCode, context)) {
            return false
        }

        return executeResolvedTrieStep(step, editor, state, pending, stroke)
    }

    private fun dispatchCustomTrieShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        val stroke = HelixKeyStroke.fromKeyEvent(e)
        val pending = state.pendingSequence
        if (!HelixKeymapManager.isCustomStep(state.mode, pending, stroke, editor.project)) {
            return false
        }
        val step = HelixKeymapManager.resolveStep(state.mode, pending, stroke, editor.project)
        return executeResolvedTrieStep(step, editor, state, pending, stroke)
    }

    private fun executeResolvedTrieStep(
        step: HelixKeymapResult,
        editor: Editor,
        state: HelixEditorState,
        pending: String,
        stroke: HelixKeyStroke,
    ): Boolean = when (step) {
        is HelixKeymapResult.Leaf -> {
            val count = state.takeCount() ?: 1
            if (pending.isNotEmpty()) {
                state.clearPendingSequence()
                HelixWhichKeyPopup.hide()
            }
            if (!isPasteCycleCommand(step.command)) {
                state.clearPasteSession()
            }
            HelixReadAction.runWriteSafe(editor) {
                HelixCommandRegistry.execute(step.command, editor, count)
            }
            true
        }

        is HelixKeymapResult.Branch -> {
            val strokeStr = stroke.toDisplayString()
            val nextPrefix = when (pending) {
                "" -> strokeStr
                " " -> " $strokeStr"
                else -> "$pending $strokeStr"
            }
            state.clearPasteSession()
            state.setPendingSequence(nextPrefix)
            HelixWhichKeyPopup.show(editor, nextPrefix)
            true
        }

        HelixKeymapResult.None -> false
    }

    private fun handleNoModifiersShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (state.pendingSequence == "C-w n") {
            state.clearPendingSequence()
            HelixWhichKeyPopup.hide()
            return when (e.keyCode) {
                KeyEvent.VK_S -> HelixWindowKeymap.handleNew('s', editor)
                KeyEvent.VK_V -> HelixWindowKeymap.handleNew('v', editor)
                else -> false
            }
        }
        if (dispatchCustomTrieShortcut(e, editor, state)) return true

        return when (e.keyCode) {
            KeyEvent.VK_PAGE_DOWN -> {
                HelixMotions.pageDown(editor, state.takeCount() ?: 1)
                true
            }

            KeyEvent.VK_PAGE_UP -> {
                HelixMotions.pageUp(editor, state.takeCount() ?: 1)
                true
            }

            KeyEvent.VK_HOME -> {
                HelixWhichKeyPopup.hide()
                HelixMotions.moveLineStart(editor)
                true
            }

            KeyEvent.VK_END -> {
                HelixWhichKeyPopup.hide()
                HelixMotions.moveLineEnd(editor)
                true
            }

            KeyEvent.VK_LEFT -> {
                HelixWhichKeyPopup.hide()
                HelixMotions.moveLeft(editor, state.takeCount() ?: 1)
                true
            }

            KeyEvent.VK_RIGHT -> {
                HelixWhichKeyPopup.hide()
                HelixMotions.moveRight(editor, state.takeCount() ?: 1)
                true
            }

            KeyEvent.VK_UP -> {
                HelixWhichKeyPopup.hide()
                handleVerticalArrow(editor, state.takeCount() ?: 1, isUp = true)
                true
            }

            KeyEvent.VK_DOWN -> {
                HelixWhichKeyPopup.hide()
                handleVerticalArrow(editor, state.takeCount() ?: 1, isUp = false)
                true
            }

            else -> false
        }
    }

    private fun handleVerticalArrow(editor: Editor, count: Int, isUp: Boolean) {
        val isHelixStandard =
            HelixSettings.instance.lineNavigationMode ==
                jp.titze.intellij.helix.settings.HelixLineNavigationMode.HELIX_STANDARD
        if (isUp) {
            if (isHelixStandard) HelixMotions.moveVisualUp(editor, count) else HelixMotions.moveUp(editor, count)
        } else {
            if (isHelixStandard) HelixMotions.moveVisualDown(editor, count) else HelixMotions.moveDown(editor, count)
        }
    }

    private fun handleAltShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean {
        if (dispatchCustomTrieShortcut(e, editor, state)) return true
        if (handleAltShellShortcut(e, editor)) return true
        if (handleAltAstShortcut(e, editor)) return true
        if (handleAltSelectionShortcut(e, editor, state)) return true

        return when {
            e.keyCode == KeyEvent.VK_BACK_QUOTE || e.keyChar == '`' -> {
                HelixActions.toUpperCase(editor, state.takeCount() ?: 1)
                true
            }

            !e.isShiftDown && (e.keyCode == KeyEvent.VK_U || e.keyChar == 'u') -> {
                val count = state.takeCount() ?: 1
                HelixCommandRegistry.execute("earlier", editor, count)
                true
            }

            (e.isShiftDown && e.keyCode == KeyEvent.VK_U) || e.keyChar == 'U' -> {
                val count = state.takeCount() ?: 1
                HelixCommandRegistry.execute("later", editor, count)
                true
            }

            !e.isShiftDown && (e.keyCode == KeyEvent.VK_K || e.keyChar == 'k') -> {
                HelixSearchManager.startKeepSelections(editor)
                true
            }

            e.isShiftDown && (e.keyCode == KeyEvent.VK_K || e.keyChar == 'K') -> {
                HelixSearchManager.startRemoveSelections(editor)
                true
            }

            e.keyCode == KeyEvent.VK_PERIOD || e.keyChar == '.' -> {
                HelixActions.repeatLastMotion(editor, state.takeCount() ?: 1)
                true
            }

            !e.isShiftDown && (e.keyCode == KeyEvent.VK_D || e.keyChar == 'd') -> {
                HelixActions.deleteSelectionNoYank(editor, state.takeCount() ?: 1)
                true
            }

            !e.isShiftDown && (e.keyCode == KeyEvent.VK_C || e.keyChar == 'c') -> {
                HelixActions.changeSelectionNoYank(editor, state.takeCount() ?: 1)
                true
            }

            e.keyChar == 'J' || (e.isShiftDown && e.keyCode == KeyEvent.VK_J) -> {
                HelixActions.joinLines(editor, state.takeCount() ?: 1, selectSpace = true)
                true
            }

            e.keyChar == '*' || (e.isShiftDown && e.keyCode == KeyEvent.VK_8) -> {
                HelixKeyHandler.recordJump(editor)
                HelixActions.searchSelection(editor, detectWordBoundaries = false)
                true
            }

            else -> false
        }
    }

    private fun handleAltSelectionShortcut(e: KeyEvent, editor: Editor, state: HelixEditorState): Boolean = when {
        e.keyChar == ':' || (e.isShiftDown && e.keyCode == KeyEvent.VK_SEMICOLON) -> {
            HelixActions.ensureSelectionsForward(editor)
            true
        }

        isFlipSelection(e) -> {
            HelixMotions.flipSelection(editor)
            true
        }

        isSplitSelectionOnNewline(e) -> {
            HelixMotions.splitSelectionOnNewlines(editor)
            true
        }

        isRemovePrimarySelection(e) -> {
            HelixMotions.removePrimarySelection(editor)
            true
        }

        isCopySelectionOnPrevLine(e) -> {
            HelixMotions.copySelectionOnPrevLine(editor, state.takeCount() ?: 1)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_MINUS || e.keyChar == '-') -> {
            HelixActions.mergeAllSelections(editor)
            true
        }

        e.keyChar == '_' || (e.isShiftDown && e.keyCode == KeyEvent.VK_MINUS) -> {
            HelixActions.mergeSelections(editor)
            true
        }

        e.keyChar == '(' || (e.isShiftDown && e.keyCode == KeyEvent.VK_9) -> {
            HelixActions.rotateSelectionsContents(editor, forward = false)
            true
        }

        e.keyChar == ')' || (e.isShiftDown && e.keyCode == KeyEvent.VK_0) -> {
            HelixActions.rotateSelectionsContents(editor, forward = true)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_X || e.keyChar == 'x') -> {
            HelixMotions.shrinkToLineBounds(editor)
            true
        }

        else -> false
    }

    private fun handleAltAstShortcut(e: KeyEvent, editor: Editor): Boolean = when {
        isExpandSelection(e) -> {
            HelixActionDelegate.executeAction("EditorSelectWord", editor)
            true
        }

        isShrinkSelection(e) -> {
            HelixActionDelegate.executeAction("EditorUnSelectWord", editor)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_LEFT) -> {
            HelixActions.selectPrevSibling(editor)
            true
        }

        isSwapPrevSibling(e) -> {
            HelixActions.swapPrevSibling(editor)
            true
        }

        isSelectNextSibling(e) -> {
            HelixActions.selectNextSibling(editor)
            true
        }

        isSwapNextSibling(e) -> {
            HelixActions.swapNextSibling(editor)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_B || e.keyChar == 'b') -> {
            HelixActions.moveParentNodeStart(editor)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_E || e.keyChar == 'e') -> {
            HelixActions.moveParentNodeEnd(editor)
            true
        }

        !e.isShiftDown && (e.keyCode == KeyEvent.VK_A || e.keyChar == 'a') -> {
            HelixActions.selectAllSiblings(editor)
            true
        }

        isSelectAllChildren(e) -> {
            HelixActions.selectAllChildren(editor)
            true
        }

        else -> false
    }

    private fun handleAltShellShortcut(e: KeyEvent, editor: Editor): Boolean = when {
        e.keyChar == '!' || (e.isShiftDown && e.keyCode == KeyEvent.VK_1) -> {
            HelixSearchManager.startShellAppend(editor)
            true
        }

        e.keyChar == '|' || (e.isShiftDown && e.keyCode == KeyEvent.VK_BACK_SLASH) -> {
            HelixSearchManager.startShellPipeTo(editor)
            true
        }

        else -> false
    }

    private fun isCopySelectionOnPrevLine(e: KeyEvent): Boolean = when {
        e.keyChar == 'Ç' -> true
        e.isShiftDown && (e.keyCode == KeyEvent.VK_C || e.keyChar == 'C') -> true
        else -> false
    }

    private fun isSplitSelectionOnNewline(e: KeyEvent): Boolean = when {
        e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_S || e.keyChar == 's' || e.keyChar == 'ß' -> true
        else -> false
    }

    private fun isFlipSelection(e: KeyEvent): Boolean = when {
        e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_SEMICOLON || e.keyChar == ';' -> true
        else -> false
    }

    private fun isRemovePrimarySelection(e: KeyEvent): Boolean = when {
        e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_COMMA || e.keyChar == ',' || e.keyChar == '≤' -> true
        else -> false
    }

    private fun isExpandSelection(e: KeyEvent): Boolean = when {
        e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_O || e.keyCode == KeyEvent.VK_UP -> true
        e.keyChar == 'o' || e.keyChar == 'ø' -> true
        else -> false
    }

    private fun isShrinkSelection(e: KeyEvent): Boolean = when {
        e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_I || e.keyCode == KeyEvent.VK_DOWN -> true
        e.keyChar == 'i' || e.keyChar == 'ˆ' -> true
        else -> false
    }

    private fun isSelectAllChildren(e: KeyEvent): Boolean = when {
        !e.isShiftDown -> false
        e.keyCode == KeyEvent.VK_I || e.keyCode == KeyEvent.VK_DOWN -> true
        e.keyChar == 'I' || e.keyChar == 'ˆ' -> true
        else -> false
    }

    private fun isSelectNextSibling(e: KeyEvent): Boolean =
        !e.isShiftDown && (e.keyCode == KeyEvent.VK_N || e.keyCode == KeyEvent.VK_RIGHT || e.keyChar == 'n')

    private fun isSwapPrevSibling(e: KeyEvent): Boolean =
        e.isShiftDown && (e.keyCode == KeyEvent.VK_P || e.keyCode == KeyEvent.VK_LEFT)

    private fun isSwapNextSibling(e: KeyEvent): Boolean =
        e.isShiftDown && (e.keyCode == KeyEvent.VK_N || e.keyCode == KeyEvent.VK_RIGHT)

    private fun findFocusedEditor(e: KeyEvent): Editor? {
        val allEditors = EditorFactory.getInstance().allEditors
        if (allEditors.isEmpty()) return null

        val component = e.component
        if (component != null) {
            val matching = allEditors.firstOrNull { isEditorKeyTarget(it, component) }
            if (matching != null) return matching
            if (allEditors.any { SwingUtilities.isDescendingFrom(component, it.component) }) {
                return null
            }
        }

        val focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner
        if (focusOwner != null) {
            val matching = allEditors.firstOrNull { isEditorKeyTarget(it, focusOwner) }
            if (matching != null) return matching
            if (allEditors.any { SwingUtilities.isDescendingFrom(focusOwner, it.component) }) {
                return null
            }
        }

        return allEditors.firstOrNull { it.contentComponent.isFocusOwner }
    }

    private fun isEditorKeyTarget(editor: Editor, component: Component): Boolean =
        component == editor.contentComponent ||
            SwingUtilities.isDescendingFrom(component, editor.contentComponent) ||
            HelixPromptBar.isPromptComponent(editor, component)

    companion object {
        private const val TOOL_WINDOW_SWITCHER_ACTION_ID = "jp.titze.intellij.helix.toolWindowSwitcher"
        private val NAVIGATION_KEY_CODES = setOf(
            KeyEvent.VK_LEFT,
            KeyEvent.VK_RIGHT,
            KeyEvent.VK_UP,
            KeyEvent.VK_DOWN,
            KeyEvent.VK_HOME,
            KeyEvent.VK_END,
            KeyEvent.VK_PAGE_UP,
            KeyEvent.VK_PAGE_DOWN,
        )
        private const val RELEVANT_MODIFIER_MASK =
            InputEvent.SHIFT_DOWN_MASK or
                InputEvent.CTRL_DOWN_MASK or
                InputEvent.ALT_DOWN_MASK or
                InputEvent.META_DOWN_MASK

        @Volatile
        internal var terminalShortcutsProvider: (() -> Array<Shortcut>)? = null

        private var installed = false
        private var currentDispatcher: HelixEventDispatcher? = null
        private var activeDisposable: Disposable? = null

        @Volatile
        private var lastConsumedMacroChar: Char? = null

        @Volatile
        private var lastConsumedEnterKeyTyped = false

        fun consumeMacroKeyTyped(charTyped: Char): Boolean {
            val consumed = lastConsumedMacroChar != null && lastConsumedMacroChar == charTyped
            lastConsumedMacroChar = null
            return consumed
        }

        fun markEnterKeyTypedConsumed() {
            lastConsumedEnterKeyTyped = true
        }

        fun consumeEnterKeyTyped(charTyped: Char): Boolean {
            val shouldConsume = lastConsumedEnterKeyTyped && (charTyped == '\n' || charTyped == '\r')
            lastConsumedEnterKeyTyped = false
            return shouldConsume
        }

        @Synchronized
        fun install(parentDisposable: Disposable? = null) {
            if (installed) return
            installed = true
            val app = ApplicationManager.getApplication()
            val parent = parentDisposable ?: app
            if (app != null) {
                val disposable = Disposer.newDisposable()
                Disposer.register(parent, disposable)
                activeDisposable = disposable
                val dispatcher = HelixEventDispatcher()
                currentDispatcher = dispatcher
                IdeEventQueue.getInstance().addPreprocessor(dispatcher, disposable)
            }
        }

        @Synchronized
        fun uninstall() {
            if (!installed) return
            activeDisposable?.let {
                Disposer.dispose(it)
            }
            activeDisposable = null
            currentDispatcher = null
            installed = false
        }
    }
}
