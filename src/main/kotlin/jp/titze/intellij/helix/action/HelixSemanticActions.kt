// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.codeInsight.TargetElementUtil
import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.IndexNotReadyException
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiFileSystemItem
import com.intellij.psi.PsiNameIdentifierOwner
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.search.LocalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import jp.titze.intellij.helix.HelixBundle
import jp.titze.intellij.helix.command.HelixDirectoryManager
import java.util.concurrent.atomic.AtomicReference

enum class SemanticOccurrenceScope {
    FILE,
    FUNCTION,
    CLASS,
}

object HelixSemanticActions {

    private const val TARGET_SEARCH_FLAGS =
        TargetElementUtil.ELEMENT_NAME_ACCEPTED or TargetElementUtil.REFERENCED_ELEMENT_ACCEPTED

    private val FUNCTION_KEYWORDS = listOf("Method", "Function", "Constructor")
    private val EXCLUDED_FUNCTION_KEYWORDS = listOf(
        "Literal",
        "Lambda",
        "Body",
        "Call",
        "Expr",
        "Reference",
        "List",
        "Parameter",
        "Type",
        "Argument",
        "Block",
        "Statement",
    )

    private val CLASS_KEYWORDS = listOf(
        "Class",
        "Interface",
        "Struct",
        "Trait",
        "Enum",
        "Record",
        "Object",
        "TypeAlias",
    )
    private val EXCLUDED_CLASS_KEYWORDS = listOf(
        "Literal",
        "Destruct",
        "Component",
        "Body",
        "Initializer",
        "List",
        "Header",
        "Access",
        "Expr",
        "Reference",
        "TypeElement",
        "Parameter",
        "Constant",
        "Entry",
        "Argument",
        "Statement",
        "Block",
    )

    private data class CaretProbe(
        val anchorOffset: Int,
        val selectionRange: TextRange?,
        val candidateOffsets: List<Int>,
    )

    private data class ResolvedTarget(
        val element: PsiElement,
        val probeOffset: Int,
        val primaryName: String,
        val identifierText: String?,
    )

    private sealed interface SemanticSearchResult {
        data class Success(val symbolName: String, val ranges: List<TextRange>) : SemanticSearchResult

        data object Indexing : SemanticSearchResult
        data object NoTarget : SemanticSearchResult
        data object NoEnclosingFunction : SemanticSearchResult
        data object NoEnclosingClass : SemanticSearchResult
        data object NoOccurrences : SemanticSearchResult
        data object Cancelled : SemanticSearchResult
    }

    fun selectSemanticOccurrences(editor: Editor, arg: String): Boolean {
        val scope = parseScopeArg(arg)
        if (scope == null) {
            notifyStatus(editor, HelixBundle.message("status.semantic.usage"), showHint = true)
            return false
        }
        return selectSemanticOccurrences(editor, scope)
    }

    fun selectSemanticOccurrences(
        editor: Editor,
        scope: SemanticOccurrenceScope = SemanticOccurrenceScope.FILE,
    ): Boolean {
        if (editor.isDisposed) return false
        val doc = editor.document
        if (doc.textLength == 0) return false
        val project = editor.project ?: return false
        if (project.isDisposed) return false

        if (DumbService.isDumb(project)) {
            notifyStatus(editor, HelixBundle.message("status.semantic.indexing"), showHint = true)
            return false
        }

        val app = ApplicationManager.getApplication()
        if (app == null || app.isDispatchThread) {
            PsiDocumentManager.getInstance(project).commitDocument(doc)
        }

        val probe = buildCaretProbe(editor, doc)
        val result = runSemanticSearch(project, editor, doc, probe, scope)
        return applySearchResult(editor, probe, result)
    }

    private fun parseScopeArg(arg: String): SemanticOccurrenceScope? = when (arg.trim().lowercase()) {
        "", "file", "buffer" -> SemanticOccurrenceScope.FILE
        "function", "fn", "func", "method" -> SemanticOccurrenceScope.FUNCTION
        "class", "type", "struct", "interface" -> SemanticOccurrenceScope.CLASS
        else -> null
    }

