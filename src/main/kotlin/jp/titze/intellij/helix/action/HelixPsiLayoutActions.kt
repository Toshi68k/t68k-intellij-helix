// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.action

import com.intellij.application.options.CodeStyle
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.CaretState
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import jp.titze.intellij.helix.editor.HelixEditorEligibility

/**
 * Language-agnostic PSI structural layout actions:
 * - Split / Join delimited containers (`gS` / `gJ`, treesj-style)
 * - Swap adjacent AST siblings (`Alt+Shift+p` / `Alt+Shift+n`, sibling-swap-style)
 */
object HelixPsiLayoutActions {

    private val OPEN_TO_CLOSE = mapOf("(" to ")", "[" to "]", "{" to "}")
    private val NO_SPACE_AFTER = setOf("(", "[")
    private val NO_SPACE_BEFORE = setOf(")", "]", ",", ";")
    private val LINE_COMMENT_PREFIXES = listOf("//", "#", "--")

    private data class TokenAnchor(val tokenIndex: Int, val deltaInToken: Int)

    private data class ContainerTarget(val range: TextRange, val caretAnchors: List<Pair<Int, TokenAnchor>>)

    private data class SwapPlan(
        val caretIndex: Int,
        val firstRange: TextRange,
        val secondRange: TextRange,
        val movingFirst: Boolean,
        val caretDelta: Int,
        val hadSelection: Boolean,
    )

    fun splitNode(editor: Editor): Boolean = transformContainers(editor, split = true)

    fun joinNode(editor: Editor): Boolean = transformContainers(editor, split = false)

    fun toggleSplitJoinNode(editor: Editor): Boolean {
        val project = editor.project ?: return false
        val doc = editor.document
        if (doc.textLength == 0) return false
        PsiDocumentManager.getInstance(project).commitDocument(doc)

        val isSingleLine = HelixReadAction.compute {
            val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(doc) ?: return@compute null
            val primary = editor.caretModel.primaryCaret
            val container = findEnclosingDelimitedContainer(psiFile, doc.textLength, primary) ?: return@compute null
            val range = container.textRange
            doc.getLineNumber(range.startOffset) == doc.getLineNumber(range.endOffset)
        } ?: return false

        return if (isSingleLine) splitNode(editor) else joinNode(editor)
    }

    fun swapPrevSibling(editor: Editor): Boolean = swapSibling(editor, forward = false)

    fun swapNextSibling(editor: Editor): Boolean = swapSibling(editor, forward = true)

    private fun transformContainers(editor: Editor, split: Boolean): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project ?: return false
        val doc = editor.document
        if (doc.textLength == 0) return false

        PsiDocumentManager.getInstance(project).commitDocument(doc)

        val targets = HelixReadAction.compute {
            val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(doc) ?: return@compute emptyList()
            collectContainerTargets(psiFile, doc, editor.caretModel.allCarets, split)
        }
        if (targets.isEmpty()) return false

        val updatedOffsets = mutableMapOf<Int, Int>()
        var mutated = false

        WriteCommandAction.runWriteCommandAction(project) {
            val psiDocManager = PsiDocumentManager.getInstance(project)
            for (target in targets.sortedByDescending { it.range.startOffset }) {
                if (transformSingleContainer(project, doc, psiDocManager, target, split, updatedOffsets)) {
                    mutated = true
                }
            }
        }

