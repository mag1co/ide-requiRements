package dev.break1nbad.requiem.codeInspection

import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.codeInspection.LocalInspectionToolSession
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.editor.Document
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.psi.RequirementsFile
import java.util.concurrent.ConcurrentHashMap

/**
 * Inspection that detects duplicate package entries in requirements files.
 * Optimized for performance with caching and efficient parsing.
 */
class DuplicatedInspection : RequirementsInspection() {
    companion object {
        private val LOG = Logger.getInstance(DuplicatedInspection::class.java)
        
        // Cache of last inspection time by file path to prevent excessive inspections
        private val lastInspectionTime = ConcurrentHashMap<String, Long>()
        
        // Minimum time between inspections (milliseconds)
        private const val MIN_INSPECTION_INTERVAL = 150L
        
        /**
         * Force refresh for a file immediately
         */
        fun forceRefreshForFile(file: PsiFile) {
            if (!file.isValid) return
            
            val path = file.virtualFile?.path ?: return
            val currentTime = System.currentTimeMillis()
            val lastTime = lastInspectionTime[path] ?: 0
            
            // Only force refresh if it's been a while since the last inspection
            if (currentTime - lastTime > MIN_INSPECTION_INTERVAL) {
                LOG.debug("Forcing refresh for ${file.name}")
                lastInspectionTime[path] = currentTime
                DaemonCodeAnalyzer.getInstance(file.project).restart(file)
            }
        }
    }
    
    override fun buildVisitor(
        holder: ProblemsHolder,
        isOnTheFly: Boolean,
        session: LocalInspectionToolSession
    ): PsiElementVisitor {
        val file = session.file
        val path = file.virtualFile?.path
        
        if (path != null) {
            val currentTime = System.currentTimeMillis()
            val lastTime = lastInspectionTime[path] ?: 0
            
            // Update last inspection time
            lastInspectionTime[path] = currentTime
            
            // Log inspection timing for debugging
            if (LOG.isDebugEnabled) {
                LOG.debug("Inspection for ${file.name}, delta=${currentTime - lastTime}ms")
            }
        }
        
        return DuplicatedInspectionVisitor(holder, isOnTheFly, session)
    }
    
    // Must run for whole file to detect all duplicates
    override fun runForWholeFile(): Boolean = true
    
    // Set display name for inspection
    override fun getDisplayName(): String = "Duplicate package entry"
    
    // Make sure our inspection is immediately available
    override fun getShortName(): String = "requirements.DuplicatedInspection"
}


/**
 * Visitor that detects duplicate package entries in requirements files.
 * Optimized for performance with efficient parsing and caching.
 */
