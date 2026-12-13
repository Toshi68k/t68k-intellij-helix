// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.state.HelixStateManager
import jp.titze.intellij.helix.ui.HelixUndotreePopup

internal object HelixHistoryCommands {

    val LIST: List<HelixCommandItem> = listOf(
        HelixCommandItem(
            "earlier",
            listOf("undo-earlier"),
            "Undo earlier changes (Alt+u, or :earlier 5m / :earlier 3)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction($$"$Undo", editor) }
            }
        },
        HelixCommandItem(
            "later",
            listOf("redo-later"),
            "Redo later changes (Alt+U, or :later 5m / :later 3)",
        ) { editor ->
            val count = HelixStateManager.getOrCreate(editor).takeCount() ?: 1
            if (HelixEditorEligibility.ensureWritable(editor)) {
                repeat(count) { HelixActionDelegate.executeAction($$"$Redo", editor) }
            }
        },
        HelixCommandItem(
            "undotree",
            listOf("undo-tree", "undo-timeline"),
            "Open undo timeline & inline diff preview (space U)",
        ) { editor ->
            HelixUndotreePopup.show(editor)
        },
        HelixCommandItem(
            "commit-undo-checkpoint",
            listOf("checkpoint", "commit_undo_checkpoint"),
            "Commit an undo checkpoint",
        ) { editor ->
            HelixActions.commitUndoCheckpoint(editor)
        },
    )
}
