package me.salzinger.intellij.coco.settings

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.listCellRenderer.textListCellRenderer
import com.intellij.ui.layout.selectedValueIs

class CocoSettingsConfigurable(private val project: Project) : BoundConfigurable("Coco/R") {

    override fun createPanel(): DialogPanel {
        return panel {
            lateinit var injectionModes: ComboBox<CocoInjectionMode>

            row("Java language injection mode:") {
                injectionModes = comboBox(CocoInjectionMode.entries, textListCellRenderer { it?.name?.lowercase() })
                    .bindItem(::getInjectionMode, ::setInjectionMode)
                    .component
            }

            CocoInjectionMode.entries.forEach { mode ->
                row {
                    comment(getInjectionModeExplanation(mode))
                }.visibleIf(injectionModes.selectedValueIs(mode))
            }
        }
    }

    private fun getInjectionMode(): CocoInjectionMode? {
        return CocoConfiguration.getSettings(project).injectionMode
    }

    private fun setInjectionMode(injectionMode: CocoInjectionMode?) {
        if (injectionMode != null) {
            CocoConfiguration.saveSettings(project, CocoConfiguration.State(injectionMode))
        }
    }

    private fun getInjectionModeExplanation(injectionMode: CocoInjectionMode): String {
        return when (injectionMode) {
            CocoInjectionMode.DISABLED -> {
                "Java language injection is disabled and no editor support will be provided."
            }
            CocoInjectionMode.SIMPLE -> {
                "Simple mode will allow code completion of generated Tokens, " +
                    "but is otherwise limited to a per element injection. " +
                    "This means no completion of other Java injected areas will be possible."
            }
            CocoInjectionMode.ADVANCED -> {
                "Advanced mode will allow code completion of linked injection areas. " +
                    "For example Semantic Actions within a Production " +
                    "will have access to the declared attributes (parameters)."
            }
        }
    }
}
