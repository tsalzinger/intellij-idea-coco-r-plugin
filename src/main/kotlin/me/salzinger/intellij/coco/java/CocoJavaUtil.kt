package me.salzinger.intellij.coco.java

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInsight.daemon.impl.HighlightInfo
import com.intellij.codeInsight.daemon.impl.MainPassesRunner
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.profile.codeInspection.InspectionProjectProfileManager
import com.intellij.psi.JavaDirectoryService
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiFile
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.PsiTreeUtil
import me.salzinger.intellij.coco.psi.CocoFile
import java.util.Optional

private val JAVA_ERRORS = Key.create<List<HighlightInfo>>("me.salzinger.intellij.coco.javaErrors")

/**
 * @author Thomas Salzinger [tsalzinger@gmail.com](mailto:tsalzinger@gmail.com)
 */
object CocoJavaUtil {

    fun getDeclaredPackage(file: PsiFile): String? {
        return PsiTreeUtil.findChildOfType(
            file,
            me.salzinger.intellij.coco.psi.CocoDirectives::class.java,
        )?.directiveList?.find {
            it.directiveName.text == "\$package"
        }?.directiveValue?.text
    }

    fun getTargetPackage(file: PsiFile): Optional<String> {
        if (file !is CocoFile) {
            return Optional.empty()
        }

        val declaredPackage = getDeclaredPackage(file)

        return Optional.ofNullable(declaredPackage ?: file.containingDirectory.toPackageName())
    }

    fun getParserClass(file: PsiFile): PsiClass? {
        val javaPsiFacade = JavaPsiFacade.getInstance(file.project)

        val parserClassName = "${getTargetPackage(file).map { if (it.isEmpty()) it else "$it." }.orElse("")}Parser"
        return javaPsiFacade.findClass(parserClassName, GlobalSearchScope.allScope(javaPsiFacade.project))
    }

    fun getJavaErrors(file: PsiFile): List<HighlightInfo> {
        return file.getUserData(JAVA_ERRORS).orEmpty()
    }

    /**
     * Finds the errors in the generated parser and remembers them for [getJavaErrors].
     *
     * This has to be called in a background task without a read lock.
     */
    fun analyzeJavaErrors(cocoFile: CocoFile, parserFile: VirtualFile): List<HighlightInfo> {
        val project = cocoFile.project
        DumbService.getInstance(project).waitForSmartMode()

        val inspectionProfile = InspectionProjectProfileManager.getInstance(project).currentProfile
        val errors = MainPassesRunner(project, "Analyzing generated parser code", inspectionProfile)
            .runMainPasses(listOf(parserFile), HighlightSeverity.ERROR)
            .values
            .flatten()
            .filter { it.severity == HighlightSeverity.ERROR }

        cocoFile.putUserData(JAVA_ERRORS, errors)
        DaemonCodeAnalyzer.getInstance(project).restart(cocoFile, "Coco/R generated a new parser")
        return errors
    }

    private fun PsiDirectory?.toPackageName(): String? {
        return if (this == null) {
            null
        } else {
            JavaDirectoryService.getInstance().getPackage(this)?.qualifiedName
        }
    }
}