    private fun buildCaretProbe(editor: Editor, doc: Document): CaretProbe {
        val primary = editor.caretModel.primaryCaret
        val text = doc.charsSequence
        val maxOffset = doc.textLength
        val hasSelection = primary.hasSelection()
        if (!hasSelection) {
            val offset = primary.offset.coerceIn(0, maxOffset)
            return CaretProbe(
                anchorOffset = offset,
                selectionRange = null,
                candidateOffsets = listOf(offset),
            )
        }

        val selStart = primary.selectionStart.coerceIn(0, maxOffset)
        val selEnd = primary.selectionEnd.coerceIn(selStart, maxOffset)
        val lastInside = (selEnd - 1).coerceAtLeast(selStart)
        val clampedCaret = primary.offset.coerceIn(selStart, lastInside)
        val firstNonWs = (selStart until selEnd).firstOrNull { !text[it].isWhitespace() }
        val lastNonWs = (selEnd - 1 downTo selStart).firstOrNull { !text[it].isWhitespace() }

        val candidates = buildList {
            if (clampedCaret < text.length && !text[clampedCaret].isWhitespace()) {
                add(clampedCaret)
            }
            if (firstNonWs != null) add(firstNonWs)
            if (lastNonWs != null) add(lastNonWs)
            add(clampedCaret)
        }.distinct()

        return CaretProbe(
            anchorOffset = firstNonWs ?: clampedCaret,
            selectionRange = TextRange(selStart, selEnd),
            candidateOffsets = candidates,
        )
    }

    private fun runSemanticSearch(
        project: Project,
        editor: Editor,
        doc: Document,
        probe: CaretProbe,
        scope: SemanticOccurrenceScope,
    ): SemanticSearchResult {
        val executeInReadAction = {
            try {
                HelixReadAction.compute {
                    collectSemanticOccurrences(project, editor, doc, probe, scope)
                }
            } catch (_: IndexNotReadyException) {
                SemanticSearchResult.Indexing
            }
        }

        val app = ApplicationManager.getApplication()
        val canUseModalProgress = app != null &&
            !app.isUnitTestMode &&
            !app.isHeadlessEnvironment &&
            !app.isReadAccessAllowed &&
            app.isDispatchThread

        if (!canUseModalProgress) {
            return executeInReadAction()
        }

        val resultRef = AtomicReference<SemanticSearchResult>(SemanticSearchResult.Cancelled)
        val completed = ProgressManager.getInstance().runProcessWithProgressSynchronously(
            { resultRef.set(executeInReadAction()) },
            HelixBundle.message("progress.semantic.title"),
            true,
            project,
        )
        return if (completed) resultRef.get() else SemanticSearchResult.Cancelled
    }

    private fun collectSemanticOccurrences(
        project: Project,
        editor: Editor,
        doc: Document,
        probe: CaretProbe,
        scope: SemanticOccurrenceScope,
    ): SemanticSearchResult {
        if (DumbService.isDumb(project)) {
            return SemanticSearchResult.Indexing
        }
        val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(doc)
            ?: return SemanticSearchResult.NoTarget
        val target = resolveTarget(editor, probe) ?: return SemanticSearchResult.NoTarget

        val scopeElement = resolveScopeElement(psiFile, doc, target.probeOffset, scope)
            ?: return missingScopeResult(scope)

        val scopeRange = scopeElement.textRange
        val textLength = doc.textLength
        val text = doc.charsSequence
        val rawRanges = mutableListOf<TextRange>()

        collectDeclarationRange(target, psiFile, scopeRange, text, textLength)?.let {
            rawRanges.add(it)
        }

        val references = ReferencesSearch.search(target.element, LocalSearchScope(scopeElement)).findAll()
        for (ref in references) {
            extractReferenceRange(ref, psiFile, scopeRange, text, textLength, target)?.let {
                rawRanges.add(it)
            }
        }

        val normalized = normalizeRanges(rawRanges)
        if (normalized.isEmpty()) {
            return SemanticSearchResult.NoOccurrences
        }
        return SemanticSearchResult.Success(target.primaryName, normalized)
    }

