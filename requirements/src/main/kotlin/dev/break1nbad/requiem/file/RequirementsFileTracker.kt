package dev.break1nbad.requiem.file

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import dev.break1nbad.requiem.fileTypes.RequirementsFileType
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Service that actively tracks changes to requirements files and forces 
 * inspection refresh after edits, including copy-paste operations.
 */
@Service(Service.Level.PROJECT)
class RequirementsFileTracker(private val project: Project) {
    private val logger = Logger.getInstance(RequirementsFileTracker::class.java)
    private val updating = AtomicBoolean(false)
    private val documentListener = createDocumentListener()
    
    companion object {
        @JvmStatic
        fun getInstance(project: Project): RequirementsFileTracker {
            return project.getService(RequirementsFileTracker::class.java)
        }
    }
    
    init {
        logger.info("Initializing RequirementsFileTracker")
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(documentListener, project)
    }
    
    /**
     * Forcefully refresh inspection for a requirements file after content changes.
     * 
     * @param file The requirements file to refresh
     * @param highPriority If true, apply more aggressive refresh for potential package additions
     */
    fun refreshInspections(file: VirtualFile, highPriority: Boolean = false) {
        if (updating.compareAndSet(false, true)) {
            try {
                // Use immediate execution for high priority refreshes
                val runnable = Runnable {
                    try {
                        val psiFile = PsiManager.getInstance(project).findFile(file)
                        if (psiFile != null) {
                            logger.debug("Forcing inspection refresh for ${file.name} (priority=${if (highPriority) "high" else "normal"})")
                            
                            // First commit document changes to PSI
                            PsiDocumentManager.getInstance(project).commitAllDocuments()
                            
                            // Then restart daemon analysis
                            DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                            
                            // For high priority refreshes (like package additions), force a second pass
                            // This helps catch duplicates that might be missed in the first pass
                            if (highPriority) {
                                ApplicationManager.getApplication().invokeLater {
                                    DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        logger.warn("Error refreshing inspections: ${e.message}")
                    } finally {
                        updating.set(false)
                    }
                }
                
                // Use appropriate scheduling based on priority
                if (highPriority) {
                    // For package additions, we want immediate refresh
                    ApplicationManager.getApplication().invokeLater(runnable)
                } else {
                    // For normal edits, we can use normal priority
                    ApplicationManager.getApplication().invokeLater(runnable)
                }
            } catch (e: Exception) {
                logger.warn("Failed to schedule inspection refresh: ${e.message}")
                updating.set(false)
            }
        }
    }
    
    /**
     * Determine if a text change represents a potential package addition.
     * 
     * @param newText The new text fragment
     * @param oldText The old text fragment
     * @return true if this change looks like a package addition
     */
    private fun isPotentialPackageAddition(newText: String, oldText: String): Boolean {
        // Check for new line being added (common in manual package addition)
        if (newText.contains('\n') && !oldText.contains('\n')) {
            return true
        }
        
        // Check for package name patterns (word followed by optional version specifier)
        val packagePattern = "[a-zA-Z0-9_-]+\\s*([=<>].+)?"
        if (newText.matches(Regex(packagePattern)) && oldText.isEmpty()) {
            return true
        }
        
        // Check if this looks like a version specification being added
        if (newText.contains('=') || newText.contains('>') || newText.contains('<')) {
            return true
        }
        
        return false
    }
    
    private fun createDocumentListener(): DocumentListener {
        return object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                val document = event.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Get the changed text for analysis
                val newText = event.newFragment.toString()
                val oldText = event.oldFragment.toString()
                
                // Check for specific duplicate-prone operations
                val isPotentialPackageAddition = isPotentialPackageAddition(newText, oldText)
                val changeLength = event.newLength - event.oldLength
                
                // Schedule this to run after PSI has been updated
                ApplicationManager.getApplication().invokeLater {
                    // Log important details for debugging
                    if (changeLength > 10 || isPotentialPackageAddition) { 
                        // Likely a paste operation or new package addition
                        logger.debug("Detected potential package addition in ${file.name}: change size = $changeLength")
                    }
                    
                    // Force refresh with higher priority for package additions
                    refreshInspections(file, isPotentialPackageAddition)
                }
            }
        }
    }
    
    /**
     * Check if a file is a requirements file.
     */
    private fun isRequirementsFile(file: VirtualFile): Boolean {
        // Check by file type first
        if (FileTypeRegistry.getInstance().isFileOfType(file, RequirementsFileType)) {
            return true
        }
        
        // Fall back to name-based detection for safety
        val name = file.name.lowercase()
        return name == "requirements.txt" || 
               name.startsWith("requirements-") && name.endsWith(".txt") ||
               name.contains("requirements") && name.endsWith(".txt")
    }
}
