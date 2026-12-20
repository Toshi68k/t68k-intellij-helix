// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixVisualToggleActions
import jp.titze.intellij.helix.settings.HelixBufferPickerMode
import jp.titze.intellij.helix.settings.HelixDiagnosticsPickerMode
import jp.titze.intellij.helix.settings.HelixGlobalSearchPickerMode
import jp.titze.intellij.helix.settings.HelixLineNavigationMode
import jp.titze.intellij.helix.settings.HelixScratchSplitMode
import jp.titze.intellij.helix.settings.HelixSearchUiMode
import jp.titze.intellij.helix.settings.HelixSettings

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
        HelixCommandItem("toggle-search-ui", emptyList(), "Toggle search UI (Stock Helix / Popup)") { _ ->
            HelixSettings.instance.searchUiMode =
                if (HelixSettings.instance.searchUiMode == HelixSearchUiMode.STOCK_HELIX) {
                    HelixSearchUiMode.POPUP
                } else {
                    HelixSearchUiMode.STOCK_HELIX
                }
        },
        HelixCommandItem("set-search-ui-stock", emptyList(), "Set search UI to Stock Helix inline bar") { _ ->
            HelixSettings.instance.searchUiMode = HelixSearchUiMode.STOCK_HELIX
        },
        HelixCommandItem("set-search-ui-popup", emptyList(), "Set search UI to Popup dialog") { _ ->
            HelixSettings.instance.searchUiMode = HelixSearchUiMode.POPUP
        },
        HelixCommandItem(
            "toggle-line-navigation",
            listOf("toggle-line-nav", "line-navigation-mode", "toggle-line-navigation-mode"),
            "Toggle line navigation mode (Stock Helix visual j/k <-> Vim physical j/k)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode =
                if (HelixSettings.instance.lineNavigationMode == HelixLineNavigationMode.HELIX_STANDARD) {
                    HelixLineNavigationMode.VIM_STANDARD
                } else {
                    HelixLineNavigationMode.HELIX_STANDARD
                }
        },
        HelixCommandItem(
            "set-line-nav-helix",
            listOf("set-line-nav-stock"),
            "Set line navigation to Stock Helix (j/k: visual line, gj/gk: physical line)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.HELIX_STANDARD
        },
        HelixCommandItem(
            "set-line-nav-vim",
            listOf("set-line-nav-physical"),
            "Set line navigation to Vim Standard (j/k: physical line, gj/gk: visual line)",
        ) { _ ->
            HelixSettings.instance.lineNavigationMode = HelixLineNavigationMode.VIM_STANDARD
        },
        HelixCommandItem(
            "toggle-scratch-mode",
            listOf("toggle-scratch", "scratch-mode"),
            "Toggle scratch split mode (Interactive picker <-> Instant empty buffer)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode =
                if (HelixSettings.instance.scratchSplitMode == HelixScratchSplitMode.INTERACTIVE) {
                    HelixScratchSplitMode.EMPTY_BUFFER
                } else {
                    HelixScratchSplitMode.INTERACTIVE
                }
        },
        HelixCommandItem(
            "set-scratch-mode-interactive",
            listOf("set-scratch-mode-file"),
            "Set scratch split mode to interactive language picker (NewScratchFile)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.INTERACTIVE
        },
        HelixCommandItem(
            "set-scratch-mode-buffer",
            listOf("set-scratch-mode-plain", "set-scratch-mode-helix"),
            "Set scratch split mode to instant empty buffer (NewScratchBuffer)",
        ) { _ ->
            HelixSettings.instance.scratchSplitMode = HelixScratchSplitMode.EMPTY_BUFFER
        },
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
        HelixCommandItem(
            "toggle-buffer-picker",
            listOf("buffer-picker-mode"),
            "Toggle Buffer Picker mode (Helix Buffer Picker <-> IDE RecentFiles)",
        ) { _ ->
            HelixSettings.instance.bufferPickerMode =
                if (HelixSettings.instance.bufferPickerMode == HelixBufferPickerMode.HELIX_NATIVE) {
                    HelixBufferPickerMode.IDE_RECENT_FILES
                } else {
                    HelixBufferPickerMode.HELIX_NATIVE
                }
        },
        HelixCommandItem(
            "set-buffer-picker-helix",
            listOf("set-buffer-picker-native"),
            "Set Space+b / :b to Helix Buffer Picker",
        ) { _ ->
            HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.HELIX_NATIVE
        },
        HelixCommandItem(
            "set-buffer-picker-ide",
            listOf("set-buffer-picker-recent"),
            "Set Space+b / :b to legacy IDE RecentFiles popup",
        ) { _ ->
            HelixSettings.instance.bufferPickerMode = HelixBufferPickerMode.IDE_RECENT_FILES
        },
        HelixCommandItem(
            "toggle-diagnostics-picker",
            listOf("diagnostics-picker-mode"),
            "Toggle Diagnostics Picker mode (Helix File Diagnostics <-> IDE ShowErrorDescription)",
        ) { _ ->
            HelixSettings.instance.diagnosticsPickerMode =
                if (HelixSettings.instance.diagnosticsPickerMode == HelixDiagnosticsPickerMode.HELIX_NATIVE) {
                    HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
                } else {
                    HelixDiagnosticsPickerMode.HELIX_NATIVE
                }
        },
        HelixCommandItem(
            "set-diagnostics-picker-helix",
            listOf("set-diagnostics-picker-native"),
            "Set Space+d to Helix File Diagnostics Picker",
        ) { _ ->
            HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.HELIX_NATIVE
        },
        HelixCommandItem(
            "set-diagnostics-picker-ide",
            listOf("set-diagnostics-picker-tooltip"),
            "Set Space+d to legacy IDE ShowErrorDescription tooltip",
        ) { _ ->
            HelixSettings.instance.diagnosticsPickerMode = HelixDiagnosticsPickerMode.IDE_ERROR_DESCRIPTION
        },
        HelixCommandItem(
            "toggle-global-search-picker",
            listOf("search-picker-mode", "global-search-picker-mode"),
            "Toggle Global Search Picker mode (Helix live search <-> IDE FindInPath)",
        ) { _ ->
            HelixSettings.instance.globalSearchPickerMode =
                if (HelixSettings.instance.globalSearchPickerMode == HelixGlobalSearchPickerMode.HELIX_NATIVE) {
                    HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
                } else {
                    HelixGlobalSearchPickerMode.HELIX_NATIVE
                }
        },
        HelixCommandItem(
            "set-global-search-picker-helix",
            listOf("set-global-search-picker-native"),
            "Set Space+/ to Helix Global Search Picker",
        ) { _ ->
            HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.HELIX_NATIVE
        },
        HelixCommandItem(
            "set-global-search-picker-ide",
            listOf("set-global-search-picker-find"),
            "Set Space+/ to legacy IDE FindInPath dialog",
        ) { _ ->
            HelixSettings.instance.globalSearchPickerMode = HelixGlobalSearchPickerMode.IDE_FIND_IN_PATH
        },
    )
}
