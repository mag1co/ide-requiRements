package dev.break1nbad.requiem.quickfix

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.codeInspection.LocalQuickFixOnPsiElement
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.util.concurrency.AppExecutorUtil
import com.jetbrains.python.packaging.common.PythonPackageSpecification
import com.jetbrains.python.packaging.management.PythonPackageManager
import com.jetbrains.python.packaging.repository.PyPackageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineExceptionHandler
import java.lang.Runnable
import dev.break1nbad.requiem.getPythonSdk
import dev.break1nbad.requiem.installPackage
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.reparseOpenedFiles

class InstallPackageQuickFix(
    element: NameReq,
    private val description: String,
    private val version: String,
    private val setVersion: Boolean = false
) : LocalQuickFixOnPsiElement(element) {
    
    companion object {
        private val LOG = Logger.getInstance(InstallPackageQuickFix::class.java)
    }
    
    // Create a coroutine scope with a SupervisorJob for better error handling
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    // Create an exception handler to properly log errors
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        LOG.warn("Error in package installation", throwable)
    }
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
        val element = (startElement as? NameReq) ?: return
        val packageName = element.name.text ?: return
        val sdk = getPythonSdk(file) ?: return
        
        // First update the requirements file if needed
        // This must be done BEFORE installation for correct version detection
        if (setVersion) {
            try {
                // Use a more robust approach to update the file
                var updateSuccess = false
                
                // Create a runnable that updates the version
                val updateRunnable = Runnable {
                    try {
                        // Set the version to the requested version with exact match (==)
                        element.setVersion("==${version}")
                        
                        // Ensure the file is saved
                        FileDocumentManager.getInstance().saveAllDocuments()
                        updateSuccess = true
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                
                // Execute the runnable in a write action
                WriteCommandAction.runWriteCommandAction(project, "Update Package Version", null, updateRunnable)
                
                // Allow more time for indexing to complete
                if (updateSuccess) {
                    // First sync the VFS to ensure changes are visible
                    VirtualFileManager.getInstance().syncRefresh()
                    
                    // Wait for changes to be fully processed
                    Thread.sleep(500) // Longer delay to ensure file system catches up
                    
                    // Force document reload
                    file.virtualFile?.refresh(false, false)
                }
            } catch (e: Exception) {
                // Log but continue anyway
                e.printStackTrace()
            }
        }
        
        // Modern PyCharm package detection handles all package naming conventions correctly
        
        // Launch the installation process in our managed coroutine scope with exception handling
        scope.launch(exceptionHandler) {
            try {
                // Get the package manager and cache access using the modern API
                // Get the package manager using the modern API
                val packageManager = PythonPackageManager.forSdk(project, sdk)
                
                // Skip initial refresh to reduce flickering - this helps with tab stability
                // Create a package specification for installation
                val packageVersionSpec = if (version.isNotEmpty()) "==$version" else null
                val installSpec = object : PythonPackageSpecification {
                    override val name: String = packageName
                    override val repository: PyPackageRepository? = null
                    override val versionSpecs: String? = packageVersionSpec
                    
                    override fun buildInstallationString(): List<String> {
                        val versionSpecString = versionSpecs ?: ""
                        return if (versionSpecString.isNotEmpty()) {
                            listOf("$name$versionSpecString")
                        } else {
                            listOf(name)
                        }
                    }
                }
                
                // Log the installation attempt for debugging
                val installCommand = installSpec.buildInstallationString().joinToString(" ")
                println("Installing package with command: pip install $installCommand")
                
                // Perform the actual installation with pip install options
                val result = packageManager.installPackage(installSpec, listOf("--no-cache-dir"))
                
                // Verify and handle the result
                if (result.isSuccess) {
                    // Success! Log the installation
                    println("Successfully installed package: $packageName")
                    
                    // Modern approach: reload package information explicitly
                    packageManager.reloadPackages()
                    
                    // Initial refresh on the main thread
                    withContext(Dispatchers.Main) {
                        if (!project.isDisposed) {
                            // Show success notification
                            dev.break1nbad.requiem.notification.Notifier.notifyInformation(
                                project,
                                "Package Installation Successful",
                                "Successfully installed package: $packageName ${version.takeIf { it.isNotEmpty() }?.let { "(version $it)" } ?: ""}"
                            )
                            // No refresh here - we'll do it once at the end
                        }
                    }
                    
                    // Let the IDE's internal mechanisms handle the refreshes by just
                    // invalidating our cache and letting the package manager reload packages
                    dev.break1nbad.requiem.codeInspection.InstalledPackageInspection.invalidateCache()
                    
                    // We just need to make sure the package manager knows about the new package version
                    // The IDE will handle the rest through its own listeners
                    try {
                        // Simple reload of package info - IDE will handle UI updates
                        packageManager.reloadPackages()
                        
                        // For any open requirements files, just do a light refresh
                        withContext(Dispatchers.Main) {
                            if (!project.isDisposed) {
                                // Only refresh the specific file where the change was made
                                file.virtualFile?.refresh(false, false)
                                DaemonCodeAnalyzer.getInstance(project).restart(file)
                            }
                        }
                    } catch (e: Exception) {
                        LOG.warn("Error during package refresh", e)
                    }
                    
                    // No special handling needed for different package naming conventions
                    // The IDE package detection and caching system now handles all cases correctly
                } else {
                    // Handle installation failure with better error reporting
                    val exception = result.exceptionOrNull()
                    exception?.printStackTrace()
                    
                    // Log the detailed error for debugging
                    LOG.warn("Installation failed for package $packageName: ${exception?.message}")
                    
                    // Notify the user about the installation failure
                    withContext(Dispatchers.Main) {
                        if (!project.isDisposed) {
                            reparseOpenedFiles(project, true)
                            
                            // Show notification with error details
                            val notificationGroup = NotificationGroupManager.getInstance()
                                .getNotificationGroup("RequiRem")
                                
                            val notification = notificationGroup.createNotification(
                                "Package Installation Failed",
                                "Failed to install $packageName: ${exception?.message ?: "Unknown error"}",
                                NotificationType.ERROR
                            )
                            
                            // Add a simple retry action using proper AnAction
                            notification.addAction(object : com.intellij.notification.NotificationAction("Retry") {
                                override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent, notification: com.intellij.notification.Notification) {
                                    // Invoke this quick fix again
                                    invoke(project, file, startElement, endElement)
                                }
                            })
                            
                            // Send the notification
                            notification.notify(project)
                        }
                    }
                }
            } catch (e: Exception) {
                LOG.error("Error during package installation", e)
                
                // Notify user of the error
                withContext(Dispatchers.Main) {
                    if (!project.isDisposed) {
                        dev.break1nbad.requiem.notification.Notifier.notifyError(
                            project,
                            "Package Installation Error",
                            "An unexpected error occurred during installation of $packageName: ${e.message ?: "Unknown error"}"
                        )
                    }
                }
            }
        }
    }
    
    override fun getFamilyName(): String {
        return "Install packages"
    }
}
