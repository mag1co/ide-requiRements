package dev.break1nbad.requiem.listener

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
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
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import dev.break1nbad.requiem.fileTypes.RequirementsFileType
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Very aggressive edit tracker to ensure duplicate detection works immediately,
 * particularly for copy-paste operations.
 */
@Service(Service.Level.PROJECT)
class DirectEditTracker(private val project: Project) {
    private val logger = Logger.getInstance(DirectEditTracker::class.java)
    private val editorFactory = EditorFactory.getInstance()
    private val processing = AtomicBoolean(false)
    
    init {
        logger.info("Initializing DirectEditTracker")
        
        // Add document listener for ALL documents
        editorFactory.eventMulticaster.addDocumentListener(object : DocumentListener {
            override fun beforeDocumentChange(event: DocumentEvent) {
                // No action needed before change
            }
            
            override fun documentChanged(event: DocumentEvent) {
                val document = event.document
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                
                // Only process requirements files
                if (!isRequirementsFile(file)) return
                
                // Extract the changed text for more intelligent detection
                val newText = event.newFragment.toString()
                val oldText = event.oldFragment.toString()
                
                // Identify various package addition scenarios
                val isProbablePackageAddition = isProbablePackageAddition(newText, oldText)
                
                if (isProbablePackageAddition) {
                    logger.debug("Likely package addition detected in ${file.name}: '$newText'")
                    
                    // For package additions, run THREE aggressive refresh passes with IMMEDIATE execution
                    
                    // First pass - immediate
                    ApplicationManager.getApplication().invokeAndWait {
                        forceRefresh(document, file, highPriority = true, forcePsiRebuild = true)
                    }
                    
                    // Second pass after 50ms
                    ApplicationManager.getApplication().executeOnPooledThread {
                        Thread.sleep(50) 
                        ApplicationManager.getApplication().invokeAndWait {
                            forceRefresh(document, file, highPriority = true, forcePsiRebuild = true)
                        }
                        
                        // Third pass after another 100ms
                        Thread.sleep(100)
                        ApplicationManager.getApplication().invokeAndWait {
                            forceRefresh(document, file, highPriority = true, forcePsiRebuild = true)
                        }
                    }
                } else {
                    logger.debug("Document changed: ${file.name}")
                    forceRefresh(document, file, highPriority = false)
                }
            }
            
            /**
             * Determine if this edit is likely adding a package
             */
            private fun isProbablePackageAddition(newText: String, oldText: String): Boolean {
                // Be extremely aggressive with detection - consider almost all changes as potential package additions
                // for better real-time response
                
                // If a line was added, this could be a package addition
                if (newText.contains('\n') && !oldText.contains('\n')) return true
                
                // If text looks like a package name (very lenient regex)
                if (newText.matches(Regex(".*[a-zA-Z0-9].*"))) return true
                
                // If a version specifier is being added
                if (newText.contains('=') || newText.contains('<') || newText.contains('>') || 
                    newText.contains('~') || newText.contains('!')) return true
                
                // If pasting content (larger chunks of text)
                if (newText.length > 3) return true
                
                // If adding any alphanumeric character after cleaning up spaces
                val cleaned = newText.trim()
                if (cleaned.isNotEmpty() && cleaned.any { it.isLetterOrDigit() }) return true
                
                // Default: don't trigger for empty spaces and such
                return false
            }
        }, project)
        
        // Also track focus changes on editors to catch copy-paste operations
        (editorFactory.eventMulticaster as EditorEventMulticasterEx).addFocusChangeListener(
            object : FocusChangeListener {
                override fun focusGained(editor: Editor) {
                    val document = editor.document
                    val file = FileDocumentManager.getInstance().getFile(document) ?: return
                    
                    // Only process requirements files
                    if (!isRequirementsFile(file)) return
                    
                    logger.debug("Editor focus gained: ${file.name}")
                    
                    // Force refresh on focus gain (could be after paste operation)
                    forceRefresh(document, file)
                }
                
                override fun focusLost(editor: Editor) {
                    val document = editor.document
                    val file = FileDocumentManager.getInstance().getFile(document) ?: return
                    
                    // Only process requirements files
                    if (!isRequirementsFile(file)) return
                    
                    logger.debug("Editor focus lost: ${file.name}")
                    
                    // Force refresh on focus lost
                    forceRefresh(document, file)
                }
            },
            project
        )
    }
    
