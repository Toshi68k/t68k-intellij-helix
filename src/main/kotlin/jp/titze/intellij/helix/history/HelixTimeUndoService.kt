// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.history

import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.FileDocumentManager
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import java.util.Collections
import java.util.WeakHashMap

sealed interface TimeUndoTarget {
    data class Steps(val count: Int) : TimeUndoTarget
    data class Duration(val millis: Long) : TimeUndoTarget
}

object HelixTimeUndoService {

    private const val MILLIS_PER_SECOND = 1000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3600L
    private const val SECONDS_PER_DAY = 86400L
    private const val NANOS_PER_MILLI = 1_000_000L

    private val DURATION_TOKEN_REGEX = Regex("""(\d+)\s*([smhd])""", RegexOption.IGNORE_CASE)
    private val lastRestoredTimestampByDoc: MutableMap<Document, Long> =
        Collections.synchronizedMap(WeakHashMap())

    fun parseTarget(arg: String): TimeUndoTarget? {
        val trimmed = arg.trim()
        if (trimmed.isEmpty()) return null

        val plainSteps = trimmed.toIntOrNull()
        if (plainSteps != null) {
            return if (plainSteps > 0) TimeUndoTarget.Steps(plainSteps) else null
        }

        val matches = DURATION_TOKEN_REGEX.findAll(trimmed).toList()
        if (matches.isEmpty()) return null
        val consumedLength = matches.sumOf { it.value.length }
        val nonWhitespaceLength = trimmed.count { !it.isWhitespace() }
        val matchedNonWhitespace = matches.sumOf { match -> match.value.count { !it.isWhitespace() } }
        if (consumedLength == 0 || matchedNonWhitespace != nonWhitespaceLength) return null

        var totalMillis = 0L
        for (match in matches) {
            val amount = match.groupValues[1].toLongOrNull() ?: return null
            if (amount <= 0L) return null
            val unitMultiplier = when (match.groupValues[2].lowercase()) {
                "s" -> MILLIS_PER_SECOND
                "m" -> SECONDS_PER_MINUTE * MILLIS_PER_SECOND
                "h" -> SECONDS_PER_HOUR * MILLIS_PER_SECOND
                "d" -> SECONDS_PER_DAY * MILLIS_PER_SECOND
                else -> return null
            }
            totalMillis += amount * unitMultiplier
        }
        return if (totalMillis > 0L) TimeUndoTarget.Duration(totalMillis) else null
    }

    fun executeEarlier(editor: Editor, arg: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return true
        val target = parseTarget(arg)
        if (target == null) {
            HelixUndoTimelineService.showHint(editor, "Invalid :earlier argument: $arg (use e.g. 5m, 30s, 2h, 3)")
            return false
        }

        return when (target) {
            is TimeUndoTarget.Steps -> {
                repeat(target.count) { HelixActionDelegate.executeAction($$"$Undo", editor) }
                true
            }

            is TimeUndoTarget.Duration -> applyEarlierDuration(editor, target.millis, nowMs)
        }
    }

    fun executeLater(editor: Editor, arg: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return true
        val target = parseTarget(arg)
        if (target == null) {
            HelixUndoTimelineService.showHint(editor, "Invalid :later argument: $arg (use e.g. 5m, 30s, 2h, 3)")
            return false
        }

        return when (target) {
            is TimeUndoTarget.Steps -> {
                repeat(target.count) { HelixActionDelegate.executeAction($$"$Redo", editor) }
                true
            }

            is TimeUndoTarget.Duration -> applyLaterDuration(editor, target.millis, nowMs)
        }
    }

    internal fun clearTrackedTimestamps() {
        lastRestoredTimestampByDoc.clear()
    }

    private fun applyEarlierDuration(editor: Editor, durationMs: Long, nowMs: Long): Boolean {
        val anchorMs = lastRestoredTimestampByDoc[editor.document] ?: nowMs
        val targetTimeMs = (anchorMs - durationMs).coerceAtLeast(0L)

        val revisions = HelixUndoTimelineService.collectRevisions(editor)
            .filter { !it.isCurrent && it.content != null && it.timestampMs > 0L }

        val match = revisions.firstOrNull { it.timestampMs <= targetTimeMs }
            ?: revisions.lastOrNull()

        if (match != null) {
            val restored = HelixUndoTimelineService.restoreRevision(editor, match)
            if (restored) {
                lastRestoredTimestampByDoc[editor.document] = match.timestampMs
            }
            return restored
        }

        return stepUndoManagerByDuration(editor, durationMs)
    }