private class DuplicatedInspectionVisitor(
    holder: ProblemsHolder,
    onTheFly: Boolean,
    session: LocalInspectionToolSession
) : BaseInspectionVisitor(holder, onTheFly, session) {
    
    private val LOG = Logger.getInstance(DuplicatedInspectionVisitor::class.java)
    
    // Cached regex pattern for package detection
    private val packagePattern = Regex("^\\s*([A-Za-z0-9._-]+)\\s*([<>=~!].+)?.*$")
    
    override fun visitRequirementsFile(element: RequirementsFile) {
        try {
            if (LOG.isDebugEnabled) {
                LOG.debug("Visiting requirements file ${element.name}")
            }
            
            // Get document
            val document = PsiDocumentManager.getInstance(element.project)
                .getDocument(element.containingFile) ?: return
            
            // Use a hybrid approach for package detection:
            // 1. First try PSI-based detection (more accurate for existing packages)
            // 2. Then use direct text parsing (catches newly added packages)
            // 3. Combine results efficiently
            
            // Start with PSI-based detection
            val psiPackages = collectPsiPackages(element, document)
            
            // Only use direct parsing if PSI parsing might have missed something
            // (e.g., when document was recently modified)
            val directPackages = if (isRecentlyModified(element)) {
                parsePackagesDirectly(document.text)
            } else {
                emptyList()
            }
            
            // Combine packages efficiently
            val allPackages = combinePackageSets(directPackages, psiPackages)
            
            // Detect and report duplicates
            detectDuplicates(allPackages, holder)
        } catch (e: Exception) {
            LOG.error("Error in duplicate detection: ${e.message}", e)
        }
    }
    
    /**
     * Check if the file was recently modified (which might cause PSI to be out of sync)
     */
    private fun isRecentlyModified(element: RequirementsFile): Boolean {
        val virtualFile = element.virtualFile ?: return false
        
        // Consider the file recently modified if it was modified in the last second
        return System.currentTimeMillis() - virtualFile.timeStamp < 1000
    }
    
    /**
     * Parse packages directly from text - this is more reliable for detecting
     * packages that have just been added manually and might not be in PSI yet
     */
    private fun parsePackagesDirectly(text: String): List<PackageEntry> {
        val result = mutableListOf<PackageEntry>()
        val lines = text.lines()
        
        for ((lineIdx, line) in lines.withIndex()) {
            // Skip comments and empty lines
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith('#')) continue
            
            // Match package pattern
            val match = packagePattern.find(trimmed)
            if (match != null) {
                val packageName = match.groupValues[1].trim().lowercase() // Normalize to lowercase
                val versionSpec = match.groupValues[2].trim()
                
                // Create a placeholder requirement and add to results
                val placeholder = DirectPackageEntry(packageName, versionSpec, lineIdx + 1, line)
                result.add(PackageEntry(packageName, placeholder, lineIdx + 1, versionSpec))
            }
        }
        
        return result
    }
    
    /**
     * Collect packages through PSI (traditional approach)
     */
    private fun collectPsiPackages(element: RequirementsFile, document: Document): List<PackageEntry> {
        val result = mutableListOf<PackageEntry>()
        
        for (req in element.enabledRequirements()) {
            try {
                if (!req.isValid || !req.isPhysical) continue
                
                if (req !is NameReq) continue  // Only process named requirements
                
                val packageName = req.displayName.lowercase() // Normalize to lowercase
                val lineNumber = document.getLineNumber(req.textOffset) + 1
                
                // Get version string if available
                val versionText = if (req.extras != null) req.extras!!.text else ""
                
                // Create wrapper for NameReq that implements our interface
                val reqWrapper = object : RequirementEntry {
                    override val isValid: Boolean = req.isValid
                    override val isPhysical: Boolean = req.isPhysical
                    val original: NameReq = req
                }
                
                result.add(PackageEntry(packageName, reqWrapper, lineNumber, versionText))
            } catch (e: Exception) {
                LOG.debug("Error processing PSI requirement: ${e.message}")
            }
        }
        
        return result
    }
    
    /**
     * Combine both sets of packages efficiently, giving priority to PSI packages
     * but ensuring all packages from direct parsing are included
     */
    private fun combinePackageSets(
        directPackages: List<PackageEntry>,
        psiPackages: List<PackageEntry>
    ): List<PackageEntry> {
        // If there are no direct packages, just return PSI packages
        if (directPackages.isEmpty()) return psiPackages
        
        val result = mutableListOf<PackageEntry>()
        result.addAll(psiPackages)
        
        // Add direct packages that don't match any PSI package by line number
        val psiLines = psiPackages.map { it.lineNumber }.toSet()
        for (direct in directPackages) {
            if (direct.lineNumber !in psiLines) {
                result.add(direct)
            }
        }
        
        return result
    }
    
    /**
     * Detect and report duplicates
     */
    private fun detectDuplicates(packages: List<PackageEntry>, holder: ProblemsHolder) {
        // Map of package name to list of entries with that name
        val packageMap = mutableMapOf<String, MutableList<PackageEntry>>()
        
        // Group packages by name
        for (pkg in packages) {
            packageMap
                .getOrPut(pkg.packageName.lowercase()) { mutableListOf() }
                .add(pkg)
        }
        
        // Process each group to find duplicates
        for ((packageName, entries) in packageMap) {
            if (entries.size > 1) {
                LOG.debug("Found ${entries.size} entries for package '$packageName'")
                
                // First entry is considered the original
                val original = entries.minByOrNull { it.lineNumber } ?: continue
                
                // All others are duplicates
                for (duplicate in entries) {
                    if (duplicate === original) continue
                    
                    // Construct message
                    val message = buildDuplicateMessage(duplicate, original)
                    
                    // Check if we can get the original NameReq to register problem
                    val nameReq = when (val req = duplicate.requirement) {
                        is DirectPackageEntry -> null // Text-based entries can't be highlighted
                        else -> {
                            // Try to extract the original NameReq via reflection
                            try {
                                val field = req.javaClass.getDeclaredField("original")
                                field.isAccessible = true
                                field.get(req) as? NameReq
                            } catch (e: Exception) {
                                LOG.debug("Failed to get original NameReq: ${e.message}")
                                null
                            }
                        }
                    }
                    
                    // If we have a valid NameReq, register the problem
                    if (nameReq != null && nameReq.isValid && nameReq.isPhysical) {
                        LOG.debug("Registering duplicate problem for '$packageName' on line ${duplicate.lineNumber}")
                        try {
                            // Make sure it's a valid element for quick fix
                            if (nameReq.containingFile != null && 
                                nameReq.containingFile.isValid && 
                                nameReq.parent != null && 
                                nameReq.textLength > 0) {
                                
                                holder.registerProblem(
                                    nameReq,
                                    message,
                                    // Use a simple quick fix provider instead of direct construction
                                    // to avoid assertion errors when element becomes invalid
                                    object : com.intellij.codeInspection.LocalQuickFix {
                                        override fun getFamilyName(): String = "Remove duplicate"
                                        override fun getName(): String = "Remove duplicate"
                                        
                                        override fun applyFix(project: com.intellij.openapi.project.Project, descriptor: com.intellij.codeInspection.ProblemDescriptor) {
                                            val element = descriptor.psiElement
                                            if (element != null && element.isValid) {
                                                com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
                                                    try {
                                                        dev.break1nbad.requiem.deleteElementWithEol(element)
                                                    } catch (e: Exception) {
                                                        LOG.warn("Error removing duplicate: ${e.message}")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                )
                            } else {
                                LOG.debug("Skipping quick fix for '$packageName' - element not suitable for fix")
                            }
                        } catch (e: Exception) {
                            LOG.warn("Error creating problem for duplicate '$packageName': ${e.message}")
                        }
                    } else {
                        LOG.debug("Cannot register problem for non-PSI duplicate of '$packageName' on line ${duplicate.lineNumber}")
                    }
                }
            }
        }
    }
    
    private fun buildDuplicateMessage(duplicate: PackageEntry, original: PackageEntry): String {
        val duplicateVersion = if (duplicate.versionText.isNotEmpty()) " (${duplicate.versionText})" else ""
        val originalVersion = if (original.versionText.isNotEmpty()) " (${original.versionText})" else ""
        
        return "The '${duplicate.packageName}'$duplicateVersion on line ${duplicate.lineNumber} " +
               "is a duplicate of '${original.packageName}'$originalVersion on line ${original.lineNumber}"
    }
    
    /**
     * Interface for requirements to allow both PSI-based and text-based entries
     */
    private interface RequirementEntry {
        val isValid: Boolean
        val isPhysical: Boolean
    }
    
    /**
     * Placeholder for packages found via direct text parsing
     */
    private data class DirectPackageEntry(
        val packageName: String,
        val versionSpec: String,
        val lineNumber: Int,
        val rawText: String
    ) : RequirementEntry {
        // These values allow us to use the same code path for both types
        override val isValid: Boolean = true
        override val isPhysical: Boolean = false
    }
    
    // Data class to hold package information
    private data class PackageEntry(
        val packageName: String,
        val requirement: RequirementEntry,  // Now accepts either NameReq or DirectPackageEntry
        val lineNumber: Int,
        val versionText: String
    )
}
