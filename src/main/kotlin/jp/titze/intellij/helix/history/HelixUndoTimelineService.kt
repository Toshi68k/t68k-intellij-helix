// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.history

import com.intellij.codeInsight.hint.HintManager
import com.intellij.diff.comparison.ComparisonManager
import com.intellij.diff.comparison.ComparisonPolicy
import com.intellij.diff.comparison.DiffTooBigException
import com.intellij.diff.fragments.LineFragment
import com.intellij.history.LocalHistory
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.progress.DumbProgressIndicator
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CancellationException

enum class RevisionSource(val badge: String) {
    CURRENT("NOW"),
    LOCAL_HISTORY("LH"),
    UNDO_MANAGER("UNDO"),
}

enum class DiffMode(val label: String) {
    VS_CURRENT("vs Current"),
    VS_PARENT("vs Previous"),
}

enum class DiffLineKind {
    HUNK_HEADER,
    CONTEXT,
    REMOVED,
    ADDED,
}

data class HelixDiffLine(
    val oldLineNum: Int?,
    val newLineNum: Int?,
    val prefix: Char,
    val text: String,
    val kind: DiffLineKind,
)

data class HelixRevisionEntry(
    val index: Int,
    val timestampMs: Long,
    val source: RevisionSource,
    val label: String,
    val content: String?,
    val isCurrent: Boolean = false,
) {
    fun formatRelativeAge(nowMs: Long = System.currentTimeMillis()): String {
        if (isCurrent) return "current"
        if (timestampMs <= 0L) return "unknown"
        val deltaSec = ((nowMs - timestampMs) / MILLIS_PER_SECOND).coerceAtLeast(0L)
        return when {
            deltaSec < SECONDS_PER_MINUTE -> "${deltaSec}s ago"
            deltaSec < SECONDS_PER_HOUR -> "${deltaSec / SECONDS_PER_MINUTE}m ago"
            deltaSec < SECONDS_PER_DAY -> "${deltaSec / SECONDS_PER_HOUR}h ago"
            else -> "${deltaSec / SECONDS_PER_DAY}d ago"
        }
    }

    fun formatTimestamp(): String {
        if (timestampMs <= 0L) return "--:--:--"
        return TIME_FORMATTER.format(Instant.ofEpochMilli(timestampMs))
    }

    fun badgeLabel(): String = if (isCurrent) "NOW" else "#$index"

    companion object {
        private const val MILLIS_PER_SECOND = 1000L
        private const val SECONDS_PER_MINUTE = 60L
        private const val SECONDS_PER_HOUR = 3600L
        private const val SECONDS_PER_DAY = 86400L

        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter
            .ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault())
    }
}

object HelixUndoTimelineService {

    private const val MAX_REVISIONS = 200
    private const val NANOS_PER_MILLI = 1_000_000L
    private const val DEFAULT_CONTEXT_LINES = 2
    private const val REVISIONS_COLLECTOR_CLASS = "com.intellij.history.core.RevisionsCollector"

    private val LOG = Logger.getInstance(HelixUndoTimelineService::class.java)

    @Volatile
    internal var forceLocalHistoryInTest: Boolean = false

    @Volatile
    internal var revisionProvider: ((Editor) -> List<HelixRevisionEntry>?)? = null

    fun collectRevisions(editor: Editor): List<HelixRevisionEntry> {
        revisionProvider?.let { return it(editor).orEmpty() }

        val nowMs = System.currentTimeMillis()
        val currentText = editor.document.text
        val entries = mutableListOf(
            HelixRevisionEntry(
                index = 0,
                timestampMs = nowMs,
                source = RevisionSource.CURRENT,
                label = "Current Buffer",
                content = currentText,
                isCurrent = true,
            ),
        )

        val project = editor.project ?: return entries
        val virtualFile = FileDocumentManager.getInstance().getFile(editor.document)
        val localHistoryEntries = if (virtualFile != null) {
            collectLocalHistoryEntries(project, virtualFile, currentText)
        } else {
            emptyList()
        }

        localHistoryEntries.forEach { raw ->
            entries.add(raw.copy(index = entries.size))
        }

        appendUndoManagerHintIfNeeded(project, virtualFile, editor, entries, nowMs)
        return entries
    }

