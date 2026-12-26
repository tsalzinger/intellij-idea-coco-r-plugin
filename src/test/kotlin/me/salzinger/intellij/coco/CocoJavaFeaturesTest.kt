package me.salzinger.intellij.coco

import com.intellij.lang.java.JavaLanguage
import com.intellij.openapi.editor.impl.DocumentMarkupModel
import com.intellij.testFramework.fixtures.LightJavaCodeInsightFixtureTestCase
import me.salzinger.intellij.coco.settings.CocoConfiguration
import me.salzinger.intellij.coco.settings.CocoInjectionMode

class CocoJavaFeaturesTest : LightJavaCodeInsightFixtureTestCase() {

    override fun tearDown() {
        try {
            CocoConfiguration.saveSettings(project, CocoConfiguration.State())
        } finally {
            super.tearDown()
        }
    }

    private fun injectedLanguage(mode: CocoInjectionMode): Any? {
        CocoConfiguration.saveSettings(project, CocoConfiguration.State(mode))
        myFixture.configureByText(
            "Demo$mode.ATG",
            """
            COMPILER Demo$mode
            PRODUCTIONS
              Demo$mode = "a" (. int val<caret>ue = 1; .) .
            END Demo$mode.
            """.trimIndent(),
        )
        return myFixture.file.language
    }

    fun testSimpleInjection() {
        assertEquals(JavaLanguage.INSTANCE, injectedLanguage(CocoInjectionMode.SIMPLE))
    }

    fun testAdvancedInjection() {
        assertEquals(JavaLanguage.INSTANCE, injectedLanguage(CocoInjectionMode.ADVANCED))
    }

    fun testInjectedCodeHasNoBackground() {
        for (mode in listOf(CocoInjectionMode.SIMPLE, CocoInjectionMode.ADVANCED)) {
            injectedLanguage(mode)
            // move out of the Java code, to highlight the whole grammar
            myFixture.editor.caretModel.moveToOffset(0)
            assertContainsElements(myFixture.doHighlighting().map { it.text }, "int")

            val scheme = myFixture.editor.colorsScheme
            val highlighters = DocumentMarkupModel.forDocument(myFixture.editor.document, project, true).allHighlighters
            assertNotEmpty(highlighters.toList())
            assertEmpty(highlighters.mapNotNull { it.getTextAttributes(scheme)?.backgroundColor })
        }
    }

    fun testDisabledInjection() {
        assertEquals(CocoLanguage.INSTANCE, injectedLanguage(CocoInjectionMode.DISABLED))
    }
}
