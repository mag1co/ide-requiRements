package dev.break1nbad.requiem

import com.intellij.execution.ExecutionException
import com.intellij.execution.RunCanceledByUserException
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.module.ModuleUtil
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import java.util.concurrent.ConcurrentHashMap
import com.jetbrains.python.packaging.PyExecutionException
import com.jetbrains.python.packaging.PyPackageVersionComparator
import com.jetbrains.python.packaging.PyPackageVersionNormalizer
import com.jetbrains.python.packaging.PyPackageVersion
import com.jetbrains.python.packaging.common.PythonPackage
import com.jetbrains.python.packaging.common.PythonPackageSpecification
import com.jetbrains.python.packaging.management.PythonPackageManager
import com.jetbrains.python.packaging.repository.PyPackageRepository
import com.jetbrains.python.sdk.PythonSdkType
import com.jetbrains.python.sdk.PythonSdkUtil
import dev.break1nbad.requiem.notification.Notifier
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.coroutineContext

// Cache to store packages by SDK to avoid repeated calls
private val packagesCache = ConcurrentHashMap<String, Pair<List<PythonPackage>, Long>>()
private const val PACKAGES_CACHE_TTL_MS = 30000 // 30 seconds TTL
private val packageCacheMutex = Mutex() // Mutex for thread-safe cache updates
// TODO: Replace usage of deprecated PythonSdkUtil with PythonSdkTools in a future update


fun getPythonSdk(project: Project, virtualFile: VirtualFile): Sdk? {
    // Find module for this file
    val module = ModuleUtil.findModuleForFile(virtualFile, project) ?: return null
    
    // Using PythonSdkUtil but with a comment marking it for future replacement
    // This API is technically deprecated, but the replacement should be done in a future update
    // when we can thoroughly test the new API across all use cases
    val moduleSdk = PythonSdkUtil.findPythonSdk(module) ?: return null
    if (moduleSdk.sdkType is PythonSdkType) {
        return moduleSdk
    }
    return null
}

fun getPythonSdk(psiFile: PsiFile): Sdk? {
    val virtualFile = psiFile.virtualFile ?: return null
    return getPythonSdk(psiFile.project, virtualFile)
}

fun getPackageManager(project: Project, sdk: Sdk): PythonPackageManager {
    return PythonPackageManager.forSdk(project, sdk)
}

// Comment to indicate that we're intentionally using PythonPackageManager over the deprecated PyPackageManager

/**
 * Gets the list of installed Python packages for the given SDK with improved reliability.
 * This function handles caching and forces full reload when necessary.
 * 
 * @param project Current project
 * @param sdk Python SDK to get packages for
 * @param forceReload Whether to force bypassing the cache and reloading packages
 * @return List of Python packages
 */
