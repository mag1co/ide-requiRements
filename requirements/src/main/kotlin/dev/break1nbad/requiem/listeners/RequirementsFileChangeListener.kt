package dev.break1nbad.requiem.listeners

import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import dev.break1nbad.requiem.isRequirementsFile

/**
 * A passive document listener that detects changes to requirements.txt files.
 * 
 * Note: This listener no longer triggers automatic rechecks of requirements files
 * since this functionality is handled by the IDE's native code inspection system.
 */
class RequirementsDocumentListener : DocumentListener {
    
    companion object {
        private val LOG = Logger.getInstance(RequirementsDocumentListener::class.java)
    }
    
    override fun documentChanged(event: DocumentEvent) {
        val document = event.document
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        
        // Only log changes to requirements files, but don't trigger rechecks
        // Use the shared utility function for consistent requirements file detection
        if (isRequirementsFile(file)) {
            LOG.debug("Requirements file changed: ${file.name}")
            // We no longer trigger reparse/recheck to avoid losing unsaved changes during editing
        }
    }
    
    // Removed the local isRequirementsFile implementation
    // Now we use the shared utility function from Utils.kt
}
