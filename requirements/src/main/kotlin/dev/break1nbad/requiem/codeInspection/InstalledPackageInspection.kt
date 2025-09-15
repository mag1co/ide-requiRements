package dev.break1nbad.requiem.codeInspection

import com.intellij.codeInspection.LocalInspectionToolSession
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.diagnostic.Logger
import com.intellij.psi.PsiElementVisitor
import com.jetbrains.python.packaging.PyPackageVersion
import com.jetbrains.python.packaging.PyPackageVersionNormalizer
import com.jetbrains.python.packaging.management.PythonPackageManager
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import dev.break1nbad.requiem.compareTo
import dev.break1nbad.requiem.getInstalledVersion
import dev.break1nbad.requiem.canonicalizeName
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.pypi.getVersionsAsync
import dev.break1nbad.requiem.quickfix.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class InstalledPackageInspection : RequirementsInspection() {
    companion object {
        private val LOG = Logger.getInstance(InstalledPackageInspection::class.java)
        
        // Fast thread-safe local cache to supplement the PyPackageCache
        private val packageCheckCache = ConcurrentHashMap<String, Pair<Long, PyPackageVersion?>>(100)
        
        // Use a shorter TTL in debug mode, longer in production
        private val CACHE_TTL_MS = if (System.getProperty("dev.break1nbad.requiem.debug") != null) {
            15000L // 15 seconds in debug mode
        } else {
            60000L // 1 minute in production
        }
        
        // Clear cache when needed (called after package installs/uninstalls)
        fun invalidateCache() {
            LOG.debug("Invalidating InstalledPackageInspection cache")
            packageCheckCache.clear()
        }
        
        // Get cached version or null if no cache or expired
        fun getCachedVersion(packageName: String): PyPackageVersion? {
            val entry = packageCheckCache[packageName] ?: return null
            val (timestamp, version) = entry
            
            // Check if cache entry is still valid
            return if (System.currentTimeMillis() - timestamp < CACHE_TTL_MS) {
                version
            } else {
                // Expired entry - remove it and return null
                packageCheckCache.remove(packageName)
                null
            }
        }
        
        // Update cache with new version
        fun updateCache(packageName: String, version: PyPackageVersion?) {
            packageCheckCache[packageName] = Pair(System.currentTimeMillis(), version)
        }
    }
    
    override fun buildVisitor(
        holder: ProblemsHolder,
        isOnTheFly: Boolean,
        session: LocalInspectionToolSession
    ): PsiElementVisitor {
        return InstalledPackageInspectionVisitor(holder, isOnTheFly, session)
    }
}

