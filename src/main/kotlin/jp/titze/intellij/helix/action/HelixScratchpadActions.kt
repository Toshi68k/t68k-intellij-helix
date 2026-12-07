// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.ide.scratch.ScratchFileService
import com.intellij.ide.scratch.ScratchRootType
import com.intellij.ide.scratch.ScratchUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.fileEditor.ex.FileEditorManagerEx
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.util.ThrowableComputable
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.wm.WindowManager
import jp.titze.intellij.helix.keymap.HelixKeyHandler
import java.io.IOException

enum class ScratchpadSplitDirection {
    NONE,
    VERTICAL,
    HORIZONTAL,
}

object HelixScratchpadActions {

    const val GLOBAL_SCRATCHPAD_FILENAME = "helix-scratchpad.md"
    private const val MAX_PROJECT_SLUG_LENGTH = 40
    private const val MIN_FENCE_BACKTICKS = 3

    fun getScratchpadFileName(project: Project, projectScoped: Boolean): String {
        if (!projectScoped) return GLOBAL_SCRATCHPAD_FILENAME
        val slug = project.name
            .replace(Regex("[^a-zA-Z0-9._-]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
            .take(MAX_PROJECT_SLUG_LENGTH)
            .ifEmpty { "project" }
        return "helix-scratchpad-$slug-${project.locationHash}.md"
    }

    fun findExistingScratchpadFile(project: Project, projectScoped: Boolean): VirtualFile? {
        val fileName = getScratchpadFileName(project, projectScoped)
        return try {
            ScratchFileService.getInstance().findFile(
                ScratchRootType.getInstance(),
                fileName,
                ScratchFileService.Option.existing_only,
            )
        } catch (_: IOException) {
            null
        }
    }

    fun openOrToggleScratchpad(
        editor: Editor,
        projectScoped: Boolean = false,
        split: ScratchpadSplitDirection = ScratchpadSplitDirection.NONE,
    ): Boolean {
        val project = editor.project ?: return false
        if (project.isDisposed) return false

        val targetName = getScratchpadFileName(project, projectScoped)
        val currentFile = FileDocumentManager.getInstance().getFile(editor.document)
        if (isActiveScratchpad(currentFile, targetName)) {
            FileDocumentManager.getInstance().saveDocument(editor.document)
            closeScratchpadInWindow(project, currentFile!!)
            return true
        }

        val (vf, wasCreated) = resolveOrCreateScratchpad(project, projectScoped) ?: return false
        HelixKeyHandler.recordJump(editor)

        if (split == ScratchpadSplitDirection.NONE) {
            openScratchpadFile(project, vf, moveToEnd = wasCreated)
            return true
        }

        val splitAction = if (split == ScratchpadSplitDirection.VERTICAL) {
            "SplitVertically"
        } else {
            "SplitHorizontally"
        }
        if (!HelixActionDelegate.executeAction(splitAction, editor)) {
            return false
        }
        if (HelixActionDelegate.actionExecutor != null) {
            return true
        }

        ApplicationManager.getApplication().invokeLater {
            if (project.isDisposed || !vf.isValid) return@invokeLater
            val manager = FileEditorManagerEx.getInstanceEx(project)
            val targetWindow = manager.currentWindow
            openScratchpadFile(project, vf, moveToEnd = wasCreated)
            if (shouldCloseOriginalInSplit(currentFile, vf, targetWindow)) {
                targetWindow!!.closeFile(currentFile!!)
            }
        }
        return true
    }

    private fun shouldCloseOriginalInSplit(
        originalFile: VirtualFile?,
        scratchpadFile: VirtualFile,
        targetWindow: com.intellij.openapi.fileEditor.impl.EditorWindow?,
    ): Boolean = originalFile != null &&
        originalFile != scratchpadFile &&
        targetWindow?.isFileOpen(scratchpadFile) == true

    fun appendSelectionToScratchpad(editor: Editor, projectScoped: Boolean = false): Boolean {
        val project = editor.project ?: return false
        if (project.isDisposed) return false

        val extracted = extractSnippet(editor)
        if (extracted == null) {
            showStatus(project, "Nothing selected to append to scratchpad")
            return false
        }
        val (snippet, anchorOffset) = extracted
        val (vf, _) = resolveOrCreateScratchpad(project, projectScoped) ?: return false
        val targetDoc = FileDocumentManager.getInstance().getDocument(vf) ?: return false

        val block = formatSnippetBlock(editor, snippet, anchorOffset)
        WriteCommandAction.runWriteCommandAction(project) {
            val current = targetDoc.text
            val prefix = when {
                current.isEmpty() -> ""
                current.endsWith("\n\n") -> ""
                current.endsWith("\n") -> "\n"
                else -> "\n\n"
            }
            targetDoc.insertString(targetDoc.textLength, "$prefix$block\n")
        }
        FileDocumentManager.getInstance().saveDocument(targetDoc)
        showStatus(project, "Appended to ${vf.name}")
        return true
    }

    private fun isActiveScratchpad(currentFile: VirtualFile?, targetName: String): Boolean {
        if (currentFile == null || !currentFile.isValid) return false
        return currentFile.name == targetName && ScratchUtil.isScratch(currentFile)
    }

    private fun closeScratchpadInWindow(project: Project, file: VirtualFile) {
        val manager = FileEditorManagerEx.getInstanceEx(project)
        val currentWindow = manager.currentWindow
        if (currentWindow != null && currentWindow.isFileOpen(file)) {
            currentWindow.closeFile(file)
        } else {
            FileEditorManager.getInstance(project).closeFile(file)
        }
    }

    private fun resolveOrCreateScratchpad(project: Project, projectScoped: Boolean): Pair<VirtualFile, Boolean>? {
        val service = ScratchFileService.getInstance()
        val rootType = ScratchRootType.getInstance()
        val fileName = getScratchpadFileName(project, projectScoped)

        val existing = findExistingScratchpadFile(project, projectScoped)
        if (existing != null && existing.isValid) {
            return existing to false
        }

        val created = try {
            ApplicationManager.getApplication().runWriteAction(
                ThrowableComputable<VirtualFile?, IOException> {
                    service.findFile(rootType, fileName, ScratchFileService.Option.create_if_missing)
                },
            )
        } catch (_: IOException) {
            null
        } ?: return null

        seedStarterHeaderIfEmpty(project, created, projectScoped)
        return created to true
    }

    private fun seedStarterHeaderIfEmpty(project: Project, file: VirtualFile, projectScoped: Boolean) {
        val doc = FileDocumentManager.getInstance().getDocument(file) ?: return
        if (doc.textLength > 0) return
        val header = if (projectScoped) {
            "# Scratchpad — ${project.name}\n\n"
        } else {
            "# Scratchpad\n\n"
        }
        WriteCommandAction.runWriteCommandAction(project) {
            if (doc.textLength == 0) {
                doc.setText(header)
            }
        }
        FileDocumentManager.getInstance().saveDocument(doc)
    }

    private fun openScratchpadFile(project: Project, file: VirtualFile, moveToEnd: Boolean) {
        if (!file.isValid || project.isDisposed) return
        val descriptor = if (moveToEnd) {
            val doc = FileDocumentManager.getInstance().getDocument(file)
            if (doc != null) {
                OpenFileDescriptor(project, file, doc.textLength)
            } else {
                OpenFileDescriptor(project, file)
            }
        } else {
            OpenFileDescriptor(project, file)
        }
        descriptor.navigate(true)
    }

    private fun extractSnippet(editor: Editor): Pair<String, Int>? {
        val carets = editor.caretModel.allCarets.sortedBy { it.selectionStart }
        val selected = carets.mapNotNull { caret ->
            if (caret.hasSelection()) caret.selectedText?.takeIf { it.isNotEmpty() } else null
        }
        if (selected.isNotEmpty()) {
            val anchor = carets.first { it.hasSelection() }.selectionStart
            return selected.joinToString("\n") to anchor
        }

        val doc = editor.document
        val offset = editor.caretModel.primaryCaret.offset.coerceIn(0, doc.textLength)
        val lineNum = doc.getLineNumber(offset)
        val start = doc.getLineStartOffset(lineNum)
        val end = doc.getLineEndOffset(lineNum)
        val lineText = doc.getText(TextRange(start, end))
        if (lineText.isBlank()) return null
        return lineText to start
    }

    private fun formatSnippetBlock(editor: Editor, snippet: String, anchorOffset: Int): String {
        val doc = editor.document
        val sourceFile = FileDocumentManager.getInstance().getFile(doc)
        val lineNum = doc.getLineNumber(anchorOffset.coerceIn(0, doc.textLength)) + 1
        val lang = sourceFile?.extension?.lowercase()?.takeIf { it.isNotBlank() } ?: ""
        val locationLine = if (sourceFile != null) "`${sourceFile.name}:$lineNum`\n" else ""
        val fence = computeSafeFence(snippet)
        val body = snippet.trimEnd('\r', '\n')
        return "$locationLine$fence$lang\n$body\n$fence"
    }

    private fun computeSafeFence(text: String): String {
        var maxRun = 0
        var currentRun = 0
        for (ch in text) {
            if (ch == '`') {
                currentRun++
                if (currentRun > maxRun) maxRun = currentRun
            } else {
                currentRun = 0
            }
        }
        return "`".repeat(maxOf(MIN_FENCE_BACKTICKS, maxRun + 1))
    }

    private fun showStatus(project: Project, message: String) {
        WindowManager.getInstance().getStatusBar(project)?.info = message
    }
}
