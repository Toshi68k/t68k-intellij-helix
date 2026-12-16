// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.motion

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.ScrollType
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager

internal object HelixWordMotions {

    private enum class CharType {
        WORD,
        PUNCTUATION,
        WHITESPACE,
        EOL,
    }

    private fun getCharType(c: Char): CharType = when {
        isLineEnding(c) -> CharType.EOL
        c.isWhitespace() -> CharType.WHITESPACE
        c.isLetterOrDigit() || c == '_' -> CharType.WORD
        else -> CharType.PUNCTUATION
    }

    private fun isLineEnding(c: Char): Boolean = HelixMotionUtils.isLineEnding(c)
    private fun isHorizontalWhitespace(c: Char): Boolean = HelixMotionUtils.isHorizontalWhitespace(c)

    private fun isWordBoundary(prevCh: Char, nextCh: Char): Boolean = getCharType(prevCh) != getCharType(nextCh)

    private fun isLongWordBoundary(prevCh: Char, nextCh: Char): Boolean {
        val a = getCharType(prevCh)
        val b = getCharType(nextCh)
        return when (a) {
            CharType.WORD if b == CharType.PUNCTUATION -> false
            CharType.PUNCTUATION if b == CharType.WORD -> false
            else -> a != b
        }
    }

    private fun reachedWordBoundaryEnd(prevCh: Char, nextCh: Char): Boolean =
        isWordBoundary(prevCh, nextCh) && (!prevCh.isWhitespace() || isLineEnding(nextCh))

    private fun reachedLongWordBoundaryEnd(prevCh: Char, nextCh: Char): Boolean =
        isLongWordBoundary(prevCh, nextCh) && (!prevCh.isWhitespace() || isLineEnding(nextCh))

    private fun isSingleSpaceBeforeWord(
        text: CharSequence,
        offset: Int,
        textLen: Int,
        isCollapsedNormal: Boolean,
    ): Boolean {
        if (!isCollapsedNormal || offset + 1 >= textLen) return false
        return isHorizontalWhitespace(text[offset]) && !text[offset + 1].isWhitespace()
    }

