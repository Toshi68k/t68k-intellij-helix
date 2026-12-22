// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.state

import com.intellij.injected.editor.EditorWindow
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.editor.CaretVisualAttributes
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.event.SelectionEvent
import com.intellij.openapi.editor.event.SelectionListener
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.ui.ColorUtil
import jp.titze.intellij.helix.editor.HelixLineNumberManager
import jp.titze.intellij.helix.settings.HelixCursorShape
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.ui.HelixExclusiveBlockCursorHighlighter
import jp.titze.intellij.helix.ui.HelixPrimarySelectionHighlighter
import jp.titze.intellij.helix.ui.HelixTheme
import java.awt.Color

object HelixStateManager {
    private val HELIX_STATE_KEY = Key.create<HelixEditorState>("HELIX_STATE_KEY")
    private val EDITOR_DISPOSABLE_KEY = Key.create<Disposable>("HELIX_EDITOR_DISPOSABLE")
    private val ORIGINAL_CARET_COLOR_STORED = Key.create<Boolean>("ORIGINAL_CARET_COLOR_STORED")
    private val ORIGINAL_CARET_COLOR_KEY = Key.create<Color>("ORIGINAL_CARET_COLOR_KEY")

    const val THICKNESS_BLOCK = 1.0f
    const val THICKNESS_BAR = 0.25f
    const val THICKNESS_UNDERLINE = 0.20f
    const val THICKNESS_HIDDEN = 0.0f
    private const val SECONDARY_CARET_MIX_RATIO = 0.42

    fun resolveHostEditor(editor: Editor): Editor {
        var cur = editor
        while (cur is EditorWindow) {
            cur = cur.delegate
        }
        return cur
    }

    fun get(editor: Editor): HelixEditorState? = resolveHostEditor(editor).getUserData(HELIX_STATE_KEY)

    fun getOrCreate(editor: Editor): HelixEditorState {
        val hostEditor = resolveHostEditor(editor)
        var state = hostEditor.getUserData(HELIX_STATE_KEY)
        if (state == null) {
            synchronized(hostEditor) {
                state = hostEditor.getUserData(HELIX_STATE_KEY)
                if (state == null) {
                    val newState = HelixEditorState(hostEditor)
                    hostEditor.putUserData(HELIX_STATE_KEY, newState)
                    newState.addListener { updateCursor(hostEditor, it.mode) }
                    registerEditorListeners(hostEditor)
                    updateCursor(hostEditor, newState.mode)
                    state = newState
                }
            }
        }
        return state!!
    }

    fun disposeEditor(editor: Editor) {
        val hostEditor = resolveHostEditor(editor)
        hostEditor.getUserData(EDITOR_DISPOSABLE_KEY)?.let { disposable ->
            hostEditor.putUserData(EDITOR_DISPOSABLE_KEY, null)
            Disposer.dispose(disposable)
        }
        hostEditor.putUserData(HELIX_STATE_KEY, null)
    }

