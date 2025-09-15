package dev.break1nbad.requiem.listener

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiManager
import dev.break1nbad.requiem.fileTypes.RequirementsFileType

/**
 * Document listener that triggers inspection refresh when requirements files are edited.
 * This ensures duplicate detection works immediately when editing requirements files.
 */
class RequirementsChangeListener(private val project: Project) : DocumentListener {
    
    override fun documentChanged(event: DocumentEvent) {
        val document = event.document
        val file = FileDocumentManager.getInstance().getFile(document) ?: return
        
        // Only process requirements files
        if (!FileTypeRegistry.getInstance().isFileOfType(file, RequirementsFileType)) {
            return
        }
        
        // Commit document changes to PSI first
        PsiDocumentManager.getInstance(project).commitDocument(document)
        
        // Get the PSI file
        val psiFile = PsiManager.getInstance(project).findFile(file) ?: return
        
        // Trigger inspection refresh for the file
        DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
    }
}
