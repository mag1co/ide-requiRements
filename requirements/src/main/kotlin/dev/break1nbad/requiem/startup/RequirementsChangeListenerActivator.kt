package dev.break1nbad.requiem.startup

import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity
import dev.break1nbad.requiem.file.RequirementsFileTracker

/**
 * Startup activity that initializes requirements file tracking.
 * This ensures duplicate detection is triggered immediately when editing files,
 * particularly for manual editing and copy-paste operations.
 */
class RequirementsChangeListenerActivator : StartupActivity {
    companion object {
        private val LOG = Logger.getInstance(RequirementsChangeListenerActivator::class.java)
    }
    
    override fun runActivity(project: Project) {
        LOG.info("Initializing requirements file tracking for ${project.name}")
        
        // Initialize the file tracker service
        // This will automatically register listeners for document changes
        RequirementsFileTracker.getInstance(project)
        
        // Initialize the direct edit tracker for handling copy-paste operations
        dev.break1nbad.requiem.listener.DirectEditTracker.getInstance(project)
        
        LOG.info("Requirements file tracking initialized successfully")
    }
}
