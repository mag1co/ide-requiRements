package dev.break1nbad.requiem.actions

import com.intellij.execution.ExecutionException
import com.intellij.execution.RunCanceledByUserException
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.LangDataKeys
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.psi.PsiFile
import kotlinx.coroutines.runBlocking
import dev.break1nbad.requiem.getPythonSdk
import com.jetbrains.python.packaging.management.PythonPackageManager
import dev.break1nbad.requiem.lang.RequirementsLanguage
import dev.break1nbad.requiem.notification.Notifier
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.psi.PathReq
import dev.break1nbad.requiem.psi.RequirementsFile
import dev.break1nbad.requiem.psi.UrlReq
import dev.break1nbad.requiem.reparseOpenedFiles
import com.jetbrains.python.packaging.common.PythonPackageSpecification
import dev.break1nbad.requiem.PythonPackageSpecificationImpl

class InstallAllAction : AnAction() {

    override fun update(e: AnActionEvent) {
        val psiFile = e.getData(LangDataKeys.PSI_FILE)
        e.presentation.isEnabledAndVisible = psiFile?.language == RequirementsLanguage
    }

    override fun actionPerformed(e: AnActionEvent) {
        val psiFile = e.getData(LangDataKeys.PSI_FILE) as? RequirementsFile ?: return

        val requirements = psiFile.enabledRequirements().filter {
            it is NameReq || it is PathReq || it is UrlReq
        }.map {
            return@map it.requirement
        }

        val title = "Installing ${psiFile.name}"
        val task = InstallTask(requirements, title, psiFile)
        ProgressManager.getInstance().run(task)
    }

    override fun getActionUpdateThread(): ActionUpdateThread {
        return ActionUpdateThread.BGT // or EDT if this action needs to be run on the UI thread
    }

    class InstallTask(
        val requirements: List<String>,
        title: String,
        private val psiFile: PsiFile
    ) : Task.Backgroundable(psiFile.project, title, false) {
        override fun run(indicator: ProgressIndicator) {
            indicator.isIndeterminate = true
            try {
                val sdk = getPythonSdk(psiFile)
                if (sdk == null) {
                    Notifier.notifyError(project, "SDK Not Found", "No Python SDK available for package installation.")
                    return
                }
                val packageManager = PythonPackageManager.forSdk(project, sdk)
                
                // Track all specifications to install
                val specifications = requirements.map { requirement ->
                    PythonPackageSpecificationImpl(requirement, null, null)
                }
                
                // Process packages one at a time with progress updates
                for ((index, requirement) in requirements.withIndex()) {
                    indicator.text = "Installing package ${index + 1}/${requirements.size}: $requirement"
                    indicator.fraction = index.toDouble() / requirements.size
                    
                    try {
                        val specification = PythonPackageSpecificationImpl(requirement, null, null)
                        
                        // Use modern coroutine API
                        runBlocking {
                            try {
                                // Install package with improved error handling
                                packageManager.installPackage(specification, emptyList()).getOrThrow()
                                
                                // Refresh package information
                                packageManager.reloadPackages()
                                
                                // Use enhanced notification with package tools option
                                Notifier.notifyPackageInstalled(
                                    project, requirement, "Successfully installed"
                                )
                            } catch (e: Exception) {
                                // Use the enhanced error notification with retry option
                                Notifier.notifyPackageInstallationFailed(
                                    project, 
                                    requirement, 
                                    "Error: ${e.message ?: e.toString()}"
                                )
                            }
                        }
                    } catch (e: ExecutionException) {
                        // Enhanced error notification for execution exceptions
                        Notifier.notifyPackageInstallationFailed(
                            project, 
                            requirement, 
                            "Execution error: ${e.message ?: e.toString()}"
                        )
                    } catch (e: Exception) {
                        // Catch any other exceptions
                        Notifier.notifyError(project, requirement, "Unexpected error: ${e.message ?: e.toString()}")
                    }
                }
                reparseOpenedFiles(project)
            } catch (e: RunCanceledByUserException) {
                // ignore
            }
        }
    }
}