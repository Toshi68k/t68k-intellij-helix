// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.search

import com.intellij.find.FindManager
import com.intellij.find.FindModel
import com.intellij.find.findInProject.FindInProjectManager
import com.intellij.find.impl.FindInProjectUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.util.ProgressIndicatorBase
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.usageView.UsageInfo
import com.intellij.usages.FindUsagesProcessPresentation
import com.intellij.usages.UsageViewPresentation
import com.intellij.util.Processor
import jp.titze.intellij.helix.action.HelixReadAction
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

enum class SearchCaseMode(val chipLabel: String, val tooltip: String) {
    SMART("Aa*", "Case: Smart (sensitive when query has uppercase)"),
    SENSITIVE("Aa", "Case: Sensitive"),
    INSENSITIVE("aa", "Case: Insensitive"),
    ;

    fun next(): SearchCaseMode = when (this) {
        SMART -> SENSITIVE
        SENSITIVE -> INSENSITIVE
        INSENSITIVE -> SMART
    }
}

data class GlobalSearchOptions(
    val query: String,
    val fileGlob: String = "",
    val isRegex: Boolean = false,
    val wholeWord: Boolean = false,
    val caseMode: SearchCaseMode = SearchCaseMode.SMART,
) {
    fun resolveCaseSensitive(): Boolean = when (caseMode) {
        SearchCaseMode.SENSITIVE -> true
        SearchCaseMode.INSENSITIVE -> false
        SearchCaseMode.SMART -> query.any { it.isUpperCase() }
    }
}

data class GlobalSearchMatch(
    val file: VirtualFile,
    val fileName: String,
    val relativePath: String,
    val lineNumber: Int,
    val column: Int,
    val matchStartInLine: Int,
    val matchEndInLine: Int,
    val lineText: String,
)

data class GlobalSearchContextSnippet(val lines: List<String>, val startLine: Int, val matchLineIndex: Int)

data class GlobalSearchBatch(
    val generation: Long,
    val matches: List<GlobalSearchMatch>,
    val isTruncated: Boolean,
    val isDone: Boolean,
    val errorMessage: String? = null,
)

data class ParsedFileFilter(val fileMasks: String?, val pathPrefixes: List<String>)

object HelixProjectSearchService {

    const val MAX_RESULTS: Int = 500
    const val DEFAULT_CONTEXT_RADIUS: Int = 25
    private const val FLUSH_BATCH_SIZE: Int = 25

    var lastOptions: GlobalSearchOptions = GlobalSearchOptions(query = "")

    var searchRunner: ((Project, GlobalSearchOptions, Long, (GlobalSearchBatch) -> Unit) -> Unit)? = null
    var findWindowOpener: ((Project, GlobalSearchOptions) -> Unit)? = null

    private val generationCounter = AtomicLong(0L)
    private val activeIndicator = AtomicReference<ProgressIndicatorBase?>(null)

    fun nextGeneration(): Long = generationCounter.incrementAndGet()

    fun cancelActiveSearch() {
        activeIndicator.getAndSet(null)?.cancel()
    }

    fun startSearch(project: Project, options: GlobalSearchOptions, onBatch: (GlobalSearchBatch) -> Unit): Long {
        cancelActiveSearch()
        val generation = nextGeneration()
        lastOptions = options

        if (options.query.isEmpty() || project.isDisposed) {
            onBatch(GlobalSearchBatch(generation, emptyList(), isTruncated = false, isDone = true))
            return generation
        }

        if (options.isRegex) {
            val regexError = validateRegex(options.query)
            if (regexError != null) {
                onBatch(
                    GlobalSearchBatch(
                        generation = generation,
                        matches = emptyList(),
                        isTruncated = false,
                        isDone = true,
                        errorMessage = regexError,
                    ),
                )
                return generation
            }
        }

        val runner = searchRunner
        if (runner != null) {
            runner(project, options, generation, onBatch)
            return generation
        }

        val indicator = ProgressIndicatorBase()
        activeIndicator.set(indicator)
        val findModel = buildFindModel(project, options)
        val parsedFilter = parseFileFilter(options.fileGlob)

        ApplicationManager.getApplication().executeOnPooledThread {
            runBackgroundSearch(project, findModel, parsedFilter, generation, indicator, onBatch)
        }
        return generation
    }

