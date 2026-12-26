package me.salzinger.intellij.coco.action

import com.intellij.compiler.CompilerMessageImpl
import com.intellij.openapi.compiler.CompilerMessage
import com.intellij.openapi.compiler.CompilerMessageCategory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import java.util.UUID

class CocoCompilerContext(val project: Project, val inputFile: VirtualFile, val executionId: UUID) {
    val compilerMessages: MutableList<CompilerMessage> = mutableListOf()

    val warningsCount: Int
        get() = compilerMessages.count { it.category == CompilerMessageCategory.WARNING }

    val errorsCount: Int
        get() = compilerMessages.count { it.category == CompilerMessageCategory.ERROR }

    @JvmOverloads
    fun addCompilerMessage(category: CompilerMessageCategory, message: String, row: Int = -1, col: Int = -1) {
        compilerMessages.add(CompilerMessageImpl(project, category, message.trim(), inputFile, row, col, null))
    }
}
