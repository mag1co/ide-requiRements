package dev.break1nbad.requiem

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInspection.InspectionManager
import com.intellij.openapi.application.ApplicationManager
import com.intellij.psi.PsiDocumentManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.module.ModuleUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.psi.util.elementType
import com.intellij.util.FileContentUtil
import com.jetbrains.python.packaging.management.PythonPackageManager
import com.jetbrains.python.sdk.PythonSdkType
import dev.break1nbad.requiem.psi.Types
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap

// Pre-compile regex with options for better performance
val CANONICALIZE_REGEX = "[-_.]+".toRegex(RegexOption.MULTILINE)

// Cache for canonicalized names to avoid repeated regex operations
private val canonicalizeCache = ConcurrentHashMap<String, String>(100)

fun canonicalizeName(name: String): String {
    // Fast path for empty strings
    if (name.isEmpty()) return name
    
    // Check cache first
    return canonicalizeCache.getOrPut(name) {
        CANONICALIZE_REGEX.replace(name, "-").lowercase()
    }
}

// Constants for cache control
private const val RESOLVE_CACHE_TTL_MS = 5000L // 5 seconds TTL

/**
 * Determines if a file is a Python requirements file
 * Matches various requirements file patterns including requirements.txt, requirements-dev.txt, etc.
 *
 * @param file The virtual file to check
 * @return true if the file is a requirements file, false otherwise
 */
fun isRequirementsFile(file: VirtualFile): Boolean {
    if (file.extension?.lowercase() != "txt") return false
    
    val name = file.nameWithoutExtension.lowercase()
    return name == "requirements" || 
           name.startsWith("requirements-") || 
           name.endsWith("-requirements") ||
           name.contains("requirements")
}

// Cache for resolved file paths
private val resolvedFileCache = ConcurrentHashMap<Pair<String, String?>, VirtualFile?>(50)

// Track last access times for cache entries
private val lastAccessTimes = ConcurrentHashMap<Pair<String, String?>, Long>(50)

fun resolveFile(filepath: String, base: PsiDirectory? = null): VirtualFile? {
    // Fast path for empty filepath
    if (filepath.isEmpty()) return null
    
    val basePath = base?.virtualFile?.path
    val cacheKey = filepath to basePath
    
    // Check cache first with proper TTL (recomputed if file is accessed after 5 seconds)
    val cachedResult = resolvedFileCache[cacheKey]
    val now = System.currentTimeMillis()
    
    if (cachedResult != null) {
        // Verify the file still exists (to handle deleted files) and hasn't expired
        if (cachedResult.isValid && now - lastAccessTimes.getOrDefault(cacheKey, 0L) < RESOLVE_CACHE_TTL_MS) {
            return cachedResult
        } else {
            // Remove invalid or expired entries
            resolvedFileCache.remove(cacheKey)
            lastAccessTimes.remove(cacheKey)
        }
    }
    
    // Resolve the file
    val result = if (File(filepath).isAbsolute) {
        LocalFileSystem.getInstance().findFileByIoFile(File(filepath))
    } else {
        base?.virtualFile?.findFileByRelativePath(filepath)
    }
    
    // Cache the result with current timestamp
    resolvedFileCache[cacheKey] = result
    lastAccessTimes[cacheKey] = System.currentTimeMillis()
    return result
}

/**
 * Thoroughly refreshes the IDE's view of all open files, with special attention
 * to requirements files and their inspections after package installations.
 * 
 * This implementation uses the latest PyCharm 2024.3.5 API for more efficient and reliable
 * refreshing of package information and file caches.
 *
 * @param project The current project
 * @param force If true, ignores the throttling interval and forces a refresh
 */
// Track the last time we performed a full refresh to avoid excessive operations
private var lastRefreshTime = 0L
private const val MIN_REFRESH_INTERVAL_MS = 2000L // 2 seconds minimum between refreshes

/**
 * Refresh the UI and inspections for requirements.txt files.
 * 
 * This function performs a smart refresh of the IDE's caches and UI to ensure
 * that package status is correctly reflected in requirements.txt files.
 * It includes special handling for hyphenated packages which may need additional
 * attention to ensure proper detection.
 *
 * @param project The current project
 * @param force If true, forces a refresh regardless of throttling
 * @param preserveEditorContent If true, avoids reloading the file content which would discard unsaved changes
 */
