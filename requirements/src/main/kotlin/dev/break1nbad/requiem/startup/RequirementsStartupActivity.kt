package dev.break1nbad.requiem.startup

import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity
import dev.break1nbad.requiem.listeners.RequirementsDocumentListener

/**
 * StartupActivity that registers document listeners needed by RequiRem.
 * This ensures that editing requirements files immediately triggers 
 * package validation.
 */
class RequirementsStartupActivity : StartupActivity {
    override fun runActivity(project: Project) {
        // Register document listener to detect changes in requirements files
        val documentListener = RequirementsDocumentListener()
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(
            documentListener,
            project // This automatically removes the listener when the project is closed
        )
    }
}
