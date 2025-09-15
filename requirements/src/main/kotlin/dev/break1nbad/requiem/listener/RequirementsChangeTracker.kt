package dev.break1nbad.requiem.listener

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.editor.ex.EditorEventMulticasterEx
import com.intellij.openapi.editor.ex.FocusChangeListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import dev.break1nbad.requiem.codeInspection.DuplicatedInspection
import dev.break1nbad.requiem.fileTypes.RequirementsFileType
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Consolidated service for tracking changes in requirements files and triggering inspections.
 * This replaces both DuplicatedInspectionTrigger and DirectEditTracker with a more efficient
 * implementation that avoids redundant refreshes.
 */
@Service(Service.Level.PROJECT)
class RequirementsChangeTracker(private val project: Project) : Disposable {
    private val logger = Logger.getInstance(RequirementsChangeTracker::class.java)
    private val editorFactory = EditorFactory.getInstance()
    private val processing = AtomicBoolean(false)
    
    // Pattern to detect package names in requirements files
    private val packagePattern = Regex("^\\s*([A-Za-z0-9._-]+)\\s*([<>=~!].+)?.*$")
    
    // Map to track scheduled refreshes by file path
    private val scheduledRefreshes = ConcurrentHashMap<String, ScheduledFuture<*>>()
    
    init {
        logger.info("Initializing RequirementsChangeTracker")
        
        // Add document listener for requirements files
        editorFactory.eventMulticaster.addDocumentListener(createDocumentListener(), this)
        
        // Track focus changes to catch copy-paste operations
        (editorFactory.eventMulticaster as EditorEventMulticasterEx).addFocusChangeListener(
            createFocusChangeListener(),
            this
        )
        
        logger.info("RequirementsChangeTracker initialized")
    }
    
    /**
     * Create a document listener that detects changes in requirements files
     * and schedules appropriate refresh operations.
     */
    private fun createDocumentListener(): DocumentListener {
        return object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                val document = event.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Extract the changed text for more intelligent detection
                val newText = event.newFragment.toString()
                val oldText = event.oldFragment.toString()
                
                // Determine if this change might be adding a package
                val isPotentialPackage = isPotentialPackageAddition(newText, oldText)
                
                // Schedule a refresh with appropriate priority
                scheduleRefresh(document, file, isPotentialPackage)
            }
        }
    }
    
    /**
     * Create a focus change listener to catch copy-paste operations
     */
    private fun createFocusChangeListener(): FocusChangeListener {
        return object : FocusChangeListener {
            override fun focusGained(editor: Editor) {
                val document = editor.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Schedule a refresh when focus is gained (could be after paste)
                scheduleRefresh(document, file, false)
            }
            
            override fun focusLost(editor: Editor) {
                val document = editor.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Schedule a refresh when focus is lost
                scheduleRefresh(document, file, false)
            }
        }
    }
    
    /**
     * Schedule a refresh operation with debouncing to avoid excessive refreshes.
     * 
     * @param document The document being edited
     * @param file The virtual file
     * @param highPriority If true, this is a high-priority refresh (likely package addition)
     */
    private fun scheduleRefresh(document: Document, file: VirtualFile, highPriority: Boolean) {
        val filePath = file.path
        
        // Cancel any previously scheduled refresh for this file
        scheduledRefreshes[filePath]?.cancel(false)
        
        // Determine delay based on priority
        val delay = if (highPriority) 50L else 200L
        
        // Schedule a new refresh
        val future = ApplicationManager.getApplication().executeOnPooledThread {
            try {
                // Wait for the specified delay
                Thread.sleep(delay)
                
                // Execute the refresh on the UI thread
                ApplicationManager.getApplication().invokeLater {
                    try {
                        // Use WriteIntentReadAction to follow threading model rules
                        WriteIntentReadAction.run<Throwable> {
                            // Commit document changes to PSI
                            PsiDocumentManager.getInstance(project).commitDocument(document)
                            
                            // Get the PSI file
                            val psiFile = PsiManager.getInstance(project).findFile(file)
                            if (psiFile != null) {
                                // Force inspection to run
                                logger.debug("Refreshing inspections for ${file.name}")
                                DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                                
                                // For high priority changes, also use our specialized duplicate detector
                                if (highPriority) {
                                    DuplicatedInspection.forceRefreshForFile(psiFile)
                                }
                            }
                        }
                    } finally {
                        // Remove the future from the map
                        scheduledRefreshes.remove(filePath)
                    }
                }
            } catch (e: InterruptedException) {
                // Thread was interrupted, no action needed
            }
        }
        
        // Store the future for possible cancellation
        scheduledRefreshes[filePath] = future as ScheduledFuture<*>
    }
    
    /**
     * Determine if a text change represents a potential package addition.
     */
    private fun isPotentialPackageAddition(newText: String, oldText: String): Boolean {
        // If a new line is being added, this could be a package addition
        if (newText.contains('\n') && !oldText.contains('\n')) {
            return true
        }
        
        // Check for package name patterns
        if (packagePattern.containsMatchIn(newText)) {
            return true
        }
        
        // Check if this looks like a version specification being added
        if (newText.contains('=') || newText.contains('>') || newText.contains('<') || 
            newText.contains('~') || newText.contains('!')) {
            return true
        }
        
        // If pasting content (larger chunks of text)
        if (newText.length > 3 && newText.any { it.isLetterOrDigit() }) {
            return true
        }
        
        return false
    }
    
    /**
     * Check if a file is a requirements file.
     */
    private fun isRequirementsFile(file: VirtualFile): Boolean {
        return file.fileType == RequirementsFileType
    }
    
    override fun dispose() {
        // Cancel all scheduled refreshes
        scheduledRefreshes.values.forEach { it.cancel(true) }
        scheduledRefreshes.clear()
    }
}
