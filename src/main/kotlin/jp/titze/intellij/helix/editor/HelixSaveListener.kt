// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.editor

import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileDocumentManagerListener
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectLocator
import com.intellij.util.DocumentUtil
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixSettings

/**
 * Applies `[editor]` save-time hooks (`trim-trailing-whitespace` and `insert-final-newline`)
 * non-destructively before saving a document without mutating IDE-wide preferences.
 */
class HelixSaveListener : FileDocumentManagerListener {

    override fun beforeDocumentSaving(document: Document) {
        if (!HelixSettings.instance.enabled || !document.isWritable) return
        val docManager = FileDocumentManager.getInstance()
        val vFile = docManager.getFile(document) ?: return
        if (!vFile.isValid || vFile.fileType.isBinary) return

        val project = resolveProject(document, vFile)
        val trimTrailing = HelixEffectiveSettings.getEffectiveTrimTrailingWhitespace(project) == true
        val insertFinalNewline = HelixEffectiveSettings.getEffectiveInsertFinalNewline(project) == true
        if (!trimTrailing && !insertFinalNewline) return

        applySaveHooks(document, trimTrailing, insertFinalNewline)
    }

    private fun resolveProject(document: Document, vFile: com.intellij.openapi.vfs.VirtualFile): Project? {
        val guessed = try {
            ProjectLocator.getInstance().guessProjectForFile(vFile)
        } catch (_: Throwable) {
            null
        }
        if (guessed != null && !guessed.isDisposed) return guessed
        return EditorFactory.getInstance().getEditors(document)
            .firstOrNull { !it.isDisposed && it.project != null }
            ?.project
    }

    companion object {
        fun applySaveHooks(document: Document, trimTrailing: Boolean, insertFinalNewline: Boolean) {
            if (!document.isWritable || document.textLength == 0) return
            DocumentUtil.writeInRunUndoTransparentAction {
                if (trimTrailing) {
                    trimTrailingSpaces(document)
                }
                if (insertFinalNewline) {
                    ensureFinalNewline(document)
                }
            }
        }

        private fun trimTrailingSpaces(document: Document) {
            val chars = document.immutableCharSequence
            for (line in document.lineCount - 1 downTo 0) {
                val lineStart = document.getLineStartOffset(line)
                val lineEnd = document.getLineEndOffset(line)
                var trimStart = lineEnd
                while (trimStart > lineStart && (chars[trimStart - 1] == ' ' || chars[trimStart - 1] == '\t')) {
                    trimStart--
                }
                if (trimStart < lineEnd) {
                    document.deleteString(trimStart, lineEnd)
                }
            }
        }

        private fun ensureFinalNewline(document: Document) {
            val len = document.textLength
            if (len > 0 && document.immutableCharSequence[len - 1] != '\n') {
                document.insertString(len, "\n")
            }
        }
    }
}
