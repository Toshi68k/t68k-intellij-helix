// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.Computable
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.refactoring.move.moveFilesOrDirectories.MoveFilesOrDirectoriesProcessor
import com.intellij.refactoring.rename.RenameProcessor
import com.intellij.refactoring.safeDelete.SafeDeleteHandler
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.command.HelixDirectoryManager
import java.io.File
import java.io.IOException

object HelixFileOperations {

    @Volatile
    internal var confirmHandler: ((project: Project?, title: String, message: String) -> Boolean)? = null

    fun writeToPath(editor: Editor, rawPathArg: String, force: Boolean = false): Boolean {
        val pathArg = unquotePathArg(rawPathArg)
        if (pathArg.isEmpty()) {
            HelixActionDelegate.executeAction("SaveAll", editor)
            return true
        }

        val project = editor.project ?: return false
        val resolved = HelixDirectoryManager.resolvePath(pathArg, HelixDirectoryManager.getCurrentDirectory(editor))
        val targetIoFile = File(resolved)

        val docManager = FileDocumentManager.getInstance()
        val currentVFile = docManager.getFile(editor.document)
        if (currentVFile != null && isSameIoPath(File(currentVFile.path), targetIoFile)) {
            docManager.saveDocument(editor.document)
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.saved", targetIoFile.name))
            return true
        }

        if (targetIoFile.exists() && targetIoFile.isDirectory) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.isDirectory", pathArg))
            return false
        }

        if (targetIoFile.exists() && !force) {
            val confirmed = confirmAction(
                project,
                HelixBundle.message("dialog.file.overwrite.title"),
                HelixBundle.message("dialog.file.overwrite.message", targetIoFile.name),
            )
            if (!confirmed) {
                HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.writeCancelled"))
                return false
            }
        }

        val textToWrite = editor.document.text
        val writtenVFile = try {
            WriteCommandAction.runWriteCommandAction(
                project,
                Computable<VirtualFile?> {
                    val parentIo = targetIoFile.parentFile
                    val parentVDir = if (parentIo != null) {
                        VfsUtil.createDirectories(parentIo.absolutePath)
                    } else {
                        null
                    }
                    val targetVFile = if (parentVDir != null) {
                        parentVDir.findChild(targetIoFile.name) ?: parentVDir.createChildData(this, targetIoFile.name)
                    } else {
                        LocalFileSystem.getInstance().refreshAndFindFileByIoFile(targetIoFile)
                    } ?: return@Computable null

                    val existingDoc = docManager.getCachedDocument(targetVFile)
                    if (existingDoc != null) {
                        existingDoc.setText(textToWrite)
                        docManager.saveDocument(existingDoc)
                    } else {
                        VfsUtil.saveText(targetVFile, textToWrite)
                    }
                    targetVFile
                },
            )
        } catch (ex: IOException) {
            HelixDirectoryManager.setStatus(
                editor,
                HelixBundle.message("status.file.writeFailed", ex.message ?: pathArg),
            )
            return false
        }