    private fun applyLaterDuration(editor: Editor, durationMs: Long, nowMs: Long): Boolean {
        val anchorMs = lastRestoredTimestampByDoc[editor.document]
        if (anchorMs != null) {
            val targetTimeMs = (anchorMs + durationMs).coerceAtMost(nowMs)
            val revisions = HelixUndoTimelineService.collectRevisions(editor)
                .filter { !it.isCurrent && it.content != null && it.timestampMs > anchorMs }
                .sortedBy { it.timestampMs }

            val match = revisions.lastOrNull { it.timestampMs <= targetTimeMs }
                ?: revisions.firstOrNull()

            if (match != null) {
                val restored = HelixUndoTimelineService.restoreRevision(editor, match)
                if (restored) {
                    lastRestoredTimestampByDoc[editor.document] = match.timestampMs
                }
                return restored
            }
        }

        return stepRedoManagerByDuration(editor, durationMs)
    }

    private fun stepUndoManagerByDuration(editor: Editor, durationMs: Long): Boolean {
        val project = editor.project ?: return false
        val vFile = FileDocumentManager.getInstance().getFile(editor.document)
        val fileEditor = HelixUndoTimelineService.findSelectedFileEditor(project, vFile, editor) ?: return false
        val undoManager = UndoManager.getInstance(project)
        if (!undoManager.isUndoAvailable(fileEditor)) {
            HelixUndoTimelineService.showHint(editor, "No earlier revision found")
            return false
        }

        val targetNanoCutoff = System.nanoTime() - (durationMs * NANOS_PER_MILLI)
        var stepsDone = 0
        var keepGoing = true
        while (keepGoing && undoManager.isUndoAvailable(fileEditor) &&
            !shouldStopUndoStep(undoManager, fileEditor, stepsDone)
        ) {
            val nextNano = HelixUndoTimelineService.getNextUndoNanoTimeCompat(undoManager, fileEditor)
            undoManager.undo(fileEditor)
            if (vFile != null && !vFile.isValid) {
                if (undoManager.isRedoAvailable(fileEditor)) {
                    undoManager.redo(fileEditor)
                }
                keepGoing = false
            } else {
                stepsDone++
                if (nextNano <= 0L || nextNano <= targetNanoCutoff) {
                    keepGoing = false
                }
            }
        }
        HelixUndoTimelineService.showHint(editor, "Undid $stepsDone step(s)")
        return stepsDone > 0
    }

    private fun shouldStopUndoStep(
        undoManager: UndoManager,
        fileEditor: com.intellij.openapi.fileEditor.FileEditor,
        stepsDone: Int,
    ): Boolean {
        val undoDesc = undoManager.getUndoActionNameAndDescription(fileEditor)
        val combinedDesc = "${undoDesc.first} ${undoDesc.second}"
        if (combinedDesc.contains("Creat", ignoreCase = true)) return true
        if (combinedDesc.contains("Undefined", ignoreCase = true)) return true
        return stepsDone > 0 && undoDesc.first == "Undo" && undoDesc.second.isBlank()
    }

    private fun stepRedoManagerByDuration(editor: Editor, durationMs: Long): Boolean {
        val project = editor.project ?: return false
        val vFile = FileDocumentManager.getInstance().getFile(editor.document)
        val fileEditor = HelixUndoTimelineService.findSelectedFileEditor(project, vFile, editor) ?: return false
        val undoManager = UndoManager.getInstance(project)
        if (!undoManager.isRedoAvailable(fileEditor)) {
            HelixUndoTimelineService.showHint(editor, "No later revision found")
            return false
        }

        var targetNanoLimit = 0L
        var stepsDone = 0
        while (undoManager.isRedoAvailable(fileEditor)) {
            val nextNano = HelixUndoTimelineService.getNextRedoNanoTimeCompat(undoManager, fileEditor)
            if (targetNanoLimit == 0L && nextNano > 0L) {
                targetNanoLimit = nextNano + (durationMs * NANOS_PER_MILLI)
            }
            if (stepsDone > 0 && targetNanoLimit > 0L && nextNano > targetNanoLimit) break
            undoManager.redo(fileEditor)
            stepsDone++
        }
        HelixUndoTimelineService.showHint(editor, "Redid $stepsDone step(s)")
        return stepsDone > 0
    }
}