    fun openInFindToolWindow(project: Project, options: GlobalSearchOptions) {
        if (project.isDisposed || options.query.isEmpty()) return
        lastOptions = options
        val opener = findWindowOpener
        if (opener != null) {
            opener(project, options)
            return
        }
        val findModel = buildFindModel(project, options)
        FindManager.getInstance(project).findInProjectModel.copyFrom(findModel)
        FindInProjectManager.getInstance(project).startFindInProject(findModel)
    }

    fun buildFindModel(project: Project, options: GlobalSearchOptions): FindModel {
        val model = FindModel()
        model.stringToFind = options.query
        model.isCaseSensitive = options.resolveCaseSensitive()
        model.isWholeWordsOnly = options.wholeWord
        model.isRegularExpressions = options.isRegex
        model.isProjectScope = true
        model.isFromCursor = false
        model.isForward = true
        val parsed = parseFileFilter(options.fileGlob)
        if (!parsed.fileMasks.isNullOrBlank()) {
            model.fileFilter = parsed.fileMasks
        }
        val basePath = project.basePath
        if (parsed.pathPrefixes.size == 1 && !basePath.isNullOrBlank()) {
            val single = parsed.pathPrefixes.first().trimEnd('/')
            val dir = File(basePath, single)
            if (dir.isDirectory) {
                model.isProjectScope = false
                model.directoryName = dir.absolutePath
                model.isWithSubdirectories = true
            }
        }
        return model
    }

    fun parseFileFilter(raw: String): ParsedFileFilter {
        val tokens = raw.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ParsedFileFilter(fileMasks = null, pathPrefixes = emptyList())

        val masks = mutableListOf<String>()
        val paths = mutableListOf<String>()
        for (token in tokens) {
            if (isPathToken(token)) {
                paths.add(token.replace('\\', '/').trimStart('/'))
            } else {
                masks.add(token)
            }
        }
        val fileMasks = masks.takeIf { it.isNotEmpty() }?.joinToString(",")
        return ParsedFileFilter(fileMasks = fileMasks, pathPrefixes = paths)
    }

    private fun isPathToken(token: String): Boolean {
        val clean = token.removePrefix("!")
        return clean.contains('/') || clean.contains('\\')
    }

    fun matchesPathFilter(relativePath: String, pathPrefixes: List<String>): Boolean {
        if (pathPrefixes.isEmpty()) return true
        val normalized = relativePath.replace('\\', '/')
        val includes = pathPrefixes.filter { !it.startsWith('!') }
        val excludes = pathPrefixes.filter { it.startsWith('!') }.map { it.removePrefix("!") }

        val excluded = excludes.any { normalized.contains(it, ignoreCase = true) }
        if (excluded) return false
        if (includes.isEmpty()) return true
        return includes.any { normalized.contains(it, ignoreCase = true) }
    }

    fun loadContextSnippet(
        file: VirtualFile,
        lineNumber: Int,
        contextRadius: Int = DEFAULT_CONTEXT_RADIUS,
    ): GlobalSearchContextSnippet {
        if (!file.isValid) {
            return GlobalSearchContextSnippet(emptyList(), startLine = 1, matchLineIndex = 0)
        }
        return HelixReadAction.compute {
            val doc = FileDocumentManager.getInstance().getDocument(file)
                ?: return@compute GlobalSearchContextSnippet(emptyList(), startLine = 1, matchLineIndex = 0)
            val totalLines = doc.lineCount
            if (totalLines == 0) {
                return@compute GlobalSearchContextSnippet(emptyList(), startLine = 1, matchLineIndex = 0)
            }
            val zeroBasedTarget = (lineNumber - 1).coerceIn(0, totalLines - 1)
            val start = (zeroBasedTarget - contextRadius).coerceAtLeast(0)
            val end = (zeroBasedTarget + contextRadius).coerceAtMost(totalLines - 1)
            val lines = ArrayList<String>(end - start + 1)
            for (idx in start..end) {
                val ls = doc.getLineStartOffset(idx)
                val le = doc.getLineEndOffset(idx)
                lines.add(doc.charsSequence.subSequence(ls, le).toString())
            }
            GlobalSearchContextSnippet(
                lines = lines,
                startLine = start + 1,
                matchLineIndex = zeroBasedTarget - start,
            )
        }
    }

    private fun validateRegex(query: String): String? = try {
        Pattern.compile(query)
        null
    } catch (ex: PatternSyntaxException) {
        ex.description ?: "Invalid regular expression"
    }