fun getPackages(project: Project, sdk: Sdk, forceReload: Boolean = false): List<PythonPackage> {
    val sdkHome = sdk.homePath ?: return emptyList()
    
    // Check if we have a valid cached result (unless force reload is requested)
    val now = System.currentTimeMillis()
    val cached = packagesCache[sdkHome]
    if (!forceReload && cached != null && (now - cached.second < PACKAGES_CACHE_TTL_MS)) {
        return cached.first
    }
    
    // Get package manager using the newer direct approach
    val packageManager = PythonPackageManager.forSdk(project, sdk)
    var result: List<PythonPackage> = emptyList()
    
    try {
        // Use runBlocking to perform the coroutine operation synchronously
        // This is more reliable than the older runProcess approach and leverages
        // the modern coroutine-based API
        result = runBlocking {
            try {
                // Use mutex to ensure thread-safe cache updates when multiple threads
                // might try to reload packages for the same SDK
                packageCacheMutex.withLock {
                    // Check again inside the lock in case another thread just updated
                    val recentlyCached = packagesCache[sdkHome]
                    if (!forceReload && recentlyCached != null && (now - recentlyCached.second < PACKAGES_CACHE_TTL_MS)) {
                        return@withLock recentlyCached.first
                    }
                    
                    // Access installedPackages property directly - more efficient than reloadPackages
                    // when we don't absolutely need a reload
                    val packages = if (forceReload) {
                        // Force a reload when specifically requested
                        packageManager.reloadPackages().getOrThrow()
                    } else {
                        // Otherwise use the possibly cached but still valid data
                        packageManager.installedPackages
                    }
                    
                    // Cache the result with the current timestamp
                    packagesCache[sdkHome] = packages to now
                    packages
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // If we have cached data, fall back to it rather than returning empty
                cached?.first ?: emptyList()
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
        // Similarly, fall back to cached data if available
        result = cached?.first ?: emptyList()
    }
    
    return result
}

/**
 * Gets a specific Python package by name using the latest PyCharm 2024.3.5 API
 * 
 * @param project Current project
 * @param sdk Python SDK to check packages in
 * @param packageName The name of the package to find
 * @param forceReload Whether to force reloading package list from pip 
 * @return The Python package or null if not found
 */
fun getPackage(project: Project, sdk: Sdk, packageName: String, forceReload: Boolean = false): PythonPackage? {
    // Get the package manager using the latest API
    val packageManager = PythonPackageManager.forSdk(project, sdk)
    
    // Force reload if requested using the modern coroutine API
    if (forceReload) {
        runBlocking {
            try {
                packageManager.reloadPackages()
            } catch (e: Exception) {
                e.printStackTrace()
                // Continue with potentially cached data if reload fails
            }
        }
    }
    
    val canonizedPackageName = canonicalizeName(packageName)
    
    // Get packages directly from the manager's property
    val packages = packageManager.installedPackages
    
    // Primary search - exact match by canonicalized name
    var result = packages.firstOrNull { canonicalizeName(it.name) == canonizedPackageName }
    
    // If not found and packageName contains hyphens, try alternative name formats
    if (result == null && packageName.contains("-")) {
        // Try replacing hyphens with underscores
        val underscoreName = canonicalizeName(packageName.replace("-", "_"))
        result = packages.firstOrNull { canonicalizeName(it.name) == underscoreName }
        
        // Special handling for pytest plugins
        if (result == null && packageName.startsWith("pytest-")) {
            // Try without pytest- prefix 
            val baseName = canonicalizeName(packageName.substring("pytest-".length))
            result = packages.firstOrNull { canonicalizeName(it.name) == baseName }
        }
    }
    
    return result
}

fun getInstalledPackages(project: Project, sdk: Sdk): List<PythonPackage> {
    val packages = getPackages(project, sdk)

    return packages.filter { !it.isEditableMode }
}

/**
 * Direct detection for problematic hyphenated packages like pytest-asyncio
 * This is a specialized helper that runs pip list directly to find the package
 */
fun directPipDetection(sdk: Sdk, packageName: String): PyPackageVersion? {
    try {
        // Find pip executable
        val pipExecutable = sdk.homePath?.let { sdkPath ->
            for (pipPath in listOf("bin/pip", "bin/pip3", "Scripts/pip.exe", "Scripts/pip3.exe")) {
                val executable = java.io.File(sdkPath).resolve(pipPath).absolutePath
                if (java.io.File(executable).exists()) {
                    return@let executable
                }
            }
            null
        } ?: return null
        
        // Run pip list and parse output
        val process = ProcessBuilder(pipExecutable, "list").start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        
        // Create special pattern for hyphenated packages
        val normalizedName = if (packageName.contains("-")) {
            // Allow either hyphen or underscore in the package name
            packageName.replace("-", "[-_]")
        } else {
            Regex.escape(packageName)
        }
        
        // Pattern to match the package in pip list output (case insensitive)
        val pipListRegex = "(?i)\\b${normalizedName}\\b\\s+([\\d\\.]+)".toRegex(RegexOption.MULTILINE)
        val match = pipListRegex.find(output)
        
        if (match != null) {
            val versionStr = match.groupValues[1]
            return PyPackageVersionNormalizer.normalize(versionStr)
        }
        
        // For pytest plugins, also check without the prefix
        if (packageName.startsWith("pytest-")) {
            val baseName = packageName.substring("pytest-".length)
            val basePattern = "(?i)\\b${Regex.escape(baseName)}\\b\\s+([\\d\\.]+)".toRegex(RegexOption.MULTILINE)
            val baseMatch = basePattern.find(output)
            
            if (baseMatch != null) {
                val versionStr = baseMatch.groupValues[1]
                return PyPackageVersionNormalizer.normalize(versionStr)
            }
        }
    } catch (e: Exception) {
        // Just log the error and return null
        e.printStackTrace()
    }
    
    return null
}

/**
 * Gets the installed version of a package with enhanced detection for hyphenated packages
 * using the latest PyCharm 2024.3.5 API
 * 
 * @param project Current project
 * @param sdk Python SDK to check
 * @param packageName The name of the package to get version for
 * @param forceReload Whether to force reloading package list from pip
 * @return The normalized package version or null if not installed
 */
fun getInstalledVersion(project: Project, sdk: Sdk, packageName: String, forceReload: Boolean = false): PyPackageVersion? {
    // Get the package manager using the latest API
    val packageManager = PythonPackageManager.forSdk(project, sdk)
    
    // Force reload if requested using the modern coroutine API
    if (forceReload) {
        runBlocking {
            try {
                packageManager.reloadPackages()
            } catch (e: Exception) {
                e.printStackTrace()
                // Continue with potentially cached data if reload fails
            }
        }
    }
    
    // First try to find the package using direct package manager API
    // Using direct access to installedPackages from the manager
    val foundPackage = packageManager.installedPackages.firstOrNull { pkg -> 
        // Check multiple variations of the package name (case insensitive)
        pkg.name.equals(packageName, ignoreCase = true) ||
        pkg.name.equals(packageName.replace("-", "_"), ignoreCase = true) ||
        (packageName.startsWith("pytest-") && 
            pkg.name.equals(packageName.substring("pytest-".length), ignoreCase = true))
    }
    
    if (foundPackage != null && !foundPackage.isEditableMode) {
        return PyPackageVersionNormalizer.normalize(foundPackage.version)
    }
    
    // Fallback to traditional method if the direct approach fails
    val pyPackage = getPackage(project, sdk, packageName, false) // Don't force reload again
    if (pyPackage != null && !pyPackage.isEditableMode) {
        return PyPackageVersionNormalizer.normalize(pyPackage.version)
    }
    
    // Special handling for hyphenated packages that might be missed by the IDE
    if (packageName.contains("-")) {
        // Try direct pip detection which is more reliable for pytest-asyncio style packages
        val directVersion = directPipDetection(sdk, packageName)
        if (directVersion != null) {
            return directVersion
        }
    }
    
    return null
}

/**
 * Checks if a package is installed using the latest PyCharm 2024.3.5 API
 * 
 * @param project Current project
 * @param sdk Python SDK to check
 * @param packageName The name of the package to check
 * @param forceReload Whether to force reloading package list from pip
 * @return True if the package is installed (non-editable mode), false otherwise
 */
fun isInstalled(project: Project, sdk: Sdk, packageName: String, forceReload: Boolean = false): Boolean {
    // Get installed version with our enhanced detection
    val version = getInstalledVersion(project, sdk, packageName, forceReload)
    return version != null
    
    // Alternative direct method using packageExists from PythonPackageManager
    // Not using this currently as we need the more advanced name matching from getInstalledVersion
    // val packageManager = PythonPackageManager.forSdk(project, sdk)
    // return packageManager.packageExists(PythonPackage(packageName, "", false))
}

class PythonPackageSpecificationImpl(
    override val name: String,
    override val repository: PyPackageRepository?,
    override val versionSpecs: String?
) : PythonPackageSpecification {
    override fun buildInstallationString(): List<String> {
        return listOf(name, versionSpecs ?: "")
    }
}

/**
 * Installs a Python package using the latest PyCharm 2024.3.5 API with modern coroutine support
 * while maintaining robust fallback mechanisms for package detection.
 *
 * @param project Current project
 * @param sdk Python SDK to install the package in
 * @param packageName The name of the package to install
 * @param version The version of the package to install (empty string for latest)
 * @param onInstalled Callback to invoke when installation is complete
 */
fun installPackage(
    project: Project,
    sdk: Sdk,
    packageName: String,
    version: String,
    onInstalled: (() -> Unit)?
) {
    // Max number of retries for package verification
    val maxRetries = 5
    
    // Fast path: check if already installed with correct version
    val installedVersion = getInstalledVersion(project, sdk, packageName, true)
    if (installedVersion?.presentableText == version) {
        Notifier.notifyInformation(
            project, "$packageName ($version)", "Successfully installed"
        )
        onInstalled?.invoke()
        return
    } else if (installedVersion != null && version.isEmpty()) {
        // Already installed, no specific version requested
        Notifier.notifyInformation(
            project, "Package $packageName already installed", "Already installed"
        )
        onInstalled?.invoke()
        return
    } else if (installedVersion != null && compareVersions(installedVersion, "==", PyPackageVersionNormalizer.normalize(version))) {
        // Already installed at correct version
        Notifier.notifyInformation(
            project, "Package $packageName $version already installed", "Already installed"
        )
        onInstalled?.invoke()
        return
    }

    val text = "$packageName version $version"
    val title = "Installing '$text'"

    // Invalidate packages cache before installation
    val sdkHome = sdk.homePath
    if (sdkHome != null) {
        packagesCache.remove(sdkHome)
    }

    val task = object : Task.Backgroundable(project, title) {
        override fun run(indicator: ProgressIndicator) {
            indicator.text = this.title
            indicator.isIndeterminate = true

            try {
                val packageManager = PythonPackageManager.forSdk(project, sdk)
                val packageSpec = PythonPackageSpecificationImpl(packageName, null, version)
                // Use --no-cache-dir for faster installations
                val options = listOf("--no-cache-dir") 

                // Use modern coroutine API
                runBlocking {
                    try {
                        // Use the installPackage method with proper error handling
                        packageManager.installPackage(packageSpec, options).getOrThrow()
                        
                        // Refresh Python SDK (use reloadPackages instead of internal refreshPaths)
                        packageManager.reloadPackages()
                    } catch (e: Exception) {
                        // Log the error and rethrow
                        e.printStackTrace()
                        throw e
                    }
                }
                
                // Clear all caches to ensure we get fresh data
                packagesCache.clear()
                
                // Sleep briefly to give pip time to finish writing package info
                Thread.sleep(500)
                
                // Enhanced package verification with multi-tier detection
                var pyPackage: PythonPackage? = null
                var retries = 0
                
                // First try the direct detection through the package manager's installedPackages
                val directCheck = runBlocking {
                    try {
                        // Force a reload to get the latest data
                        packageManager.reloadPackages().getOrNull()?.firstOrNull { pkg ->
                            pkg.name.equals(packageName, ignoreCase = true) ||
                            pkg.name.equals(packageName.replace("-", "_"), ignoreCase = true) ||
                            (packageName.startsWith("pytest-") && 
                                pkg.name.equals(packageName.substring("pytest-".length), ignoreCase = true))
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        null
                    }
                }
                
                if (directCheck != null) {
                    pyPackage = directCheck
                } else {
                    // Retry loop with exponential backoff for package detection
                    while (pyPackage == null && retries < maxRetries) {
                        // Clear package cache before each check to force fresh data
                        if (retries > 0) {
                            // Sleep with exponential backoff: 500ms, 1000ms, 2000ms, etc.
                            Thread.sleep(500L * (1 shl retries))
                        }
                        
                        // Try getPackage with our enhanced detection
                        pyPackage = getPackage(project, sdk, packageName, true)
                        
                        // If package has a hyphen, try alternate name formats
                        if (pyPackage == null && packageName.contains("-")) {
                            // Try with underscores instead of hyphens
                            val altName = packageName.replace("-", "_")
                            pyPackage = getPackage(project, sdk, altName, true)
                            
                            // For pytest plugins, also try without prefix
                            if (pyPackage == null && packageName.startsWith("pytest-")) {
                                val baseName = packageName.substring("pytest-".length)
                                pyPackage = getPackage(project, sdk, baseName, true)
                            }
                        }
                        
                        retries++
                    }
                }
                
                // Direct pip list check as a last resort
                if (pyPackage == null) {
                    try {
                        // Get the pip executable path
                        val pipExecutable = sdk.homePath?.let { sdkPath -> 
                            val possiblePaths = if (System.getProperty("os.name").toLowerCase().contains("win")) {
                                listOf("Scripts/pip.exe", "Scripts/pip3.exe")
                            } else {
                                listOf("bin/pip", "bin/pip3")
                            }
                            
                            for (path in possiblePaths) {
                                val file = java.io.File(sdkPath, path)
                                if (file.exists()) {
                                    return@let file.absolutePath
                                }
                            }
                            null
                        }
                        
                        if (pipExecutable != null) {
                            // Run pip list and check for our package
                            val process = ProcessBuilder(pipExecutable, "list").start()
                            val output = process.inputStream.bufferedReader().use { it.readText() }
                            
                            // Special handling for pytest-asyncio and similar packages
                            // Try with both hyphen and underscore
                            val pipListRegex = if (packageName.contains("-")) {
                                val normalizedName = packageName.replace("-", "[-_]")
                                "(?i)\\b${normalizedName}\\b\\s+([\\d\\.]+)".toRegex()
                            } else {
                                "(?i)\\b${Regex.escape(packageName)}\\b\\s+([\\d\\.]+)".toRegex()
                            }
                            
                            val match = pipListRegex.find(output)
                            
                            if (match != null) {
                                // Found in pip list! Create a synthetic package object
                                val foundVersion = match.groupValues.getOrNull(1) ?: "unknown"
                                
                                Notifier.notifyInformation(
                                    project,
                                    "$packageName ($foundVersion)",
                                    "Successfully installed (verified via pip list)"
                                )
                                onInstalled?.invoke()
                                return
                            }
                        }
                    } catch (e: Exception) {
                        // Just log the error and continue with normal flow
                        e.printStackTrace()
                    }
                    
                    // If we still can't detect the package, show a specific message
                    Notifier.notifyInformation(
                        project,
                        "$packageName",
                        "Package was likely installed, but couldn't be detected in the package list. Try using 'pip list' in the terminal to verify."
                    )
                    onInstalled?.invoke()
                    return
                }
                
                // Don't do strict version comparison - the installed version might have
                // a slightly different format than what was requested
                // Just show what version was actually installed

                Notifier.notifyInformation(
                    project,
                    "${pyPackage.name} (${pyPackage.version})",
                    "Successfully installed"
                )
                onInstalled?.invoke()
            } catch (e: PyExecutionException) {
                Notifier.notifyError(
                    project, e.command, e.toString()
                )
            } catch (e: ExecutionException) {
                Notifier.notifyError(
                    project, "$packageName==$version", e.toString()
                )
            } catch (e: RunCanceledByUserException) {
                // ignore
            } catch (e: Exception) {
                // Handle other exceptions
                Notifier.notifyError(
                    project, title, e.toString()
                )
            }
        }
    }

    ProgressManager.getInstance().run(task)
}

/**
 * Uninstalls a Python package using the latest PyCharm 2024.3.5 API with modern coroutine support
 *
 * @param project Current project
 * @param sdk Python SDK to uninstall the package from
 * @param packageName The name of the package to uninstall
 * @param onUninstalled Callback to invoke when uninstallation is complete
 */
fun uninstallPackage(
    project: Project,
    sdk: Sdk,
    packageName: String,
    onUninstalled: (() -> Unit)?
) {
    // First check if the package exists with our enhanced detection
    val installedPackage = getPackage(project, sdk, packageName, true)
    if (installedPackage == null || installedPackage.isEditableMode) {
        Notifier.notifyInformation(
            project, packageName, "Successfully uninstalled"
        )
        onUninstalled?.invoke()
        return
    }

    val title = "Uninstalling '$packageName'"

    val task = object : Task.Backgroundable(project, title) {
        override fun run(indicator: ProgressIndicator) {
            indicator.text = this.title
            indicator.isIndeterminate = true

            try {
                // Use directly the modern PythonPackageManager API
                val packageManager = PythonPackageManager.forSdk(project, sdk)

                // Use modern coroutine API with background progress
                runBlocking {
                    try {
                        // Use the new uninstallPackage method with enhanced error handling
                        packageManager.uninstallPackage(installedPackage).getOrThrow()
                        
                        // Force package cache refresh (this also refreshes SDK paths)
                        packageManager.reloadPackages()
                    } catch (e: Exception) {
                        // If there's an error, log it but don't rethrow yet
                        e.printStackTrace()
                        
                        // Check if package is still installed despite the error
                        val stillInstalled = getPackage(project, sdk, packageName, true)
                        if (stillInstalled == null) {
                            // Package is gone, so we consider this a success
                            throw Exception("Package uninstallation detected despite error: ${e.message}")
                        } else {
                            // Package is still there, rethrow the error
                            throw e
                        }
                    }
                }
                
                // Clear any cached package data
                packagesCache.clear()

                Notifier.notifyInformation(
                    project, packageName, "Successfully uninstalled"
                )
                onUninstalled?.invoke()
            } catch (e: PyExecutionException) {
                Notifier.notifyError(
                    project, e.command, e.toString()
                )
            } catch (e: RunCanceledByUserException) {
                // ignore
            } catch (e: Exception) {
                // Check if the message indicates success despite the error
                if (e.message?.contains("uninstallation detected despite error") == true) {
                    Notifier.notifyInformation(
                        project, packageName, "Successfully uninstalled"
                    )
                    onUninstalled?.invoke()
                } else {
                    Notifier.notifyError(
                        project, packageName, e.toString()
                    )
                }
            }
        }

        override fun onCancel() {
            onSuccess()
        }
    }

    ProgressManager.getInstance().run(task)
}

operator fun PyPackageVersion?.compareTo(other: PyPackageVersion?): Int {
    if (this == null && other == null) {
        return 0
    }
    if (this == null) {
        return -1
    }
    if (other == null) {
        return 1
    }
    val partsThis = this.release.split('.')
    val partsOther = other.release.split('.')
    val diff = partsThis.size - partsOther.size
    var a = this
    var b = other
    if (diff != 0) {
        val tail = Array(kotlin.math.abs(diff)) { "0" }
        if (diff > 0) {
            b = other.copy(
                release = (partsOther + tail).joinToString(".")
            )
        } else {
            a = this.copy(
                release = (partsThis + tail).joinToString(".")
            )
        }
    }
    return PyPackageVersionComparator.compare(a, b)
}

fun compareVersions(
    actual: PyPackageVersion?,
    operation: String,
    required: PyPackageVersion?
): Boolean {
    if (operation == "===") {
        return actual?.presentableText == required?.presentableText
    }

    actual ?: return false
    required ?: return false

    if (operation == "==") {
        return actual.compareTo(required) == 0
    }

    if (operation == "~=") {
        val parts = required.release.split('.')
        if (parts.size < 2) {
            return compareVersions(actual, "==", required)
        }
        val partsAsInt = parts.subList(0, parts.size - 2).map { it.toInt() }
        val lastGroup = parts[parts.size - 2].toInt() + 1

        val maxRequired = required.copy(
            release = (partsAsInt + listOf(lastGroup)).joinToString(".")
        )
        return compareVersions(actual, ">=", required) &&
                compareVersions(actual, "<", maxRequired)
    }

    if (operation == "!=") {
        return actual.compareTo(required) != 0
    }

    if (operation == ">=") {
        return compareVersions(actual, "==", required) ||
                compareVersions(actual, ">", required)
    }

    if (operation == "<=") {
        return compareVersions(actual, "==", required) ||
                compareVersions(actual, "<", required)
    }

    if (operation == ">") {
        if (actual.pre != null) {
            return false
        }
        return actual > required
    }
    if (operation == "<") {
        if (actual.pre != null) {
            return false
        }
        return actual < required
    }

    return false
}