// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixVisualToggleActions

internal object HelixBuiltinToggleCommands {

    val LIST = listOf(
        HelixCommandItem(
            "set-option",
            listOf("set"),
            "Set runtime or editor option value (:set <key> <val>)",
        ) { _ -> },
        HelixCommandItem(
            "toggle-option",
            listOf("toggle"),
            "Toggle runtime or editor option (:toggle <key>)",
        ) { _ -> },
        HelixCommandItem(
            "toggle-soft-wrap",
            listOf("soft-wrap", "wrap"),
            "Toggle visual soft-wrapping in active editor",
        ) { editor ->
            HelixVisualToggleActions.toggleSoftWrap(editor)
        },
        HelixCommandItem(
            "toggle-inlay-hints",
            listOf("inlay-hints", "hints"),
            "Toggle parameter and type hints",
        ) { editor ->
            HelixVisualToggleActions.toggleInlayHints(editor)
        },
        HelixCommandItem(
            "toggle-sticky-context",
            listOf("sticky-context", "sticky-lines"),
            "Toggle sticky context lines header",
        ) { editor ->
            HelixVisualToggleActions.toggleStickyContext(editor)
        },
        HelixCommandItem(
            "toggle-line-numbers",
            listOf("line-numbers", "numbers"),
            "Toggle gutter line numbers",
        ) { editor ->
            HelixVisualToggleActions.toggleLineNumbers(editor)
        },
        HelixCommandItem(
            "toggle-relative-line-numbers",
            listOf("relative-line-numbers", "relative-numbers", "rnu"),
            "Toggle relative / smart line numbers",
        ) { _ ->
            HelixVisualToggleActions.toggleRelativeLineNumbers()
        },
        HelixCommandItem(
            "toggle-render-whitespace",
            listOf("whitespace", "whitespaces", "render-whitespace"),
            "Toggle whitespace characters rendering",
        ) { editor ->
            HelixVisualToggleActions.toggleWhitespace(editor)
        },
        HelixCommandItem(
            "toggle-breadcrumbs",
            listOf("breadcrumbs"),
            "Toggle breadcrumbs navigation bar",
        ) { editor ->
            HelixVisualToggleActions.toggleBreadcrumbs(editor)
        },
        HelixCommandItem(
            "toggle-color-modes",
            listOf("color-modes"),
            "Toggle mode-colored status bar pill",
        ) { editor ->
            HelixVisualToggleActions.handleToggleOption("color-modes", editor)
        },
        HelixCommandItem(
            "toggle-cursor-tint",
            listOf("cursor-tint"),
            "Toggle editor cursor tint matching mode color",
        ) { editor ->
            HelixVisualToggleActions.handleToggleOption("cursor-tint", editor)
        },
    )
}