        if (!mutated) return false
        applyUpdatedCarets(editor, updatedOffsets)
        return true
    }

    private fun transformSingleContainer(
        project: Project,
        doc: Document,
        psiDocManager: PsiDocumentManager,
        target: ContainerTarget,
        split: Boolean,
        updatedOffsets: MutableMap<Int, Int>,
    ): Boolean {
        psiDocManager.commitDocument(doc)
        val psiFile = psiDocManager.getPsiFile(doc) ?: return false
        val container = findContainerAtRange(psiFile, target.range) ?: return false
        if (!split && containsUnsafeComment(container)) return false

        val baseIndent = lineIndentation(doc, target.range.startOffset)
        val indentUnit = " ".repeat(CodeStyle.getIndentOptions(psiFile).INDENT_SIZE.coerceAtLeast(1))
        val replacement = if (split) {
            buildSplitText(container, baseIndent, indentUnit)
        } else {
            buildJoinedText(container)
        }

        doc.replaceString(target.range.startOffset, target.range.endOffset, replacement)
        val newEnd = target.range.startOffset + replacement.length
        psiDocManager.commitDocument(doc)

        if (split) {
            reformatSafely(project, psiFile, target.range.startOffset, newEnd)
            psiDocManager.commitDocument(doc)
        }

        val reformattedContainer = findContainerAtStart(psiFile, target.range.startOffset)
        val tokens = reformattedContainer?.let { collectLeafTokens(it) }.orEmpty()
        for ((caretIdx, anchor) in target.caretAnchors) {
            updatedOffsets[caretIdx] = resolveAnchorOffset(tokens, anchor, target.range.startOffset)
        }
        return true
    }

    private fun collectContainerTargets(
        psiFile: PsiFile,
        doc: Document,
        carets: List<Caret>,
        split: Boolean,
    ): List<ContainerTarget> {
        val grouped = linkedMapOf<TextRange, MutableList<Pair<Int, TokenAnchor>>>()
        carets.forEachIndexed { idx, caret ->
            val container = findEnclosingDelimitedContainer(psiFile, doc.textLength, caret) ?: return@forEachIndexed
            val range = container.textRange
            val isSingleLine = doc.getLineNumber(range.startOffset) == doc.getLineNumber(range.endOffset)
            if (split != isSingleLine) return@forEachIndexed

            val tokens = collectLeafTokens(container)
            val anchor = captureTokenAnchor(tokens, caret.offset)
            grouped.getOrPut(range) { mutableListOf() }.add(idx to anchor)
        }
        return grouped.map { (range, anchors) -> ContainerTarget(range, anchors) }
    }

    private fun findEnclosingDelimitedContainer(psiFile: PsiFile, textLength: Int, caret: Caret): PsiElement? {
        var current: PsiElement? = if (caret.hasSelection()) {
            HelixAstActions.findTargetElement(psiFile, textLength, caret)
        } else {
            val offset = caret.offset.coerceIn(0, (textLength - 1).coerceAtLeast(0))
            psiFile.findElementAt(offset)
        }
        while (current != null && current !is PsiFile) {
            if (isDelimitedContainer(current)) return current
            current = current.parent
        }
        return null
    }

    private fun isDelimitedContainer(element: PsiElement): Boolean {
        val nonWs = nonWhitespaceChildren(element)
        if (nonWs.size < 3) return false
        val openText = nonWs.first().text
        val expectedClose = OPEN_TO_CLOSE[openText] ?: return false
        return nonWs.last().text == expectedClose
    }

    private fun findContainerAtRange(psiFile: PsiFile, range: TextRange): PsiElement? {
        val exact = PsiTreeUtil.findElementOfClassAtRange(
            psiFile,
            range.startOffset,
            range.endOffset,
            PsiElement::class.java,
        )
        if (exact != null && isDelimitedContainer(exact)) return exact
        return findContainerAtStart(psiFile, range.startOffset)
    }

    private fun findContainerAtStart(psiFile: PsiFile, startOffset: Int): PsiElement? {
        var elem = psiFile.findElementAt(startOffset.coerceIn(0, (psiFile.textLength - 1).coerceAtLeast(0)))
        while (elem != null && elem !is PsiFile) {
            if (elem.textRange.startOffset == startOffset && isDelimitedContainer(elem)) return elem
            elem = elem.parent
        }
        return null
    }

    private fun containsUnsafeComment(container: PsiElement): Boolean =
        PsiTreeUtil.collectElementsOfType(container, PsiComment::class.java).any { comment ->
            val trimmed = comment.text.trim()
            LINE_COMMENT_PREFIXES.any { trimmed.startsWith(it) } || trimmed.contains('\n')
        }

    private fun buildSplitText(container: PsiElement, baseIndent: String, indentUnit: String): String {
        val children = nonWhitespaceChildren(container)
        val open = children.first()
        val close = children.last()
        val innerIndent = "$baseIndent$indentUnit"
        val sb = StringBuilder()
        sb.append(open.text).append('\n').append(innerIndent)

        val interior = children.subList(1, children.size - 1)
        for (i in interior.indices) {
            val child = interior[i]
            val text = child.text
            sb.append(text)
            val next = interior.getOrNull(i + 1)
            if (text == "," || text == ";") {
                if (next != null) {
                    sb.append('\n').append(innerIndent)
                }
            } else if (next != null && next.text != "," && next.text != ";") {
                if (hasOriginalWhitespace(child, next)) {
                    sb.append(' ')
                }
            }
        }

        sb.append('\n').append(baseIndent).append(close.text)
        return sb.toString()
    }

    private fun buildJoinedText(container: PsiElement): String {
        val children = nonWhitespaceChildren(container)
        val open = children.first()
        val close = children.last()
        val interior = children.subList(1, children.size - 1).toMutableList()
        if (interior.isNotEmpty() && interior.last().text == ",") {
            interior.removeAt(interior.lastIndex)
        }

        val sb = StringBuilder()
        sb.append(open.text)
        if (open.text == "{" && interior.isNotEmpty()) {
            sb.append(' ')
        }

        for (i in interior.indices) {
            val child = interior[i]
            val text = child.text
            sb.append(text)
            val next = interior.getOrNull(i + 1) ?: continue
            val nextText = next.text
            when {
                text == "," || text == ";" -> sb.append(' ')
                text in NO_SPACE_AFTER || nextText in NO_SPACE_BEFORE -> Unit
                hasOriginalWhitespace(child, next) -> sb.append(' ')
            }
        }

        if (close.text == "}" && interior.isNotEmpty()) {
            sb.append(' ')
        }
        sb.append(close.text)
        return sb.toString()
    }

    private fun hasOriginalWhitespace(left: PsiElement, right: PsiElement): Boolean =
        right.textRange.startOffset > left.textRange.endOffset

    private fun nonWhitespaceChildren(element: PsiElement): List<PsiElement> {
        val result = mutableListOf<PsiElement>()
        var child = element.firstChild
        while (child != null) {
            if (child !is PsiWhiteSpace && child.textLength > 0) {
                result.add(child)
            }
            child = child.nextSibling
        }
        return result
    }

    private fun lineIndentation(doc: Document, offset: Int): String {
        val line = doc.getLineNumber(offset.coerceIn(0, doc.textLength))
        val lineStart = doc.getLineStartOffset(line)
        val chars = doc.charsSequence
        var end = lineStart
        while (end < chars.length && (chars[end] == ' ' || chars[end] == '\t')) {
            end++
        }
        return chars.subSequence(lineStart, end).toString()
    }

    private fun reformatSafely(project: Project, psiFile: PsiFile, start: Int, end: Int) {
        try {
            CodeStyleManager.getInstance(project).reformatRange(psiFile, start, end)
        } catch (_: Throwable) {
            // Keep manual indentation when language formatter is unavailable
        }
    }

    private fun collectLeafTokens(root: PsiElement): List<PsiElement> = PsiTreeUtil.collectElements(root) { elem ->
        elem.firstChild == null && elem !is PsiWhiteSpace && elem.textLength > 0
    }.sortedBy { it.textRange.startOffset }

    private fun captureTokenAnchor(tokens: List<PsiElement>, caretOffset: Int): TokenAnchor {
        if (tokens.isEmpty()) return TokenAnchor(0, 0)
        for (i in tokens.indices) {
            val range = tokens[i].textRange
            if (caretOffset <= range.endOffset) {
                val delta = (caretOffset - range.startOffset).coerceAtLeast(0)
                return TokenAnchor(i, delta)
            }
        }
        val lastIdx = tokens.lastIndex
        return TokenAnchor(lastIdx, tokens[lastIdx].textLength)
    }

    private fun resolveAnchorOffset(tokens: List<PsiElement>, anchor: TokenAnchor, fallbackOffset: Int): Int {
        if (tokens.isEmpty()) return fallbackOffset
        val idx = anchor.tokenIndex.coerceIn(0, tokens.lastIndex)
        val range = tokens[idx].textRange
        return (range.startOffset + anchor.deltaInToken).coerceIn(range.startOffset, range.endOffset)
    }

    private fun applyUpdatedCarets(editor: Editor, updatedOffsets: Map<Int, Int>) {
        if (updatedOffsets.isEmpty()) return
        val maxLen = editor.document.textLength
        val caretStates = editor.caretModel.allCarets.mapIndexed { idx, caret ->
            val offset = (updatedOffsets[idx] ?: caret.offset).coerceIn(0, maxLen)
            val pos = editor.offsetToLogicalPosition(offset)
            CaretState(pos, pos, pos)
        }
        editor.caretModel.setCaretsAndSelections(caretStates)
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun swapSibling(editor: Editor, forward: Boolean): Boolean {
        if (!HelixEditorEligibility.ensureWritable(editor)) return false
        val project = editor.project ?: return false
        val doc = editor.document
        if (doc.textLength == 0) return false

        PsiDocumentManager.getInstance(project).commitDocument(doc)

        val plans = HelixReadAction.compute {
            val psiFile = PsiDocumentManager.getInstance(project).getPsiFile(doc) ?: return@compute emptyList()
            buildSwapPlans(psiFile, doc, editor.caretModel.allCarets, forward)
        }
        if (plans.isEmpty()) return false

        val caretStates = mutableMapOf<Int, Pair<Int, Int?>>()
        WriteCommandAction.runWriteCommandAction(project) {
            for (plan in plans.sortedByDescending { it.firstRange.startOffset }) {
                val firstText = doc.charsSequence.subSequence(
                    plan.firstRange.startOffset,
                    plan.firstRange.endOffset,
                ).toString()
                val between = doc.charsSequence.subSequence(
                    plan.firstRange.endOffset,
                    plan.secondRange.startOffset,
                ).toString()
                val secondText = doc.charsSequence.subSequence(
                    plan.secondRange.startOffset,
                    plan.secondRange.endOffset,
                ).toString()

                val replacement = secondText + between + firstText
                doc.replaceString(plan.firstRange.startOffset, plan.secondRange.endOffset, replacement)

                val newCurrentStart = if (plan.movingFirst) {
                    plan.firstRange.startOffset + secondText.length + between.length
                } else {
                    plan.firstRange.startOffset
                }
                val currentLen = if (plan.movingFirst) firstText.length else secondText.length
                val newOffset = (newCurrentStart + plan.caretDelta).coerceIn(
                    newCurrentStart,
                    newCurrentStart + currentLen,
                )
                val selectionEnd = if (plan.hadSelection) newCurrentStart + currentLen else null
                caretStates[plan.caretIndex] = newOffset to selectionEnd
            }
        }

        val maxLen = doc.textLength
        val updatedCarets = editor.caretModel.allCarets.mapIndexed { idx, caret ->
            val state = caretStates[idx]
            if (state != null) {
                val newOffset = state.first.coerceIn(0, maxLen)
                val selEnd = state.second?.coerceIn(0, maxLen)
                if (selEnd != null) {
                    val selStart = (newOffset - (caret.offset - caret.selectionStart).coerceAtLeast(0))
                        .coerceIn(0, selEnd)
                    CaretState(
                        editor.offsetToLogicalPosition(selEnd),
                        editor.offsetToLogicalPosition(selStart),
                        editor.offsetToLogicalPosition(selEnd),
                    )
                } else {
                    val pos = editor.offsetToLogicalPosition(newOffset)
                    CaretState(pos, pos, pos)
                }
            } else {
                CaretState(
                    editor.offsetToLogicalPosition(caret.offset),
                    editor.offsetToLogicalPosition(caret.selectionStart),
                    editor.offsetToLogicalPosition(caret.selectionEnd),
                )
            }
        }
        editor.caretModel.setCaretsAndSelections(updatedCarets)
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        return true
    }

    private fun buildSwapPlans(
        psiFile: PsiFile,
        doc: Document,
        carets: List<Caret>,
        forward: Boolean,
    ): List<SwapPlan> {
        val seenSpans = mutableSetOf<TextRange>()
        val plans = mutableListOf<SwapPlan>()
        carets.forEachIndexed { idx, caret ->
            val pair = findSwappableSiblingPair(psiFile, doc, caret, forward) ?: return@forEachIndexed
            val (current, neighbor) = pair
            val movingFirst = current.textRange.startOffset < neighbor.textRange.startOffset
            val first = if (movingFirst) current else neighbor
            val second = if (movingFirst) neighbor else current
            val fullSpan = TextRange(first.textRange.startOffset, second.textRange.endOffset)
            if (seenSpans.any { it.intersects(fullSpan) }) return@forEachIndexed
            seenSpans.add(fullSpan)

            val delta = (caret.offset - current.textRange.startOffset).coerceIn(0, current.textLength)
            plans.add(
                SwapPlan(
                    caretIndex = idx,
                    firstRange = first.textRange,
                    secondRange = second.textRange,
                    movingFirst = movingFirst,
                    caretDelta = delta,
                    hadSelection = caret.hasSelection(),
                ),
            )
        }
        return plans
    }

    private fun findSwappableSiblingPair(
        psiFile: PsiFile,
        doc: Document,
        caret: Caret,
        forward: Boolean,
    ): Pair<PsiElement, PsiElement>? {
        val textLength = doc.textLength
        var node: PsiElement? = if (caret.hasSelection()) {
            HelixAstActions.findTargetElement(psiFile, textLength, caret)
        } else {
            val offset = caret.offset.coerceIn(0, (textLength - 1).coerceAtLeast(0))
            val leaf = psiFile.findElementAt(offset)
            if (leaf is PsiWhiteSpace) leaf.prevSibling ?: leaf.nextSibling else leaf
        }

        while (node != null && node !is PsiFile) {
            if (!HelixAstActions.isTriviaOrDelimiter(node)) {
                val neighbor = findDirectSignificantSibling(node, forward)
                if (neighbor != null && isSwappablePair(doc, node, neighbor)) {
                    return node to neighbor
                }
            }
            node = node.parent
        }
        return null
    }

    private fun findDirectSignificantSibling(element: PsiElement, forward: Boolean): PsiElement? {
        var sibling = if (forward) element.nextSibling else element.prevSibling
        while (sibling != null && HelixAstActions.isTriviaOrDelimiter(sibling)) {
            sibling = if (forward) sibling.nextSibling else sibling.prevSibling
        }
        return sibling
    }

    private fun isSwappablePair(doc: Document, a: PsiElement, b: PsiElement): Boolean {
        val first = if (a.textRange.startOffset < b.textRange.startOffset) a else b
        val second = if (first === a) b else a
        val gapStart = first.textRange.endOffset
        val gapEnd = second.textRange.startOffset
        if (gapEnd < gapStart) return false

        val gap = doc.charsSequence.subSequence(gapStart, gapEnd).toString()
        val hasListSep = gap.any { it == ',' || it == ';' }
        val onlyTriviaAndSep = gap.all { it.isWhitespace() || it == ',' || it == ';' }
        if (!onlyTriviaAndSep) return false
        return hasListSep || gap.contains('\n')
    }
}