    private fun resolveTarget(editor: Editor, probe: CaretProbe): ResolvedTarget? {
        val util = TargetElementUtil.getInstance()
        return probe.candidateOffsets.firstNotNullOfOrNull { offset ->
            val target = util.findTargetElement(editor, TARGET_SEARCH_FLAGS, offset)
            if (target != null && target.isValid && target !is PsiFileSystemItem) {
                resolveSymbolNames(target)?.let { names ->
                    ResolvedTarget(
                        element = target,
                        probeOffset = offset,
                        primaryName = names.first,
                        identifierText = names.second,
                    )
                }
            } else {
                null
            }
        }
    }

    private fun resolveSymbolNames(target: PsiElement): Pair<String, String?>? {
        val identifierText = (target as? PsiNameIdentifierOwner)?.nameIdentifier?.text
            ?.takeIf { it.isNotEmpty() }
        val named = (target as? PsiNamedElement)?.name?.takeIf { it.isNotEmpty() }
        val primaryName = named ?: identifierText ?: return null
        return primaryName to identifierText
    }

    private fun resolveScopeElement(
        psiFile: PsiFile,
        doc: Document,
        offset: Int,
        scope: SemanticOccurrenceScope,
    ): PsiElement? {
        if (scope == SemanticOccurrenceScope.FILE) return psiFile
        val maxIdx = (doc.textLength - 1).coerceAtLeast(0)
        val lookupOffset = offset.coerceIn(0, maxIdx)
        var current: PsiElement? = psiFile.findElementAt(lookupOffset)
        while (current != null && current !is PsiFile) {
            val matches = when (scope) {
                SemanticOccurrenceScope.FUNCTION -> isFunctionElement(current)
                SemanticOccurrenceScope.CLASS -> isClassOrTypeElement(current)
                SemanticOccurrenceScope.FILE -> true
            }
            if (matches) return current
            current = current.parent
        }
        return null
    }

    private fun missingScopeResult(scope: SemanticOccurrenceScope): SemanticSearchResult = when (scope) {
        SemanticOccurrenceScope.FUNCTION -> SemanticSearchResult.NoEnclosingFunction
        SemanticOccurrenceScope.CLASS -> SemanticSearchResult.NoEnclosingClass
        SemanticOccurrenceScope.FILE -> SemanticSearchResult.NoOccurrences
    }

    private fun collectDeclarationRange(
        target: ResolvedTarget,
        psiFile: PsiFile,
        scopeRange: TextRange,
        text: CharSequence,
        textLength: Int,
    ): TextRange? {
        val owner = target.element as? PsiNameIdentifierOwner ?: return null
        val nameIdentifier = owner.nameIdentifier ?: return null
        if (!nameIdentifier.isValid || nameIdentifier.containingFile != psiFile) return null
        val range = nameIdentifier.textRange
        if (!isRangeValidInScope(range, scopeRange, textLength)) return null
        return if (matchesTargetName(text, range, target)) range else null
    }

    private fun extractReferenceRange(
        ref: com.intellij.psi.PsiReference,
        psiFile: PsiFile,
        scopeRange: TextRange,
        text: CharSequence,
        textLength: Int,
        target: ResolvedTarget,
    ): TextRange? {
        val refElement = ref.element
        if (!refElement.isValid || refElement.containingFile != psiFile) return null
        val range = ref.absoluteRange
        if (!isRangeValidInScope(range, scopeRange, textLength)) return null
        return if (matchesTargetName(text, range, target)) range else null
    }

    private fun isRangeValidInScope(range: TextRange, scopeRange: TextRange, textLength: Int): Boolean {
        if (range.isEmpty) return false
        if (range.startOffset < scopeRange.startOffset) return false
        return range.endOffset <= scopeRange.endOffset && range.endOffset <= textLength
    }

    private fun matchesTargetName(text: CharSequence, range: TextRange, target: ResolvedTarget): Boolean {
        val slice = text.subSequence(range.startOffset, range.endOffset).toString()
        if (slice == target.primaryName) return true
        val idText = target.identifierText
        if (idText != null && slice == idText) return true
        return slice.removeSurrounding("`") == target.primaryName
    }