    // DiffTooBigException extends ProcessCanceledException, but is intentionally handled here.
    @Suppress("IncorrectCancellationExceptionHandling")
    fun computeDiff(oldText: String, newText: String, contextLines: Int = DEFAULT_CONTEXT_LINES): List<HelixDiffLine> {
        if (oldText == newText) return emptyList()
        val oldLines = splitLines(oldText)
        val newLines = splitLines(newText)

        val fragments = try {
            ComparisonManager.getInstance().compareLines(
                oldText,
                newText,
                ComparisonPolicy.DEFAULT,
                DumbProgressIndicator.INSTANCE,
            )
        } catch (_: DiffTooBigException) {
            return listOf(
                HelixDiffLine(
                    oldLineNum = null,
                    newLineNum = null,
                    prefix = ' ',
                    text = "Diff too large to preview (${oldLines.size} -> ${newLines.size} lines)",
                    kind = DiffLineKind.HUNK_HEADER,
                ),
            )
        }

        if (fragments.isEmpty()) return emptyList()
        return buildHunkLines(fragments, oldLines, newLines, contextLines.coerceAtLeast(0))
    }

    fun restoreRevision(editor: Editor, entry: HelixRevisionEntry): Boolean {
        val targetContent = entry.content ?: return false
        if (entry.isCurrent) return false
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project ?: return false
        if (editor.isDisposed) return false

        val normalized = targetContent.replace("\r\n", "\n")
        WriteCommandAction.runWriteCommandAction(
            project,
            "Restore Revision (${entry.label})",
            null,
            {
                val doc = editor.document
                doc.setText(normalized)
                val newLen = doc.textLength
                for (caret in editor.caretModel.allCarets) {
                    caret.removeSelection()
                    caret.moveToOffset(caret.offset.coerceIn(0, newLen))
                }
            },
        )
        showHint(editor, "Restored: ${entry.label} (${entry.formatRelativeAge()})")
        return true
    }

    internal fun getNextUndoNanoTimeCompat(undoManager: UndoManager, fileEditor: FileEditor): Long =
        invokeNanoTimeMethod(undoManager, "getNextUndoNanoTime", fileEditor)

    internal fun getNextRedoNanoTimeCompat(undoManager: UndoManager, fileEditor: FileEditor): Long =
        invokeNanoTimeMethod(undoManager, "getNextRedoNanoTime", fileEditor)

    private fun invokeNanoTimeMethod(undoManager: UndoManager, methodName: String, fileEditor: FileEditor): Long = try {
        val method = undoManager.javaClass.getMethod(methodName, FileEditor::class.java)
        (method.invoke(undoManager, fileEditor) as? Long) ?: 0L
    } catch (_: Throwable) {
        0L
    }

    internal fun findSelectedFileEditor(project: Project, virtualFile: VirtualFile?, editor: Editor): FileEditor? {
        if (virtualFile != null) {
            val editors = FileEditorManager.getInstance(project).getEditors(virtualFile)
            val matching = editors.firstOrNull { it is TextEditor && it.editor == editor }
            if (matching != null) return matching
            if (editors.isNotEmpty()) return editors.first()
        }
        return FileEditorManager.getInstance(project).selectedEditor
            ?: TextEditorProvider.getInstance().getTextEditor(editor)
    }

    internal fun showHint(editor: Editor, message: String) {
        val app = ApplicationManager.getApplication()
        if (app?.isUnitTestMode == true || app?.isHeadlessEnvironment == true || editor.isDisposed) return
        HintManager.getInstance().showInformationHint(editor, message)
    }

    private fun buildHunkLines(
        fragments: List<LineFragment>,
        oldLines: List<String>,
        newLines: List<String>,
        contextLines: Int,
    ): List<HelixDiffLine> {
        val groups = groupFragments(fragments, oldLines.size, newLines.size, contextLines)
        val result = mutableListOf<HelixDiffLine>()

        for (group in groups) {
            val first = group.first()
            val last = group.last()
            val hunkOldStart = (first.startLine1 - contextLines).coerceAtLeast(0)
            val hunkOldEnd = (last.endLine1 + contextLines).coerceAtMost(oldLines.size)
            val hunkNewStart = (first.startLine2 - contextLines).coerceAtLeast(0)
            val hunkNewEnd = (last.endLine2 + contextLines).coerceAtMost(newLines.size)

            val oldCount = (hunkOldEnd - hunkOldStart).coerceAtLeast(0)
            val newCount = (hunkNewEnd - hunkNewStart).coerceAtLeast(0)
            val oldDisp = if (oldCount > 0) hunkOldStart + 1 else hunkOldStart
            val newDisp = if (newCount > 0) hunkNewStart + 1 else hunkNewStart
            result.add(
                HelixDiffLine(
                    oldLineNum = null,
                    newLineNum = null,
                    prefix = '@',
                    text = "@@ -$oldDisp,$oldCount +$newDisp,$newCount @@",
                    kind = DiffLineKind.HUNK_HEADER,
                ),
            )

            appendGroupLines(result, group, hunkOldStart, hunkOldEnd, hunkNewStart, oldLines, newLines)
        }
        return result
    }

