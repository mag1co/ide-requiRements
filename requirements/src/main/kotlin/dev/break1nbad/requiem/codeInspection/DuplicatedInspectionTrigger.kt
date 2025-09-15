package dev.break1nbad.requiem.codeInspection

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.WriteIntentReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.popup.Balloon
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import com.intellij.ui.JBColor
import com.intellij.ui.awt.RelativePoint
import dev.break1nbad.requiem.fileTypes.RequirementsFileType
import java.awt.Point
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Application-level service that forces immediate duplicate detection for requirements files.
 * Having this as an application service ensures it's always active and checking for duplicates.
 */
@Service(Service.Level.APP)
class DuplicatedInspectionTrigger : Disposable {
    private val logger = Logger.getInstance(DuplicatedInspectionTrigger::class.java)
    private val refreshing = AtomicBoolean(false)
    private val packagePattern = Regex("^\\s*([A-zA-Z0-9._-]+)\\s*([<>=~!].+)?.*$")
    
    init {
        logger.info("Initializing DuplicatedInspectionTrigger")
        
        // Add global document listener to all documents regardless of project
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(
            createGlobalDocumentListener(),
            this // Will be auto-disposed when service is disposed
        )
        
        logger.info("DuplicatedInspectionTrigger initialized")
    }
    