    private fun normalizeRanges(rawRanges: List<TextRange>): List<TextRange> {
        if (rawRanges.isEmpty()) return emptyList()
        val sorted = rawRanges
            .distinctBy { it.startOffset to it.endOffset }
            .sortedWith(compareBy({ it.startOffset }, { it.endOffset }))
        val result = mutableListOf<TextRange>()
        var lastEnd = -1
        for (range in sorted) {
            if (range.startOffset >= lastEnd) {
                result.add(range)
                lastEnd = range.endOffset
            }
        }
        return result
    }

    private fun applySearchResult(editor: Editor, probe: CaretProbe, result: SemanticSearchResult): Boolean =
        when (result) {
            is SemanticSearchResult.Success -> {
                applyOccurrences(editor, probe, result)
                true
            }

            SemanticSearchResult.Indexing -> {
                notifyStatus(editor, HelixBundle.message("status.semantic.indexing"), showHint = true)
                false
            }

            SemanticSearchResult.NoTarget -> {
                notifyStatus(editor, HelixBundle.message("status.semantic.noTarget"), showHint = true)
                false
            }

            SemanticSearchResult.NoEnclosingFunction -> {
                notifyStatus(editor, HelixBundle.message("status.semantic.noEnclosingFunction"), showHint = true)
                false
            }

            SemanticSearchResult.NoEnclosingClass -> {
                notifyStatus(editor, HelixBundle.message("status.semantic.noEnclosingClass"), showHint = true)
                false
            }

            SemanticSearchResult.NoOccurrences -> {
                notifyStatus(editor, HelixBundle.message("status.semantic.noOccurrences"), showHint = true)
                false
            }

            SemanticSearchResult.Cancelled -> false
        }

    private fun applyOccurrences(editor: Editor, probe: CaretProbe, result: SemanticSearchResult.Success) {
        val ranges = result.ranges
        val primaryIndex = resolvePrimaryIndex(ranges, probe)
        val snapshots = ranges.mapIndexed { index, range ->
            HelixCaretSnapshot(
                offset = range.endOffset,
                selectionStart = range.startOffset,
                selectionEnd = range.endOffset,
                isForward = true,
                isPrimary = index == primaryIndex,
            )
        }
        HelixCaretUtils.restoreCarets(editor, snapshots, scrollToCaret = true)

        val message = if (ranges.size == 1) {
            HelixBundle.message("status.semantic.selectedOne", result.symbolName)
        } else {
            HelixBundle.message("status.semantic.selectedCount", ranges.size, result.symbolName)
        }
        notifyStatus(editor, message, showHint = false)
    }

    private fun resolvePrimaryIndex(ranges: List<TextRange>, probe: CaretProbe): Int {
        val byOffset = ranges.indexOfFirst { probe.anchorOffset in it.startOffset..it.endOffset }
        if (byOffset >= 0) return byOffset
        val selection = probe.selectionRange
        if (selection != null) {
            val byIntersection = ranges.indexOfFirst { it.intersects(selection) }
            if (byIntersection >= 0) return byIntersection
        }
        return 0
    }

    private fun isFunctionElement(elem: PsiElement): Boolean {
        val name = elem.javaClass.simpleName
        val isCandidate = FUNCTION_KEYWORDS.any { name.contains(it, ignoreCase = true) }
        return isCandidate && EXCLUDED_FUNCTION_KEYWORDS.none { name.contains(it, ignoreCase = true) }
    }

    private fun isClassOrTypeElement(elem: PsiElement): Boolean {
        val name = elem.javaClass.simpleName
        val isCandidate = CLASS_KEYWORDS.any { name.contains(it, ignoreCase = true) }
        return isCandidate && EXCLUDED_CLASS_KEYWORDS.none { name.contains(it, ignoreCase = true) }
    }

    private fun notifyStatus(editor: Editor, message: String, showHint: Boolean) {
        if (editor.isDisposed) return
        HelixDirectoryManager.setStatus(editor, message)
        if (!showHint) return
        val app = ApplicationManager.getApplication() ?: return
        if (!app.isUnitTestMode && !app.isHeadlessEnvironment && editor.contentComponent.isShowing) {
            HintManager.getInstance().showInformationHint(editor, message)
        }
    }
}
