// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.vcs

import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.motion.HelixJumpMotions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.concurrent.TimeUnit

enum class HunkChangeType(val label: String) {
    MODIFIED("Modified"),
    INSERTED("Added"),
    DELETED("Deleted"),
}

data class HelixVcsHunk(
    val index: Int,
    val totalCount: Int,
    val line1: Int,
    val line2: Int,
    val vcsLine1: Int,
    val vcsLine2: Int,
    val type: HunkChangeType,
    val removedLines: List<String>,
    val addedLines: List<String>,
) {
    fun headerSummary(): String {
        val oldCount = (vcsLine2 - vcsLine1).coerceAtLeast(0)
        val newCount = (line2 - line1).coerceAtLeast(0)
        val oldStart = if (oldCount > 0) vcsLine1 + 1 else vcsLine1
        val newStart = if (newCount > 0) line1 + 1 else line1
        return "@@ -$oldStart,$oldCount +$newStart,$newCount @@"
    }
}

internal data class GitCommandResult(val exitCode: Int, val stdout: String, val stderr: String)

object HelixVcsHunkService {

    private const val GIT_TIMEOUT_SECONDS = 5L
    private const val MAX_GIT_OUTPUT_BYTES = 8 * 1024 * 1024
    private const val MAX_GIT_ERR_BYTES = 256 * 1024
    private const val LINE_STATUS_TRACKER_MANAGER = "com.intellij.openapi.vcs.impl.LineStatusTrackerManager"
    private const val VCS_DIRTY_SCOPE_MANAGER = "com.intellij.openapi.vcs.changes.VcsDirtyScopeManager"
    private const val GIT_EXECUTABLE_MANAGER = "git4idea.config.GitExecutableManager"
    private val LOG = Logger.getInstance(HelixVcsHunkService::class.java)

    @Volatile
    internal var hunkProvider: ((Editor) -> List<HelixVcsHunk>?)? = null

    @Volatile
    internal var gitCommandRunner: ((File, List<String>, String?) -> GitCommandResult)? = null

    fun extractHunks(editor: Editor): List<HelixVcsHunk> {
        hunkProvider?.let { return it(editor).orEmpty() }
        val project = editor.project ?: return emptyList()
        return readHunksFromTracker(project, editor)
    }

    fun findHunkAtCaret(editor: Editor): HelixVcsHunk? {
        val hunks = extractHunks(editor)
        if (hunks.isEmpty()) return null
        val doc = editor.document
        val caretLine = editor.caretModel.primaryCaret.logicalPosition.line
        return hunks.firstOrNull { isCaretInHunk(it, caretLine, doc.lineCount) }
    }

    fun buildUnifiedPatch(relativePath: String, hunk: HelixVcsHunk): String {
        val normalizedPath = relativePath.replace('\\', '/')
        require(normalizedPath.none { it == '\n' || it == '\r' || it == '\u0000' }) {
            "Invalid control character in relative path"
        }
        val sb = StringBuilder()
        sb.append("diff --git a/").append(normalizedPath).append(" b/").append(normalizedPath).append('\n')
        sb.append("--- a/").append(normalizedPath).append('\n')
        sb.append("+++ b/").append(normalizedPath).append('\n')
        sb.append(hunk.headerSummary()).append('\n')
        for (line in hunk.removedLines) {
            sb.append('-').append(line).append('\n')
        }
        for (line in hunk.addedLines) {
            sb.append('+').append(line).append('\n')
        }
        return sb.toString()
    }

    fun stageOrUnstageHunk(editor: Editor, hunk: HelixVcsHunk? = null): Boolean {
        val project = editor.project ?: return true
        if (!HelixConfigLoader.isProjectTrusted(project)) {
            showHint(editor, "Git operations are disabled in untrusted projects")
            return true
        }
        val virtualFile = FileDocumentManager.getInstance().getFile(editor.document)
        val targetHunk = hunk ?: findHunkAtCaret(editor)
        if (targetHunk == null) {
            return handleNoHunkStage(editor, project, virtualFile)
        }
        if (virtualFile == null) {
            showHint(editor, "Cannot stage hunk: buffer has no backing file")
            return true
        }

        val gitRoot = findGitRoot(virtualFile)
        if (gitRoot == null) {
            showHint(editor, "File is not inside a Git repository")
            return true
        }

        FileDocumentManager.getInstance().saveDocument(editor.document)
        val relativePath = computeRelativePath(gitRoot, virtualFile.path)
        if (relativePath == null) {
            showHint(editor, "File is outside the Git repository")
            return true
        }
        val patch = buildUnifiedPatch(relativePath, targetHunk)

        runAsync {
            val result = applyPatchToIndex(gitRoot, patch, project)
            notifyStageResult(project, editor, virtualFile, result)
        }
        return true
    }