    private fun groupFragments(
        fragments: List<LineFragment>,
        oldSize: Int,
        newSize: Int,
        contextLines: Int,
    ): List<List<LineFragment>> {
        val groups = mutableListOf<MutableList<LineFragment>>()
        for (fragment in fragments) {
            val prevGroup = groups.lastOrNull()
            if (prevGroup == null) {
                groups.add(mutableListOf(fragment))
                continue
            }
            val prevEnd1 = (prevGroup.last().endLine1 + contextLines).coerceAtMost(oldSize)
            val prevEnd2 = (prevGroup.last().endLine2 + contextLines).coerceAtMost(newSize)
            val currStart1 = (fragment.startLine1 - contextLines).coerceAtLeast(0)
            val currStart2 = (fragment.startLine2 - contextLines).coerceAtLeast(0)
            if (currStart1 <= prevEnd1 || currStart2 <= prevEnd2) {
                prevGroup.add(fragment)
            } else {
                groups.add(mutableListOf(fragment))
            }
        }
        return groups
    }

    private fun appendGroupLines(
        result: MutableList<HelixDiffLine>,
        group: List<LineFragment>,
        hunkOldStart: Int,
        hunkOldEnd: Int,
        hunkNewStart: Int,
        oldLines: List<String>,
        newLines: List<String>,
    ) {
        var oldCursor = hunkOldStart
        var newCursor = hunkNewStart

        for (fragment in group) {
            while (oldCursor < fragment.startLine1 && newCursor < fragment.startLine2) {
                result.add(
                    HelixDiffLine(
                        oldLineNum = oldCursor + 1,
                        newLineNum = newCursor + 1,
                        prefix = ' ',
                        text = oldLines.getOrElse(oldCursor) { "" },
                        kind = DiffLineKind.CONTEXT,
                    ),
                )
                oldCursor++
                newCursor++
            }
            for (i in fragment.startLine1 until fragment.endLine1) {
                result.add(
                    HelixDiffLine(
                        oldLineNum = i + 1,
                        newLineNum = null,
                        prefix = '-',
                        text = oldLines.getOrElse(i) { "" },
                        kind = DiffLineKind.REMOVED,
                    ),
                )
            }
            for (j in fragment.startLine2 until fragment.endLine2) {
                result.add(
                    HelixDiffLine(
                        oldLineNum = null,
                        newLineNum = j + 1,
                        prefix = '+',
                        text = newLines.getOrElse(j) { "" },
                        kind = DiffLineKind.ADDED,
                    ),
                )
            }
            oldCursor = fragment.endLine1
            newCursor = fragment.endLine2
        }

        while (oldCursor < hunkOldEnd && newCursor < newLines.size) {
            result.add(
                HelixDiffLine(
                    oldLineNum = oldCursor + 1,
                    newLineNum = newCursor + 1,
                    prefix = ' ',
                    text = oldLines.getOrElse(oldCursor) { "" },
                    kind = DiffLineKind.CONTEXT,
                ),
            )
            oldCursor++
            newCursor++
        }
    }

    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").split("\n")
    }

    private fun appendUndoManagerHintIfNeeded(
        project: Project,
        virtualFile: VirtualFile?,
        editor: Editor,
        entries: MutableList<HelixRevisionEntry>,
        nowMs: Long,
    ) {
        if (entries.size > 1) return
        val fileEditor = findSelectedFileEditor(project, virtualFile, editor) ?: return
        val undoManager = UndoManager.getInstance(project)
        if (!undoManager.isUndoAvailable(fileEditor)) return

        val actionPair = undoManager.getUndoActionNameAndDescription(fileEditor)
        val actionLabel = actionPair.second.takeIf { it.isNotBlank() }
            ?: actionPair.first.takeIf { it.isNotBlank() }
            ?: "Pending Undo"
        val nanoTime = getNextUndoNanoTimeCompat(undoManager, fileEditor)
        val ts = if (nanoTime > 0L) {
            nowMs - ((System.nanoTime() - nanoTime) / NANOS_PER_MILLI).coerceAtLeast(0L)
        } else {
            nowMs
        }
        entries.add(
            HelixRevisionEntry(
                index = entries.size,
                timestampMs = ts,
                source = RevisionSource.UNDO_MANAGER,
                label = actionLabel,
                content = null,
                isCurrent = false,
            ),
        )
    }

    private fun collectLocalHistoryEntries(
        project: Project,
        virtualFile: VirtualFile,
        currentText: String,
    ): List<HelixRevisionEntry> {
        if (!forceLocalHistoryInTest && ApplicationManager.getApplication()?.isUnitTestMode == true) {
            return emptyList()
        }
        val localHistory = LocalHistory.getInstance()
        if (!localHistory.isEnabled || !localHistory.isUnderControl(virtualFile)) {
            return emptyList()
        }

        return try {
            val implClass = localHistory.javaClass
            val facade = implClass.getMethod("getFacade").invoke(localHistory) ?: return emptyList()
            val gateway = implClass.getMethod("getGateway").invoke(localHistory) ?: return emptyList()

            flushUnsavedDocuments(gateway, facade)

            val collectorClass = Class.forName(REVISIONS_COLLECTOR_CLASS, true, implClass.classLoader)
            val collectMethod = collectorClass.methods.firstOrNull {
                it.name == "collect" && it.parameterCount == 4
            } ?: return emptyList()

            HelixReadAction.compute {
                val path = resolveGatewayPath(gateway, virtualFile)
                val rootEntry = gateway.javaClass
                    .getMethod(
                        "createTransientRootEntryForPath",
                        String::class.java,
                        Boolean::class.javaPrimitiveType,
                    )
                    .invoke(gateway, path, false) ?: return@compute emptyList()

                @Suppress("UNCHECKED_CAST")
                val revisions = collectMethod.invoke(
                    null,
                    facade,
                    rootEntry,
                    path,
                    project.locationHash,
                ) as? List<Any> ?: return@compute emptyList()

                extractEntriesFromRevisions(revisions, gateway, currentText)
            }
        } catch (e: ProcessCanceledException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LOG.warn("Failed to collect LocalHistory revisions for ${virtualFile.path}", t)
            emptyList()
        }
    }

    private fun flushUnsavedDocuments(gateway: Any, facade: Any) {
        try {
            val method = gateway.javaClass.getMethod("registerUnsavedDocuments", facade.javaClass)
            method.invoke(gateway, facade)
        } catch (e: ProcessCanceledException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LOG.debug("Unable to flush unsaved documents into LocalHistory", t)
        }
    }

    private fun resolveGatewayPath(gateway: Any, virtualFile: VirtualFile): String = try {
        val method = gateway.javaClass.getMethod("getPathOrUrl", VirtualFile::class.java)
        (method.invoke(gateway, virtualFile) as? String)?.takeIf { it.isNotEmpty() } ?: virtualFile.path
    } catch (_: Throwable) {
        virtualFile.path
    }

    private fun extractEntriesFromRevisions(
        revisions: List<Any>,
        gateway: Any,
        currentText: String,
    ): List<HelixRevisionEntry> {
        val result = mutableListOf<HelixRevisionEntry>()
        var lastSeenContent = currentText

        for (rev in revisions) {
            if (result.size >= MAX_REVISIONS) break
            val item = extractRevisionEntry(rev, gateway, lastSeenContent, result.size + 1)
            if (item != null) {
                lastSeenContent = item.content ?: lastSeenContent
                result.add(item)
            }
        }
        return result
    }

    private fun extractRevisionEntry(
        rev: Any,
        gateway: Any,
        lastSeenContent: String,
        nextIndex: Int,
    ): HelixRevisionEntry? {
        val revClass = rev.javaClass
        val timestamp = (revClass.getMethod("getTimestamp").invoke(rev) as? Long) ?: 0L
        val label = (revClass.getMethod("getLabel").invoke(rev) as? String)?.takeIf { it.isNotBlank() }
            ?: (revClass.getMethod("getChangeSetName").invoke(rev) as? String)?.takeIf { it.isNotBlank() }
            ?: "Local Change"
        val entry = revClass.getMethod("findEntry").invoke(rev) ?: return null
        val contentObj = entry.javaClass.getMethod("getContent").invoke(entry) ?: return null
        val isAvailable = (contentObj.javaClass.getMethod("isAvailable").invoke(contentObj) as? Boolean) ?: false
        if (!isAvailable) return null

        val getStringMethod = contentObj.javaClass.methods.firstOrNull {
            it.name == "getString" && it.parameterCount == 2
        } ?: return null
        val text = getStringMethod.invoke(contentObj, entry, gateway) as? String ?: return null
        if (text == lastSeenContent) return null

        return HelixRevisionEntry(
            index = nextIndex,
            timestampMs = timestamp,
            source = RevisionSource.LOCAL_HISTORY,
            label = label,
            content = text,
            isCurrent = false,
        )
    }
}
