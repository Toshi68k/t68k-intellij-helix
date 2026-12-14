// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.vcs

import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorCustomElementRenderer
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.util.concurrency.AppExecutorUtil
import jp.titze.intellij.helix.config.HelixConfigLoader
import jp.titze.intellij.helix.register.HelixRegisterEntry
import jp.titze.intellij.helix.register.HelixRegisterManager
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.ui.HelixTheme
import java.awt.Graphics
import java.awt.Rectangle
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class GitBlameInfo(val commitHash: String, val author: String, val authorTimeSeconds: Long, val summary: String) {
    val isUncommitted: Boolean
        get() = commitHash.all { it == '0' } || author == "Not Committed Yet"
}

object HelixGitBlameService {

    private const val DEBOUNCE_MS = 180L
    private const val MAX_SUMMARY_CHARS = 50
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3600L
    private const val SECONDS_PER_DAY = 86_400L
    private const val SECONDS_PER_MONTH = 2_592_000L
    private const val SECONDS_PER_YEAR = 31_536_000L
    private val LOG = Logger.getInstance(HelixGitBlameService::class.java)

    private data class CommitMeta(val author: String, val authorTimeSeconds: Long, val summary: String)

    private data class CachedFileBlame(val modificationStamp: Long, val lines: Map<Int, GitBlameInfo>)

    private class EditorBlameHolder(val disposable: Disposable) {
        val generation = AtomicLong(0L)

        @Volatile
        var pendingTask: ScheduledFuture<*>? = null

        @Volatile
        var activeInlay: Inlay<*>? = null

        @Volatile
        var lastLine: Int = -1
    }

    private val attachedEditors = ConcurrentHashMap<Editor, EditorBlameHolder>()
    private val fileCache = ConcurrentHashMap<String, CachedFileBlame>()

    @Volatile
    internal var blameRunner: ((File, String) -> Map<Int, GitBlameInfo>)? = null