    private fun createGlobalDocumentListener(): DocumentListener {
        return object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                if (refreshing.get()) return
                
                val document = event.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Get the changed text for deeper analysis
                val newText = event.newFragment.toString()
                val oldText = event.oldFragment.toString()
                val isPotentialDuplicate = isPotentialPackageAddition(newText, oldText)
                
                // Only trigger for significant changes or potential package additions
                if (!isPotentialDuplicate && event.newLength - event.oldLength < 3) return
                
                logger.debug("Detected potential requirements change in ${file.name}")
                
                // For high-confidence potential duplicates, perform a direct document scan
                // This is our fail-safe backup in case the PSI-based detection doesn't work
                if (isPotentialDuplicate) {
                    logger.debug("Performing direct document scan for ${file.name}")
                    scanDocumentDirectly(document, file)
                }
                
                // Force immediate inspection refresh on all open projects that might contain this file
                refreshing.set(true)
                try {
                    ApplicationManager.getApplication().invokeLater {
                        try {
                            for (project in ProjectManager.getInstance().openProjects) {
                                val psiFile = PsiManager.getInstance(project).findFile(file) ?: continue
                                
                                // Commit document changes to PSI first - must be done with write intent
                                if (ApplicationManager.getApplication().isDispatchThread) {
                                    // Use WriteIntentReadAction to follow threading model rules
                                    WriteIntentReadAction.run<Throwable> {
                                        PsiDocumentManager.getInstance(project).commitDocument(document)
                                    }
                                } else {
                                    // Not on UI thread, need to use invokeAndWait
                                    ApplicationManager.getApplication().invokeAndWait {
                                        WriteIntentReadAction.run<Throwable> {
                                            PsiDocumentManager.getInstance(project).commitDocument(document)
                                        }
                                    }
                                }
                                
                                // Force duplicate inspection to run immediately
                                logger.debug("Forcing inspection refresh for ${file.name} in ${project.name}")
                                // Must be done with write intent
                                if (ApplicationManager.getApplication().isDispatchThread) {
                                    WriteIntentReadAction.run<Throwable> {
                                        DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                                    }
                                } else {
                                    ApplicationManager.getApplication().invokeAndWait {
                                        WriteIntentReadAction.run<Throwable> {
                                            DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                                        }
                                    }
                                }
                                
                                // Second pass for more reliable detection
                                ApplicationManager.getApplication().invokeLater {
                                    // Use WriteIntentReadAction to follow threading model rules
                                    WriteIntentReadAction.run<Throwable> {
                                        DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                                    }
                                }
                                
                                // Third pass with direct document scan after PSI has updated
                                ApplicationManager.getApplication().executeOnPooledThread {
                                    Thread.sleep(200) // Let the PSI tree update
                                    ApplicationManager.getApplication().invokeLater {
                                        // Use WriteIntentReadAction to follow threading model rules
                                        WriteIntentReadAction.run<Throwable> {
                                            scanDocumentDirectly(document, file)
                                        }
                                    }
                                }
                            }
                        } finally {
                            refreshing.set(false)
                        }
                    }
                } catch (e: Exception) {
                    logger.warn("Error refreshing inspections: ${e.message}")
                    refreshing.set(false)
                }
            }
        }
    }
    
    /**
     * Check if a file is a requirements file.
     */
    private fun isRequirementsFile(file: com.intellij.openapi.vfs.VirtualFile): Boolean {
        // Check by file type
        return FileTypeRegistry.getInstance().isFileOfType(file, RequirementsFileType)
    }
    
    /**
     * Determine if a text change represents a potential package addition.
     */
    private fun isPotentialPackageAddition(newText: String, oldText: String): Boolean {
        // If a new line is being added, this could be a package addition
        if (newText.contains('\n') && !oldText.contains('\n')) {
            return true
        }
        
        // Check for package name patterns (word followed by optional version specifier)
        if (newText.matches(Regex("[a-zA-Z0-9_-]+\\s*([=<>].+)?")) && oldText.isEmpty()) {
            return true
        }
        
        // Check if this looks like a version specification being added
        if (newText.contains('=') || newText.contains('>') || newText.contains('<')) {
            return true
        }
        
        return false
    }
    
    override fun dispose() {
        // No additional cleanup needed as listeners are auto-disposed
    }
    
    /**
     * Scans document directly for duplicates without relying on PSI
     * This is a backup mechanism that works even when PSI is not fully updated
     */
    private fun scanDocumentDirectly(document: com.intellij.openapi.editor.Document, file: VirtualFile) {
        try {
            logger.debug("DIRECT DOCUMENT SCAN for ${file.name}")
            val text = document.text
            val lines = text.lines()
            
            // Map of lowercase package names to line numbers
            val packageMap = mutableMapOf<String, MutableList<Int>>()
            
            // Scan all lines for package definitions
            for ((lineIdx, line) in lines.withIndex()) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith('#')) continue
                
                // Try to extract package name using regex
                val match = packagePattern.find(trimmed)
                if (match != null) {
                    val packageName = match.groupValues[1].trim().lowercase()
                    val lineNumber = lineIdx + 1
                    
                    // Record this package occurrence
                    packageMap.getOrPut(packageName) { mutableListOf() }.add(lineNumber)
                }
            }
            
            // Check for duplicates
            for ((packageName, lineNumbers) in packageMap) {
                if (lineNumbers.size > 1) {
                    // We found a duplicate!
                    logger.debug("DIRECT SCAN found duplicate package '$packageName' on lines $lineNumbers")
                    
                    // Find any open editors for this file and show a notification
                    ProjectManager.getInstance().openProjects.forEach { project ->
                        val fileEditorManager = FileEditorManager.getInstance(project)
                        val editors = fileEditorManager.getEditors(file)
                        
                        if (editors.isNotEmpty()) {
                            // Get the first duplicate line (after the original)
                            val original = lineNumbers.first()
                            val duplicate = lineNumbers.find { it > original } ?: return@forEach
                            
                            // Show notification with direct editor highlighting
                            showDuplicateNotification(editors[0].component, packageName, duplicate, original)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            logger.warn("Error in direct document scan: ${e.message}")
        }
    }
    
    /**
     * Shows a notification balloon when a duplicate is found via direct scanning
     */
    private fun showDuplicateNotification(editorComponent: java.awt.Component, 
                                        packageName: String, 
                                        duplicateLine: Int, 
                                        originalLine: Int) {
        ApplicationManager.getApplication().invokeLater {
            try {
                // Create and show a popup notification in the editor
                val message = "Duplicate package '$packageName' found on line $duplicateLine" +
                              " (already defined on line $originalLine)"
                
                val popup = JBPopupFactory.getInstance()
                    .createBalloonBuilder(javax.swing.JLabel(message))
                    .setFillColor(JBColor.YELLOW)
                    .createBalloon()
                
                // Position it at the top right of the editor
                popup.show(
                    RelativePoint(editorComponent, Point(editorComponent.width - 30, 20)),
                    Balloon.Position.below
                )
            } catch (e: Exception) {
                logger.warn("Error showing duplicate notification: ${e.message}")
            }
        }
    }
    
    companion object {
        @JvmStatic
        fun getInstance(): DuplicatedInspectionTrigger {
            return ApplicationManager.getApplication().getService(DuplicatedInspectionTrigger::class.java)
        }
    }
}
