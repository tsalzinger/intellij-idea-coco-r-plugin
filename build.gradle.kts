import org.jetbrains.changelog.Changelog
import org.jetbrains.changelog.markdownToHTML
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    // https://kotlinlang.org/docs/gradle.html
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    // https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
    id("org.jetbrains.intellij.platform") version "2.20.1"
    id("org.jetbrains.intellij.platform.grammarkit") version "2.20.1"
    // https://github.com/JetBrains/gradle-changelog-plugin
    id("org.jetbrains.changelog") version "2.5.0"
    // https://github.com/JLLeitschuh/ktlint-gradle
    id("org.jlleitschuh.gradle.ktlint") version "15.0.1"
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()

    // Coco/R is not available in a Maven repository, only as https://ssw.jku.at/Research/Projects/Coco/Java/Coco.jar
    exclusiveContent {
        forRepository {
            ivy("https://ssw.jku.at/Research/Projects/Coco/Java") {
                patternLayout { artifact("[module].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeModule("at.jku.ssw", "Coco") }
    }

    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    // The download is not versioned, so check regularly whether it changed
    implementation("at.jku.ssw:Coco:latest@jar") {
        isChanging = true
    }
    testImplementation("junit:junit:4.13.2")

    intellijPlatform {
        // An installed IDE can be used instead of downloading one, see gradle.properties
        val platformLocalPath = providers.gradleProperty("platformLocalPath").orNull
        if (platformLocalPath != null) {
            local(platformLocalPath)
        } else {
            intellijIdea(providers.gradleProperty("platformVersion"))
        }
        bundledPlugin("com.intellij.java")

        pluginVerifier()
        testFramework(TestFrameworkType.Platform)
        testFramework(TestFrameworkType.Plugin.Java)
    }
}

// The Java toolchain defaults to the version required by the IntelliJ Platform

sourceSets {
    main {
        java {
            srcDir(tasks.generateLexer)
            srcDir(tasks.generateParser)
        }
    }
}

intellijPlatform {
    projectName = "Coco-R"

    pluginConfiguration {
        version = providers.gradleProperty("pluginVersion")

        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            // no upper bound, incompatible versions can be excluded on the JetBrains Marketplace
            untilBuild = provider { null }
        }

        // Extract the <!-- Plugin description --> section from README.md
        description = providers.fileContents(layout.projectDirectory.file("README.md")).asText.map {
            val start = "<!-- Plugin description -->"
            val end = "<!-- Plugin description end -->"
            if (start !in it || end !in it) {
                throw GradleException("Plugin description section not found in README.md:\n$start ... $end")
            }
            markdownToHTML(it.substringAfter(start).substringBefore(end).trim())
        }

        changeNotes = provider {
            changelog.renderItem(
                (changelog.getOrNull(version.get()) ?: changelog.getUnreleased()).withHeader(false),
                Changelog.OutputType.HTML,
            )
        }
    }

    pluginVerification {
        freeArgs = listOf(
            // The plugin id contains "intellij", but it can't be changed without breaking updates
            "-mute",
            "TemplateWordInPluginId",
            // All dependencies are bundled with the IDE, so don't look for them on the JetBrains Marketplace
            "-offline",
        )
        ides {
            current()
        }
    }
}

tasks {
    generateLexer {
        sourceFile = file("src/main/kotlin/me/salzinger/intellij/coco/Coco.flex")
    }

    generateParser {
        sourceFile = file("src/main/resources/me/salzinger/intellij/coco/Coco.bnf")
    }
}
