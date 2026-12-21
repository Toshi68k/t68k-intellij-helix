// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.PlatformDataKeys
import com.intellij.openapi.wm.WindowManager
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.command.HelixCommandPopup
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import jp.titze.intellij.helix.motion.HelixMotions
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.toolwindow.HelixToolWindowGuard
import jp.titze.intellij.helix.toolwindow.HelixToolWindowSwitcher
import jp.titze.intellij.helix.ui.HelixBufferPickerPopup
import jp.titze.intellij.helix.ui.HelixDiagnosticsPickerPopup
import jp.titze.intellij.helix.ui.HelixDirectoryFilePickerPopup
import jp.titze.intellij.helix.ui.HelixGlobalSearchPopup
import jp.titze.intellij.helix.ui.HelixHarpoonPopup
import jp.titze.intellij.helix.ui.HelixJumplistPopup
import jp.titze.intellij.helix.ui.HelixMacrosPopup
import jp.titze.intellij.helix.ui.HelixRegistersPopup
import jp.titze.intellij.helix.ui.HelixSearchManager
import jp.titze.intellij.helix.ui.HelixYankHistoryPopup
import java.awt.KeyboardFocusManager
import javax.swing.JComponent

class HelixEscapeAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixEscapeHandler.handleEscape(editor)
    }
}

class HelixExpandSelectionAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActionDelegate.executeAction("EditorSelectWord", editor)
    }
}

class HelixShrinkSelectionAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActionDelegate.executeAction("EditorUnSelectWord", editor)
    }
}

class HelixSelectPrevSiblingAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.selectPrevSibling(editor)
    }
}

class HelixSelectNextSiblingAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.selectNextSibling(editor)
    }
}

class HelixSwapPrevSiblingAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.swapPrevSibling(editor)
    }
}

class HelixSwapNextSiblingAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.swapNextSibling(editor)
    }
}

class HelixMoveParentNodeStartAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.moveParentNodeStart(editor)
    }
}

class HelixMoveParentNodeEndAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.moveParentNodeEnd(editor)
    }
}

class HelixSelectAllSiblingsAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.selectAllSiblings(editor)
    }
}

class HelixSelectAllChildrenAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.selectAllChildren(editor)
    }
}

class HelixSelectNextOccurrenceAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.addSelectionNext(editor)
    }
}

class HelixCommentLineAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        HelixActionDelegate.executeAction("CommentByLineComment", editor)
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }
}

class HelixPageDownAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixMotions.pageDown(editor, count)
    }
}

class HelixPageUpAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixMotions.pageUp(editor, count)
    }
}

class HelixHalfPageDownAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (!HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.enterNormalMode(editor)
                return
            }
            HelixActionDelegate.executeAction("EditorDelete", editor)
            return
        }
        val count = state.takeCount() ?: 1
        HelixMotions.halfPageDown(editor, count)
    }
}

class HelixHalfPageUpAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (!HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.enterNormalMode(editor)
                return
            }
            HelixActions.killToLineStart(editor)
            return
        }
        val count = state.takeCount() ?: 1
        HelixMotions.halfPageUp(editor, count)
    }
}

class HelixCopySelectionOnNextLineAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixMotions.copySelectionOnNextLine(editor, count)
    }
}

class HelixCopySelectionOnPrevLineAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixMotions.copySelectionOnPrevLine(editor, count)
    }
}

class HelixRemovePrimarySelectionAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.removePrimarySelection(editor)
    }
}

class HelixRotateSelectionsForwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.rotateSelections(editor, forward = true)
    }
}

class HelixRotateSelectionsBackwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.rotateSelections(editor, forward = false)
    }
}

class HelixSplitSelectionOnNewlineAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.splitSelectionOnNewlines(editor)
    }
}

class HelixFlipSelectionAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.flipSelection(editor)
    }
}

class HelixJumpBackwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: editor.project ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixJumpListService.getInstance(project).jumpBackward(editor, count)
    }
}

class HelixJumpForwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: editor.project ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixJumpListService.getInstance(project).jumpForward(editor, count)
    }
}

class HelixSaveJumpAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val project = e.project ?: editor.project ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            HelixActions.commitUndoCheckpoint(editor)
            return
        }
        state.clearCount()
        HelixJumpListService.getInstance(project).recordCurrent(editor, force = true)
    }
}

class HelixUndoCheckpointAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActions.commitUndoCheckpoint(editor)
    }
}

class HelixJumplistPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixJumplistPopup.show(editor)
    }
}

class HelixRegistersPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixRegistersPopup.show(editor)
    }
}

class HelixYankHistoryPickerAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixYankHistoryPopup.show(editor)
    }
}

class HelixMacrosPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixMacrosPopup.show(editor)
    }
}

class HelixHarpoonPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixHarpoonPopup.show(editor)
    }
}

class HelixDirectoryFilePickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixDirectoryFilePickerPopup.show(editor)
    }
}

class HelixBufferPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixBufferPickerPopup.show(editor)
    }
}

class HelixDiagnosticsPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixDiagnosticsPickerPopup.show(editor)
    }
}

class HelixGlobalSearchPickerAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixGlobalSearchPopup.show(editor)
    }
}

class HelixCommandPaletteAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixCommandPopup.show(editor)
    }
}

class HelixSwitchCaseAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.toggleCase(editor, count)
    }
}

class HelixSwitchToLowercaseAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.toLowerCase(editor, count)
    }
}

class HelixSwitchToUppercaseAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.toUpperCase(editor, count)
    }
}

class HelixIncrementAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            HelixActionDelegate.executeAction("EditorLineStart", editor)
            return
        }
        val count = state.takeCount() ?: 1
        HelixActions.increment(editor, count)
    }
}

class HelixDecrementAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            HelixActionDelegate.executeAction("CodeCompletion", editor)
            return
        }
        val count = state.takeCount() ?: 1
        HelixActions.decrement(editor, count)
    }
}

class HelixWindowChordAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (!HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.enterNormalMode(editor)
                return
            }
            HelixActions.deleteWordBackward(editor)
            return
        }
        HelixKeyHandler.startWindowChord(editor)
    }
}

class HelixTrimSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.trimSelections(editor)
    }
}

class HelixAlignSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.alignSelections(editor)
    }
}

class HelixKeepSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixSearchManager.startKeepSelections(editor)
    }
}

class HelixRemoveSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixSearchManager.startRemoveSelections(editor)
    }
}

class HelixEnsureSelectionsForwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.ensureSelectionsForward(editor)
    }
}

class HelixMergeSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.mergeSelections(editor)
    }
}

class HelixRotateSelectionsContentsForwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.rotateSelectionsContents(editor, forward = true)
    }
}

class HelixRotateSelectionsContentsBackwardAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.rotateSelectionsContents(editor, forward = false)
    }
}

class HelixReverseSelectionsContentsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.reverseSelectionsContents(editor)
    }
}

class HelixExtendToLineBoundsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixMotions.extendToLineBounds(editor, count)
    }
}

class HelixShrinkToLineBoundsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixMotions.shrinkToLineBounds(editor)
    }
}

class HelixRepeatLastMotionAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.repeatLastMotion(editor, count)
    }
}

class HelixDeleteNoYankAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) {
            if (!HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.enterNormalMode(editor)
                return
            }
            HelixActions.deleteWordForward(editor)
            return
        }
        val count = state.takeCount() ?: 1
        HelixActions.deleteSelectionNoYank(editor, count)
    }
}

class HelixChangeNoYankAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.changeSelectionNoYank(editor, count)
    }
}

class HelixMergeAllSelectionsAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixActions.mergeAllSelections(editor)
    }
}

class HelixJoinSelectionsSpaceAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        HelixActions.joinLines(editor, count, selectSpace = true)
    }
}

class HelixSearchSelectionRawAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        HelixKeyHandler.recordJump(editor)
        HelixActions.searchSelection(editor, detectWordBoundaries = false)
    }
}

class HelixSignatureHelpAction : HelixEditorAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        HelixActionDelegate.executeAction("ParameterInfo", editor)
    }
}

class HelixEarlierAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        repeat(count) { HelixActionDelegate.executeAction($$"$Undo", editor) }
    }
}

class HelixLaterAction : HelixEditorAction(requireInsertable = false) {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val state = HelixStateManager.getOrCreate(editor)
        if (state.mode.isInsertable) return
        val count = state.takeCount() ?: 1
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        repeat(count) { HelixActionDelegate.executeAction($$"$Redo", editor) }
    }
}

class HelixToolWindowSwitcherAction : AnAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        if (editor != null && HelixEditorEligibility.isActive(editor)) {
            HelixToolWindowSwitcher.startFromEditor(editor)
            return
        }

        val component = e.getData(PlatformDataKeys.CONTEXT_COMPONENT) as? JComponent
            ?: KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner as? JComponent
            ?: editor?.contentComponent
        if (component != null) {
            val toolWindowId = HelixToolWindowGuard.resolveToolWindowId(component) ?: ""
            HelixToolWindowSwitcher.startSpaceMenu(
                component = component,
                toolWindowId = toolWindowId,
                includeEditorTargets = toolWindowId.isNotEmpty(),
            )
            return
        }

        val project = e.project ?: editor?.project
        if (project != null && !project.isDisposed) {
            val rootPane = WindowManager.getInstance().getFrame(project)?.rootPane ?: return
            HelixToolWindowSwitcher.startSpaceMenu(
                component = rootPane,
                toolWindowId = "",
                includeEditorTargets = true,
            )
        }
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = HelixSettings.instance.enabled
    }

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT
}
