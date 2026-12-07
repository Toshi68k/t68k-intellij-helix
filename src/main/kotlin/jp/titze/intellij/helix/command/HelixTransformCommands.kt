// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.command

import jp.titze.intellij.helix.action.HelixActions
import jp.titze.intellij.helix.action.SemanticOccurrenceScope

internal object HelixTransformCommands {

    val LIST = listOf(
        HelixCommandItem(
            "case-camel",
            listOf("case_camel", "camel-case", "camel_case"),
            "Convert selection or identifier under cursor to camelCase",
        ) { editor -> HelixActions.toCamelCase(editor) },
        HelixCommandItem(
            "case-snake",
            listOf("case_snake", "snake-case", "snake_case"),
            "Convert selection or identifier under cursor to snake_case",
        ) { editor -> HelixActions.toSnakeCase(editor) },
        HelixCommandItem(
            "case-kebab",
            listOf("case_kebab", "kebab-case", "kebab_case"),
            "Convert selection or identifier under cursor to kebab-case",
        ) { editor -> HelixActions.toKebabCase(editor) },
        HelixCommandItem(
            "case-pascal",
            listOf("case_pascal", "pascal-case", "pascal_case"),
            "Convert selection or identifier under cursor to PascalCase",
        ) { editor -> HelixActions.toPascalCase(editor) },
        HelixCommandItem(
            "case-screaming",
            listOf("case_screaming", "case-screaming-snake", "screaming-snake", "screaming_snake"),
            "Convert selection or identifier under cursor to SCREAMING_SNAKE_CASE",
        ) { editor -> HelixActions.toScreamingSnakeCase(editor) },
        HelixCommandItem(
            "seq",
            listOf("sequence"),
            "Insert or replace numeric sequence across carets (:seq [start] [step])",
        ) { editor -> HelixActions.insertSequence(editor) },
        HelixCommandItem(
            "alpha",
            listOf("alpha-seq", "alpha_seq"),
            "Insert or replace alphabetic sequence across carets (:alpha [start] [step])",
        ) { editor -> HelixActions.insertAlphaSequence(editor) },
        HelixCommandItem(
            "uuid",
            listOf("uuid4"),
            "Insert or replace random UUID v4 per caret (:uuid [--upper] [--compact])",
        ) { editor -> HelixActions.insertUuid(editor) },
        HelixCommandItem(
            "sort-lines",
            listOf("sort_lines"),
            "Sort selected lines or whole buffer alphabetically (:sort-lines [-r] [-n])",
        ) { editor -> HelixActions.sortLines(editor) },
        HelixCommandItem(
            "unique",
            listOf("uniq", "dedupe", "unique-selections", "unique_selections"),
            "Deduplicate carets by text (multi-caret) or deduplicate lines (single caret)",
        ) { editor -> HelixActions.uniqueSelections(editor) },
        HelixCommandItem(
            "unique-lines",
            listOf("unique_lines", "uniq-lines", "dedupe-lines"),
            "Deduplicate selected lines or whole buffer preserving first occurrence",
        ) { editor -> HelixActions.uniqueLines(editor) },
        HelixCommandItem(
            "reverse",
            listOf("rev"),
            "Reverse contents across carets, characters in single-line selection, or line order",
        ) { editor -> HelixActions.reverseSelections(editor) },
        HelixCommandItem(
            "reverse-lines",
            listOf("reverse_lines", "rev-lines"),
            "Reverse selected lines or whole buffer",
        ) { editor -> HelixActions.reverseLines(editor) },
        HelixCommandItem(
            "paste-cycle",
            listOf("paste_cycle", "paste-cycle-after", "paste_cycle_after"),
            "Paste after carets cycling through multi-caret register pieces (:paste-cycle [reg])",
        ) { editor -> HelixActions.pasteCycle(editor, after = true) },
        HelixCommandItem(
            "paste-cycle-before",
            listOf("paste_cycle_before"),
            "Paste before carets cycling through multi-caret register pieces (:paste-cycle-before [reg])",
        ) { editor -> HelixActions.pasteCycle(editor, after = false) },
        HelixCommandItem(
            "replace-cycle",
            listOf("replace_cycle", "replace-cycle-with-yanked", "replace_cycle_with_yanked"),
            "Replace selections cycling through multi-caret register pieces (:replace-cycle [reg])",
        ) { editor -> HelixActions.replaceWithClipboardCycle(editor) },
        HelixCommandItem(
            "keep-every",
            listOf("keep_every"),
            "Keep every Nth caret in document order (:keep-every <N> [offset])",
        ) { editor -> HelixActions.keepEveryCaret(editor) },
        HelixCommandItem(
            "drop-every",
            listOf("drop_every"),
            "Drop every Nth caret in document order (:drop-every <N> [offset])",
        ) { editor -> HelixActions.dropEveryCaret(editor) },
        HelixCommandItem(
            "select-semantic-occurrences",
            listOf(
                "select_semantic_occurrences",
                "select-semantic",
                "select_semantic",
                "semantic-occurrences",
                "semantic_occurrences",
            ),
            "Select semantic references of symbol in file, function, or class " +
                "(:select-semantic-occurrences [file|function|class])",
        ) { editor -> HelixActions.selectSemanticOccurrences(editor) },
        HelixCommandItem(
            "select-semantic-in-function",
            listOf(
                "select_semantic_occurrences_in_function",
                "select-semantic-occurrences-in-function",
            ),
            "Select semantic references of symbol in enclosing function",
        ) { editor -> HelixActions.selectSemanticOccurrences(editor, SemanticOccurrenceScope.FUNCTION) },
        HelixCommandItem(
            "select-semantic-in-class",
            listOf(
                "select_semantic_occurrences_in_class",
                "select-semantic-occurrences-in-class",
            ),
            "Select semantic references of symbol in enclosing class",
        ) { editor -> HelixActions.selectSemanticOccurrences(editor, SemanticOccurrenceScope.CLASS) },
        HelixCommandItem(
            "cycle-quotes",
            listOf("cycle_quotes", "toggle-quotes", "toggle_quotes"),
            "Cycle innermost enclosing quotes (' -> \" -> `) across carets (mq)",
        ) { editor -> HelixActions.cycleQuotes(editor) },
        HelixCommandItem(
            "cycle-brackets",
            listOf("cycle_brackets", "toggle-brackets", "toggle_brackets"),
            "Cycle innermost enclosing brackets (() -> [] -> {}) across carets (mb)",
        ) { editor -> HelixActions.cycleBrackets(editor) },
    )
}
