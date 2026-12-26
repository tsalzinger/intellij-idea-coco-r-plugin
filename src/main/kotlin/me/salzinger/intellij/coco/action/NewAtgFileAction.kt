package me.salzinger.intellij.coco.action

import com.intellij.ide.actions.CreateFileAction
import com.intellij.ide.fileTemplates.FileTemplateUtil
import com.intellij.ide.fileTemplates.impl.CustomFileTemplate
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiElement
import me.salzinger.intellij.coco.CocoIcons
import java.util.function.Supplier

private val NEW_ATG_FILE_TEMPLATE =
    """
// Set the name of your grammar here (and at the end of this grammar):
COMPILER ${'$'}NAME

// Add auxiliary methods and declaration here.


// If you want your generated compiler case insensitive add the
// keyword IGNORECASE here.


CHARACTERS
// Add character set declarations here.
// Examples:
//   letter = 'A'..'Z' + 'a'..'z'.
//   digit = "0123456789".
//   cr = '\r'.
//   lf = '\n'.


TOKENS
// Add token declarations here.
// Example:
//   ident = letter {letter | digit}.
//   number = digit {digit}.


PRAGMAS
// Add pragma declarations here.
// Example:
//   switch = '${'$'}' { digit | letter }. (. Optional semantic action .)


// Add comments here.
// Example for a multi-line block comment:
//   COMMENTS FROM "/*" TO "*/" NESTED
// Example for a single line comment:
//   COMMENTS FROM "//" TO lf


// Set the ignored characters (whitespaces) here, the blank character is
// ignored by default.
// Example, add line breaks to the ignore set.
//   IGNORE cr + lf


PRODUCTIONS

// Add your productions here, one must have the same name as the grammar,
// it will be the start symbol (entry point of your compiler).
// Example:
//   ${'$'}NAME = "BEGIN" { Statement } "END".
//   Statement = ident "=" number { "+" number } .

${'$'}NAME=
.

// End of your compiler specification, make sure the name here matches
// the grammar name at the start of this grammar.
END ${'$'}NAME.
    """.trimIndent()

class NewAtgFileAction : CreateFileAction(
    Supplier { "Cocol/R ATG File" },
    Supplier { "Create new Cocol/R ATG File" },
    Supplier { CocoIcons.FILE },
) {

    override fun invokeDialog(project: Project, psiDirectory: PsiDirectory): Array<PsiElement> {
        val validator = AtgEnsuringValidator(project, psiDirectory)

        return if (ApplicationManager.getApplication().isUnitTestMode) {
            validator.create("test")
        } else {
            Messages.showInputDialog(
                project,
                "Enter a new file name:",
                "New Cocol/R ATG File",
                templatePresentation.icon,
                null,
                validator,
            )
            validator.createdElements
        }
    }

    private fun ensureAtgFileEnding(fileName: String?): String? {
        return if (fileName != null && !fileName.lowercase().endsWith(".atg")) {
            "$fileName.ATG"
        } else {
            fileName
        }
    }

    @Throws(Exception::class)
    override fun create(fileName: String, psiDirectory: PsiDirectory): Array<PsiElement> {
        val compilerName = fileName.removeSuffix(".ATG").removeSuffix(".atg").replaceFirstChar { it.titlecase() }

        // TODO - replace with registered file template
        val customFileTemplate = CustomFileTemplate("Cocol/R", "ATG")
        customFileTemplate.text = NEW_ATG_FILE_TEMPLATE

        val properties = mutableMapOf<String?, Any>(Pair("NAME", compilerName))
        return arrayOf(
            FileTemplateUtil.createFromTemplate(
                customFileTemplate,
                fileName,
                properties,
                psiDirectory,
                null,
            ),
        )
    }

    private inner class AtgEnsuringValidator constructor(project: Project, psiDirectory: PsiDirectory) :
        CreateFileAction.MyValidator(project, psiDirectory) {

        @Throws(Exception::class)
        override fun create(fileName: String): Array<PsiElement> {
            return super.create(ensureAtgFileEnding(fileName)!!)
        }

        override fun checkInput(fileName: String): Boolean {
            return super.checkInput(ensureAtgFileEnding(fileName)!!)
        }

        override fun canClose(fileName: String): Boolean {
            return super.canClose(ensureAtgFileEnding(fileName)!!)
        }
    }
}
