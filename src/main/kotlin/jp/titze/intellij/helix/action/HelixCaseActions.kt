// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.util.TextRange
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

enum class HelixCaseTransformation {
    SWITCH_CASE,
    LOWERCASE,
    UPPERCASE,
    CAMEL_CASE,
    SNAKE_CASE,
    KEBAB_CASE,
    PASCAL_CASE,
    SCREAMING_SNAKE_CASE,
    ;

    fun isIdentifierTransform(): Boolean = when (this) {
        CAMEL_CASE, SNAKE_CASE, KEBAB_CASE, PASCAL_CASE, SCREAMING_SNAKE_CASE -> true
        SWITCH_CASE, LOWERCASE, UPPERCASE -> false
    }
}

object HelixCaseActions {

    fun toggleCase(editor: Editor, count: Int = 1) {
        transformCase(editor, HelixCaseTransformation.SWITCH_CASE, count)
    }

    fun toLowerCase(editor: Editor, count: Int = 1) {
        transformCase(editor, HelixCaseTransformation.LOWERCASE, count)
    }

    fun toUpperCase(editor: Editor, count: Int = 1) {
        transformCase(editor, HelixCaseTransformation.UPPERCASE, count)
    }

    fun toCamelCase(editor: Editor) {
        transformCase(editor, HelixCaseTransformation.CAMEL_CASE)
    }

    fun toSnakeCase(editor: Editor) {
        transformCase(editor, HelixCaseTransformation.SNAKE_CASE)
    }

    fun toKebabCase(editor: Editor) {
        transformCase(editor, HelixCaseTransformation.KEBAB_CASE)
    }

    fun toPascalCase(editor: Editor) {
        transformCase(editor, HelixCaseTransformation.PASCAL_CASE)
    }

    fun toScreamingSnakeCase(editor: Editor) {
        transformCase(editor, HelixCaseTransformation.SCREAMING_SNAKE_CASE)
    }

    fun transformCase(editor: Editor, transformation: HelixCaseTransformation, count: Int = 1) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project
        val doc = editor.document
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending {
                if (it.hasSelection()) it.selectionStart else it.offset
            }

            for (caret in carets) {
                if (caret.hasSelection()) {
                    transformSelection(caret, doc, transformation)
                } else if (transformation.isIdentifierTransform()) {
                    transformIdentifierUnderCaret(caret, doc, transformation, isSelect)
                } else {
                    transformUnselected(caret, doc, transformation, count, isSelect)
                }
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)

        if (state.mode == HelixMode.SELECT) {
            state.setMode(HelixMode.NORMAL)
        }
    }

    private fun transformSelection(caret: Caret, doc: Document, transformation: HelixCaseTransformation) {
        val start = caret.selectionStart
        val end = caret.selectionEnd
        val oldOffset = caret.offset
        val isForward = oldOffset >= caret.leadSelectionOffset
        val originalText = doc.getText(TextRange(start, end))
        val transformed = applyTransformation(originalText, transformation)

        doc.replaceString(start, end, transformed)
        val newEnd = start + transformed.length
        if (isForward) {
            caret.moveToOffset(newEnd)
            if (newEnd > start) {
                caret.setSelection(null, start, null, newEnd)
            } else {
                caret.removeSelection()
            }
        } else {
            val targetOffset = if (oldOffset == start) {
                start
            } else {
                (newEnd - (end - oldOffset)).coerceIn(start, newEnd)
            }
            caret.moveToOffset(targetOffset)
            if (newEnd > start) {
                caret.setSelection(null, newEnd, null, start)
            } else {
                caret.removeSelection()
            }
        }
    }

    private fun transformIdentifierUnderCaret(
        caret: Caret,
        doc: Document,
        transformation: HelixCaseTransformation,
        isSelect: Boolean,
    ) {
        val textLength = doc.textLength
        if (textLength == 0) return

        val offset = caret.offset.coerceIn(0, textLength)
        val lineNum = doc.getLineNumber(offset.coerceAtMost(textLength - 1))
        val lineStart = doc.getLineStartOffset(lineNum)
        val lineEnd = doc.getLineEndOffset(lineNum)
        if (lineStart >= lineEnd) return

        val lineText = doc.getText(TextRange(lineStart, lineEnd))
        val offsetInLine = (offset - lineStart).coerceIn(0, lineText.length)
        val span = HelixIdentifierCase.findIdentifierSpanAt(lineText, offsetInLine) ?: return

        val replaceStart = lineStart + span.first
        val replaceEnd = lineStart + span.second
        val originalText = doc.getText(TextRange(replaceStart, replaceEnd))
        val transformed = applyTransformation(originalText, transformation)
        if (transformed == originalText && !isSelect) return

        doc.replaceString(replaceStart, replaceEnd, transformed)
        val newEnd = replaceStart + transformed.length
        if (isSelect) {
            caret.setSelection(replaceStart, newEnd)
            caret.moveToOffset(newEnd)
        } else {
            caret.removeSelection()
            val relOffset = (offsetInLine - span.first).coerceIn(0, (transformed.length - 1).coerceAtLeast(0))
            caret.moveToOffset(replaceStart + relOffset)
        }
    }

    private fun transformUnselected(
        caret: Caret,
        doc: Document,
        transformation: HelixCaseTransformation,
        count: Int,
        isSelect: Boolean,
    ) {
        val offset = caret.offset
        if (offset >= doc.textLength) return

        val lineNum = doc.getLineNumber(offset)
        val lineEnd = doc.getLineEndOffset(lineNum)
        val charCount = if (doc.charsSequence[offset] == '\n' || doc.charsSequence[offset] == '\r') {
            1
        } else {
            count.coerceAtLeast(1).coerceAtMost((lineEnd - offset).coerceAtLeast(1))
        }

        val end = (offset + charCount).coerceAtMost(doc.textLength)
        val originalText = doc.getText(TextRange(offset, end))
        val transformed = applyTransformation(originalText, transformation)

        doc.replaceString(offset, end, transformed)
        if (isSelect) {
            caret.setSelection(offset, offset + transformed.length)
            caret.moveToOffset(offset + transformed.length)
        } else {
            caret.removeSelection()
            caret.moveToOffset(offset)
        }
    }

    fun applyTransformation(text: String, transformation: HelixCaseTransformation): String = when (transformation) {
        HelixCaseTransformation.SWITCH_CASE -> switchCase(text)

        HelixCaseTransformation.LOWERCASE -> text.lowercase()

        HelixCaseTransformation.UPPERCASE -> text.uppercase()

        HelixCaseTransformation.CAMEL_CASE -> HelixIdentifierCase.transform(text, IdentifierCaseStyle.CAMEL)

        HelixCaseTransformation.SNAKE_CASE -> HelixIdentifierCase.transform(text, IdentifierCaseStyle.SNAKE)

        HelixCaseTransformation.KEBAB_CASE -> HelixIdentifierCase.transform(text, IdentifierCaseStyle.KEBAB)

        HelixCaseTransformation.PASCAL_CASE -> HelixIdentifierCase.transform(text, IdentifierCaseStyle.PASCAL)

        HelixCaseTransformation.SCREAMING_SNAKE_CASE ->
            HelixIdentifierCase.transform(text, IdentifierCaseStyle.SCREAMING_SNAKE)
    }

    private fun switchCase(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when {
                ch.isUpperCase() -> sb.append(ch.lowercase())
                ch.isLowerCase() -> sb.append(ch.uppercase())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