private class InstalledPackageInspectionVisitor(
    holder: ProblemsHolder,
    onTheFly: Boolean,
    session: LocalInspectionToolSession
) : BaseInspectionVisitor(holder, onTheFly, session) {
    
    companion object {
        private val LOG = Logger.getInstance(InstalledPackageInspectionVisitor::class.java)
        
        /**
         * Canonicalize a package name for more accurate searches
         */
        private fun canonicalizeName(packageName: String): String {
            return packageName.lowercase().trim()
        }
        
        // We now rely entirely on PyCharm's package manager for package detection
    }
    
    /**
     * Utility method to compare two version strings
     * @return positive if v1 > v2, negative if v1 < v2, 0 if equal
     */
    private fun compareVersions(v1: String, v2: String): Int {
        val v1Parts = v1.split(".").map { it.toIntOrNull() ?: 0 }
        val v2Parts = v2.split(".").map { it.toIntOrNull() ?: 0 }
        
        // Compare each part
        val maxLength = maxOf(v1Parts.size, v2Parts.size)
        for (i in 0 until maxLength) {
            val part1 = v1Parts.getOrNull(i) ?: 0
            val part2 = v2Parts.getOrNull(i) ?: 0
            
            val comparison = part1.compareTo(part2)
            if (comparison != 0) {
                return comparison
            }
        }
        
        return 0
    }
    
    override fun visitNameReq(element: NameReq) {
        val sdk = sdk ?: return
        val pythonInfo = pythonInfo ?: return
        if (!element.enabled(pythonInfo.map)) {
            return
        }
        val packageName = ReadAction.compute<String?, Throwable> {
            element.name.text
        } ?: return
        val project = holder.project
        
        // Use coroutines to parallelize version fetching and package detection
        runBlocking {
            coroutineScope {
                // Get versions asynchronously
                val versionsDeferred = async(Dispatchers.IO) {
                    getVersionsAsync(project, sdk, packageName).get()
                }
                
                // Directly use PyCharm's package manager for package detection
                val packageManager = PythonPackageManager.forSdk(project, sdk)
                
                // Check cache first to avoid expensive lookups
                var installed = InstalledPackageInspection.getCachedVersion(packageName)
                val canonicalName = canonicalizeName(packageName)
                var directlyInstalled = false
                
                // If no cached value, query through PyCharm's package manager
                if (installed == null) {
                    try {
                        // Use PyCharm's built-in package manager as the primary source of truth
                        val pkgManager = com.jetbrains.python.packaging.PyPackageManager.getInstance(sdk)
                        val installedPackages = pkgManager.packages
                            
                        if (installedPackages != null) {
                            // Find package by name with flexible matching rules
                            val installedPackage = installedPackages.find { pkg ->
                                // More flexible name matching to catch package variations
                                pkg.name.equals(packageName, ignoreCase = true) ||
                                pkg.name.replace('-', '_').equals(packageName.replace('-', '_'), ignoreCase = true)
                            }
                                
                            if (installedPackage != null) {
                                // Package found through PyCharm's package manager
                                LOG.debug("Found package $packageName with version ${installedPackage.version} via package manager")
                                installed = getInstalledVersion(project, sdk, packageName, false)
                            }
                        }
                            
                    } catch (e: Exception) {
                        LOG.warn("Error checking packages for $packageName", e)
                    }
                    
                    // Save to cache to speed up future checks
                    InstalledPackageInspection.updateCache(packageName, installed)
                }
                
                // Wait for version info to complete
                val versions = versionsDeferred.await() ?: return@coroutineScope
                
                // Find suitable version
                val suitableVersion = versions.find { version ->
                    element.versionspec?.isActual(version.presentableText) ?: true
                }
                
                val latest = versions.firstOrNull {
                    it.pre == null
                }
        
                val isInstalledIsActual = installed != null && 
                        (element.versionspec?.isActual(installed.presentableText) ?: true)
                
                // Create version info summary
                val versionsInfo = "required: ${suitableVersion?.presentableText ?: "<nothing>"}, " +
                               "installed: ${installed?.presentableText ?: "<nothing>"}, " +
                               "latest: ${latest?.presentableText ?: "<nothing>"}"
                
                // Save to cache to speed up future checks
                InstalledPackageInspection.updateCache(packageName, installed)
        
                // Register appropriate problems based on version status with different highlight types
                if (installed == null) {
                    // Package is not installed - this requires action
                    holder.registerProblem(
                        element,
                        "Package '$packageName' is not installed",
                        ProblemHighlightType.ERROR, // Error level since package is missing 
                        InstallPackageQuickFix(
                            element,
                            "Install package '$packageName'", 
                            suitableVersion?.presentableText ?: ""
                        )
                    )
                } else if (element.versionspec != null && !element.versionspec!!.isActual(installed.presentableText)) {
                    // Installed package doesn't match version spec
                    val comparison = compareVersions(installed.presentableText, 
                                                    suitableVersion?.presentableText ?: "0.0.0")
                    
                    if (comparison < 0) {
                        // Installed version is older than required - needs upgrade
                        holder.registerProblem(
                            element,
                            "Package '$packageName' needs upgrade: ${installed.presentableText} → ${suitableVersion?.presentableText}",
                            ProblemHighlightType.WARNING, // Warning level for version mismatch
                            InstallPackageQuickFix(
                                element,
                                "Upgrade to version ${suitableVersion?.presentableText}", 
                                suitableVersion?.presentableText ?: "",
                                true
                            )
                        )
                    } else if (comparison > 0) {
                        // Installed version is newer than required - could be downgraded but not critical
                        holder.registerProblem(
                            element,
                            "Package '$packageName': installed ${installed.presentableText} is newer than required ${suitableVersion?.presentableText}",
                            ProblemHighlightType.INFORMATION, // Information level since having newer version is not a problem
                            InstallPackageQuickFix(
                                element,
                                "Update requirements to match installed version", 
                                installed.presentableText,
                                true
                            )
                        )
                    } else {
                        // Exact version comparison can't determine relationship - offer reinstall
                        holder.registerProblem(
                            element,
                            "Package '$packageName' version mismatch: installed=${installed.presentableText}, required=${suitableVersion?.presentableText}",
                            ProblemHighlightType.INFORMATION, // Information level since this is not necessarily a critical issue
                            InstallPackageQuickFix(
                                element,
                                "Reinstall with required version", 
                                suitableVersion?.presentableText ?: "",
                                true
                            )
                        )
                    }
                }
                
                // Add check for newer version availability
                if (latest != null && suitableVersion != null && suitableVersion < latest) {
                    // Highlight outdated requirements
                    val message = "'$packageName ${suitableVersion.presentableText}': " +
                            "the required version is outdated ($versionsInfo)"
                    holder.registerProblem(
                        element,
                        message,
                        ProblemHighlightType.WEAK_WARNING,
                        InstallPackageQuickFix(
                            element,
                            "Upgrade '$packageName' requirement " +
                                    "to '==${latest.presentableText}' " +
                                    "and install the latest version " +
                                    "($versionsInfo)",
                            latest.presentableText,
                            true
                        )
                    )
                }
            }
        }
    }
    
    // Helper function to check if a version meets requirements
    fun isVersionActual(
        element: NameReq,
        installedVersion: PyPackageVersion
    ): Boolean {
        return element.versionspec?.isActual(installedVersion.presentableText) ?: true
    }
    
    // Helper method to format version information
    fun formatVersionInfo(required: PyPackageVersion?, installed: PyPackageVersion?, latest: PyPackageVersion?): String {
        return "required: ${required?.presentableText ?: "<nothing>"}, " +
               "installed: ${installed?.presentableText ?: "<nothing>"}, " +
               "latest: ${latest?.presentableText ?: "<nothing>"}"
    }
}
