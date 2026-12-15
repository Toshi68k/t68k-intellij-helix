// Copyright (c) Thorsten Titze
// SPDX-License-Identifier: MIT

package jp.titze.intellij.helix.config

import com.intellij.openapi.editor.CaretVisualAttributes
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jp.titze.intellij.helix.action.HelixSearchActions
import jp.titze.intellij.helix.editor.HelixEditorEligibility
import jp.titze.intellij.helix.motion.HelixJumpToWord
import jp.titze.intellij.helix.settings.HelixCursorShape
import jp.titze.intellij.helix.settings.HelixEffectiveSettings
import jp.titze.intellij.helix.settings.HelixEscapeMode
import jp.titze.intellij.helix.settings.HelixLineNumberMode
import jp.titze.intellij.helix.settings.HelixSettings
import jp.titze.intellij.helix.state.HelixMode
import jp.titze.intellij.helix.state.HelixStateManager
import java.io.File

class HelixEditorOptionsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        HelixEffectiveSettings.clearAllOverrides()
        HelixSettings.instance.customConfigPath = ""
    }

    override fun tearDown() {
        HelixEffectiveSettings.clearAllOverrides()
        val settings = HelixSettings.instance
        settings.escapeMode = HelixEscapeMode.HELIX_STANDARD
        settings.lineNumberMode = HelixLineNumberMode.IDE_DEFAULT
        settings.colorModes = true
        settings.cursorTint = true
        settings.cursorShapeNormal = HelixCursorShape.BLOCK
        settings.cursorShapeInsert = HelixCursorShape.BAR
        settings.cursorShapeSelect = HelixCursorShape.BLOCK
        settings.searchSmartCase = true
        settings.searchWrapAround = true
        settings.jumpLabelAlphabet = "jfkdlsaurieowpqnvmcxz"
        settings.customConfigPath = ""
        super.tearDown()
    }

    fun testParseEditorScalarsAndArrays() {
        val toml = """
            [editor]
            scrolloff = 8
            cursorline = true
            rulers = [80, 120]
            line-number = "relative"
            color-modes = false
            cursor-tint = false
            jump-label-alphabet = "fdsajklgh"
        """.trimIndent()

        val result = HelixTomlParser.parse(toml)
        result.editorOptions.keys shouldContain "scrolloff"
        result.editorOptions["scrolloff"]?.value shouldBe 8L
        result.editorOptions["cursorline"]?.value shouldBe true
        result.editorOptions["rulers"]?.value shouldBe listOf(80L, 120L)
        result.editorOptions["line-number"]?.value shouldBe "relative"
        result.editorOptions["color-modes"]?.value shouldBe false
        result.editorOptions["cursor-tint"]?.value shouldBe false
        result.editorOptions["jump-label-alphabet"]?.value shouldBe "fdsajklgh"

        // Verify line numbers
        result.editorOptions["scrolloff"]?.lineNumber shouldBe 2
        result.editorOptions["cursorline"]?.lineNumber shouldBe 3
    }

    fun testParseDottedKeysAndSubTables() {
        val toml = """
            [editor]
            search.smart-case = false
            search.wrap-around = false
            soft-wrap.enable = true
            whitespace.render = "all"
            indent-guides.render = true

            [editor.cursor-shape]
            normal = "block"
            insert = "bar"
            select = "underline"
        """.trimIndent()

        val result = HelixTomlParser.parse(toml)
        result.editorOptions["search.smart-case"]?.value shouldBe false
        result.editorOptions["search.wrap-around"]?.value shouldBe false
        result.editorOptions["soft-wrap.enable"]?.value shouldBe true
        result.editorOptions["whitespace.render"]?.value shouldBe "all"
        result.editorOptions["indent-guides.render"]?.value shouldBe true
        result.editorOptions["cursor-shape.normal"]?.value shouldBe "block"
        result.editorOptions["cursor-shape.insert"]?.value shouldBe "bar"
        result.editorOptions["cursor-shape.select"]?.value shouldBe "underline"
    }

    fun testParseInlineTables() {
        val toml = """
            [editor]
            cursor-shape = { normal = "underline", insert = "hidden", select = "block" }
            search = { smart-case = false, wrap-around = true }
        """.trimIndent()

        val result = HelixTomlParser.parse(toml)
        result.editorOptions["cursor-shape.normal"]?.value shouldBe "underline"
        result.editorOptions["cursor-shape.insert"]?.value shouldBe "hidden"
        result.editorOptions["cursor-shape.select"]?.value shouldBe "block"
        result.editorOptions["search.smart-case"]?.value shouldBe false
        result.editorOptions["search.wrap-around"]?.value shouldBe true
    }

    fun testValidationDiagnostics() {
        val toml = """
            [editor]
            scrolloff = "invalid_number"
            line-number = "unknown_mode"
            true-color = true
            lsp.display-messages = true
            non-existent-option = 123
        """.trimIndent()

        val result = HelixTomlParser.parse(toml)
        val tempFile = File.createTempFile("helix-test-options", ".toml")
        try {
            tempFile.writeText(toml)
            val overrides = HelixEditorOptions.evaluateTomlOptions(result.editorOptions, tempFile)

            // Invalid options
            overrides["scrolloff"]?.status shouldBe OptionStatus.INVALID
            overrides["line-number"]?.status shouldBe OptionStatus.INVALID

            // Inapplicable CLI options
            overrides["true-color"]?.status shouldBe OptionStatus.NOT_APPLICABLE
            overrides["lsp.display-messages"]?.status shouldBe OptionStatus.NOT_APPLICABLE

            // Ignored/unknown option
            overrides["non-existent-option"]?.status shouldBe OptionStatus.IGNORED

            // Config validation diagnostics
            val configResult = HelixConfigLoader.validateConfig(toml)
            configResult.errors.any { it.contains("scrolloff") }.shouldBeTrue()
            configResult.errors.any { it.contains("line-number") }.shouldBeTrue()
            configResult.errors.any { it.contains("non-existent-option") }.shouldBeTrue()
            // Inapplicable options should NOT generate warning diagnostics
            configResult.errors.any { it.contains("true-color") }.shouldBeFalse()
        } finally {
            tempFile.delete()
        }
    }

    fun testPrecedenceHierarchy() {
        val settings = HelixSettings.instance
        settings.searchSmartCase = true

        // 1. Built-in / Settings UI value
        HelixEffectiveSettings.searchSmartCase.shouldBeTrue()
        HelixEffectiveSettings.isOverridden("search.smart-case").shouldBeFalse()

        // 2. TOML Override
        val tempFile = File.createTempFile("helix-test-precedence", ".toml")
        try {
            val tomlOverride = HelixOptionOverride(
                key = "search.smart-case",
                value = false,
                rawValueString = "false",
                sourceFile = tempFile,
                lineNumber = 5,
                status = OptionStatus.APPLIED,
            )
            HelixEffectiveSettings.applyTomlOverrides(mapOf("search.smart-case" to tomlOverride))

            HelixEffectiveSettings.isOverridden("search.smart-case").shouldBeTrue()
            HelixEffectiveSettings.searchSmartCase.shouldBeFalse()
            // Verify non-destructive: HelixSettings persisted value is untouched
            settings.searchSmartCase.shouldBeTrue()

            // 3. Session override (:set-option) wins over TOML
            HelixEffectiveSettings.setSessionOverride("search.smart-case", true)
            HelixEffectiveSettings.isOverridden("search.smart-case").shouldBeTrue()
            HelixEffectiveSettings.searchSmartCase.shouldBeTrue()
            settings.searchSmartCase.shouldBeTrue()

            // Clear session override -> falls back to TOML
            HelixEffectiveSettings.clearSessionOverride("search.smart-case")
            HelixEffectiveSettings.searchSmartCase.shouldBeFalse()

            // Clear TOML overrides -> falls back to Settings UI
            HelixEffectiveSettings.clearTomlOverrides()
            HelixEffectiveSettings.isOverridden("search.smart-case").shouldBeFalse()
            HelixEffectiveSettings.searchSmartCase.shouldBeTrue()
        } finally {
            tempFile.delete()
        }
    }

    fun testEditorApplication() {
        myFixture.configureByText("test.txt", "line 1\nline 2\nline 3\n")
        val editor = myFixture.editor

        val toml = """
            [editor]
            scrolloff = 12
            cursorline = true
            rulers = [72, 100]
            soft-wrap.enable = true
            whitespace.render = "all"
            indent-guides.render = true
            line-number = "relative"
        """.trimIndent()

        val parsed = HelixTomlParser.parse(toml)
        val tempFile = File.createTempFile("helix-test-apply", ".toml")
        try {
            tempFile.writeText(toml)
            val overrides = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, tempFile)
            HelixEffectiveSettings.applyTomlOverrides(overrides)
            HelixEffectiveSettings.applyAllToEditor(editor)

            editor.settings.verticalScrollOffset shouldBe 12
            editor.settings.isCaretRowShown.shouldBeTrue()
            editor.settings.softMargins shouldBe listOf(72, 100)
            editor.settings.isUseSoftWraps.shouldBeTrue()
            editor.settings.isWhitespacesShown.shouldBeTrue()
            editor.settings.isIndentGuidesShown.shouldBeTrue()
            HelixEffectiveSettings.lineNumberMode shouldBe HelixLineNumberMode.RELATIVE
        } finally {
            tempFile.delete()
        }
    }

    fun testCursorShapesPerMode() {
        myFixture.configureByText("test.txt", "hello world")
        val editor = myFixture.editor

        HelixEffectiveSettings.setSessionOverride("cursor-shape.normal", HelixCursorShape.BLOCK)
        HelixEffectiveSettings.setSessionOverride("cursor-shape.insert", HelixCursorShape.BAR)
        HelixEffectiveSettings.setSessionOverride("cursor-shape.select", HelixCursorShape.UNDERLINE)

        HelixStateManager.updateCursor(editor, HelixMode.NORMAL)
        editor.caretModel.primaryCaret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BLOCK
        editor.caretModel.primaryCaret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BLOCK
        editor.settings.isBlockCursor.shouldBeTrue()

        HelixStateManager.updateCursor(editor, HelixMode.INSERT)
        editor.caretModel.primaryCaret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        editor.caretModel.primaryCaret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_BAR
        editor.settings.isBlockCursor.shouldBeFalse()

        HelixStateManager.updateCursor(editor, HelixMode.SELECT)
        editor.caretModel.primaryCaret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.UNDERSCORE
        editor.caretModel.primaryCaret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_UNDERLINE
        editor.settings.isBlockCursor.shouldBeFalse()

        // Hidden cursor shape test
        HelixEffectiveSettings.setSessionOverride("cursor-shape.insert", HelixCursorShape.HIDDEN)
        HelixStateManager.updateCursor(editor, HelixMode.INSERT)
        editor.caretModel.primaryCaret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        editor.caretModel.primaryCaret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN
        editor.settings.isBlockCursor.shouldBeFalse()

        // Multi-caret: newly added carets inherit the current mode visual attributes
        val state = HelixStateManager.getOrCreate(editor)
        state.setMode(HelixMode.INSERT)
        val secondCaret = editor.caretModel.addCaret(editor.offsetToVisualPosition(5))
        secondCaret.shouldNotBeNull()
        secondCaret.visualAttributes.shape shouldBe CaretVisualAttributes.Shape.BAR
        secondCaret.visualAttributes.thickness shouldBe HelixStateManager.THICKNESS_HIDDEN

        // Deactivation resets attributes
        HelixEditorEligibility.deactivate(editor)
        editor.caretModel.primaryCaret.visualAttributes shouldBe CaretVisualAttributes.getDefault()
    }

    fun testSearchSmartCaseAndWrapAround() {
        myFixture.configureByText("test.txt", "Apple apple APPLE")

        // Smart-case enabled: all lowercase is case-insensitive
        HelixEffectiveSettings.setSessionOverride("search.smart-case", true)
        val regexLower = HelixSearchActions.compileRegex("apple")
        regexLower.find("APPLE").shouldNotBeNull()

        // Smart-case enabled: uppercase present is case-sensitive
        val regexMixed = HelixSearchActions.compileRegex("Apple")
        regexMixed.find("apple").shouldBeNull()
        regexMixed.find("Apple").shouldNotBeNull()

        // Smart-case disabled: lowercase stays case-sensitive
        HelixEffectiveSettings.setSessionOverride("search.smart-case", false)
        val regexStrict = HelixSearchActions.compileRegex("apple")
        regexStrict.find("APPLE").shouldBeNull()

        // Wrap around test
        HelixEffectiveSettings.setSessionOverride("search.wrap-around", false)
        HelixEffectiveSettings.searchWrapAround.shouldBeFalse()
        HelixEffectiveSettings.setSessionOverride("search.wrap-around", true)
        HelixEffectiveSettings.searchWrapAround.shouldBeTrue()
    }

    fun testJumpLabelAlphabet() {
        HelixEffectiveSettings.setSessionOverride("jump-label-alphabet", "xyz")
        HelixEffectiveSettings.jumpLabelAlphabet shouldBe "xyz"

        val labels = HelixJumpToWord.generateLabels(3)
        labels shouldBe listOf("x", "y", "z")
    }

    fun testSetOptionRuntimeCommand() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        val success = HelixEditorOptions.setOption("scrolloff", "15", editor)
        success.shouldBeTrue()
        HelixEffectiveSettings.scrolloff shouldBe 15
        editor.settings.verticalScrollOffset shouldBe 15

        val invalid = HelixEditorOptions.setOption("scrolloff", "not_a_number", editor)
        invalid.shouldBeFalse()
    }

    fun testProjectLocalEditorOptionsPrecedence() {
        myFixture.configureByText("test.txt", "sample code line")
        val editor = myFixture.editor

        val basePath = project.basePath ?: error("Project basePath missing")
        val helixDir = File(basePath, ".helix")
        helixDir.mkdirs()
        val projectToml = File(helixDir, "intellij.toml")
        projectToml.writeText(
            """
            [editor]
            rulers = [80]
            soft-wrap.enable = true
            """.trimIndent(),
        )

        val tempGlobal = File.createTempFile("helix-global-options-", ".toml")
        tempGlobal.writeText(
            """
            [editor]
            rulers = [120]
            scrolloff = 5
            """.trimIndent(),
        )

        try {
            HelixConfigLoader.loadConfig(tempGlobal)
            HelixConfigLoader.loadProjectConfig(project, projectToml)

            // Project overrides global rulers [120] -> [80]
            HelixEffectiveSettings.getEffectiveRulers(project) shouldBe listOf(80)

            // Global rulers remain [120]
            HelixEffectiveSettings.getEffectiveRulers(null) shouldBe listOf(120)

            // Project inherits scrolloff 5 from global
            HelixEffectiveSettings.getEffectiveScrolloff(project) shouldBe 5

            // Project defines soft-wrap
            HelixEffectiveSettings.getEffectiveSoftWrap(project) shouldBe true
            HelixEffectiveSettings.getEffectiveSoftWrap(null).shouldBeNull()

            // Session override (:set-option) beats project TOML
            HelixEffectiveSettings.setSessionOption("rulers", listOf(100))
            HelixEffectiveSettings.getEffectiveRulers(project) shouldBe listOf(100)

            // Clear session override -> project TOML restored
            HelixEffectiveSettings.clearSessionOverride("rulers")
            HelixEffectiveSettings.getEffectiveRulers(project) shouldBe listOf(80)

            // Apply all to editor verifies editor settings
            HelixEffectiveSettings.applyAllToEditor(editor)
            editor.settings.softMargins shouldBe listOf(80)
            editor.settings.isUseSoftWraps.shouldBeTrue()
            editor.settings.verticalScrollOffset shouldBe 5
        } finally {
            projectToml.delete()
            helixDir.delete()
            tempGlobal.delete()
            HelixConfigLoader.unloadProjectConfig(project)
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testEscapeModeTomlParsingAndValidation() {
        val tempFile = File.createTempFile("helix-test-escape-opt", ".toml")
        try {
            val validToml = """
                [editor]
                escape-mode = "collapse-and-keep-primary"
            """.trimIndent()
            tempFile.writeText(validToml)
            val parsedValid = HelixTomlParser.parse(validToml)
            val validOverrides = HelixEditorOptions.evaluateTomlOptions(parsedValid.editorOptions, tempFile)
            validOverrides["escape-mode"]?.status shouldBe OptionStatus.APPLIED
            validOverrides["escape-mode"]?.value shouldBe HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY

            val aliasToml = """
                [editor]
                esc-mode = "progressive"
            """.trimIndent()
            val parsedAlias = HelixTomlParser.parse(aliasToml)
            val aliasOverrides = HelixEditorOptions.evaluateTomlOptions(parsedAlias.editorOptions, tempFile)
            aliasOverrides["escape-mode"]?.status shouldBe OptionStatus.APPLIED
            aliasOverrides["escape-mode"]?.value shouldBe HelixEscapeMode.PROGRESSIVE

            val invalidToml = """
                [editor]
                escape-mode = "invalid_escape_mode"
            """.trimIndent()
            val parsedInvalid = HelixTomlParser.parse(invalidToml)
            val invalidOverrides = HelixEditorOptions.evaluateTomlOptions(parsedInvalid.editorOptions, tempFile)
            invalidOverrides["escape-mode"]?.status shouldBe OptionStatus.INVALID

            val configResult = HelixConfigLoader.validateConfig(invalidToml)
            configResult.errors.any { it.contains("escape-mode") }.shouldBeTrue()
        } finally {
            tempFile.delete()
        }
    }

    fun testSetOptionEscapeModeRuntimeCommand() {
        myFixture.configureByText("test.txt", "test")
        val editor = myFixture.editor

        HelixEffectiveSettings.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD

        HelixEditorOptions.setOption("escape-mode", "progressive", editor).shouldBeTrue()
        HelixEffectiveSettings.escapeMode shouldBe HelixEscapeMode.PROGRESSIVE

        HelixEditorOptions.setOption("escape-mode", "collapse-and-keep-primary", editor).shouldBeTrue()
        HelixEffectiveSettings.escapeMode shouldBe HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY

        HelixEditorOptions.setOption("escape-mode", "helix", editor).shouldBeTrue()
        HelixEffectiveSettings.escapeMode shouldBe HelixEscapeMode.HELIX_STANDARD

        HelixEditorOptions.setOption("escape-mode", "unknown-mode", editor).shouldBeFalse()
    }

    fun testProjectLocalEscapeModePrecedence() {
        myFixture.configureByText("test.txt", "sample code line")

        val basePath = project.basePath ?: error("Project basePath missing")
        val helixDir = File(basePath, ".helix")
        helixDir.mkdirs()
        val projectToml = File(helixDir, "intellij.toml")
        projectToml.writeText(
            """
            [editor]
            escape-mode = "collapse-and-keep-primary"
            """.trimIndent(),
        )

        val tempGlobal = File.createTempFile("helix-global-escape-", ".toml")
        tempGlobal.writeText(
            """
            [editor]
            escape-mode = "progressive"
            """.trimIndent(),
        )

        try {
            HelixConfigLoader.loadConfig(tempGlobal)
            HelixConfigLoader.loadProjectConfig(project, projectToml)

            // Project overrides global progressive -> collapse-and-keep-primary
            HelixEffectiveSettings.getEffectiveEscapeMode(project) shouldBe
                HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY

            // Global escape-mode remains progressive
            HelixEffectiveSettings.getEffectiveEscapeMode(null) shouldBe HelixEscapeMode.PROGRESSIVE

            // Session override (:set-option) beats project TOML
            HelixEffectiveSettings.setSessionOption("escape-mode", HelixEscapeMode.HELIX_STANDARD)
            HelixEffectiveSettings.getEffectiveEscapeMode(project) shouldBe HelixEscapeMode.HELIX_STANDARD

            // Clear session override -> project TOML restored
            HelixEffectiveSettings.clearSessionOverride("escape-mode")
            HelixEffectiveSettings.getEffectiveEscapeMode(project) shouldBe
                HelixEscapeMode.COLLAPSE_AND_KEEP_PRIMARY
        } finally {
            projectToml.delete()
            helixDir.delete()
            tempGlobal.delete()
            HelixConfigLoader.unloadProjectConfig(project)
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testSaveHooksOptionParsingAndPrecedence() {
        val toml = """
            [editor]
            insert-final-newline = true
            trim-trailing-whitespace = true
        """.trimIndent()
        val parsed = HelixTomlParser.parse(toml)
        val tempFile = File.createTempFile("helix-save-opts-", ".toml")
        try {
            tempFile.writeText(toml)
            val overrides = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, tempFile)
            overrides["insert-final-newline"]?.status shouldBe OptionStatus.APPLIED
            overrides["insert-final-newline"]?.value shouldBe true
            overrides["trim-trailing-whitespace"]?.status shouldBe OptionStatus.APPLIED
            overrides["trim-trailing-whitespace"]?.value shouldBe true

            val invalidToml = """
                [editor]
                insert-final-newline = "maybe"
                trim-trailing-whitespace = "sometimes"
            """.trimIndent()
            val invalidParsed = HelixTomlParser.parse(invalidToml)
            val invalidOverrides = HelixEditorOptions.evaluateTomlOptions(invalidParsed.editorOptions, tempFile)
            invalidOverrides["insert-final-newline"]?.status shouldBe OptionStatus.INVALID
            invalidOverrides["trim-trailing-whitespace"]?.status shouldBe OptionStatus.INVALID

            HelixEffectiveSettings.applyTomlOverrides(overrides)
            HelixEffectiveSettings.getEffectiveInsertFinalNewline(project) shouldBe true
            HelixEffectiveSettings.getEffectiveTrimTrailingWhitespace(project) shouldBe true

            HelixEditorOptions.setOption("insert-final-newline", "false").shouldBeTrue()
            HelixEffectiveSettings.getEffectiveInsertFinalNewline(project) shouldBe false

            HelixEffectiveSettings.clearSessionOverride("insert-final-newline")
            HelixEffectiveSettings.getEffectiveInsertFinalNewline(project) shouldBe true
        } finally {
            tempFile.delete()
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testInsertFinalNewlineAndTrimTrailingWhitespaceOnSave() {
        val psiFile = myFixture.configureByText("save_hooks.txt", "line one   \nline two\t  ")
        val doc = myFixture.getDocument(psiFile)
        val docManager = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance()

        // Unset -> save does not alter whitespace or final newline
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            doc.setText("line one   \nline two\t  ")
        }
        docManager.saveDocument(doc)
        doc.text shouldBe "line one   \nline two\t  "

        // Enable both via :set-option -> save strips trailing whitespace and appends final newline
        HelixEditorOptions.setOption("trim-trailing-whitespace", "true").shouldBeTrue()
        HelixEditorOptions.setOption("insert-final-newline", "true").shouldBeTrue()
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            doc.setText("alpha   \nbeta\t  \ngamma  ")
        }
        docManager.saveDocument(doc)
        doc.text shouldBe "alpha\nbeta\ngamma\n"

        // Existing final newline is not duplicated
        docManager.saveDocument(doc)
        doc.text shouldBe "alpha\nbeta\ngamma\n"

        // Empty file stays empty
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            doc.setText("")
        }
        docManager.saveDocument(doc)
        doc.text shouldBe ""
    }

    fun testTextWidthOptionAndRightMargin() {
        myFixture.configureByText("textwidth.txt", "some sample content")
        val editor = myFixture.editor

        val toml = """
            [editor]
            text-width = 72
        """.trimIndent()
        val parsed = HelixTomlParser.parse(toml)
        val tempFile = File.createTempFile("helix-text-width-", ".toml")
        try {
            tempFile.writeText(toml)
            val overrides = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, tempFile)
            overrides["text-width"]?.status shouldBe OptionStatus.APPLIED
            overrides["text-width"]?.value shouldBe 72

            val invalidParsed = HelixTomlParser.parse("[editor]\ntext-width = 0")
            val invalidOverrides = HelixEditorOptions.evaluateTomlOptions(invalidParsed.editorOptions, tempFile)
            invalidOverrides["text-width"]?.status shouldBe OptionStatus.INVALID

            HelixEffectiveSettings.applyTomlOverrides(overrides)
            HelixEffectiveSettings.applyAllToEditor(editor)
            editor.settings.getRightMargin(project) shouldBe 72

            HelixEditorOptions.setOption("text-width", "100", editor).shouldBeTrue()
            HelixEffectiveSettings.getEffectiveTextWidth(project) shouldBe 100
            editor.settings.getRightMargin(project) shouldBe 100

            HelixEditorOptions.setOption("text-width", "0", editor).shouldBeFalse()
        } finally {
            tempFile.delete()
            HelixEffectiveSettings.clearAllOverrides()
        }
    }

    fun testCursorcolumnOptionAndHighlighterLifecycle() {
        myFixture.configureByText("cursorcolumn.txt", "0123456789\nabcdefghij")
        val editor = myFixture.editor
        HelixStateManager.getOrCreate(editor)

        val toml = """
            [editor]
            cursorcolumn = true
        """.trimIndent()
        val tempFile = File.createTempFile("helix-cursorcolumn-", ".toml")
        try {
            tempFile.writeText(toml)
            val parsed = HelixTomlParser.parse(toml)
            val overrides = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, tempFile)
            overrides["cursorcolumn"]?.status shouldBe OptionStatus.APPLIED
            overrides["cursorcolumn"]?.value shouldBe true

            val invalidParsed = HelixTomlParser.parse("[editor]\ncursorcolumn = \"not-bool\"")
            HelixEditorOptions.evaluateTomlOptions(
                invalidParsed.editorOptions,
                tempFile,
            )["cursorcolumn"]?.status shouldBe
                OptionStatus.INVALID

            // Initially disabled
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(editor).shouldBeFalse()

            // Enabling activates highlighter at current caret column
            HelixEffectiveSettings.applyTomlOverrides(overrides)
            HelixEffectiveSettings.applyAllToEditor(editor)
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(editor).shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.getActiveVisualColumn(editor) shouldBe 0

            // Moving caret updates tracked column
            editor.caretModel.primaryCaret.moveToOffset(5)
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.getActiveVisualColumn(editor) shouldBe 5

            // Disabling via :set-option clears highlighter cleanly
            HelixEditorOptions.setOption("cursorcolumn", "false", editor).shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(editor).shouldBeFalse()

            // Re-enable then deactivate Helix clears highlighter cleanly
            HelixEditorOptions.setOption("cursorcolumn", "true", editor).shouldBeTrue()
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(editor).shouldBeTrue()
            HelixEditorEligibility.deactivate(editor)
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.hasActiveHighlight(editor).shouldBeFalse()
        } finally {
            tempFile.delete()
            HelixEffectiveSettings.clearAllOverrides()
            jp.titze.intellij.helix.ui.HelixCursorColumnHighlighter.clear(editor)
        }
    }

    fun testBufferlineModesAndMultipleTabVisibility() {
        val ui = com.intellij.ide.ui.UISettings.getInstance()
        val originalPlacement = ui.editorTabPlacement
        try {
            ui.editorTabPlacement = javax.swing.SwingConstants.TOP

            val file1 = myFixture.configureByText("buf1.txt", "one")
            val editor1 = myFixture.editor

            // bufferline = "multiple" hides tabs when <= 1 tab is open
            HelixEditorOptions.setOption("bufferline", "multiple", editor1).shouldBeTrue()
            HelixEffectiveSettings.getEffectiveBufferline(project) shouldBe "multiple"
            ui.editorTabPlacement shouldBe com.intellij.ide.ui.UISettings.TABS_NONE

            // Opening a second tab reveals tabs again
            val file2 = myFixture.configureByText("buf2.txt", "two")
            HelixEffectiveSettings.applyBufferline(project)
            ui.editorTabPlacement shouldBe javax.swing.SwingConstants.TOP

            // Closing second tab hides tabs again
            com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).closeFile(file2.virtualFile)
            HelixEffectiveSettings.applyBufferline(project)
            ui.editorTabPlacement shouldBe com.intellij.ide.ui.UISettings.TABS_NONE

            // bufferline = "always" keeps tabs visible even with 1 tab; "never" always hides them
            HelixEditorOptions.setOption("bufferline", "always", editor1).shouldBeTrue()
            ui.editorTabPlacement shouldBe javax.swing.SwingConstants.TOP

            HelixEditorOptions.setOption("bufferline", "never", editor1).shouldBeTrue()
            ui.editorTabPlacement shouldBe com.intellij.ide.ui.UISettings.TABS_NONE

            // Ensure file1 reference stays valid
            file1.shouldNotBeNull()
        } finally {
            HelixEffectiveSettings.clearAllOverrides()
            ui.editorTabPlacement = originalPlacement
        }
    }

    fun testGitBlameLineOptionAndAliases() {
        val original = HelixSettings.instance.gitBlameLine
        try {
            HelixSettings.instance.gitBlameLine = false
            HelixEffectiveSettings.gitBlameLine.shouldBeFalse()

            val parsed = HelixTomlParser.parse(
                """
                [editor]
                git-blame-line = true
                """.trimIndent(),
            )
            val evaluated = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, null)
            evaluated["git-blame-line"]?.value shouldBe true
            HelixEffectiveSettings.setTomlOverrides(evaluated)
            HelixEffectiveSettings.gitBlameLine.shouldBeTrue()

            HelixEditorOptions.findDefinition("git-blame")?.key shouldBe "git-blame-line"
            HelixEditorOptions.findDefinition("blame-line")?.key shouldBe "git-blame-line"
            HelixEditorOptions.setOption("git-blame-line", "false", myFixture.editor).shouldBeTrue()
            HelixEffectiveSettings.gitBlameLine.shouldBeFalse()
        } finally {
            HelixEffectiveSettings.clearAllOverrides()
            HelixSettings.instance.gitBlameLine = original
        }
    }

    fun testEditorInlineTableOptionsValidAndApplied() {
        val toml = """
            [editor]
            soft-wrap = { enable = true }
            indent-guides = { render = true }
        """.trimIndent()
        val parsed = HelixTomlParser.parse(toml)
        val evaluated = HelixEditorOptions.evaluateTomlOptions(parsed.editorOptions, null)
        evaluated["soft-wrap.enable"]?.status shouldBe OptionStatus.APPLIED
        evaluated["soft-wrap.enable"]?.value shouldBe true
        evaluated["indent-guides.render"]?.status shouldBe OptionStatus.APPLIED
        evaluated["indent-guides.render"]?.value shouldBe true
        evaluated.values.none { it.status == OptionStatus.INVALID }.shouldBeTrue()

        val validation = HelixConfigLoader.validateConfig(toml)
        validation.errors.isEmpty().shouldBeTrue()
    }
}