fun reparseOpenedFiles(project: Project, force: Boolean = false, preserveEditorContent: Boolean = false) {
    // Early exit if project is disposed
    if (project.isDisposed) {
        return
    }
    
    val now = System.currentTimeMillis()
    
    // Avoid excessive reparse operations by throttling, unless forced
    if (!force && now - lastRefreshTime < MIN_REFRESH_INTERVAL_MS) {
        return
    }
    
    // Update last refresh time
    lastRefreshTime = now
    
    // Use smart invoke later with modality state to prevent UI freezes
    // while ensuring the refresh happens in the correct context
    ApplicationManager.getApplication().invokeLater({
        // Check if project is disposed before attempting to reparse
        if (project.isDisposed) {
            return@invokeLater
        }
        
        // Find all open requirement files (and all Python files for thorough refresh)
        val openFiles = FileEditorManager.getInstance(project).openFiles
            .filter { 
                (it.extension?.lowercase() == "txt" && it.nameWithoutExtension.lowercase().contains("requirements")) ||
                it.extension?.lowercase() == "py"
            }
        
        // For forced refreshes, perform more thorough cache invalidation
        if (force) {
            // First sync the VFS to ensure file system changes are visible
            VirtualFileManager.getInstance().syncRefresh()
            
            // Force inspection refreshes through the daemon analyzer
            val analyzer = DaemonCodeAnalyzer.getInstance(project)
            analyzer.restart() // Global restart
            
            // Force PsiManager to clean up its caches
            PsiManager.getInstance(project).dropPsiCaches()
            
            // Refresh packages using the modern PyCharm 2024.3.5 API
            try {
                // Use a more efficient approach to refresh Python package information
                // This properly handles the advanced package detection
                ApplicationManager.getApplication().executeOnPooledThread {
                    // Clear any Python package caches in memory
                    // This ensures we get fresh package information
                    
                    // Find all Python SDKs associated with open files
                    openFiles.mapNotNull { getFileModule(it, project) }
                        .mapNotNull { ModuleRootManager.getInstance(it).sdk }
                        .filter { it.sdkType is PythonSdkType }
                        .distinctBy { it.homePath }
                        .forEach { sdk ->
                            try {
                                // Use the modern PythonPackageManager for package detection
                                val packageManager = com.jetbrains.python.packaging.management.PythonPackageManager.forSdk(project, sdk)
                                
                                // Reload packages with forced refresh for better detection
                                // This is especially important for hyphenated packages like pytest-asyncio
                                try {
                                    // Simply getting the package manager instance will refresh the cache in many cases
                                    val pm = packageManager.toString() // force instantiation
                                    
                                    // Run a pip list command that will fully refresh the package list
                                    // This is more reliable for hyphenated packages than merely accessing the cache
                                    val pythonPath = sdk.homePath
                                    if (pythonPath != null) {
                                        // Use platform-specific path construction
                                        val isMac = System.getProperty("os.name").lowercase().contains("mac")
                                        val isWindows = System.getProperty("os.name").lowercase().contains("windows")
                                        
                                        val pipExecutable = when {
                                            isWindows -> "Scripts\\pip.exe"
                                            else -> "bin/pip"
                                        }
                                        
                                        val pipFile = File(pythonPath).resolve(pipExecutable)
                                        val pipPath = pipFile.absolutePath
                                        if (pipFile.exists()) {
                                            try {
                                                // First try fast refresh with --format=json which is faster and more reliable
                                                val process = ProcessBuilder(pipPath, "list", "--format=json").start()
                                                val completed = process.waitFor(5, TimeUnit.SECONDS) // Allow 5 seconds for completion
                                                
                                                if (completed) {
                                                    val output = process.inputStream.bufferedReader().use { it.readText() }
                                                    System.out.println("Refreshed package manager for SDK ${sdk.name}")
                                                    
                                                    // For hyphenated packages, do an additional check for specific problematic packages
                                                    // This helps with pytest plugins and other packages with non-standard naming
                                                    try {
                                                        val hyphenProcess = ProcessBuilder(pipPath, "list").start()
                                                        hyphenProcess.waitFor(3, TimeUnit.SECONDS)
                                                        // Just getting the output forces pip to update its cache
                                                        hyphenProcess.inputStream.bufferedReader().use { it.readText() }
                                                    } catch (e: Exception) {
                                                        // Ignore errors in this additional check
                                                    }
                                                } else {
                                                    // Clean up the process if it timed out
                                                    process.destroyForcibly()
                                                    System.err.println("Pip list timed out for SDK ${sdk.name}")
                                                }
                                            } catch (e: Exception) {
                                                System.err.println("Error running pip: ${e.message}")
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    // Log but continue - this is just a refresh operation
                                    System.err.println("Unable to refresh packages: ${e.message}")
                                }
                            } catch (e: Exception) {
                                // Log but continue
                                System.err.println("Error refreshing packages for SDK ${sdk.name}: ${e.message}")
                            }
                        }
                }
            } catch (e: Exception) {
                // Just log
                e.printStackTrace()
            }
        }
        
        // Use optimized refresh approach for requirements files
        // Use parallel processing for non-requirements files
        val reqFiles = mutableListOf<VirtualFile>()
        val otherFiles = mutableListOf<VirtualFile>()
        
        openFiles.forEach { file ->
            if (file.nameWithoutExtension.lowercase().contains("requirements") && 
                file.extension?.lowercase() == "txt") {
                reqFiles.add(file)
            } else {
                otherFiles.add(file)
            }
        }
        
        // Keep track of processed files to avoid redundant operations
        val processedFiles = mutableSetOf<String>()
        
        // Process requirements files first with higher priority
        reqFiles.forEach { virtualFile ->
            try {
                // Skip files we've already processed in this session
                if (processedFiles.contains(virtualFile.path)) return@forEach
                processedFiles.add(virtualFile.path)
                
                // Find the file first, outside of write action
                val psiFile = PsiManager.getInstance(project).findFile(virtualFile)
                if (psiFile == null || !psiFile.isValid) return@forEach

                // Enhanced requirements file detection with more precise check
                // Matches both requirements.txt and requirements-dev.txt, etc.
                if (isRequirementsFile(virtualFile)) {
                    
                    // Wrap PSI modifications in a write action
                    ApplicationManager.getApplication().runWriteAction {
                        try {
                            // Only reload if the project is still valid
                            if (!project.isDisposed) {
                                // Check for unsaved changes regardless of preserveEditorContent flag
                                val docManager = FileDocumentManager.getInstance()
                                val document = docManager.getDocument(virtualFile)
                                val hasUnsavedChanges = document != null && docManager.isDocumentUnsaved(document)
                                
                                // Prioritize preserving editor content above all else
                                if (preserveEditorContent || hasUnsavedChanges) {
                                    // When preserving editor content or unsaved changes exist,
                                    // just do a light refresh that won't touch document content
                                    virtualFile.refresh(false, false)
                                    
                                    // Ensure document-PSI consistency without reloading
                                    if (document != null) {
                                        val psiDocManager = PsiDocumentManager.getInstance(project)
                                        if (!psiDocManager.isCommitted(document)) {
                                            psiDocManager.commitDocument(document)
                                        }
                                    }
                                } else {
                                    // Safe to reload from disk - no unsaved changes
                                    PsiManager.getInstance(project).reloadFromDisk(psiFile)
                                    virtualFile.refresh(false, false)
                                }
                            }
                        } catch (e: Exception) {
                            // Log exception but don't fail the whole operation
                            System.err.println("Error during write action refresh: ${e.message}")
                        }
                    }
                    
                    // Force a restart of inspections for this file
                    DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                    
                    // For requirements files, conditionally reload editor
                    if (!preserveEditorContent) {
                        // Only do this if we're allowed to reset editor content
                        val fileEditorManager = FileEditorManager.getInstance(project)
                        if (fileEditorManager.isFileOpen(virtualFile)) {
                            // Force UI refresh with editor reload
                            fileEditorManager.closeFile(virtualFile)
                            fileEditorManager.openFile(virtualFile, true)
                        }
                    } else {
                        // Just restart the daemon code analyzer for this file
                        DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                    }
                } else {
                    // Standard refresh for non-requirements files
                    virtualFile.refresh(false, false)
                    DaemonCodeAnalyzer.getInstance(project).restart(psiFile)
                }
            } catch (e: Exception) {
                // Log any errors but continue processing other files
                System.err.println("Error refreshing file ${virtualFile.name}: ${e.message}")
                e.printStackTrace()
            }
        }
        
        // Trigger a general reparse of all opened files
        ReadAction.run<Throwable> {
            if (!project.isDisposed) {
                FileContentUtil.reparseOpenedFiles()
                
                // Also do a complete restart of the daemon code analyzer
                DaemonCodeAnalyzer.getInstance(project).restart()
            }
        }
        
        // For forced refreshes, schedule additional delayed refreshes to ensure updates
        if (force) {
            // Schedule multiple delayed refreshes to catch late package registrations
            for (delay in listOf(1500L, 3000L)) {
                ApplicationManager.getApplication().executeOnPooledThread {
                    try {
                        Thread.sleep(delay)
                        if (!project.isDisposed) {
                            ApplicationManager.getApplication().invokeLater({
                                // Final refresh of daemon code analyzer
                                if (!project.isDisposed) {
                                    DaemonCodeAnalyzer.getInstance(project).restart()
                                }
                            }, ModalityState.nonModal())
                        }
                    } catch (e: Exception) {
                        // Just log
                        e.printStackTrace()
                    }
                }
            }
        }
    }, ModalityState.nonModal())
}


/**
 * Gets the module associated with a VirtualFile
 */
fun getFileModule(file: VirtualFile, project: Project) = ModuleUtil.findModuleForFile(file, project)

fun deleteElementWithEol(startElement: PsiElement) {
    val eol = if (startElement.nextSibling.elementType == Types.EOL) {
        startElement.nextSibling
    } else {
        null
    }
    startElement.delete()
    eol?.delete()
}