    private fun handleNoHunkStage(editor: Editor, project: Project, virtualFile: VirtualFile?): Boolean {
        val gitRoot = virtualFile?.let { findGitRoot(it) }
        if (virtualFile == null || gitRoot == null || extractHunks(editor).isNotEmpty()) {
            showHint(editor, "No VCS hunk under cursor")
            return true
        }
        FileDocumentManager.getInstance().saveDocument(editor.document)
        val relativePath = computeRelativePath(gitRoot, virtualFile.path)
        if (relativePath == null) {
            showHint(editor, "File is outside the Git repository")
            return true
        }
        runAsync {
            val result = stageUntrackedFileIfApplicable(gitRoot, relativePath, project)
            notifyStageResult(project, editor, virtualFile, result)
        }
        return true
    }

    internal fun stageUntrackedFileIfApplicable(
        gitRoot: File,
        relativePath: String,
        project: Project? = null,
    ): String {
        val trackedCheck = runGit(
            gitRoot,
            listOf("git", "ls-files", "--error-unmatch", "--", relativePath),
            project = project,
            readOnly = true,
        )
        if (trackedCheck.exitCode == 0) {
            return "No VCS hunk under cursor"
        }
        val addResult = runGit(gitRoot, listOf("git", "add", "--", relativePath), project = project)
        if (addResult.exitCode == 0) {
            return "Staged new file to Git index"
        }
        val err = addResult.stderr.lineSequence().firstOrNull { it.isNotBlank() } ?: "Unknown error"
        return "Failed to stage file: $err"
    }

    internal fun computeRelativePath(gitRoot: File, filePath: String): String? {
        val rel = Path.of(gitRoot.absolutePath)
            .normalize()
            .relativize(Path.of(filePath).normalize())
            .toString()
            .replace('\\', '/')
        return rel.takeUnless { it == ".." || it.startsWith("../") }
    }

    private fun notifyStageResult(project: Project, editor: Editor, virtualFile: VirtualFile, message: String) {
        ApplicationManager.getApplication()?.invokeLater {
            if (!project.isDisposed) {
                markFileDirty(project, virtualFile)
            }
            if (!editor.isDisposed) {
                showHint(editor, message)
            }
        }
    }

    internal fun applyPatchToIndex(gitRoot: File, patch: String, project: Project? = null): String {
        val stageResult = runGit(
            gitRoot,
            listOf("git", "apply", "--cached", "--unidiff-zero", "-"),
            patch,
            project = project,
        )
        if (stageResult.exitCode == 0) {
            return "Staged hunk to Git index"
        }
        val unstageResult = runGit(
            gitRoot,
            listOf("git", "apply", "--reverse", "--cached", "--unidiff-zero", "-"),
            patch,
            project = project,
        )
        if (unstageResult.exitCode == 0) {
            return "Unstaged hunk from Git index"
        }
        val errorMsg = stageResult.stderr.lineSequence().firstOrNull { it.isNotBlank() } ?: "Unknown error"
        return "Failed to stage hunk: $errorMsg"
    }

    internal fun findGitRoot(file: VirtualFile): File? {
        var dir: File? = File(file.path).parentFile
        while (dir != null) {
            if (File(dir, ".git").exists()) return dir
            dir = dir.parentFile
        }
        return null
    }

    internal fun buildSafeGitCommand(command: List<String>, executable: String): List<String> {
        val subcommand = if (command.firstOrNull() == "git") command.drop(1) else command
        return listOf(executable, "-c", "core.fsmonitor=false") + subcommand
    }