    /**
     * Force a complete refresh of the file's PSI and inspections.
     * 
     * @param document The document being edited
     * @param file The virtual file
     * @param highPriority If true, this is a high-priority refresh (likely package addition)
     * @param forcePsiRebuild If true, force a full PSI rebuild
     */
    private fun forceRefresh(document: Document, file: VirtualFile, highPriority: Boolean = false, forcePsiRebuild: Boolean = false) {
        // For high priority operations, bypass processing lock and force immediate refresh
        if (highPriority || processing.compareAndSet(false, true)) {
            if (highPriority) {
                logger.debug("HIGH PRIORITY refresh for ${file.name}")
            }
            
            // Determine if we need a write lock (for forced PSI rebuild)
            val needsWriteLock = forcePsiRebuild || highPriority
            
            // Create refresh action - must run on the UI thread with proper write access
            val refreshAction = Runnable {
                try {
                    logger.debug("Forcing refresh for ${file.name} (priority: ${if(highPriority) "high" else "normal"})")
                    
                    // We need to ensure we're on the UI thread with proper access
                    if (ApplicationManager.getApplication().isDispatchThread) {
                        // On UI thread, we can commit directly
                        if (highPriority) {
                            PsiDocumentManager.getInstance(project).commitAllDocuments()
                        } else {
                            PsiDocumentManager.getInstance(project).commitDocument(document)
                        }
                    } else {
                        // Not on UI thread, must use invokeAndWait with write intent
                        ApplicationManager.getApplication().invokeAndWait {
                            ApplicationManager.getApplication().runWriteAction {
                                if (highPriority) {
                                    PsiDocumentManager.getInstance(project).commitAllDocuments()
                                } else {
                                    PsiDocumentManager.getInstance(project).commitDocument(document)
                                }
                            }
                        }
                    }
                    
                    // Get the PSI file
                    val psiFile = PsiManager.getInstance(project).findFile(file)
                    if (psiFile != null) {
                        // For requirements files, use our specialized trigger for duplicates
                        // This will force immediate duplicate detection
                        try {
                            // First try to use our specialized duplicate detector
                            dev.break1nbad.requiem.codeInspection.DuplicatedInspection.forceRefreshForFile(psiFile)
                            logger.debug("Used specialized duplicate detection for ${file.name}")
                            
                            // For high priority and forced PSI rebuild, use highest intensity inspection
                            if (highPriority) {
                                val analyzer = DaemonCodeAnalyzer.getInstance(project)
                                
                                if (forcePsiRebuild) {
                                    // Force a complete PSI rebuild for more aggressive detection
                                    logger.debug("Forcing COMPLETE PSI rebuild for ${file.name}")
                                    
                                    // These operations need proper write access
                                    if (ApplicationManager.getApplication().isDispatchThread) {
                                        ApplicationManager.getApplication().runWriteAction {
                                            PsiDocumentManager.getInstance(project).reparseFiles(listOf(file), true)
                                            PsiManager.getInstance(project).dropPsiCaches()
                                        }
                                    } else {
                                        ApplicationManager.getApplication().invokeAndWait {
                                            ApplicationManager.getApplication().runWriteAction {
                                                PsiDocumentManager.getInstance(project).reparseFiles(listOf(file), true)
                                                PsiManager.getInstance(project).dropPsiCaches()
                                            }
                                        }
                                    }
                                }
                                
                                // Restart analysis with highest priority
                                analyzer.restart(psiFile)
                            }
                        } catch (e: Exception) {
                            // Fall back to standard analyzer if that fails
                            logger.debug("Falling back to standard analyzer for ${file.name}: ${e.message}")
                            DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                        }
                        
                        // Log success
                        logger.debug("Successfully forced refresh for ${file.name}")
                    }
                } catch (e: Exception) {
                    logger.warn("Error refreshing: ${e.message}")
                } finally {
                    processing.set(false)
                }
            }
            
            try {
                // For high priority operations, use immediate dispatch with write intent
                if (highPriority) {
                    // We need to ensure we're on the UI thread with proper write access
                    ApplicationManager.getApplication().invokeAndWait {
                        // Use WriteIntentReadAction to follow threading model rules
                        WriteIntentReadAction.run<Throwable> {
                            refreshAction.run()
                        }
                    }
                } else {
                    // For normal priority, use invokeLater with write intent
                    ApplicationManager.getApplication().invokeLater {
                        // Use WriteIntentReadAction to follow threading model rules
                        WriteIntentReadAction.run<Throwable> {
                            refreshAction.run()
                        }
                    }
                }
            } catch (e: Exception) {
                logger.warn("Failed to schedule refresh: ${e.message}")
                processing.set(false)
            }
        }
    }
    
    /**
     * Check if a file is a requirements file.
     */
    private fun isRequirementsFile(file: VirtualFile): Boolean {
        // Check by file type
        return file.fileType == RequirementsFileType
    }
    
    companion object {
        @JvmStatic
        fun getInstance(project: Project): DirectEditTracker {
            return project.getService(DirectEditTracker::class.java)
        }
    }
}