    private fun registerEditorListeners(hostEditor: Editor) {
        val caretListener = object : CaretListener {
            override fun caretAdded(event: CaretEvent) {
                if (hostEditor.isDisposed) return
                val s = get(hostEditor) ?: return
                clearPasteSessionIfExternal(s)
                updateCursor(hostEditor, s.mode)
            }

            override fun caretRemoved(event: CaretEvent) {
                if (hostEditor.isDisposed) return
                val s = get(hostEditor) ?: return
                clearPasteSessionIfExternal(s)
                updateCursor(hostEditor, s.mode)
            }

            override fun caretPositionChanged(event: CaretEvent) {
                if (hostEditor.isDisposed) return
                get(hostEditor)?.let { clearPasteSessionIfExternal(it) }
                refreshPrimaryHighlightIfNeeded(hostEditor)
                refreshExclusiveBlockCursorIfNeeded(hostEditor)
                refreshCursorColumnIfNeeded(hostEditor)
            }
        }
        val documentListener = object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                if (hostEditor.isDisposed) return
                get(hostEditor)?.let { clearPasteSessionIfExternal(it) }
            }
        }
        val selectionListener = object : SelectionListener {
            override fun selectionChanged(e: SelectionEvent) {
                refreshPrimaryHighlightIfNeeded(hostEditor)
                refreshExclusiveBlockCursorIfNeeded(hostEditor)
            }
        }
        val parentDisposable: Disposable? = (hostEditor as? Disposable)
            ?: hostEditor.project
            ?: ApplicationManager.getApplication()
        if (parentDisposable != null) {
            val editorDisposable = Disposer.newDisposable("HelixEditorStateListener")
            Disposer.register(parentDisposable, editorDisposable)
            hostEditor.putUserData(EDITOR_DISPOSABLE_KEY, editorDisposable)
            hostEditor.caretModel.addCaretListener(caretListener, editorDisposable)
            hostEditor.document.addDocumentListener(documentListener, editorDisposable)
            hostEditor.selectionModel.addSelectionListener(selectionListener, editorDisposable)
        }
    }

    private fun clearPasteSessionIfExternal(state: HelixEditorState) {
        if (!state.isApplyingPasteMutation) {
            state.clearPasteSession()
        }
    }

    private fun refreshPrimaryHighlightIfNeeded(hostEditor: Editor) {
        if (hostEditor.isDisposed) return
        val s = get(hostEditor) ?: return
        if (hostEditor.caretModel.caretCount > 1 ||
            HelixPrimarySelectionHighlighter.hasActiveHighlight(hostEditor)
        ) {
            HelixPrimarySelectionHighlighter.update(hostEditor, s.mode)
        }
    }

    private fun refreshExclusiveBlockCursorIfNeeded(hostEditor: Editor) {
        if (hostEditor.isDisposed) return
        val s = get(hostEditor) ?: return
        val useOverlay = HelixExclusiveBlockCursorHighlighter.shouldUseOverlay(hostEditor, s.mode)
        if (!useOverlay && !HelixExclusiveBlockCursorHighlighter.hasActiveHighlight(hostEditor)) {
            return
        }
        val shape = cursorShapeFor(s.mode)
        val tintColor = tintColorFor(s.mode)
        val visualShape = visualShapeFor(shape)
        val thickness = thicknessFor(shape)
        applyCaretVisualAttributes(hostEditor, s.mode, tintColor, visualShape, thickness)
        HelixExclusiveBlockCursorHighlighter.update(hostEditor, s.mode)
    }

    private fun refreshCursorColumnIfNeeded(hostEditor: Editor) {
        if (hostEditor.isDisposed) return
        if (HelixEffectiveSettings.getEffectiveCursorcolumn(hostEditor.project) == true ||
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(hostEditor)
        ) {
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.update(hostEditor)
        }
    }

    fun updateCursor(editor: Editor, mode: HelixMode) {
        val hostEditor = resolveHostEditor(editor)
        val app = ApplicationManager.getApplication()
        if (app != null && !app.isDispatchThread) {
            app.invokeLater({
                if (!hostEditor.isDisposed) {
                    updateCursor(hostEditor, mode)
                }
            }, ModalityState.any())
            return
        }

        if (hostEditor.isDisposed) return
        val shape = cursorShapeFor(mode)

        hostEditor.settings.isBlockCursor = (shape == HelixCursorShape.BLOCK)

        val tintColor = tintColorFor(mode)
        val visualShape = visualShapeFor(shape)
        val thickness = thicknessFor(shape)

        applyCaretVisualAttributes(hostEditor, mode, tintColor, visualShape, thickness)
        updateCursorColor(hostEditor, mode)
        HelixPrimarySelectionHighlighter.update(hostEditor, mode)
        HelixExclusiveBlockCursorHighlighter.update(hostEditor, mode)
        jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.update(hostEditor)
        HelixLineNumberManager.applyLineNumbers(hostEditor, mode)
        if (!hostEditor.isDisposed) {
            hostEditor.contentComponent.repaint()
        }
    }

    private fun cursorShapeFor(mode: HelixMode): HelixCursorShape = when (mode) {
        HelixMode.NORMAL -> HelixEffectiveSettings.cursorShapeNormal
        HelixMode.INSERT -> HelixEffectiveSettings.cursorShapeInsert
        HelixMode.SELECT -> HelixEffectiveSettings.cursorShapeSelect
    }

    private fun tintColorFor(mode: HelixMode): Color? = if (HelixEffectiveSettings.cursorTint) {
        when (mode) {
            HelixMode.NORMAL -> HelixTheme.MODE_NOR_CARET
            HelixMode.INSERT -> HelixTheme.MODE_INS_CARET
            HelixMode.SELECT -> HelixTheme.MODE_SEL_CARET
        }
    } else {
        null
    }

    private fun visualShapeFor(shape: HelixCursorShape): CaretVisualAttributes.Shape = when (shape) {
        HelixCursorShape.BLOCK -> CaretVisualAttributes.Shape.BLOCK
        HelixCursorShape.BAR -> CaretVisualAttributes.Shape.BAR
        HelixCursorShape.UNDERLINE -> CaretVisualAttributes.Shape.UNDERSCORE
        HelixCursorShape.HIDDEN -> CaretVisualAttributes.Shape.BAR
    }

    private fun thicknessFor(shape: HelixCursorShape): Float = when (shape) {
        HelixCursorShape.BLOCK -> THICKNESS_BLOCK
        HelixCursorShape.BAR -> THICKNESS_BAR
        HelixCursorShape.UNDERLINE -> THICKNESS_UNDERLINE
        HelixCursorShape.HIDDEN -> THICKNESS_HIDDEN
    }

    private fun applyCaretVisualAttributes(
        hostEditor: Editor,
        mode: HelixMode,
        tintColor: Color?,
        visualShape: CaretVisualAttributes.Shape,
        thickness: Float,
    ) {
        val caretModel = hostEditor.caretModel
        val isMultiCaret = caretModel.caretCount > 1
        val primaryCaret = caretModel.primaryCaret
        val primaryWeight = if (isMultiCaret) {
            CaretVisualAttributes.Weight.HEAVY
        } else {
            CaretVisualAttributes.Weight.NORMAL
        }
        val secondaryColor = if (isMultiCaret) computeSecondaryCaretColor(hostEditor, tintColor) else tintColor
        val useOverlay = HelixExclusiveBlockCursorHighlighter.shouldUseOverlay(hostEditor, mode)

        val primaryAttributes = CaretVisualAttributes(tintColor, primaryWeight, visualShape, thickness)
        val secondaryAttributes = if (isMultiCaret) {
            CaretVisualAttributes(secondaryColor, CaretVisualAttributes.Weight.THIN, visualShape, thickness)
        } else {
            primaryAttributes
        }
        val hiddenPrimaryAttributes = CaretVisualAttributes(
            tintColor,
            primaryWeight,
            CaretVisualAttributes.Shape.BAR,
            THICKNESS_HIDDEN,
        )
        val hiddenSecondaryAttributes = if (isMultiCaret) {
            CaretVisualAttributes(
                secondaryColor,
                CaretVisualAttributes.Weight.THIN,
                CaretVisualAttributes.Shape.BAR,
                THICKNESS_HIDDEN,
            )
        } else {
            hiddenPrimaryAttributes
        }

        caretModel.allCarets.forEach { caret ->
            val isPrimary = caret == primaryCaret
            val hideNative = useOverlay && HelixExclusiveBlockCursorHighlighter.isExclusiveForwardSelection(caret)
            caret.visualAttributes = when {
                hideNative && isPrimary -> hiddenPrimaryAttributes
                hideNative -> hiddenSecondaryAttributes
                isPrimary -> primaryAttributes
                else -> secondaryAttributes
            }
        }
    }

    internal fun computeSecondaryCaretColor(editor: Editor, tintColor: Color?): Color? {
        val scheme = try {
            editor.colorsScheme
        } catch (_: UnsupportedOperationException) {
            return tintColor
        }
        val baseColor = tintColor
            ?: scheme.getColor(EditorColors.CARET_COLOR)
            ?: scheme.defaultForeground
        return ColorUtil.mix(scheme.defaultBackground, baseColor, SECONDARY_CARET_MIX_RATIO)
    }

    private fun updateCursorColor(editor: Editor, mode: HelixMode) {
        val colorsScheme = try {
            editor.colorsScheme
        } catch (_: UnsupportedOperationException) {
            return
        }
        if (HelixEffectiveSettings.cursorTint) {
            if (editor.getUserData(ORIGINAL_CARET_COLOR_STORED) != true) {
                editor.putUserData(ORIGINAL_CARET_COLOR_STORED, true)
                editor.putUserData(ORIGINAL_CARET_COLOR_KEY, colorsScheme.getColor(EditorColors.CARET_COLOR))
            }

            val targetColor = when (mode) {
                HelixMode.NORMAL -> HelixTheme.MODE_NOR_CARET
                HelixMode.INSERT -> HelixTheme.MODE_INS_CARET
                HelixMode.SELECT -> HelixTheme.MODE_SEL_CARET
            }
            colorsScheme.setColor(EditorColors.CARET_COLOR, targetColor)
        } else {
            if (editor.getUserData(ORIGINAL_CARET_COLOR_STORED) == true) {
                val orig = editor.getUserData(ORIGINAL_CARET_COLOR_KEY)
                colorsScheme.setColor(EditorColors.CARET_COLOR, orig)
                editor.putUserData(ORIGINAL_CARET_COLOR_STORED, false)
                editor.putUserData(ORIGINAL_CARET_COLOR_KEY, null)
            }
        }
    }
}
