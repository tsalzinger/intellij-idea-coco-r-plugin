package me.salzinger.intellij.coco.action

import com.intellij.compiler.ProblemsView
import com.intellij.notification.Notification
import com.intellij.notification.Notifications
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.compiler.CompileScope
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.pom.Navigatable
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.builders.JavaModuleFixtureBuilder
import com.intellij.testFramework.fixtures.JavaCodeInsightFixtureTestCase
import com.intellij.testFramework.replaceService
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.UUID
import kotlin.io.path.createDirectories
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Coco/R reads and writes files directly, so this needs a project on disk. */
class CocoRActionTest : JavaCodeInsightFixtureTestCase() {

    private val action = CocoRAction()
    private val messages: MutableList<String> = Collections.synchronizedList(mutableListOf())

    override fun tuneFixture(moduleBuilder: JavaModuleFixtureBuilder<*>) {
        // The generated code is checked for errors, which needs the Java class library.
        // Indexing a complete JDK takes a lot of memory, so only add the packages used by the frame files.
        val classes = FileUtil.createTempDirectory("java", null).toPath()
        for (packageName in listOf("java/io", "java/lang", "java/util")) {
            val target = classes.resolve(packageName).createDirectories()
            Path.of(URI("jrt:/java.base/$packageName"))
                .listDirectoryEntries("*.class")
                .forEach { Files.copy(it, target.resolve(it.name)) }
        }
        moduleBuilder.addLibrary("java", classes.toString())
    }

    override fun setUp() {
        super.setUp()
        // tests run background tasks synchronously on the UI thread by default
        System.setProperty(IGNORE_HEADLESS, "true")
        project.replaceService(ProblemsView::class.java, RecordingProblemsView(), testRootDisposable)
    }

    override fun tearDown() {
        try {
            System.clearProperty(IGNORE_HEADLESS)
        } finally {
            super.tearDown()
        }
    }

    override fun getTestDataPath() = "src/test/resources/me/salzinger/intellij/coco"

    private fun addGrammar(production: String): VirtualFile {
        return myFixture.addFileToProject(
            "demo/Demo.ATG",
            """
            COMPILER Demo
            PRODUCTIONS
              Demo = $production .
            END Demo.
            """.trimIndent(),
        ).virtualFile
    }

    private fun addFrames() {
        myFixture.copyFileToProject("Parser.frame")
        myFixture.copyFileToProject("Scanner.frame")
    }

    private fun run(file: VirtualFile) {
        val context = SimpleDataContext.builder()
            .add(CommonDataKeys.PROJECT, project)
            .add(CommonDataKeys.VIRTUAL_FILE_ARRAY, arrayOf(file))
            .build()
        val event = TestActionEvent.createTestEvent(action, context)
        action.update(event)
        assertTrue(event.presentation.isEnabledAndVisible)
        action.actionPerformed(event)
    }

    private fun runToCompletion(file: VirtualFile) {
        run(file)
        // the last message is always the summary
        PlatformTestUtil.waitWithEventsDispatching("Coco/R did not finish", { messages.any { "completed" in it } }, 30)
    }

    private fun generated(name: String): String? {
        return myFixture.tempDirFixture.getFile("demo/$name")?.let { VfsUtil.loadText(it) }
    }

    fun testGeneratesScannerAndParser() {
        addFrames()
        runToCompletion(addGrammar("\"a\" (. int value = 1; .)"))

        assertTrue(generated("Scanner.java")!!.contains("package demo;"))
        assertTrue(generated("Parser.java")!!.contains("int value = 1;"))
        assertEquals(listOf("Coco/R Compiler for 'Demo.ATG'  completed successfully"), messages)
    }

    fun testMissingFrameIsReportedOnce() {
        val notifications = Collections.synchronizedList(mutableListOf<String>())
        project.messageBus.connect(testRootDisposable).subscribe(
            Notifications.TOPIC,
            object : Notifications {
                override fun notify(notification: Notification) {
                    notifications.add(notification.content)
                }
            },
        )
        myFixture.copyFileToProject("Parser.frame")
        run(addGrammar("\"a\""))

        PlatformTestUtil.waitWithEventsDispatching("No notification", { notifications.isNotEmpty() }, 30)
        assertEquals(listOf("Scanner.frame not found!"), notifications)
        assertNull(generated("Parser.java"))
    }

    fun testInvalidGrammar() {
        addFrames()
        runToCompletion(addGrammar("Missing"))

        assertNull(generated("Parser.java"))
        assertTrue(messages.toString(), messages.first().contains("Missing"))
    }

    fun testErrorsInSemanticActions() {
        addFrames()
        runToCompletion(addGrammar("\"a\" (. int value = \"text\"; .)"))

        assertTrue(generated("Parser.java")!!.contains("int value = \"text\";"))
        assertTrue(messages.toString(), messages.first().contains("Incompatible types"))
    }

    private inner class RecordingProblemsView : ProblemsView(project) {
        override fun addMessage(
            type: Int,
            text: Array<String>,
            groupName: String?,
            navigatable: Navigatable?,
            exportTextPrefix: String?,
            rendererTextPrefix: String?,
            sessionId: UUID,
        ) {
            messages.add(text.joinToString("\n"))
        }

        override fun clearOldMessages(scope: CompileScope?, currentSessionId: UUID) = Unit
        override fun setProgress(text: String, fraction: Float) = Unit
        override fun setProgress(text: String) = Unit
        override fun clearProgress() = Unit
    }

    private companion object {
        const val IGNORE_HEADLESS = "intellij.progress.task.ignoreHeadless"
    }
}