    fun moveNextWordStart(editor: Editor, count: Int = 1) {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = doc.textLength
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val startOffset = caret.offset
            var anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else startOffset
            var offset = startOffset
            if (isSingleSpaceBeforeWord(text, offset, textLen, !isSelect && !caret.hasSelection())) {
                offset++
                anchor = offset
            }

            repeat(count) {
                if (offset < textLen) {
                    if (!isSelect) {
                        anchor = offset
                    }
                    if (isLineEnding(text[offset])) {
                        while (offset < textLen && isLineEnding(text[offset])) {
                            offset++
                        }
                        if (!isSelect) {
                            anchor = offset
                        }
                        if (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                                offset++
                            }
                        } else if (offset < textLen && !isLineEnding(text[offset])) {
                            val initialType = getCharType(text[offset])
                            while (offset < textLen && getCharType(text[offset]) == initialType) {
                                offset++
                            }
                            while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                                offset++
                            }
                        }
                    } else if (isHorizontalWhitespace(text[offset])) {
                        while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            offset++
                        }
                    } else {
                        val initialType = getCharType(text[offset])
                        while (offset < textLen && getCharType(text[offset]) == initialType) {
                            offset++
                        }
                        while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            offset++
                        }
                    }
                }
            }

            offset = offset.coerceIn(0, textLen)
            HelixMotionUtils.applySelectingMotion(caret, anchor, offset)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    fun movePrevWordStart(editor: Editor, count: Int = 1) {
        movePrevWordStartInternal(editor, count, ::reachedWordBoundaryEnd)
    }

    fun moveWordEnd(editor: Editor, count: Int = 1) {
        moveWordEndInternal(editor, count, ::reachedWordBoundaryEnd)
    }

    fun moveNextBigWordStart(editor: Editor, count: Int = 1) {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = doc.textLength
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val startOffset = caret.offset
            var anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else startOffset
            var offset = startOffset
            if (isSingleSpaceBeforeWord(text, offset, textLen, !isSelect && !caret.hasSelection())) {
                offset++
                anchor = offset
            }

            repeat(count) {
                if (offset < textLen) {
                    if (!isSelect) {
                        anchor = offset
                    }
                    if (isLineEnding(text[offset])) {
                        while (offset < textLen && isLineEnding(text[offset])) {
                            offset++
                        }
                        if (!isSelect) {
                            anchor = offset
                        }
                        if (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                                offset++
                            }
                        } else if (offset < textLen && !isLineEnding(text[offset])) {
                            while (offset < textLen && !text[offset].isWhitespace()) {
                                offset++
                            }
                            while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                                offset++
                            }
                        }
                    } else if (isHorizontalWhitespace(text[offset])) {
                        while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            offset++
                        }
                    } else {
                        while (offset < textLen && !text[offset].isWhitespace()) {
                            offset++
                        }
                        while (offset < textLen && isHorizontalWhitespace(text[offset])) {
                            offset++
                        }
                    }
                }
            }

            offset = offset.coerceIn(0, textLen)
            HelixMotionUtils.applySelectingMotion(caret, anchor, offset)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    fun movePrevBigWordStart(editor: Editor, count: Int = 1) {
        movePrevWordStartInternal(editor, count, ::reachedLongWordBoundaryEnd)
    }

    fun moveBigWordEnd(editor: Editor, count: Int = 1) {
        moveWordEndInternal(editor, count, ::reachedLongWordBoundaryEnd)
    }

    private fun moveWordEndInternal(
        editor: Editor,
        count: Int,
        reachedTarget: (prevCh: Char, nextCh: Char) -> Boolean,
    ) {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = doc.textLength
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val startOffset = caret.offset
            var anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else startOffset
            var offset = startOffset

            repeat(count) {
                if (offset < textLen) {
                    val (nextAnchor, nextOffset) =
                        stepForwardWordEnd(text, textLen, offset, anchor, isSelect, reachedTarget)
                    anchor = nextAnchor
                    offset = nextOffset
                }
            }

            offset = offset.coerceIn(0, textLen)
            HelixMotionUtils.applySelectingMotion(caret, anchor, offset, isInclusive = true)
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun stepForwardWordEnd(
        text: CharSequence,
        textLen: Int,
        startOffset: Int,
        currentAnchor: Int,
        isSelect: Boolean,
        reachedTarget: (prevCh: Char, nextCh: Char) -> Boolean,
    ): Pair<Int, Int> {
        var anchor = if (isSelect) currentAnchor else startOffset
        var prevCh = text[startOffset]
        var pos = startOffset + 1

        while (pos < textLen && isLineEnding(text[pos])) {
            prevCh = text[pos]
            pos++
        }
        if (!isSelect && isLineEnding(prevCh)) {
            anchor = pos
        }

        val headStart = pos
        while (pos < textLen) {
            val nextCh = text[pos]
            if (reachedTarget(prevCh, nextCh)) {
                if (pos == headStart) {
                    if (!isSelect) {
                        anchor = pos
                    }
                } else {
                    break
                }
            }
            prevCh = nextCh
            pos++
        }

        val newOffset = if (anchor >= pos) pos else pos - 1
        return anchor to newOffset
    }

    private fun movePrevWordStartInternal(
        editor: Editor,
        count: Int,
        reachedTarget: (prevCh: Char, nextCh: Char) -> Boolean,
    ) {
        val doc = editor.document
        val text = doc.charsSequence
        val textLen = doc.textLength
        if (textLen == 0) return

        val state = HelixStateManager.getOrCreate(editor)
        val isSelect = state.mode == HelixMode.SELECT

        HelixMotionUtils.runForEachCaret(editor) { caret ->
            val startOffset = caret.offset
            if (!isSelect && !caret.hasSelection() && startOffset == 0) {
                return@runForEachCaret
            }
            val exclusiveForward = isExclusiveForwardCaret(caret, isSelect)
            var anchor = if (isSelect) HelixMotionUtils.getHelixAnchor(caret) else startOffset
            var offset = startOffset

            repeat(count) { stepIndex ->
                if (offset > 0) {
                    val (nextAnchor, nextOffset) = stepBackwardWordStart(
                        text = text,
                        textLen = textLen,
                        startOffset = offset,
                        isFirstStep = stepIndex == 0,
                        isExclusiveForwardCaret = exclusiveForward,
                        currentAnchor = anchor,
                        isSelect = isSelect,
                        reachedTarget = reachedTarget,
                    )
                    anchor = nextAnchor
                    offset = nextOffset
                }
            }

            offset = offset.coerceIn(0, textLen)
            if (isSelect || offset >= anchor) {
                HelixMotionUtils.applySelectingMotion(caret, anchor, offset, isInclusive = true)
            } else {
                caret.moveToOffset(offset)
                caret.setSelection(null, anchor, null, offset)
                HelixMotionUtils.recordAnchor(caret, anchor)
            }
        }
        editor.scrollingModel.scrollToCaret(ScrollType.MAKE_VISIBLE)
    }

    private fun isExclusiveForwardCaret(caret: com.intellij.openapi.editor.Caret, isSelect: Boolean): Boolean {
        if (isSelect || !caret.hasSelection()) return false
        return caret.offset >= caret.leadSelectionOffset && caret.selectionEnd == caret.offset
    }

    @Suppress("LongParameterList")
    private fun stepBackwardWordStart(
        text: CharSequence,
        textLen: Int,
        startOffset: Int,
        isFirstStep: Boolean,
        isExclusiveForwardCaret: Boolean,
        currentAnchor: Int,
        isSelect: Boolean,
        reachedTarget: (prevCh: Char, nextCh: Char) -> Boolean,
    ): Pair<Int, Int> {
        var anchor = currentAnchor
        val useExclusiveForward = isFirstStep && isExclusiveForwardCaret
        if (!isSelect) {
            anchor = if (useExclusiveForward) startOffset else (startOffset + 1).coerceAtMost(textLen)
        }

        var pos = if (useExclusiveForward) {
            (startOffset - 1).coerceAtLeast(0)
        } else {
            startOffset
        }

        var prevCh = if (pos < textLen) text[pos] else text[textLen - 1]
        while (pos > 0 && isLineEnding(text[pos - 1])) {
            pos--
            prevCh = text[pos]
        }
        if (!isSelect && isLineEnding(prevCh)) {
            anchor = pos
        }

        val headStart = pos
        while (pos > 0) {
            val nextCh = text[pos - 1]
            if (reachedTarget(prevCh, nextCh)) {
                if (pos == headStart) {
                    if (!isSelect) {
                        anchor = pos
                    }
                } else {
                    break
                }
            }
            prevCh = nextCh
            pos--
        }

        return anchor to pos
    }
}