    internal fun resolveGitExecutable(project: Project?): String? {
        if (project == null) return null
        return try {
            val cls = HelixJumpMotions.loadVcsClass(GIT_EXECUTABLE_MANAGER)
            if (cls == null) {
                LOG.warn("Git blame/hunk: failed to load $GIT_EXECUTABLE_MANAGER")
                return null
            }
            val manager = cls.getMethod("getInstance").invoke(null)
            if (manager == null) {
                LOG.warn("Git blame/hunk: $GIT_EXECUTABLE_MANAGER.getInstance() returned null")
                return null
            }
            val method = findMethod(manager.javaClass, "getPathToGit", Project::class.java)
            if (method == null) {
                LOG.warn("Git blame/hunk: getPathToGit(Project) not found on ${manager.javaClass.name}")
                return null
            }
            val path = method.invoke(manager, project) as? String
            if (path.isNullOrBlank()) {
                LOG.warn("Git blame/hunk: getPathToGit returned blank/null: '$path'")
                null
            } else {
                path
            }
        } catch (t: Throwable) {
            LOG.warn("Git blame/hunk: resolveGitExecutable failed", t)
            null
        }
    }

    internal fun runGit(
        workDir: File,
        command: List<String>,
        stdinText: String? = null,
        project: Project? = null,
        readOnly: Boolean = false,
    ): GitCommandResult {
        gitCommandRunner?.let { return it(workDir, command, stdinText) }
        val executable = resolveGitExecutable(project)
            ?: return GitCommandResult(-1, "", "Git executable not configured in IDE Settings")
        return try {
            val safeCommand = buildSafeGitCommand(command, executable)
            val builder = ProcessBuilder(safeCommand).directory(workDir)
            builder.environment()["GIT_TERMINAL_PROMPT"] = "0"
            if (readOnly) {
                builder.environment()["GIT_OPTIONAL_LOCKS"] = "0"
            }
            val process = builder.start()
            if (stdinText != null) {
                process.outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                    writer.write(stdinText)
                }
            } else {
                process.outputStream.close()
            }
            var stderrText = ""
            val stderrThread = Thread {
                stderrText = readBoundedStream(process.errorStream, MAX_GIT_ERR_BYTES)
            }.apply {
                isDaemon = true
                start()
            }
            val stdoutText = readBoundedStream(process.inputStream, MAX_GIT_OUTPUT_BYTES)
            val finished = process.waitFor(GIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                stderrThread.join(500L)
                return GitCommandResult(-1, "", "Git command timed out")
            }
            stderrThread.join(1000L)
            GitCommandResult(process.exitValue(), stdoutText, stderrText)
        } catch (t: Throwable) {
            GitCommandResult(-1, "", t.message ?: "Failed to execute git")
        }
    }

    private fun readBoundedStream(stream: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                val remaining = maxBytes - total
                if (remaining > 0) {
                    val toWrite = minOf(read, remaining)
                    out.write(buffer, 0, toWrite)
                    total += toWrite
                }
            }
        }
        return out.toString(StandardCharsets.UTF_8)
    }

    private fun readHunksFromTracker(project: Project, editor: Editor): List<HelixVcsHunk> {
        return try {
            val managerClass = HelixJumpMotions.loadVcsClass(LINE_STATUS_TRACKER_MANAGER) ?: return emptyList()
            val manager = managerClass.getMethod("getInstance", Project::class.java).invoke(null, project)
                ?: return emptyList()
            val tracker = findMethod(manager.javaClass, "getLineStatusTracker", Document::class.java)
                ?.invoke(manager, editor.document) ?: return emptyList()
            val isValid = findMethod(tracker.javaClass, "isValid")?.invoke(tracker) == true
            val isAvailable = findMethod(tracker.javaClass, "isAvailableAt", Editor::class.java)
                ?.invoke(tracker, editor) == true
            if (!isValid || !isAvailable) return emptyList()

            HelixReadAction.compute {
                val rawRanges = findMethod(tracker.javaClass, "getRanges")?.invoke(tracker) as? List<*>
                    ?: return@compute emptyList()
                val vcsDoc = findMethod(tracker.javaClass, "getVcsDocument")?.invoke(tracker) as? Document
                val parsed = rawRanges.mapNotNull { range ->
                    buildHunkFromRange(range, editor.document, vcsDoc)
                }.sortedBy { it.line1 }
                val total = parsed.size
                parsed.mapIndexed { idx, hunk -> hunk.copy(index = idx, totalCount = total) }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun buildHunkFromRange(range: Any?, doc: Document, vcsDoc: Document?): HelixVcsHunk? {
        if (range == null) return null
        val line1 = findMethod(range.javaClass, "getLine1")?.invoke(range) as? Int ?: return null
        val line2 = findMethod(range.javaClass, "getLine2")?.invoke(range) as? Int ?: return null
        val vcsLine1 = findMethod(range.javaClass, "getVcsLine1")?.invoke(range) as? Int ?: line1
        val vcsLine2 = findMethod(range.javaClass, "getVcsLine2")?.invoke(range) as? Int ?: line1

        val type = when {
            vcsLine1 == vcsLine2 -> HunkChangeType.INSERTED
            line1 == line2 -> HunkChangeType.DELETED
            else -> HunkChangeType.MODIFIED
        }
        val removed = readLines(vcsDoc, vcsLine1, vcsLine2)
        val added = readLines(doc, line1, line2)
        return HelixVcsHunk(
            index = 0,
            totalCount = 0,
            line1 = line1,
            line2 = line2,
            vcsLine1 = vcsLine1,
            vcsLine2 = vcsLine2,
            type = type,
            removedLines = removed,
            addedLines = added,
        )
    }

    private fun readLines(doc: Document?, startLine: Int, endLine: Int): List<String> {
        if (doc == null || startLine >= endLine || doc.lineCount == 0) return emptyList()
        val clampedStart = startLine.coerceIn(0, doc.lineCount - 1)
        val clampedEnd = endLine.coerceIn(clampedStart, doc.lineCount)
        val lines = ArrayList<String>(clampedEnd - clampedStart)
        for (line in clampedStart until clampedEnd) {
            val s = doc.getLineStartOffset(line)
            val e = doc.getLineEndOffset(line)
            lines.add(doc.charsSequence.subSequence(s, e).toString())
        }
        return lines
    }

    private fun isCaretInHunk(hunk: HelixVcsHunk, caretLine: Int, lineCount: Int): Boolean {
        if (caretLine in hunk.line1 until hunk.line2) return true
        if (hunk.line1 != hunk.line2) return false
        val atEndOfFile = hunk.line1 >= lineCount && caretLine == (lineCount - 1).coerceAtLeast(0)
        return caretLine == hunk.line1 || atEndOfFile
    }

    private fun markFileDirty(project: Project, virtualFile: VirtualFile) {
        try {
            val cls = HelixJumpMotions.loadVcsClass(VCS_DIRTY_SCOPE_MANAGER) ?: return
            val manager = cls.getMethod("getInstance", Project::class.java).invoke(null, project) ?: return
            findMethod(manager.javaClass, "fileDirty", VirtualFile::class.java)?.invoke(manager, virtualFile)
        } catch (_: Throwable) {
            // Ignore if VCS plugin is unavailable
        }
    }

    private fun findMethod(cls: Class<*>, name: String, vararg paramTypes: Class<*>): java.lang.reflect.Method? {
        return try {
            cls.getMethod(name, *paramTypes)
        } catch (_: Throwable) {
            var current: Class<*>? = cls
            while (current != null) {
                try {
                    return current.getDeclaredMethod(name, *paramTypes).apply { isAccessible = true }
                } catch (_: Throwable) {
                    current = current.superclass
                }
            }
            null
        }
    }

    private fun runAsync(task: () -> Unit) {
        val app = ApplicationManager.getApplication()
        if (app != null) {
            app.executeOnPooledThread(task)
        } else {
            Thread(task, "HelixVcsHunk").start()
        }
    }

    private fun showHint(editor: Editor, message: String) {
        if (ApplicationManager.getApplication()?.isUnitTestMode == true) return
        if (!editor.isDisposed) {
            HintManager.getInstance().showInformationHint(editor, message)
        }
    }
}
