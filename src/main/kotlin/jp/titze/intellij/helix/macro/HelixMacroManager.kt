// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.macro

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.editor.Editor
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixMacroRecordingMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixStateManager
import java.awt.event.InputEvent

object HelixMacroManager {

    private const val ACTION_MACRO_MANAGER_CLASS = "com.intellij.ide.actionMacro.ActionMacroManager"
    private const val ACTION_MACRO_CLASS = "com.intellij.ide.actionMacro.ActionMacro"

    fun toggleMacroRecording(editor: Editor, register: Char? = null, inputEvent: InputEvent? = null): Boolean {
        val state = HelixStateManager.getOrCreate(editor)
        val targetRegister = register ?: state.selectedRegister
        state.clearSelectedRegister()
        return if (HelixSettings.instance.macroRecordingMode == HelixMacroRecordingMode.IDE_ACTION_MACRO) {
            val success = HelixActionDelegate.executeAction("StartStopMacroRecording", editor, inputEvent)
            state.notifyListeners()
            success
        } else {
            HelixMacroRecorder.toggleRecording(targetRegister)
            state.notifyListeners()
            true
        }
    }

    fun replayMacro(editor: Editor, count: Int = 1, register: Char? = null): Boolean {
        val normalizedCount = count.coerceAtLeast(1)
        val state = HelixStateManager.getOrCreate(editor)
        val targetRegister = register ?: state.selectedRegister
        state.clearSelectedRegister()

        if (HelixSettings.instance.macroRecordingMode == HelixMacroRecordingMode.IDE_ACTION_MACRO) {
            repeat(normalizedCount) {
                HelixActionDelegate.executeAction("PlaybackLastMacro", editor)
            }
            return true
        }

        val macroText = HelixRegisterManager.getMacro(targetRegister)
        if (macroText != null) {
            return HelixMacroExecutor.execute(macroText, editor, normalizedCount)
        }

        repeat(normalizedCount) {
            HelixActionDelegate.executeAction("PlaybackLastMacro", editor)
        }
        return true
    }

    fun getAllMacros(): List<HelixMacroItem> {
        val helixMacros = HelixRegisterManager.getAllMacroRegisters().map { (reg, macroText) ->
            HelixMacroItem.fromHelixRegister(reg, macroText)
        }
        return helixMacros + getIdeActionMacros()
    }

    private fun getIdeActionMacros(): List<HelixMacroItem> = try {
        val clazz = Class.forName(ACTION_MACRO_MANAGER_CLASS)
        val manager = clazz.getMethod("getInstance").invoke(null)
        val getAllMacrosMethod = clazz.getMethod("getAllMacros")
        val macrosArray = getAllMacrosMethod.invoke(manager) as? Array<*> ?: emptyArray<Any>()
        macrosArray.filterNotNull().map { macro ->
            HelixMacroItem.fromActionMacro(macro)
        }
    } catch (_: Throwable) {
        emptyList()
    }

    fun playMacro(item: HelixMacroItem, count: Int = 1, editor: Editor? = null) {
        val macroText = item.macroText
        if (macroText != null && editor != null) {
            HelixMacroExecutor.execute(macroText, editor, count)
            return
        }
        repeat(count.coerceAtLeast(1)) {
            playMacroOnce(item, editor)
        }
    }

    private fun playMacroOnce(item: HelixMacroItem, editor: Editor?) {
        if (editor != null) {
            if (!item.isRecent && item.name != HelixMacroItem.NO_NAME_MACRO) {
                val actionId = "Macro." + item.name
                val actionManager = ActionManager.getInstance()
                if (actionManager.getAction(actionId) != null) {
                    HelixActionDelegate.executeAction(actionId, editor)
                    return
                }
            } else if (item.isRecent) {
                val actionManager = ActionManager.getInstance()
                if (actionManager.getAction("PlaybackLastMacro") != null) {
                    HelixActionDelegate.executeAction("PlaybackLastMacro", editor)
                    return
                }
            }
        }

        val rawMacro = item.rawMacro ?: return
        try {
            val managerClass = Class.forName(ACTION_MACRO_MANAGER_CLASS)
            val macroClass = Class.forName(ACTION_MACRO_CLASS)
            val manager = managerClass.getMethod("getInstance").invoke(null)
            val playMethod = managerClass.getMethod("playMacro", macroClass)
            playMethod.invoke(manager, rawMacro)
        } catch (_: Throwable) {
            // Ignored
        }
    }
}