        if (writtenVFile == null) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.writeFailed", pathArg))
            return false
        }

        OpenFileDescriptor(project, writtenVFile).navigate(true)
        HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.wrote", writtenVFile.name))
        return true
    }

    fun moveOrRename(editor: Editor, rawTargetArg: String, force: Boolean = false): Boolean {
        val targetArg = unquotePathArg(rawTargetArg)
        if (targetArg.isEmpty()) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.mvUsage"))
            return false
        }

        val project = editor.project ?: return false
        val docManager = FileDocumentManager.getInstance()
        val currentVFile = docManager.getFile(editor.document)
        if (currentVFile == null) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.noBackingFile"))
            return false
        }

        docManager.saveDocument(editor.document)
        PsiDocumentManager.getInstance(project).commitAllDocuments()

        val target = resolveMoveTarget(project, currentVFile, targetArg, editor)
        if (target.isSameAsSource) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.sameSourceAndTarget"))
            return false
        }

        val existing = target.existingFile
        if (existing != null) {
            if (existing.isDirectory) {
                HelixDirectoryManager.setStatus(
                    editor,
                    HelixBundle.message("status.file.isDirectory", target.name),
                )
                return false
            }
            if (!force) {
                HelixDirectoryManager.setStatus(
                    editor,
                    HelixBundle.message("status.file.alreadyExists", target.name),
                )
                return false
            }
            WriteCommandAction.runWriteCommandAction(project) {
                existing.delete(this)
            }
        }

        val currentParent = currentVFile.parent
        val isSameDir = currentParent != null && target.parentPath == normalizePath(currentParent.path)

        val psiFile = PsiManager.getInstance(project).findFile(currentVFile)
        val success = if (isSameDir) {
            renameInSameDirectory(project, currentVFile, psiFile, target.name)
        } else {
            moveToTargetDirectory(project, currentVFile, psiFile, target.parentPath, target.name)
        }

        if (success) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.moved", target.name))
        }
        return success
    }

    fun removeFile(editor: Editor, rawPathArg: String = "", force: Boolean = false): Boolean {
        val project = editor.project ?: return false
        val pathArg = unquotePathArg(rawPathArg)
        val targetVFile = resolveRemoveTarget(editor, pathArg)
        if (targetVFile == null) {
            HelixDirectoryManager.setStatus(
                editor,
                HelixBundle.message("status.file.notFound", pathArg.ifEmpty { "current buffer" }),
            )
            return false
        }
        if (targetVFile.isDirectory) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.isDirectory", targetVFile.name))
            return false
        }

        val psiFile = PsiManager.getInstance(project).findFile(targetVFile)
        val useSafeDeleteDialog = !force &&
            confirmHandler == null &&
            !isTestOrHeadless() &&
            psiFile != null &&
            isInProjectContent(project, targetVFile)

        if (useSafeDeleteDialog) {
            SafeDeleteHandler.invoke(project, arrayOf(psiFile), true)
            return true
        }

        if (!force) {
            val confirmed = confirmAction(
                project,
                HelixBundle.message("dialog.file.delete.title"),
                HelixBundle.message("dialog.file.delete.message", targetVFile.name),
            )
            if (!confirmed) {
                HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.deleteCancelled"))
                return false
            }
        }

        val deletedName = targetVFile.name
        try {
            WriteCommandAction.runWriteCommandAction(project) {
                targetVFile.delete(this)
            }
        } catch (ex: IOException) {
            HelixDirectoryManager.setStatus(
                editor,
                HelixBundle.message("status.file.deleteFailed", ex.message ?: deletedName),
            )
            return false
        }

        HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.deleted", deletedName))
        return true
    }

    fun reloadCurrentBuffer(editor: Editor): Boolean {
        val docManager = FileDocumentManager.getInstance()
        val document = editor.document
        val vFile = docManager.getFile(document)
        if (vFile == null || !vFile.isValid) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.noBackingFile"))
            return false
        }

        val fileName = vFile.name
        vFile.refresh(false, false)
        if (!vFile.isValid) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.notFound", fileName))
            return false
        }

        return try {
            runWithWriteAccess {
                docManager.reloadFromDisk(document, editor.project)
            }
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.reloaded", fileName))
            true
        } catch (ex: IOException) {
            HelixDirectoryManager.setStatus(
                editor,
                HelixBundle.message("status.file.reloadFailed", ex.message ?: fileName),
            )
            false
        }
    }

    fun reloadAllBuffers(editor: Editor): Int {
        val project = editor.project
        if (project == null) {
            return if (reloadCurrentBuffer(editor)) 1 else 0
        }

        val docManager = FileDocumentManager.getInstance()
        val openFiles = FileEditorManager.getInstance(project).openFiles.toMutableSet()
        docManager.getFile(editor.document)?.let { openFiles.add(it) }

        val documentsToReload = openFiles.mapNotNull { vFile ->
            val doc = if (vFile.isValid) docManager.getCachedDocument(vFile) else null
            if (doc != null) {
                vFile.refresh(false, false)
                if (vFile.isValid) doc else null
            } else {
                null
            }
        }

        if (documentsToReload.isNotEmpty()) {
            runWithWriteAccess {
                for (doc in documentsToReload) {
                    docManager.reloadFromDisk(doc, project)
                }
            }
        }

        val count = documentsToReload.size
        HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.reloadedAll", count))
        return count
    }

    private fun runWithWriteAccess(action: () -> Unit) {
        val app = ApplicationManager.getApplication()
        if (app.isWriteAccessAllowed) {
            action()
        } else {
            app.runWriteAction(action)
        }
    }

    fun makeDirectory(editor: Editor, rawDirArg: String): Boolean {
        val dirArg = unquotePathArg(rawDirArg)
        if (dirArg.isEmpty()) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.mkdirUsage"))
            return false
        }

        val resolved = HelixDirectoryManager.resolvePath(dirArg, HelixDirectoryManager.getCurrentDirectory(editor))
        val targetIo = File(resolved)
        if (targetIo.exists() && !targetIo.isDirectory) {
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.notDirectory", dirArg))
            return false
        }

        val project = editor.project
        return try {
            if (project != null) {
                WriteCommandAction.runWriteCommandAction(project) {
                    VfsUtil.createDirectories(resolved)
                }
            } else {
                ApplicationManager.getApplication().runWriteAction {
                    VfsUtil.createDirectories(resolved)
                }
            }
            HelixDirectoryManager.setStatus(editor, HelixBundle.message("status.file.mkdirSuccess", resolved))
            true
        } catch (ex: IOException) {
            HelixDirectoryManager.setStatus(
                editor,
                HelixBundle.message("status.file.mkdirFailed", ex.message ?: dirArg),
            )
            false
        }
    }

    private data class MoveTarget(
        val parentPath: String,
        val name: String,
        val existingFile: VirtualFile?,
        val isSameAsSource: Boolean,
    )

    private fun renameInSameDirectory(
        project: Project,
        currentVFile: VirtualFile,
        psiFile: PsiFile?,
        newName: String,
    ): Boolean {
        if (psiFile != null && isInProjectContent(project, currentVFile)) {
            RenameProcessor(project, psiFile, newName, false, false).run()
            return true
        }
        WriteCommandAction.runWriteCommandAction(project) {
            currentVFile.rename(this, newName)
        }
        return true
    }

    private fun moveToTargetDirectory(
        project: Project,
        currentVFile: VirtualFile,
        psiFile: PsiFile?,
        targetParentPath: String,
        newName: String,
    ): Boolean {
        val targetParentVFile = ensureVfsDirectory(project, currentVFile, targetParentPath) ?: return false

        val targetPsiDir = PsiManager.getInstance(project).findDirectory(targetParentVFile)
        if (canRefactorMove(project, currentVFile, targetParentVFile, psiFile, targetPsiDir)) {
            MoveFilesOrDirectoriesProcessor(
                project,
                arrayOf(psiFile!!),
                targetPsiDir!!,
                false,
                false,
                false,
                null,
                null,
            ).run()
            if (currentVFile.isValid && currentVFile.name != newName) {
                val movedPsi = PsiManager.getInstance(project).findFile(currentVFile)
                if (movedPsi != null) {
                    RenameProcessor(project, movedPsi, newName, false, false).run()
                } else {
                    WriteCommandAction.runWriteCommandAction(project) {
                        currentVFile.rename(this, newName)
                    }
                }
            }
            return true
        }

        WriteCommandAction.runWriteCommandAction(project) {
            currentVFile.move(this, targetParentVFile)
            if (currentVFile.name != newName) {
                currentVFile.rename(this, newName)
            }
        }
        return true
    }

    private fun canRefactorMove(
        project: Project,
        currentVFile: VirtualFile,
        targetParentVFile: VirtualFile,
        psiFile: PsiFile?,
        targetPsiDir: com.intellij.psi.PsiDirectory?,
    ): Boolean {
        if (psiFile == null || targetPsiDir == null) return false
        return isInProjectContent(project, currentVFile) && isInProjectContent(project, targetParentVFile)
    }

    private fun ensureVfsDirectory(
        project: Project,
        sourceVFile: VirtualFile,
        targetParentPath: String,
    ): VirtualFile? {
        if (sourceVFile.fileSystem == LocalFileSystem.getInstance()) {
            return WriteCommandAction.runWriteCommandAction(
                project,
                Computable<VirtualFile?> {
                    VfsUtil.createDirectories(targetParentPath)
                },
            )
        }
        val fs = sourceVFile.fileSystem
        fs.findFileByPath(targetParentPath)?.let { return it }
        return WriteCommandAction.runWriteCommandAction(
            project,
            Computable<VirtualFile?> {
                var current = fs.findFileByPath("/") ?: return@Computable null
                val segments = targetParentPath.trimStart('/').split('/').filter { it.isNotEmpty() }
                for (seg in segments) {
                    current = current.findChild(seg) ?: current.createChildDirectory(this, seg)
                }
                current
            },
        )
    }

    private fun resolveMoveTarget(
        project: Project,
        currentVFile: VirtualFile,
        targetArg: String,
        editor: Editor,
    ): MoveTarget {
        val isLocal = currentVFile.fileSystem == LocalFileSystem.getInstance()
        val hasSeparator = targetArg.contains('/') || targetArg.contains('\\')
        val explicitDir = targetArg.endsWith('/') || targetArg.endsWith('\\')

        if (!isLocal) {
            val fs = currentVFile.fileSystem
            val contentRootPath = try {
                ProjectFileIndex.getInstance(project).getContentRootForFile(currentVFile)?.path
            } catch (_: Throwable) {
                null
            }
            val normalizedArg = targetArg.replace('\\', '/')
            val baseDir = if (!hasSeparator || normalizedArg.startsWith("./") || normalizedArg.startsWith("../")) {
                currentVFile.parent?.path ?: contentRootPath ?: "/"
            } else {
                contentRootPath ?: currentVFile.parent?.path ?: "/"
            }
            val candidatePath = java.nio.file.Paths.get(baseDir, normalizedArg).normalize().toString()
            val candidateVFile = fs.findFileByPath(candidatePath)
            val fullPath = if (explicitDir || candidateVFile?.isDirectory == true) {
                java.nio.file.Paths.get(candidatePath, currentVFile.name).normalize().toString()
            } else {
                candidatePath
            }
            val fullVFile = fs.findFileByPath(fullPath)
            val fullIo = File(fullPath)
            val parentPath = normalizePath(fullIo.parent ?: "/")
            val isSame = fullPath == normalizePath(currentVFile.path)
            return MoveTarget(parentPath, fullIo.name, fullVFile, isSame)
        }

        val candidateIo = if (!hasSeparator && targetArg != "." && targetArg != "..") {
            val parentPath = currentVFile.parent?.path ?: HelixDirectoryManager.getCurrentDirectory(editor)
            File(parentPath, targetArg)
        } else {
            val resolved = HelixDirectoryManager.resolvePath(
                targetArg,
                HelixDirectoryManager.getCurrentDirectory(editor),
            )
            File(resolved)
        }
        val targetIoFile = if (explicitDir || (candidateIo.exists() && candidateIo.isDirectory)) {
            File(candidateIo, currentVFile.name)
        } else {
            candidateIo
        }
        val existingVFile = LocalFileSystem.getInstance().refreshAndFindFileByIoFile(targetIoFile)
        val isSame = isSameIoPath(File(currentVFile.path), targetIoFile)
        val parentPath = normalizePath(targetIoFile.parentFile?.absolutePath ?: "/")
        return MoveTarget(parentPath, targetIoFile.name, existingVFile, isSame)
    }

    private fun normalizePath(path: String): String = path.replace('\\', '/').trimEnd('/').ifEmpty { "/" }

    private fun resolveRemoveTarget(editor: Editor, pathArg: String): VirtualFile? {
        if (pathArg.isEmpty()) {
            return FileDocumentManager.getInstance().getFile(editor.document)
        }
        val resolved = HelixDirectoryManager.resolvePath(pathArg, HelixDirectoryManager.getCurrentDirectory(editor))
        return LocalFileSystem.getInstance().refreshAndFindFileByIoFile(File(resolved))
    }

    private fun isInProjectContent(project: Project, file: VirtualFile): Boolean = try {
        ProjectFileIndex.getInstance(project).isInContent(file)
    } catch (_: Throwable) {
        false
    }

    private fun confirmAction(project: Project?, title: String, message: String): Boolean {
        confirmHandler?.let { return it(project, title, message) }
        if (isTestOrHeadless()) return false
        return Messages.showYesNoDialog(project, message, title, Messages.getQuestionIcon()) == Messages.YES
    }

    private fun isTestOrHeadless(): Boolean {
        val app = ApplicationManager.getApplication() ?: return true
        return app.isUnitTestMode || app.isHeadlessEnvironment
    }

    private fun isSameIoPath(a: File, b: File): Boolean = try {
        a.canonicalPath == b.canonicalPath
    } catch (_: IOException) {
        a.absolutePath == b.absolutePath
    }

    internal fun unquotePathArg(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length >= 2) {
            val first = trimmed.first()
            val last = trimmed.last()
            val isQuoted = (first == '"' || first == '\'') && first == last
            if (isQuoted) {
                return trimmed.substring(1, trimmed.length - 1).trim()
            }
        }
        return trimmed.replace("\\ ", " ")
    }
}
