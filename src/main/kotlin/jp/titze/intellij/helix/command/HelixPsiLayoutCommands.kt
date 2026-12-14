// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility

internal object HelixPsiLayoutCommands {
    val LIST: List<HelixCommandItem> = listOf(
        HelixCommandItem(
            "psi-split",
            listOf("psi_split", "split-node", "split_node"),
            "Split delimited PSI node to multi-line (space + m S)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.splitNode(editor)
            }
        },
        HelixCommandItem(
            "psi-join",
            listOf("psi_join", "join-node", "join_node"),
            "Join delimited PSI node to single-line (space + m J)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.joinNode(editor)
            }
        },
        HelixCommandItem(
            "psi-split-join",
            listOf("psi_split_join", "split-join", "split_join"),
            "Toggle delimited PSI node between single-line and multi-line",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.toggleSplitJoinNode(editor)
            }
        },
        HelixCommandItem(
            "swap-prev-sibling",
            listOf("swap_prev_sibling"),
            "Swap AST element with previous sibling (Alt+Shift+p, Alt+Shift+Left)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.swapPrevSibling(editor)
            }
        },
        HelixCommandItem(
            "swap-next-sibling",
            listOf("swap_next_sibling"),
            "Swap AST element with next sibling (Alt+Shift+n, Alt+Shift+Right)",
        ) { editor ->
            if (HelixEditorEligibility.ensureWritable(editor)) {
                HelixActions.swapNextSibling(editor)
            }
        },
    )
}
