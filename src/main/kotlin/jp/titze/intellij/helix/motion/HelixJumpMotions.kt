// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.ide.DataManager
import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DataKey
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorKind
import com.intellij.openapi.editor.ScrollType
import com.intellij.openapi.editor.actionSystem.EditorAction
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import jp.titze.intellij.helix.action.HelixActionDelegate
import jp.titze.intellij.helix.action.HelixReadAction
import jp.titze.intellij.helix.action.HelixSurroundActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.jumplist.HelixJumpListService
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

object HelixJumpMotions {

    /**
     * [p / ]p: Move to previous/next paragraph boundary (empty line)
     */
    fun moveParagraph(editor: Editor, forward: Boolean, count: Int = 1) {
        val doc = editor.document
        val textLen = doc.textLength
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            var curLine = doc.getLineNumber(caret.offset)
            val lineCount = doc.lineCount

            repeat(count.coerceAtLeast(1)) {
                if (forward) {
                    if (curLine < lineCount - 1) {
                        if (!isLineBlank(doc, curLine)) {
                            while (curLine < lineCount - 1 && !isLineBlank(doc, curLine)) {
                                curLine++
                            }
                        } else {
                            while (curLine < lineCount - 1 && isLineBlank(doc, curLine)) {
                                curLine++
                            }
                            while (curLine < lineCount - 1 && !isLineBlank(doc, curLine)) {
                                curLine++
                            }
                        }
                    }
                } else {
                    if (curLine > 0) {
                        if (!isLineBlank(doc, curLine)) {
                            while (curLine > 0 && !isLineBlank(doc, curLine)) {
                                curLine--
                            }
                        } else {
                            while (curLine > 0 && isLineBlank(doc, curLine)) {
                                curLine--
                            }
                            while (curLine > 0 && !isLineBlank(doc, curLine)) {
                                curLine--
                            }
                        }
                    }
                }
            }

            val targetOffset = doc.getLineStartOffset(curLine.coerceIn(0, lineCount - 1))
            HelixMotionUtils.applyMotion(caret, anchor, targetOffset, isSelect)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun isLineBlank(doc: Document, line: Int): Boolean {
        if (line < 0 || line >= doc.lineCount) return true
        val start = doc.getLineStartOffset(line)
        val end = doc.getLineEndOffset(line)
        val chars = doc.charsSequence
        for (i in start until end) {
            if (!chars[i].isWhitespace()) return false
        }
        return true
    }

    /**
     * [Space / ]Space: Add empty line above/below without entering insert mode
     */
    fun addNewline(editor: Editor, below: Boolean, count: Int = 1) {
        if (!HelixEditorEligibility.ensureWritable(editor)) return
        val project = editor.project
        val doc = editor.document
        val totalCount = count.coerceAtLeast(1)

        WriteCommandAction.runWriteCommandAction(project) {
            val carets = editor.caretModel.allCarets.sortedByDescending { it.offset }
            val addedText = "\n".repeat(totalCount)
            for (caret in carets) {
                val line = doc.getLineNumber(caret.offset)
                if (below) {
                    val lineEnd = doc.getLineEndOffset(line)
                    doc.insertString(lineEnd, "\n" + "\n".repeat(totalCount - 1))
                } else {
                    val lineStart = doc.getLineStartOffset(line)
                    doc.insertString(lineStart, addedText)
                }
            }
        }
    }

    /**
     * [c / ]c: Move to previous/next comment (selects comment block)
     */
    fun moveComment(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        var ranges = getMatchingRangesFromPsi(editor) { elem ->
            elem is PsiComment || elem.javaClass.simpleName.contains("Comment", ignoreCase = true)
        }

        if (ranges.isEmpty()) {
            ranges = findLineCommentRanges(editor.document)
        }

        return navigateToRange(editor, ranges, forward, count)
    }

    /**
     * [f / ]f: Move to previous/next function or method (selects function block)
     */
    fun moveFunction(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        val ranges = getMatchingRangesFromPsi(editor) { elem ->
            val name = elem.javaClass.simpleName
            val isFuncCandidate = name.contains("Method", ignoreCase = true) ||
                name.contains("Function", ignoreCase = true) ||
                name.contains("Constructor", ignoreCase = true)
            isFuncCandidate &&
                !name.contains("Literal", ignoreCase = true) &&
                !name.contains("Lambda", ignoreCase = true) &&
                !name.contains("Body", ignoreCase = true) &&
                !name.contains("Call", ignoreCase = true) &&
                !name.contains("Expr", ignoreCase = true) &&
                !name.contains("Reference", ignoreCase = true) &&
                !name.contains("List", ignoreCase = true) &&
                !name.contains("Parameter", ignoreCase = true) &&
                !name.contains("Type", ignoreCase = true) &&
                !name.contains("Argument", ignoreCase = true) &&
                !name.contains("Block", ignoreCase = true) &&
                !name.contains("Statement", ignoreCase = true)
        }

        val moved = navigateToRange(editor, ranges, forward, count)
        if (!moved) {
            val action = if (forward) "MethodDown" else "MethodUp"
            repeat(count.coerceAtLeast(1)) {
                HelixActionDelegate.executeAction(action, editor)
            }
            return true
        }
        return true
    }

    /**
     * [t / ]t: Move to previous/next class or type (selects class block)
     */
    fun moveType(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        var ranges = getMatchingRangesFromPsi(editor) { elem ->
            val name = elem.javaClass.simpleName
            val isTypeCandidate = (
                name.contains("Class", ignoreCase = true) ||
                    name.contains("Interface", ignoreCase = true) ||
                    name.contains("Struct", ignoreCase = true) ||
                    name.contains("Trait", ignoreCase = true) ||
                    name.contains("Enum", ignoreCase = true) ||
                    name.contains("Record", ignoreCase = true) ||
                    name.contains("Object", ignoreCase = true) ||
                    name.contains("TypeAlias", ignoreCase = true)
                )

            isTypeCandidate &&
                !name.contains("Literal", ignoreCase = true) &&
                !name.contains("Destruct", ignoreCase = true) &&
                !name.contains("Component", ignoreCase = true) &&
                !name.contains("Body", ignoreCase = true) &&
                !name.contains("Initializer", ignoreCase = true) &&
                !name.contains("List", ignoreCase = true) &&
                !name.contains("Header", ignoreCase = true) &&
                !name.contains("Access", ignoreCase = true) &&
                !name.contains("Expr", ignoreCase = true) &&
                !name.contains("Reference", ignoreCase = true) &&
                !name.contains("TypeElement", ignoreCase = true) &&
                !name.contains("Parameter", ignoreCase = true) &&
                !name.contains("Constant", ignoreCase = true) &&
                !name.contains("Entry", ignoreCase = true) &&
                !name.contains("Argument", ignoreCase = true) &&
                !name.contains("Statement", ignoreCase = true) &&
                !name.contains("Block", ignoreCase = true)
        }

        if (ranges.isEmpty()) {
            ranges = findClassRangesRegex(editor.document)
        }

        return navigateToRange(editor, ranges, forward, count)
    }

    private val ENTRY_CONTAINER_KEYWORDS = listOf("List", "Table", "Body", "Block", "File", "Doc", "Type")
    private val ENTRY_CANDIDATE_KEYWORDS = listOf(
        "Entry",
        "Pair",
        "KeyValue",
        "Property",
        "ValueArgument",
        "EnumConstant",
    )

    private fun isExcludedEntryContainer(name: String): Boolean =
        ENTRY_CONTAINER_KEYWORDS.any { name.contains(it, ignoreCase = true) }

    private fun isEntryCandidate(name: String): Boolean =
        ENTRY_CANDIDATE_KEYWORDS.any { name.contains(it, ignoreCase = true) }

    private fun isEntryPsiElement(elem: PsiElement): Boolean {
        val name = elem.javaClass.simpleName
        if (isExcludedEntryContainer(name)) return false
        return isEntryCandidate(name)
    }

    /**
     * [e / ]e: Move to previous/next entry (list, table, array, map entry)
     */
    fun moveEntry(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        var ranges = getMatchingRangesFromPsi(editor) { elem ->
            isEntryPsiElement(elem)
        }

        if (ranges.isEmpty()) {
            ranges = findEntryRangesRegex(editor.document)
        }

        return navigateToRange(editor, ranges, forward, count)
    }

    /**
     * [a / ]a: Move to previous/next parameter (selects parameter block)
     */
    fun moveParameter(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        val ranges = getMatchingRangesFromPsi(editor) { elem ->
            val name = elem.javaClass.simpleName
            name.contains("Parameter", ignoreCase = true) &&
                !name.contains("List", ignoreCase = true) &&
                !name.contains("Type", ignoreCase = true)
        }

        return navigateToRange(editor, ranges, forward, count)
    }

    /**
     * [T / ]T: Move to previous/next test method (selects test block)
     */
    fun moveTest(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        val ranges = getMatchingRangesFromPsi(editor) { elem ->
            val name = elem.javaClass.simpleName
            val isMethodOrFunc =
                (name.contains("Method", ignoreCase = true) || name.contains("Function", ignoreCase = true)) &&
                    !name.contains("Body", ignoreCase = true) &&
                    !name.contains("Call", ignoreCase = true) &&
                    !name.contains("Expr", ignoreCase = true) &&
                    !name.contains("List", ignoreCase = true)
            if (isMethodOrFunc) {
                val text = elem.text
                text.contains("@Test") ||
                    text.contains("fun test", ignoreCase = true) ||
                    text.contains("def test", ignoreCase = true) ||
                    text.contains("void test", ignoreCase = true)
            } else {
                false
            }
        }

        val moved = navigateToRange(editor, ranges, forward, count)
        if (!moved) {
            HelixActionDelegate.executeAction("GotoTest", editor)
        }
        return true
    }

    /**
     * [d / ]d / [D / ]D: Diagnostic error navigation
     */
    fun moveDiagnostic(editor: Editor, forward: Boolean, count: Int = 1, toEnd: Boolean = false): Boolean {
        if (toEnd) {
            if (forward) {
                editor.caretModel.primaryCaret.moveToOffset(editor.document.textLength)
                HelixActionDelegate.executeAction("GotoPreviousError", editor)
            } else {
                editor.caretModel.primaryCaret.moveToOffset(0)
                HelixActionDelegate.executeAction("GotoNextError", editor)
            }
        } else {
            val action = if (forward) "GotoNextError" else "GotoPreviousError"
            repeat(count.coerceAtLeast(1)) {
                HelixActionDelegate.executeAction(action, editor)
            }
        }
        return true
    }

    internal data class ChangeLineRange(val line1: Int, val line2: Int)

    @Volatile
    internal var changeRangesProvider: ((Editor) -> List<ChangeLineRange>?)? = null

    @Volatile
    internal var vcsClassLoaderProvider: (() -> List<ClassLoader?>)? = null

    /**
     * [g / ]g / [G / ]G: VCS change marker navigation (and diff-hunk navigation inside diff viewers)
     */
    fun moveChange(editor: Editor, forward: Boolean, count: Int = 1, toEnd: Boolean = false): Boolean {
        if (editor.editorKind == EditorKind.DIFF) {
            return moveChangeInDiff(editor, forward, count, toEnd)
        }
        val canUseTracker = HelixActionDelegate.actionExecutor == null || changeRangesProvider != null
        if (canUseTracker && moveChangeInEditorTracker(editor, forward, count, toEnd)) {
            return true
        }
        return moveChangeViaActions(editor, forward, count, toEnd)
    }

    private fun moveChangeInEditorTracker(editor: Editor, forward: Boolean, count: Int, toEnd: Boolean): Boolean {
        val ranges = resolveChangeRanges(editor) ?: return false
        val caretLine = editor.caretModel.primaryCaret.logicalPosition.line
        val target = findTargetChangeRange(ranges, caretLine, forward, count, toEnd) ?: return true
        jumpToChangeRangeStart(editor, target)
        return true
    }

    private fun resolveChangeRanges(editor: Editor): List<ChangeLineRange>? {
        changeRangesProvider?.let { return it(editor) }
        val project = editor.project ?: return null
        return readTrackerChangeRanges(project, editor)
    }

    internal fun readTrackerChangeRanges(project: Project, editor: Editor): List<ChangeLineRange>? = try {
        val managerClass = loadVcsClass("com.intellij.openapi.vcs.impl.LineStatusTrackerManager") ?: return null
        val manager = managerClass.getMethod("getInstance", Project::class.java).invoke(null, project)
            ?: return null
        val tracker = findAccessibleMethod(manager.javaClass, "getLineStatusTracker", Document::class.java)
            ?.invoke(manager, editor.document) ?: return null
        extractChangeRangesFromTracker(tracker, editor)
    } catch (_: Throwable) {
        null
    }

    internal fun loadVcsClass(className: String): Class<*>? {
        for (loader in resolveVcsClassLoaders()) {
            if (loader == null) continue
            try {
                return Class.forName(className, true, loader)
            } catch (_: Throwable) {
                // try next classloader
            }
        }
        return null
    }

    private const val ACTION_NEXT_CHANGE_MARKER = "VcsShowNextChangeMarker"
    private const val ACTION_PREV_CHANGE_MARKER = "VcsShowPrevChangeMarker"
    private const val ACTION_LAST_CHANGE_MARKER = "VcsShowLastChangeMarker"
    private const val ACTION_FIRST_CHANGE_MARKER = "VcsShowFirstChangeMarker"
    private const val ACTION_GIT_INIT = "Git.Init"
    private const val ACTION_GIT_STAGE = "Git.Commit.Stage"
    private const val GIT4IDEA_PLUGIN_ID = "Git4Idea"

    private fun resolveVcsClassLoaders(): List<ClassLoader?> {
        vcsClassLoaderProvider?.let { return it() }
        val actionManager = try {
            ActionManager.getInstance()
        } catch (_: Throwable) {
            null
        }
        return listOf(
            HelixJumpMotions::class.java.classLoader,
            resolveActionClassLoader(actionManager, ACTION_NEXT_CHANGE_MARKER),
            resolveActionClassLoader(actionManager, ACTION_PREV_CHANGE_MARKER),
            resolveActionClassLoader(actionManager, ACTION_GIT_INIT),
            resolveActionClassLoader(actionManager, ACTION_GIT_STAGE),
            resolveGitPluginClassLoader(),
            Thread.currentThread().contextClassLoader,
        ).distinct()
    }

    private fun resolveGitPluginClassLoader(): ClassLoader? = try {
        PluginManagerCore.getPlugin(PluginId.getId(GIT4IDEA_PLUGIN_ID))?.pluginClassLoader
    } catch (_: Throwable) {
        null
    }

    private fun resolveActionClassLoader(actionManager: ActionManager?, actionId: String): ClassLoader? =
        actionManager?.getAction(actionId)?.javaClass?.classLoader

    internal fun extractChangeRangesFromTracker(tracker: Any, editor: Editor): List<ChangeLineRange>? = try {
        val isValid = findAccessibleMethod(tracker.javaClass, "isValid")?.invoke(tracker) == true
        val isAvailable = findAccessibleMethod(tracker.javaClass, "isAvailableAt", Editor::class.java)
            ?.invoke(tracker, editor) == true
        if (!isValid || !isAvailable) {
            null
        } else {
            val rawRanges = HelixReadAction.compute {
                findAccessibleMethod(tracker.javaClass, "getRanges")?.invoke(tracker) as? List<*>
            } ?: return null
            rawRanges.mapNotNull(::toChangeLineRange).sortedBy { it.line1 }
        }
    } catch (_: Throwable) {
        null
    }

    private fun toChangeLineRange(range: Any?): ChangeLineRange? {
        if (range == null) return null
        val line1 = findAccessibleMethod(range.javaClass, "getLine1")?.invoke(range) as? Int ?: return null
        val line2 = findAccessibleMethod(range.javaClass, "getLine2")?.invoke(range) as? Int ?: return null
        return ChangeLineRange(line1, line2)
    }

    private fun findTargetChangeRange(
        ranges: List<ChangeLineRange>,
        caretLine: Int,
        forward: Boolean,
        count: Int,
        toEnd: Boolean,
    ): ChangeLineRange? {
        if (ranges.isEmpty()) return null
        if (toEnd) {
            return if (forward) ranges.last() else ranges.first()
        }
        val stepCount = count.coerceAtLeast(1)
        return if (forward) {
            val candidates = ranges.filter { it.line1 > caretLine }
            candidates.getOrNull((stepCount - 1).coerceAtMost(candidates.lastIndex))
        } else {
            val candidates = ranges.filter { it.line1 < caretLine && it.line2 <= caretLine }
            candidates.getOrNull((candidates.size - stepCount).coerceAtLeast(0))
        }
    }

    private fun jumpToChangeRangeStart(editor: Editor, range: ChangeLineRange) {
        val doc = editor.document
        val maxLine = (doc.lineCount - 1).coerceAtLeast(0)
        val targetLine = range.line1.coerceIn(0, maxLine)
        val targetOffset = if (doc.lineCount > 0) doc.getLineStartOffset(targetLine) else 0
        val isSelect = HelixStateManager.getOrCreate(editor).mode == HelixMode.SELECT
        val caret = editor.caretModel.primaryCaret
        val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else targetOffset
        HelixMotionUtils.applyMotion(caret, anchor, targetOffset, isSelect)
        editor.scrollingModel.scrollToCaret(ScrollType.CENTER)
    }

    private fun moveChangeViaActions(editor: Editor, forward: Boolean, count: Int, toEnd: Boolean): Boolean {
        if (toEnd) {
            val savedOffset = editor.caretModel.primaryCaret.offset
            val endAction = if (forward) ACTION_LAST_CHANGE_MARKER else ACTION_FIRST_CHANGE_MARKER
            if (!HelixActionDelegate.executeAction(endAction, editor)) {
                val boundaryOffset = if (forward) editor.document.textLength else 0
                val stepAction = if (forward) ACTION_PREV_CHANGE_MARKER else ACTION_NEXT_CHANGE_MARKER
                editor.caretModel.primaryCaret.moveToOffset(boundaryOffset)
                if (!HelixActionDelegate.executeAction(stepAction, editor)) {
                    editor.caretModel.primaryCaret.moveToOffset(savedOffset)
                }
            }
        } else {
            val action = if (forward) ACTION_NEXT_CHANGE_MARKER else ACTION_PREV_CHANGE_MARKER
            repeat(count.coerceAtLeast(1)) {
                HelixActionDelegate.executeAction(action, editor)
            }
        }
        return true
    }

    private fun moveChangeInDiff(editor: Editor, forward: Boolean, count: Int, toEnd: Boolean): Boolean {
        if (toEnd) {
            return moveToEndChangeInDiff(editor, forward)
        }
        val actionId = if (forward) IdeActions.ACTION_NEXT_DIFF else IdeActions.ACTION_PREVIOUS_DIFF
        repeat(count.coerceAtLeast(1)) {
            if (!HelixActionDelegate.executeComponentAction(actionId, editor)) {
                stepDiffIterable(editor, forward)
            }
        }
        return true
    }

    private const val MAX_COMBINED_DIFF_STEPS = 10_000

    private fun moveToEndChangeInDiff(editor: Editor, forward: Boolean): Boolean {
        val dataContext = DataManager.getInstance().getDataContext(editor.contentComponent)
        val combinedViewer = dataContext.getData(combinedDiffViewerKey)
        if (combinedViewer != null) {
            return moveToEndInCombinedDiff(editor, combinedViewer, forward)
        }
        val diffViewer = dataContext.getData(diffViewerKey)
        if (diffViewer != null && scrollDiffViewerToEnd(diffViewer, forward)) {
            return true
        }
        val iterable = dataContext.getData(diffIterableKey) ?: return true
        return moveToEndWithIterable(editor, forward, iterable)
    }

    private fun moveToEndInCombinedDiff(editor: Editor, combinedViewer: Any, forward: Boolean): Boolean {
        val initialIterable = getDiffIterable(editor)
        if (initialIterable != null) {
            scrollIterableToBoundary(initialIterable, forward)
        }
        var steps = 0
        while (steps < MAX_COMBINED_DIFF_STEPS && canStepCombinedDiff(combinedViewer, forward)) {
            stepCombinedDiff(combinedViewer, forward)
            steps++
            val currentIterable = getDiffIterable(editor) ?: initialIterable
            if (currentIterable != null) {
                scrollIterableToBoundary(currentIterable, forward)
            }
        }
        return true
    }

    private fun scrollDiffViewerToEnd(viewer: Any, forward: Boolean): Boolean {
        val policyClassName = "com.intellij.diff.util.DiffUserDataKeysEx\$ScrollToPolicy"
        val loader = viewer.javaClass.classLoader ?: HelixJumpMotions::class.java.classLoader
        val policyClass = try {
            Class.forName(policyClassName, true, loader)
        } catch (_: Throwable) {
            return false
        }
        val fieldName = if (forward) "LAST_CHANGE" else "FIRST_CHANGE"
        val policy = try {
            policyClass.getField(fieldName).get(null)
        } catch (_: Throwable) {
            return false
        } ?: return false
        val method = findAccessibleMethod(viewer.javaClass, "scrollToChange", policyClass) ?: return false
        return try {
            method.invoke(viewer, policy) == true
        } catch (_: Throwable) {
            false
        }
    }

    private fun moveToEndWithIterable(editor: Editor, forward: Boolean, iterable: Any): Boolean {
        if (scrollIterableToBoundary(iterable, forward)) {
            return true
        }
        val trackedEditor = (invokeNoArgMethod(iterable, "getEditor") as? Editor) ?: editor
        val maxSteps = maxOf(editor.document.lineCount, trackedEditor.document.lineCount, 1) + 1
        var steps = 0
        while (steps < maxSteps && canStepDiff(iterable, forward)) {
            val prevPrimary = editor.caretModel.primaryCaret.offset
            val prevTracked = trackedEditor.caretModel.primaryCaret.offset
            val prevRange = invokeNoArgMethod(iterable, "getCurrentLineRange")
            stepDiff(iterable, forward)
            steps++
            val unchanged = isIterableStateUnchanged(
                editor,
                trackedEditor,
                iterable,
                prevPrimary,
                prevTracked,
                prevRange,
            )
            if (unchanged) break
        }
        return true
    }

    private fun isIterableStateUnchanged(
        editor: Editor,
        trackedEditor: Editor,
        iterable: Any,
        prevPrimary: Int,
        prevTracked: Int,
        prevRange: Any?,
    ): Boolean {
        val samePrimary = editor.caretModel.primaryCaret.offset == prevPrimary
        val sameTracked = trackedEditor.caretModel.primaryCaret.offset == prevTracked
        val sameRange = invokeNoArgMethod(iterable, "getCurrentLineRange") == prevRange
        return samePrimary && sameTracked && sameRange
    }

    private fun scrollIterableToBoundary(iterable: Any, forward: Boolean): Boolean = try {
        if (forward) {
            val method = findAccessibleMethod(iterable.javaClass, "goLast") ?: return false
            method.invoke(iterable)
            true
        } else {
            val method = findAccessibleMethod(
                iterable.javaClass,
                "goFirst",
                ScrollType::class.java,
                Boolean::class.javaPrimitiveType!!,
            ) ?: return false
            method.invoke(iterable, ScrollType.CENTER, true)
            true
        }
    } catch (_: Throwable) {
        false
    }

    private fun stepDiffIterable(editor: Editor, forward: Boolean) {
        val iterable = getDiffIterable(editor) ?: return
        if (canStepDiff(iterable, forward)) {
            stepDiff(iterable, forward)
        }
    }

    private val combinedDiffViewerKey: DataKey<Any> = DataKey.create("combined_diff_viewer")
    private val diffViewerKey: DataKey<Any> = DataKey.create("diff_frame_viewer")
    private val diffIterableKey: DataKey<Any> = DataKey.create("prev_next_difference_iterable")

    private fun getDiffIterable(editor: Editor): Any? =
        DataManager.getInstance().getDataContext(editor.contentComponent).getData(diffIterableKey)

    private fun canStepCombinedDiff(viewer: Any, forward: Boolean): Boolean =
        invokeNoArgMethod(viewer, if (forward) "canGoNextDiff" else "canGoPrevDiff") == true

    private fun stepCombinedDiff(viewer: Any, forward: Boolean) {
        invokeNoArgMethod(viewer, if (forward) "goNextDiff" else "goPrevDiff")
    }

    private fun canStepDiff(iterable: Any, forward: Boolean): Boolean =
        invokeNoArgMethod(iterable, if (forward) "canGoNext" else "canGoPrev") == true

    private fun stepDiff(iterable: Any, forward: Boolean) {
        invokeNoArgMethod(iterable, if (forward) "goNext" else "goPrev")
    }

    private fun invokeNoArgMethod(target: Any, methodName: String): Any? = try {
        val method = findAccessibleMethod(target.javaClass, methodName) ?: return null
        method.invoke(target)
    } catch (_: Throwable) {
        null
    }

    private fun findAccessibleMethod(
        cls: Class<*>,
        methodName: String,
        vararg paramTypes: Class<*>,
    ): java.lang.reflect.Method? {
        findInterfaceMethod(cls, methodName, *paramTypes)?.let { return it }
        var current: Class<*>? = cls
        while (current != null) {
            try {
                return current.getDeclaredMethod(methodName, *paramTypes).apply { trySetAccessible() }
            } catch (_: Throwable) {
                // try superclass
            }
            current = current.superclass
        }
        return try {
            cls.getMethod(methodName, *paramTypes).apply { trySetAccessible() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun findInterfaceMethod(
        cls: Class<*>,
        methodName: String,
        vararg paramTypes: Class<*>,
    ): java.lang.reflect.Method? {
        var current: Class<*>? = cls
        while (current != null) {
            for (iface in current.interfaces) {
                if (!java.lang.reflect.Modifier.isPublic(iface.modifiers)) continue
                try {
                    return iface.getMethod(methodName, *paramTypes).apply { trySetAccessible() }
                } catch (_: Throwable) {
                    // try next interface
                }
            }
            current = current.superclass
        }
        return null
    }

    /**
     * [C / ]C: VCS merge conflict navigation
     */
    fun moveConflict(editor: Editor, forward: Boolean, count: Int = 1): Boolean {
        val action = if (forward) "NextConflict" else "PreviousConflict"
        var executed = false
        val totalCount = count.coerceAtLeast(1)
        repeat(totalCount) {
            if (HelixActionDelegate.executeAction(action, editor)) {
                executed = true
            }
        }
        if (executed) return true

        val ranges = findConflictRanges(editor.document)
        return navigateToRange(editor, ranges, forward, totalCount)
    }

    private fun findConflictRanges(doc: Document): List<TextRange> {
        val ranges = mutableListOf<TextRange>()
        for (line in 0 until doc.lineCount) {
            val start = doc.getLineStartOffset(line)
            val end = doc.getLineEndOffset(line)
            val text = doc.charsSequence.subSequence(start, end).toString()
            if (text.startsWith("<<<<<<<")) {
                ranges.add(TextRange(start, end))
            }
        }
        if (ranges.isEmpty()) {
            for (line in 0 until doc.lineCount) {
                val start = doc.getLineStartOffset(line)
                val end = doc.getLineEndOffset(line)
                val text = doc.charsSequence.subSequence(start, end).toString()
                if (text.startsWith("=======") || text.startsWith(">>>>>>>")) {
                    ranges.add(TextRange(start, end))
                }
            }
        }
        return ranges
    }

    private fun getMatchingRangesFromPsi(editor: Editor, predicate: (PsiElement) -> Boolean): List<TextRange> {
        val project = editor.project ?: return emptyList()
        val doc = editor.document
        return try {
            HelixReadAction.compute {
                val psiFile =
                    PsiDocumentManager.getInstance(project).getPsiFile(doc) ?: return@compute emptyList()
                collectMatchingRanges(psiFile, predicate)
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun collectMatchingRanges(psiFile: PsiFile, predicate: (PsiElement) -> Boolean): List<TextRange> {
        val result = mutableListOf<TextRange>()
        fun dfs(element: PsiElement) {
            var child = element.firstChild
            while (child != null) {
                if (predicate(child)) {
                    val range = child.textRange
                    if (range != null && range.length > 0) {
                        result.add(range)
                    }
                }
                dfs(child)
                child = child.nextSibling
            }
        }
        dfs(psiFile)
        return result.distinctBy { it.startOffset to it.endOffset }.sortedBy { it.startOffset }
    }

    private fun findLineCommentRanges(doc: Document): List<TextRange> {
        val prefixes = listOf("//", "/*", "#", "--", "<!--")
        val ranges = mutableListOf<TextRange>()
        for (line in 0 until doc.lineCount) {
            val start = doc.getLineStartOffset(line)
            val end = doc.getLineEndOffset(line)
            val text = doc.charsSequence.subSequence(start, end).toString()
            for (prefix in prefixes) {
                val idx = text.indexOf(prefix)
                if (idx >= 0) {
                    ranges.add(TextRange(start + idx, end))
                    break
                }
            }
        }
        return ranges
    }

    private fun findClassRangesRegex(doc: Document): List<TextRange> {
        val modifiers = "(?:(?:public|private|protected|internal|abstract|final|open|data|sealed|value)\\s+)*"
        val types = "(?:class|interface|struct|trait|enum(?:\\s+class)?|record|object|typealias)"
        val regex = Regex(
            "^\\s*$modifiers$types\\s+([A-Za-z0-9_]+)",
            RegexOption.MULTILINE,
        )
        val text = doc.charsSequence
        return regex.findAll(text).map { match ->
            val start = match.range.first
            val line = doc.getLineNumber(start)
            val lineEnd = doc.getLineEndOffset(line)
            TextRange(start, lineEnd)
        }.toList()
    }

    private fun findEntryRangesRegex(doc: Document): List<TextRange> {
        val regex = Regex(
            """^[ \t]*(?:[-*+]\s+|\d+\.\s+|(?:(?:val|var|let|const|def)\s+)?["']?[A-Za-z0-9_.-]+["']?\s*[:=])""",
            RegexOption.MULTILINE,
        )
        val text = doc.charsSequence
        return regex.findAll(text).map { match ->
            val line = doc.getLineNumber(match.range.first)
            val lineStart = doc.getLineStartOffset(line)
            val lineEnd = doc.getLineEndOffset(line)
            var firstNonWs = lineStart
            while (firstNonWs < lineEnd && text[firstNonWs].isWhitespace()) {
                firstNonWs++
            }
            TextRange(firstNonWs, lineEnd)
        }.toList()
    }

    private fun navigateToRange(editor: Editor, ranges: List<TextRange>, forward: Boolean, count: Int): Boolean {
        if (ranges.isEmpty()) return false
        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT
        var anyMoved = false

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val curOffset = caret.offset

            val targetRange = if (forward) {
                val refOffset = if (caret.hasSelection()) maxOf(curOffset, caret.selectionEnd) else curOffset
                val candidates = ranges.filter { it.startOffset >= refOffset }
                val idx = (count - 1).coerceAtMost(candidates.size - 1)
                if (candidates.isNotEmpty()) candidates[idx] else null
            } else {
                val refOffset = if (caret.hasSelection()) minOf(curOffset, caret.selectionStart) else curOffset
                val candidates = ranges.filter { it.startOffset < refOffset }.sortedByDescending { it.startOffset }
                val idx = (count - 1).coerceAtMost(candidates.size - 1)
                if (candidates.isNotEmpty()) candidates[idx] else null
            }

            if (targetRange != null) {
                if (isSelect) {
                    val anchor = HelixMotionUtils.getHelixAnchor(caret)
                    val targetOffset = if (forward) targetRange.endOffset else targetRange.startOffset
                    HelixMotionUtils.applyMotion(caret, anchor, targetOffset, isSelect = true)
                } else {
                    caret.moveToOffset(targetRange.startOffset)
                    caret.setSelection(targetRange.startOffset, targetRange.endOffset)
                }
                anyMoved = true
            }
        }

        if (anyMoved) {
            editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        }
        return anyMoved
    }

    /**
     * mm: Move to matching bracket (paren, brace, square bracket, angle bracket)
     */
    fun matchBrackets(editor: Editor, count: Int = 1): Boolean {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = text.length
        if (textLen == 0) return false

        editor.project?.let { HelixJumpListService.getInstance(it).recordCurrent(editor) }

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        val action = ActionManager.getInstance().getAction("EditorMatchBrace") as? EditorAction
        val dataContext = DataManager.getInstance().getDataContext(editor.contentComponent)

        var anyMoved = false

        repeat(count) {
            HelixMotionUtils.runForEachCaret(editor) { caret ->
                val curOffset = caret.offset
                val hadSelection = caret.hasSelection()
                val prevStart = if (hadSelection) caret.selectionStart else curOffset
                val prevEnd = if (hadSelection) caret.selectionEnd else curOffset
                val prevLead = if (hadSelection) caret.leadSelectionOffset else curOffset
                val fromBracketOffset = when {
                    curOffset in 0 until textLen && HelixMotionUtils.isPairBracket(text[curOffset]) -> curOffset
                    curOffset > 0 && HelixMotionUtils.isPairBracket(text[curOffset - 1]) -> curOffset - 1
                    else -> curOffset
                }
                val anchor = if (isSelect && hadSelection) {
                    HelixMotionUtils.getHelixAnchor(caret)
                } else {
                    fromBracketOffset
                }

                var targetOffset: Int? = null

                if (action != null) {
                    val beforeOffset = caret.offset
                    try {
                        HelixReadAction.run {
                            action.handler.execute(editor, caret, dataContext)
                        }
                    } catch (_: Throwable) {
                    }
                    if (caret.offset != beforeOffset) {
                        targetOffset = caret.offset
                    }
                }

                if (targetOffset == null) {
                    targetOffset = findMatchingBracketFallback(text, textLen, curOffset)
                }

                if (targetOffset != null && targetOffset != curOffset && targetOffset != fromBracketOffset) {
                    if (isSelect) {
                        caret.moveToOffset(curOffset)
                        if (hadSelection && !caret.hasSelection()) {
                            val otherEnd = if (curOffset < prevLead) prevStart else prevEnd
                            caret.setSelection(null, prevLead, null, otherEnd)
                        }
                    }
                    HelixMotionUtils.applyBracketMotion(
                        caret = caret,
                        fromBracket = fromBracketOffset,
                        toBracket = targetOffset,
                        isSelect = isSelect,
                        hadSelection = hadSelection,
                        anchor = anchor,
                    )
                    anyMoved = true
                }
            }
        }

        if (anyMoved) {
            editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
        }
        return anyMoved
    }

    private fun findMatchingBracketFallback(text: CharSequence, textLen: Int, offset: Int): Int? {
        val charAtOffset = if (offset in 0 until textLen) text[offset] else null
        val match1 = findPairMatch(text, offset, charAtOffset)
        if (match1 != null) return match1

        if (offset > 0) {
            val charBefore = text[offset - 1]
            val match2 = findPairMatch(text, offset - 1, charBefore)
            if (match2 != null) return match2
        }

        return null
    }

    private fun findPairMatch(text: CharSequence, index: Int, ch: Char?): Int? = when (ch) {
        '(' -> HelixSurroundActions.findMatchingClose(text, index, '(', ')')
        '[' -> HelixSurroundActions.findMatchingClose(text, index, '[', ']')
        '{' -> HelixSurroundActions.findMatchingClose(text, index, '{', '}')
        '<' -> HelixSurroundActions.findMatchingClose(text, index, '<', '>')
        ')' -> HelixSurroundActions.findMatchingOpen(text, index, '(', ')')
        ']' -> HelixSurroundActions.findMatchingOpen(text, index, '[', ']')
        '}' -> HelixSurroundActions.findMatchingOpen(text, index, '{', '}')
        '>' -> HelixSurroundActions.findMatchingOpen(text, index, '<', '>')
        else -> null
    }

    /**
     * [x / ]x: Move to previous/next XML/HTML element
     */
    fun moveXmlElement(editor: Editor, forward: Boolean, count: Int = 1) {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = text.length
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        val tagPattern = Regex("""<(/)?([a-zA-Z0-9_\-:]+)(?:\s+[^>]*?)?(/)?>""")
        val tagOffsets = tagPattern.findAll(text).map { it.range.first }.toList()
        if (tagOffsets.isEmpty()) return

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else caret.offset
            val curOffset = caret.offset
            val targetOffset = if (forward) {
                val candidates = tagOffsets.filter { it > curOffset }
                val idx = (count - 1).coerceAtMost(candidates.size - 1)
                candidates.getOrNull(idx)
            } else {
                val candidates = tagOffsets.filter { it < curOffset }
                val idx = (candidates.size - count).coerceAtLeast(0)
                candidates.getOrNull(idx)
            }

            if (targetOffset != null) {
                HelixMotionUtils.applyMotion(caret, anchor, targetOffset, isSelect)
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }
}