    fun attach(editor: Editor) {
        if (editor.isDisposed || attachedEditors.containsKey(editor)) return

        val caretListener = object : CaretListener {
            override fun caretPositionChanged(event: CaretEvent) {
                val newLine = event.newPosition.line
                val holder = attachedEditors[editor] ?: return
                if (newLine != holder.lastLine) {
                    holder.lastLine = newLine
                    scheduleUpdate(editor)
                }
            }
        }

        val documentListener = object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                val file = FileDocumentManager.getInstance().getFile(editor.document)
                if (file != null) {
                    fileCache.remove(file.path)
                }
                scheduleUpdate(editor)
            }
        }

        val disposable = Disposer.newDisposable("HelixGitBlameService")
        val parentDisposable: Disposable? = (editor as? Disposable)
            ?: editor.project
            ?: ApplicationManager.getApplication()
        if (parentDisposable != null) {
            Disposer.tryRegister(parentDisposable, disposable)
        }

        val holder = EditorBlameHolder(disposable)
        attachedEditors[editor] = holder
        editor.caretModel.addCaretListener(caretListener, disposable)
        editor.document.addDocumentListener(documentListener, disposable)

        if (isEnabled(editor)) {
            scheduleUpdate(editor)
        }
    }

    fun detach(editor: Editor) {
        val holder = attachedEditors.remove(editor) ?: return
        holder.pendingTask?.cancel(false)
        Disposer.dispose(holder.disposable)
        if (!editor.isDisposed) {
            disposeInlay(holder)
        }
    }

    fun refreshAllEditors() {
        val factory = EditorFactory.getInstance() ?: return
        for (editor in factory.allEditors) {
            if (editor.isDisposed) continue
            if (isEnabled(editor)) {
                if (!attachedEditors.containsKey(editor)) {
                    attach(editor)
                } else {
                    scheduleUpdate(editor)
                }
            } else {
                attachedEditors[editor]?.let { holder ->
                    holder.pendingTask?.cancel(false)
                    disposeInlay(holder)
                }
            }
        }
    }

    fun clearCache() {
        fileCache.clear()
    }

    fun yankBlameCommit(editor: Editor): Boolean {
        val caretLine = editor.caretModel.primaryCaret.logicalPosition.line
        val file = FileDocumentManager.getInstance().getFile(editor.document)
        val gitRoot = file?.let { HelixVcsHunkService.findGitRoot(it) }
        val info = if (file != null && gitRoot != null) {
            val stamp = editor.document.modificationStamp
            val cached = fileCache[file.path]
            val map = if (cached != null && cached.modificationStamp == stamp) {
                cached.lines
            } else {
                loadBlameForFile(gitRoot, file.path, editor.project).also {
                    fileCache[file.path] = CachedFileBlame(stamp, it)
                }
            }
            map[caretLine]
        } else {
            null
        }

        if (info == null || info.isUncommitted) {
            if (ApplicationManager.getApplication()?.isUnitTestMode != true && !editor.isDisposed) {
                HintManager.getInstance().showInformationHint(editor, "No committed blame for current line")
            }
            return true
        }

        val shortSha = info.commitHash.take(8)
        val text = if (info.summary.isNotEmpty()) "$shortSha ${info.summary}" else shortSha
        HelixRegisterManager.set('"', HelixRegisterEntry(text = text))
        if (ApplicationManager.getApplication()?.isUnitTestMode != true && !editor.isDisposed) {
            HintManager.getInstance().showInformationHint(editor, "Yanked $shortSha")
        }
        return true
    }

    internal fun isEnabled(editor: Editor): Boolean = HelixEffectiveSettings.getGitBlameLine(editor.project)

    internal fun parsePorcelainBlame(output: String): Map<Int, GitBlameInfo> {
        val result = HashMap<Int, GitBlameInfo>()
        val metaCache = HashMap<String, CommitMeta>()

        var currentHash = ""
        var currentFinalLine = -1
        var author = ""
        var authorTime = 0L
        var summary = ""

        for (rawLine in output.lineSequence()) {
            when {
                rawLine.startsWith('\t') -> {
                    if (currentHash.isNotEmpty() && currentFinalLine > 0) {
                        val existing = metaCache[currentHash]
                        val resolvedAuthor = author.ifEmpty { existing?.author.orEmpty() }
                        val resolvedTime = if (authorTime > 0L) authorTime else (existing?.authorTimeSeconds ?: 0L)
                        val resolvedSummary = summary.ifEmpty { existing?.summary.orEmpty() }
                        metaCache[currentHash] = CommitMeta(resolvedAuthor, resolvedTime, resolvedSummary)
                        result[currentFinalLine - 1] = GitBlameInfo(
                            commitHash = currentHash,
                            author = resolvedAuthor,
                            authorTimeSeconds = resolvedTime,
                            summary = resolvedSummary,
                        )
                    }
                    currentHash = ""
                    currentFinalLine = -1
                    author = ""
                    authorTime = 0L
                    summary = ""
                }

                currentHash.isEmpty() -> {
                    val parts = rawLine.split(' ')
                    if (parts.size >= 3 && parts[0].length >= 40) {
                        currentHash = parts[0]
                        currentFinalLine = parts[2].toIntOrNull() ?: -1
                    }
                }

                rawLine.startsWith("author ") -> author = rawLine.removePrefix("author ").trim()

                rawLine.startsWith("author-time ") -> {
                    authorTime = rawLine.removePrefix("author-time ").trim().toLongOrNull() ?: 0L
                }

                rawLine.startsWith("summary ") -> summary = rawLine.removePrefix("summary ").trim()
            }
        }
        return result
    }

    internal fun formatRelativeTime(
        epochSeconds: Long,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
    ): String {
        if (epochSeconds <= 0L) return "unknown"
        val diff = (nowSeconds - epochSeconds).coerceAtLeast(0L)
        return when {
            diff < SECONDS_PER_MINUTE -> "just now"
            diff < SECONDS_PER_HOUR -> "${diff / SECONDS_PER_MINUTE}m ago"
            diff < SECONDS_PER_DAY -> "${diff / SECONDS_PER_HOUR}h ago"
            diff < SECONDS_PER_MONTH -> "${diff / SECONDS_PER_DAY}d ago"
            diff < SECONDS_PER_YEAR -> "${diff / SECONDS_PER_MONTH}mo ago"
            else -> "${diff / SECONDS_PER_YEAR}y ago"
        }
    }

    internal fun formatBlameText(info: GitBlameInfo, nowSeconds: Long = System.currentTimeMillis() / 1000L): String {
        if (info.isUncommitted) return "   You • Uncommitted changes"
        val relTime = formatRelativeTime(info.authorTimeSeconds, nowSeconds)
        val trimmedSummary = if (info.summary.length > MAX_SUMMARY_CHARS) {
            info.summary.take(MAX_SUMMARY_CHARS - 1) + "…"
        } else {
            info.summary
        }
        return if (trimmedSummary.isNotEmpty()) {
            "   ${info.author} • $relTime • $trimmedSummary"
        } else {
            "   ${info.author} • $relTime"
        }
    }

    internal fun renderInlayForLine(editor: Editor, line: Int, info: GitBlameInfo?) {
        val holder = attachedEditors[editor] ?: return
        disposeInlay(holder)
        if (editor.isDisposed || info == null) return
        val doc = editor.document
        if (line !in 0 until doc.lineCount) return
        val lineEndOffset = doc.getLineEndOffset(line)
        val text = formatBlameText(info)
        holder.activeInlay = editor.inlayModel.addAfterLineEndElement(
            lineEndOffset,
            false,
            BlameInlayRenderer(text),
        )
    }

    private fun scheduleUpdate(editor: Editor) {
        val holder = attachedEditors[editor] ?: return
        if (editor.isDisposed || !isEnabled(editor)) {
            disposeInlay(holder)
            return
        }
        val gen = holder.generation.incrementAndGet()
        holder.pendingTask?.cancel(false)

        val executor = AppExecutorUtil.getAppScheduledExecutorService()
        holder.pendingTask = executor.schedule(
            { resolveAndApplyBlame(editor, holder, gen) },
            DEBOUNCE_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    private fun resolveAndApplyBlame(editor: Editor, holder: EditorBlameHolder, gen: Long) {
        if (editor.isDisposed || holder.generation.get() != gen) return
        val project = editor.project
        if (project != null && !HelixConfigLoader.isProjectTrusted(project)) return
        val file = FileDocumentManager.getInstance().getFile(editor.document) ?: return
        val gitRoot = HelixVcsHunkService.findGitRoot(file) ?: return
        val stamp = editor.document.modificationStamp

        val cached = fileCache[file.path]
        val lineMap = if (cached != null && cached.modificationStamp == stamp) {
            cached.lines
        } else {
            val loaded = loadBlameForFile(gitRoot, file.path, project)
            fileCache[file.path] = CachedFileBlame(stamp, loaded)
            loaded
        }

        ApplicationManager.getApplication()?.invokeLater {
            if (editor.isDisposed || holder.generation.get() != gen || !isEnabled(editor)) return@invokeLater
            val caretLine = editor.caretModel.primaryCaret.logicalPosition.line
            val isModifiedLine = HelixVcsHunkService.findHunkAtCaret(editor) != null
            val info = if (isModifiedLine) {
                GitBlameInfo("0".repeat(40), "Not Committed Yet", 0L, "")
            } else {
                lineMap[caretLine]
            }
            renderInlayForLine(editor, caretLine, info)
        }
    }

    private fun loadBlameForFile(gitRoot: File, filePath: String, project: Project? = null): Map<Int, GitBlameInfo> {
        blameRunner?.let { return it(gitRoot, filePath) }
        val res = HelixVcsHunkService.runGit(
            gitRoot,
            listOf("git", "blame", "--porcelain", "--", filePath),
            project = project,
            readOnly = true,
        )
        if (res.exitCode != 0 || res.stdout.isBlank()) {
            LOG.warn("git blame failed (exit=${res.exitCode}) for '$filePath' in '$gitRoot': ${res.stderr.take(200)}")
            return emptyMap()
        }
        return parsePorcelainBlame(res.stdout)
    }

    private fun disposeInlay(holder: EditorBlameHolder) {
        holder.activeInlay?.let { inlay ->
            if (inlay.isValid) {
                inlay.dispose()
            }
        }
        holder.activeInlay = null
    }

    private class BlameInlayRenderer(private val text: String) : EditorCustomElementRenderer {
        override fun calcWidthInPixels(inlay: Inlay<*>): Int {
            val editor = inlay.editor
            val font = editor.colorsScheme.getFont(EditorFontType.ITALIC)
            val metrics = editor.contentComponent.getFontMetrics(font)
            return metrics.stringWidth(text)
        }

        override fun paint(inlay: Inlay<*>, g: Graphics, targetRegion: Rectangle, textAttributes: TextAttributes) {
            val editor = inlay.editor
            val font = editor.colorsScheme.getFont(EditorFontType.ITALIC)
            val commentColor = editor.colorsScheme
                .getAttributes(DefaultLanguageHighlighterColors.LINE_COMMENT)
                ?.foregroundColor ?: HelixTheme.ITEM_DESC_COLOR
            g.font = font
            g.color = commentColor
            val metrics = g.getFontMetrics(font)
            val y = targetRegion.y + editor.ascent
            if (y > 0) {
                g.drawString(text, targetRegion.x, y)
            } else {
                g.drawString(text, targetRegion.x, targetRegion.y + metrics.ascent)
            }
        }
    }
}
