package me.salzinger.intellij.coco

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.options.Configurable
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.EditorTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.ColorUtil
import me.salzinger.intellij.coco.psi.CocoFile
import me.salzinger.intellij.coco.psi.CocoSetDecl
import me.salzinger.intellij.coco.psi.CocoTypes
import me.salzinger.intellij.coco.settings.CocoConfiguration
import me.salzinger.intellij.coco.settings.CocoInjectionMode
import me.salzinger.intellij.coco.settings.CocoSettingsConfigurable
import me.salzinger.intellij.coco.symbolcontributor.CocoChooseByNameCharacterContributor
import me.salzinger.intellij.coco.symbolcontributor.CocoChooseByNameProductionContributor
import me.salzinger.intellij.coco.symbolcontributor.CocoChooseByNameTokenContributor

class CocoEditorFeaturesTest : BasePlatformTestCase() {

    override fun getTestDataPath() = "src/test/resources/me/salzinger/intellij/coco"

    private val grammar = """
        COMPILER Demo
        CHARACTERS
          digit = "0123456789".
        TOKENS
          number = digit {digit}.
        PRODUCTIONS
          Demo = Item { Item }.
          Item = number.
        END Demo.
    """.trimIndent()

    fun testParsesExampleGrammars() {
        for (name in listOf("Taste.ATG", "Coco.ATG", "Java.ATG")) {
            // the fixture returns the injected Java file, if there is one at the caret
            val file = InjectedLanguageManager.getInstance(project).getTopLevelFile(myFixture.configureByFile(name))
            assertInstanceOf(file, CocoFile::class.java)
            val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            assertEmpty(name, errors.map { "${it.textOffset}: ${it.errorDescription}" })
        }
    }

    fun testValidGrammarHasNoErrors() {
        myFixture.configureByText("Demo.ATG", grammar)
        assertEmpty(myFixture.doHighlighting(HighlightSeverity.WARNING).map { it.description })
    }

    fun testReportsUnresolvedAndUnused() {
        myFixture.configureByText("Demo.ATG", grammar.replace("Item { Item }", "Missing"))
        assertContainsElements(
            myFixture.doHighlighting(HighlightSeverity.WARNING).map { it.description },
            "Unresolved Token or Production 'Missing'",
            "Production 'Item' is never used",
        )
    }

    fun testNothingIsFoldedInitially() {
        myFixture.configureByText("Demo.ATG", grammar)
        EditorTestUtil.buildInitialFoldingsInBackground(myFixture.editor)

        val regions = myFixture.editor.foldingModel.allFoldRegions.toList()
        assertContainsElements(regions.map { it.placeholderText }, "PRODUCTIONS (2) ...")
        assertEmpty(regions.filter { !it.isExpanded }.map { it.placeholderText })
    }

    fun testSemanticActionDelimitersAreRed() {
        val schemes = EditorColorsManager.getInstance().allSchemes
        assertTrue(schemes.any { ColorUtil.isDark(it.defaultBackground) })
        for (token in listOf(CocoTypes.SEM_ACTION_START, CocoTypes.SEM_ACTION_END)) {
            val key = CocoSyntaxHighlighter().getTokenHighlights(token).single()
            for (scheme in schemes) {
                val expected = if (ColorUtil.isDark(scheme.defaultBackground)) "f75464" else "cc0000"
                assertEquals(scheme.name, expected, scheme.getAttributes(key).foregroundColor?.let(ColorUtil::toHex))
            }
        }
    }

    fun testGoToDeclaration() {
        myFixture.configureByText("Demo.ATG", grammar.replace("digit {digit}", "digit {di<caret>git}"))
        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertEquals("digit", assertInstanceOf(target, CocoSetDecl::class.java).name)
    }

    fun testRenameProduction() {
        myFixture.configureByText("Demo.ATG", grammar.replace("  Item = number", "  It<caret>em = number"))
        myFixture.renameElementAtCaret("Entry")
        myFixture.checkResult(grammar.replace("Item", "Entry"))
    }

    fun testCompletion() {
        myFixture.configureByText("Demo.ATG", grammar.replace("Item { Item }", "<caret>"))
        myFixture.completeBasic()
        assertContainsElements(myFixture.lookupElementStrings.orEmpty(), "Item", "number")
    }

    fun testStructureView() {
        myFixture.configureByText("Demo.ATG", grammar)
        myFixture.testStructureView { view ->
            val children = view.treeModel.root.children.map { it.presentation.presentableText }
            assertContainsElements(children, "Demo", "Scanner Specification", "Productions (2)")
        }
    }

    fun testRegisteredFileType() {
        assertSame(CocoFileType.INSTANCE, FileTypeManager.getInstance().getFileTypeByFileName("Demo.ATG"))
    }

    fun testGoToSymbol() {
        myFixture.configureByText("Demo.ATG", grammar)
        for ((contributor, name) in listOf(
            CocoChooseByNameCharacterContributor() to "digit",
            CocoChooseByNameTokenContributor() to "number",
            CocoChooseByNameProductionContributor() to "Item",
        )) {
            assertContainsElements(contributor.getNames(project, false).toList(), name)
            assertSize(1, contributor.getItemsByName(name, name, project, false))
        }
    }

    fun testSettingsPage() {
        val configurable: Configurable = CocoSettingsConfigurable(project)
        try {
            assertNotNull(configurable.createComponent())
            configurable.reset()
            assertFalse(configurable.isModified)
            CocoConfiguration.saveSettings(project, CocoConfiguration.State(CocoInjectionMode.ADVANCED))
            assertTrue(configurable.isModified)
            configurable.apply()
            assertEquals(CocoInjectionMode.SIMPLE, CocoConfiguration.getSettings(project).injectionMode)
        } finally {
            configurable.disposeUIResources()
            CocoConfiguration.saveSettings(project, CocoConfiguration.State())
        }
    }
}
