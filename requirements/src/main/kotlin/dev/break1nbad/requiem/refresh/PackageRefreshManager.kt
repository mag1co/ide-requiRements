package dev.break1nbad.requiem.refresh

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManagerListener
import dev.break1nbad.requiem.reparseOpenedFiles
import kotlinx.coroutines.*
import java.util.concurrent.TimeUnit

/**
 * Smart package refresh manager for RequiRem plugin.
 * 
 * This class implements an intelligent refresh mechanism that listens for Python 
 * package changes and project changes, triggering appropriate UI refreshes
 * while preventing excessive refreshes or performance issues.
 * 
 * It leverages the optimized reparseOpenedFiles function in Utils.kt
 * to ensure that requirements.txt files are properly updated.
 */
class PackageRefreshManager : ProjectManagerListener {
    private val refreshScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val refreshDebounceMap = mutableMapOf<Project, Job>()
    
    companion object {
        // Singleton instance access
        fun getInstance(): PackageRefreshManager {
            return ApplicationManager.getApplication().getService(PackageRefreshManager::class.java)
                ?: PackageRefreshManager()
        }
        
        // Constants for timing
        private const val DEBOUNCE_DELAY_MS = 1000L  // 1 second debounce
        private const val PERIODIC_REFRESH_MS = 10000L  // 10 second periodic refresh
    }
    
    /**
     * Triggered when a project is opened
     */
    override fun projectOpened(project: Project) {
        if (project.isDisposed) return
        
        // Initial refresh of requirements files when project opens
        refreshScope.launch {
            delay(2000) // Wait for project to fully load
            scheduleSmartRefresh(project)
        }
        
        // Set up periodic refresh on a lower frequency
        refreshScope.launch {
            while (isActive && !project.isDisposed) {
                delay(PERIODIC_REFRESH_MS)
                reparseOpenedFiles(project, false) // Non-forced refresh
            }
        }
    }
    
    /**
     * Triggered when a project is closed
     */
    override fun projectClosed(project: Project) {
        refreshDebounceMap[project]?.cancel()
        refreshDebounceMap.remove(project)
    }
    
    /**
     * Schedule a smart refresh with debouncing
     */
    fun scheduleSmartRefresh(project: Project, forced: Boolean = false) {
        if (project.isDisposed) return
        
        // Cancel any pending refresh for this project
        refreshDebounceMap[project]?.cancel()
        
        // Schedule a new refresh with debouncing
        refreshDebounceMap[project] = refreshScope.launch {
            delay(DEBOUNCE_DELAY_MS)
            
            // Perform the actual refresh on the correct thread
            withContext(Dispatchers.Default) {
                try {
                    reparseOpenedFiles(project, forced)
                } catch (e: Exception) {
                    // Log but don't propagate the exception
                    System.err.println("Error during refresh: ${e.message}")
                }
            }
        }
    }
}
