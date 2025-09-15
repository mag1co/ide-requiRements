package dev.break1nbad.requiem.quickfix

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.codeInspection.LocalQuickFixOnPsiElement
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import dev.break1nbad.requiem.canonicalizeName
import dev.break1nbad.requiem.deleteElementWithEol
import dev.break1nbad.requiem.fileTypes.createExtras
import dev.break1nbad.requiem.notification.Notifier
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.psi.Requirement
import dev.break1nbad.requiem.psi.RequirementsFile
import java.lang.Runnable

class MergeExtrasQuickFix(
    element: Requirement,
    private val description: String
) : LocalQuickFixOnPsiElement(element) {
    override fun getText(): String {
        return description
    }

    override fun generatePreview(project: Project, previewDescriptor: ProblemDescriptor): IntentionPreviewInfo {
        return IntentionPreviewInfo.EMPTY
    }

    override fun invoke(
        project: Project,
        file: PsiFile,
        startElement: PsiElement,
        endElement: PsiElement
    ) {
        if (startElement !is NameReq) {
            return
        }
        val packageName = canonicalizeName(startElement.displayName)
        val firstRequirement = (startElement.containingFile as RequirementsFile).enabledRequirements().mapNotNull {
            it as? NameReq
        }.first {
            it.extras != null && canonicalizeName(it.displayName) == packageName && it != startElement
        }
        val extras = setOf(
            *(firstRequirement.extras?.extrasList?.text?.split(',')?.toTypedArray() ?: emptyArray()),
            *(startElement.extras?.extrasList?.text?.split(',')?.toTypedArray() ?: emptyArray())
        )
        
        // More robust implementation using the latest PyCharm API
        try {
            ApplicationManager.getApplication().invokeLater {
                val runnable = Runnable {
                    try {
                        // Create the new extras with sorted items for better readability
                        val sortedExtras = extras.sorted()
                        val newExtras = createExtras(project, sortedExtras)?.node
                        
                        if (newExtras != null) {
                            // Get the existing extras and node
                            val oldExtras = firstRequirement.extras?.node
                            val node = firstRequirement.node
                            
                            // Replace or add the extras
                            if (oldExtras == null) {
                                node.addChild(newExtras)
                            } else {
                                node.replaceChild(oldExtras, newExtras)
                            }
                            
                            // Delete the duplicate requirement element
                            deleteElementWithEol(startElement)
                            
                            // Get the document to commit changes
                            val psiDocumentManager = PsiDocumentManager.getInstance(project)
                            val document = psiDocumentManager.getDocument(file)
                            
                            if (document != null) {
                                // Commit document changes
                                psiDocumentManager.commitDocument(document)
                                
                                // Ensure file is saved
                                FileDocumentManager.getInstance().saveDocument(document)
                                
                                // Refresh the virtual file system
                                file.virtualFile?.refresh(false, false)
                            }
                            
                            // Notify success
                            Notifier.notifyInformation(
                                project,
                                "Extras Merged",
                                "Successfully merged extras for package $packageName"
                            )
                            
                            // Optimized UI refresh - only refresh what's needed
                            file.virtualFile?.refresh(false, false) // Lighter refresh
                            DaemonCodeAnalyzer.getInstance(project).restart(file) // Targeted restart
                        }
                    } catch (e: Exception) {
                        // Log and notify any errors
                        e.printStackTrace()
                        Notifier.notifyError(
                            project,
                            "Failed to Merge Extras",
                            "Error: ${e.message}"
                        )
                    }
                }
                
                // Execute the runnable in a write command action
                WriteCommandAction.runWriteCommandAction(project, "Merge extras for $packageName", null, runnable)
            }
        } catch (e: Exception) {
            // Catch any exceptions from the outer invokeLater
            e.printStackTrace()
            Notifier.notifyError(project, "Operation Failed", e.message ?: "Unknown error")
        }
    }

    override fun getFamilyName(): String {
        return "Merge package extras"
    }
}
