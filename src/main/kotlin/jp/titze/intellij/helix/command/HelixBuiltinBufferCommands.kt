// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.HelixFileOperations

internal object HelixBuiltinBufferCommands {

    val LIST: List<HelixCommandItem> = listOf(
        HelixCommandItem("write", listOf("w"), "Save all modified files (or :w <path> to save as)") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem("quit", listOf("q", "q!", "quit!"), "Close active editor tab") { editor ->
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem(
            "write-quit",
            listOf("wq", "wq!", "write-quit!", "x", "exit", "xit"),
            "Save all and close tab",
        ) { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem("update", listOf("u"), "Save all modified files") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem("write-all", listOf("wa"), "Save all modified files") { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
        },
        HelixCommandItem("quit-all", listOf("qa", "qa!", "quit-all!"), "Close all editor tabs") { editor ->
            HelixActionDelegate.executeAction("CloseAllEditors", editor)
        },
        HelixCommandItem(
            "write-quit-all",
            listOf("wqa", "xa", "wqa!", "xa!", "write-quit-all!"),
            "Save all modified files and close all editor tabs",
        ) { editor ->
            HelixActionDelegate.executeAction("SaveAll", editor)
            HelixActionDelegate.executeAction("CloseAllEditors", editor)
        },
        HelixCommandItem("cquit", listOf("cq"), "Close active editor tab") { editor ->
            HelixActionDelegate.executeAction("CloseContent", editor)
        },
        HelixCommandItem(
            "reload",
            listOf("rl"),
            "Discard unsaved changes and reload current buffer from disk",
        ) { editor ->
            HelixFileOperations.reloadCurrentBuffer(editor)
        },
        HelixCommandItem(
            "reload-all",
            listOf("rla", "reload_all"),
            "Discard unsaved changes and reload all open buffers from disk",
        ) { editor ->
            HelixFileOperations.reloadAllBuffers(editor)
        },
        HelixCommandItem(
            "character-info",
            listOf("char", "character_info"),
            "Show Unicode codepoint and UTF-8 bytes under caret",
        ) { editor ->
            HelixCommands.showCharacterInfo(editor)
        },
        HelixCommandItem(
            "get-option",
            listOf("get"),
            "Inspect effective [editor] option (:get-option <key>)",
        ) { editor ->
            HelixDirectoryManager.setStatus(editor, "Usage: :get-option <option-name>")
        },
        HelixCommandItem("rsort", listOf("reverse-sort"), "Sort selections in reverse order") { editor ->
            HelixActions.sortSelections(editor, reverse = true, numeric = false)
        },
    )
}