    @Suppress("IncorrectCancellationExceptionHandling")
    private fun runBackgroundSearch(
        project: Project,
        findModel: FindModel,
        parsedFilter: ParsedFileFilter,
        generation: Long,
        indicator: ProgressIndicatorBase,
        onBatch: (GlobalSearchBatch) -> Unit,
    ) {
        val collected = ArrayList<GlobalSearchMatch>(FLUSH_BATCH_SIZE)
        val totalFound = AtomicInteger(0)
        var truncated = false
        val basePath = project.basePath?.trimEnd('/', File.separatorChar)

        val presentation = FindUsagesProcessPresentation(UsageViewPresentation())
        val processor = Processor<UsageInfo> { usageInfo ->
            if (indicator.isCanceled || generationCounter.get() != generation || project.isDisposed) {
                return@Processor false
            }
            val match = convertUsageInfo(usageInfo, basePath, parsedFilter) ?: return@Processor true
            val count = totalFound.incrementAndGet()
            if (count > MAX_RESULTS) {
                truncated = true
                return@Processor false
            }
            collected.add(match)
            if (collected.size >= FLUSH_BATCH_SIZE) {
                val snapshot = collected.toList()
                collected.clear()
                onBatch(GlobalSearchBatch(generation, snapshot, isTruncated = false, isDone = false))
            }
            true
        }

        try {
            ProgressManager.getInstance().runProcess(
                {
                    FindInProjectUtil.findUsages(findModel, project, processor, presentation)
                },
                indicator,
            )
        } catch (_: ProcessCanceledException) {
            // Canceled cleanly by a newer keystroke or popup dismissal.
        } finally {
            activeIndicator.compareAndSet(indicator, null)
            if (generationCounter.get() == generation) {
                val remaining = collected.toList()
                collected.clear()
                onBatch(
                    GlobalSearchBatch(
                        generation = generation,
                        matches = remaining,
                        isTruncated = truncated,
                        isDone = true,
                    ),
                )
            }
        }
    }

    private fun convertUsageInfo(
        usageInfo: UsageInfo,
        basePath: String?,
        parsedFilter: ParsedFileFilter,
    ): GlobalSearchMatch? = HelixReadAction.compute {
        val vf = usageInfo.virtualFile ?: return@compute null
        if (!vf.isValid) return@compute null
        val relativePath = resolveRelativePath(basePath, vf)
        if (!matchesPathFilter(relativePath, parsedFilter.pathPrefixes)) return@compute null

        val range = usageInfo.rangeInElement
        val elementStart = usageInfo.element?.textRange?.startOffset ?: 0
        val startOffset = (range?.startOffset ?: 0) + elementStart
        val endOffset = (range?.endOffset ?: (range?.startOffset ?: 0)) + elementStart
        val doc = FileDocumentManager.getInstance().getDocument(vf) ?: return@compute null
        if (doc.lineCount == 0) return@compute null

        val safeStart = startOffset.coerceIn(0, doc.textLength)
        val safeEnd = endOffset.coerceIn(safeStart, doc.textLength)
        val lineIdx = doc.getLineNumber(safeStart)
        val lineStart = doc.getLineStartOffset(lineIdx)
        val lineEnd = doc.getLineEndOffset(lineIdx)
        val lineText = doc.charsSequence.subSequence(lineStart, lineEnd).toString()
        val matchStartInLine = (safeStart - lineStart).coerceIn(0, lineText.length)
        val matchEndInLine = (safeEnd - lineStart).coerceIn(matchStartInLine, lineText.length)

        GlobalSearchMatch(
            file = vf,
            fileName = vf.name,
            relativePath = relativePath,
            lineNumber = lineIdx + 1,
            column = matchStartInLine + 1,
            matchStartInLine = matchStartInLine,
            matchEndInLine = matchEndInLine,
            lineText = lineText,
        )
    }

    private fun resolveRelativePath(basePath: String?, file: VirtualFile): String {
        val filePath = file.path
        if (!basePath.isNullOrBlank()) {
            val prefix = "$basePath/"
            if (filePath.startsWith(prefix)) {
                return filePath.removePrefix(prefix)
            }
        }
        val parentName = file.parent?.name
        return if (!parentName.isNullOrBlank()) "$parentName/${file.name}" else file.name
    }

    fun resetForTesting() {
        cancelActiveSearch()
        lastOptions = GlobalSearchOptions(query = "")
        searchRunner = null
        findWindowOpener = null
    }
}
