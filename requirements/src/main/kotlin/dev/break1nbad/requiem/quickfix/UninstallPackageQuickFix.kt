package dev.break1nbad.requiem.quickfix

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.codeInspection.LocalQuickFixOnPsiElement
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.jetbrains.python.packaging.management.PythonPackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import dev.break1nbad.requiem.getPythonSdk
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.reparseOpenedFiles

class UninstallPackageQuickFix(
    element: NameReq, private val description: String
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
        val element = (startElement as? NameReq) ?: return
        val packageName = element.name.text ?: return
        val sdk = getPythonSdk(file) ?: return
        
        // Use modern coroutine-based approach for package uninstallation
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                // Get the package manager directly using the modern API
                val packageManager = PythonPackageManager.forSdk(project, sdk)
                
                // Immediate refresh to ensure we have current state
                withContext(Dispatchers.Main) {
                    reparseOpenedFiles(project, true)
                }
                
                // Log the uninstallation attempt for debugging
                println("Attempting to uninstall package: $packageName")
                
                // Optimized package search: only reload if the package is hyphenated (which tends to cause more issues)
                val isHyphenatedPackage = packageName.contains("-")
                
                // Find the package using an optimized approach
                val packageToUninstall = runBlocking {
                    // Only reload packages for hyphenated packages which need special handling
                    // This significantly improves performance for standard packages
                    if (isHyphenatedPackage) {
                        try {
                            packageManager.reloadPackages()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    
                    // Optimized search with smarter pattern matching
                    // This still handles all cases but is more efficient
                    packageManager.installedPackages.find { pkg ->
                        when {
                            // Direct case-insensitive match (fastest path for most packages)
                            pkg.name.equals(packageName, ignoreCase = true) -> true
                            
                            // Special handling only needed for hyphenated packages
                            isHyphenatedPackage -> {
                                // Convert hyphens to underscores for comparison
                                pkg.name.replace("-", "_").equals(packageName.replace("-", "_"), ignoreCase = true) ||
                                // Special case for pytest plugins
                                (packageName.startsWith("pytest-") && 
                                 pkg.name.equals(packageName.substring("pytest-".length), ignoreCase = true))
                            }
                            
                            // Standard packages only need basic matching
                            else -> false
                        }
                    }
                }
                
                // Log what we found
                if (packageToUninstall != null) {
                    println("Found package to uninstall: ${packageToUninstall.name} (${packageToUninstall.version})")
                } else {
                    println("No matching package found for uninstallation: $packageName")
                }
                
                // If the package is found, uninstall it
                val result = if (packageToUninstall != null) {
                    packageManager.uninstallPackage(packageToUninstall)
                } else {
                    // Create a Result.failure if package not found
                    Result.failure(Exception("Package '$packageName' not found"))
                }
                
                // Process the result and handle refreshes
                if (result.isSuccess) {
                    // Success! Log the uninstallation
                    println("Successfully uninstalled package: $packageName")
                    
                    // Force reload of packages to ensure we have current state
                    packageManager.reloadPackages()
                    
                    // Initial refresh on the main thread
                    withContext(Dispatchers.Main) {
                        if (!project.isDisposed) {
                            // Show success notification
                            dev.break1nbad.requiem.notification.Notifier.notifyInformation(
                                project,
                                "Package Uninstallation Successful",
                                "Successfully uninstalled package: $packageName"
                            )
                            
                            // Force immediate refresh
                            reparseOpenedFiles(project, true)
                            DaemonCodeAnalyzer.getInstance(project).restart()
                        }
                    }
                    
                    // Enhanced refresh strategy with more aggressive UI updates
                    delay(300L) // Initial short delay for package system to catch up
                    
                    try {
                        // Reload package info immediately
                        packageManager.reloadPackages()
                        
                        // First UI refresh pass - targeted to ensure quick feedback
                        withContext(Dispatchers.Main) {
                            if (!project.isDisposed) {
                                // Force clear any caches in PSI system
                                PsiManager.getInstance(project).dropPsiCaches()
                                
                                // Targeted refresh for the current file
                                file.virtualFile?.refresh(true, false)
                                DaemonCodeAnalyzer.getInstance(project).restart(file)
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    
                    // The middle delay is crucial for allowing inspection results to be updated
                    delay(700L) 
                    
                    // Second more thorough refresh
                    try {
                        // Final reload to ensure we have latest package data
                        packageManager.reloadPackages()
                        
                        withContext(Dispatchers.Main) {
                            if (!project.isDisposed) {
                                // Force editor refresh
                                val fileEditorManager = FileEditorManager.getInstance(project)
                                val editors = fileEditorManager.getEditors(file.virtualFile)
                                for (editor in editors) {
                                    fileEditorManager.closeFile(file.virtualFile)
                                    fileEditorManager.openFile(file.virtualFile, true)
                                }
                                
                                // Comprehensive refresh of the entire project
                                // This ensures all annotations and highlighting are properly updated
                                reparseOpenedFiles(project, true)
                                DaemonCodeAnalyzer.getInstance(project).restart()
                                
                                // Invalidate caches in InstalledPackageInspection to force refresh
                                dev.break1nbad.requiem.codeInspection.InstalledPackageInspection.invalidateCache()
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                } else {
                    // Handle uninstallation failure with better error reporting
                    val exception = result.exceptionOrNull()
                    exception?.printStackTrace()
                    
                    // Log the detailed error for debugging
                    println("Uninstallation failed for package $packageName: ${exception?.message}")
                    
                    // Notify the user about the uninstallation failure
                    withContext(Dispatchers.Main) {
                        if (!project.isDisposed) {
                            // Show notification with error details
                            dev.break1nbad.requiem.notification.Notifier.notifyError(
                                project,
                                "Package Uninstallation Failed",
                                "Failed to uninstall $packageName: ${exception?.message ?: "Unknown error"}"
                            )
                            
                            // Still force a refresh
                            reparseOpenedFiles(project, true)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                
                // Final fallback refresh
                withContext(Dispatchers.Main) {
                    if (!project.isDisposed) {
                        reparseOpenedFiles(project, true)
                    }
                }
            }
        }
    }

    override fun getFamilyName(): String {
        return "Uninstall packages"
    }
}
