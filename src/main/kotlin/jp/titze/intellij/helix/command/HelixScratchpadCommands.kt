// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixScratchpadActions
import jp.titze.intellij.helix.action.ScratchpadSplitDirection

internal object HelixScratchpadCommands {

    val LIST = listOf(
        HelixCommandItem(
            "scratchpad",
            listOf("scratch-pad", "pad"),
            "Open or toggle persistent global scratchpad (:scratchpad [project|vsplit|hsplit|append])",
        ) { editor ->
            HelixScratchpadActions.openOrToggleScratchpad(editor, projectScoped = false)
        },
        HelixCommandItem(
            "scratchpad-project",
            listOf("scratchpad_project", "project-scratchpad", "pad-project"),
            "Open or toggle persistent project scratchpad (helix-scratchpad-<project>.md)",
        ) { editor ->
            HelixScratchpadActions.openOrToggleScratchpad(editor, projectScoped = true)
        },
        HelixCommandItem(
            "scratchpad-vsplit",
            listOf("scratchpad_vsplit", "pad-vsplit"),
            "Open or toggle persistent global scratchpad in a vertical split",
        ) { editor ->
            HelixScratchpadActions.openOrToggleScratchpad(
                editor,
                projectScoped = false,
                split = ScratchpadSplitDirection.VERTICAL,
            )
        },
        HelixCommandItem(
            "scratchpad-hsplit",
            listOf("scratchpad_hsplit", "pad-hsplit"),
            "Open or toggle persistent global scratchpad in a horizontal split",
        ) { editor ->
            HelixScratchpadActions.openOrToggleScratchpad(
                editor,
                projectScoped = false,
                split = ScratchpadSplitDirection.HORIZONTAL,
            )
        },
        HelixCommandItem(
            "scratchpad-append",
            listOf("scratchpad_append", "scratchpad-send", "pad-append"),
            "Append selection or current line as a fenced block to the global scratchpad",
        ) { editor ->
            HelixScratchpadActions.appendSelectionToScratchpad(editor, projectScoped = false)
        },
        HelixCommandItem(
            "scratchpad-project-append",
            listOf("scratchpad_project_append", "project-scratchpad-append"),
            "Append selection or current line as a fenced block to the project scratchpad",
        ) { editor ->
            HelixScratchpadActions.appendSelectionToScratchpad(editor, projectScoped = true)
        },
    )
}
