package dev.break1nbad.requiem.pypi

import java.util.Collections

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.util.io.HttpRequests
import com.jetbrains.python.packaging.PyPackageService
import com.jetbrains.python.packaging.PyPackageVersion
import com.jetbrains.python.packaging.PyPackageVersionComparator
import com.jetbrains.python.packaging.PyPackageVersionNormalizer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import dev.break1nbad.requiem.compareTo
import dev.break1nbad.requiem.fileTypes.createVersionspec
import dev.break1nbad.requiem.canonicalizeName
import dev.break1nbad.requiem.pypi.serializers.FileInfo
import dev.break1nbad.requiem.pypi.serializers.Info
import dev.break1nbad.requiem.pypi.serializers.PackageInfo
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.util.concurrent.Future
import javax.swing.text.MutableAttributeSet
import javax.swing.text.html.HTML
import javax.swing.text.html.HTMLEditorKit
import javax.swing.text.html.parser.ParserDelegator

const val PYPI_URL = "https://pypi.org"
val EXPIRATION_TIMEOUT: Duration = Duration.ofMinutes(15)
val format = Json { ignoreUnknownKeys = true; coerceInputValues = true }

// Thread-safe cache with increased capacity
private val cache = Collections.synchronizedMap(
    object : LinkedHashMap<String, Pair<PackageInfo, Instant>>(100, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<PackageInfo, Instant>>): Boolean {
            return size > 250
        }
    }
)


fun getExtraIndexes(): List<String> {
    val packageService = PyPackageService.getInstance()

    return packageService.additionalRepositories
}

/**
 * Load package information from PyPI with optimized network handling.
 *
 * @param packageName The name of the package to retrieve
 * @param version Optional specific version to retrieve
 * @return Package information from PyPI
 * @throws IOException if the network request fails
 */
fun loadPackageFromPyPi(packageName: String, version: PyPackageVersion? = null): PackageInfo {
    // Check cache first
    val cacheKey = if (version == null) packageName else "$packageName-${version.presentableText}"
    val cachedData = cache[cacheKey]
    
    // Return cached data if it's still valid
    if (cachedData != null && Duration.between(cachedData.second, Instant.now()).compareTo(EXPIRATION_TIMEOUT) < 0) {
        return cachedData.first
    }
    
    val url = if (version == null) {
        "$PYPI_URL/pypi/$packageName/json"
    } else {
        "$PYPI_URL/pypi/$packageName/${version.presentableText}/json"
    }

    try {
        val packageInfo = HttpRequests.request(url)
            .productNameAsUserAgent()
            .connectTimeout(5000)  // 5 second connect timeout
            .readTimeout(10000)    // 10 second read timeout
            .gzip(true)            // Enable gzip compression
            .connect {
                format.decodeFromString<PackageInfo>(it.readString())
            }
            
        // Cache the result
        cache[cacheKey] = packageInfo to Instant.now()
        return packageInfo
    } catch (e: IOException) {
        // If we have cached data but it's expired, still return it rather than failing
        if (cachedData != null) {
            return cachedData.first
        }
        throw e
    }
}

fun mergeReleases(listOfReleases: List<Map<String, List<FileInfo>>>): Map<String, List<FileInfo>> {
    if (listOfReleases.isEmpty()) {
        return mapOf()
    }
    return listOfReleases.fold(mutableMapOf()) { result, releases ->
        releases.forEach { (key, value) ->
            result.merge(key, value) { info1, info2 -> info1 + info2 }
        }
        return@fold result
    }
}

fun mergePackageInfos(infos: List<PackageInfo>): PackageInfo {
    if (infos.size == 1) {
        return infos[0]
    }
    return PackageInfo(
        infos[0].info,
        mergeReleases(infos.map { it.releases })
    )
}

fun loadPackageFromSimple(indexUrl: String, packageName: String): PackageInfo {
    return HttpRequests.request("$indexUrl$packageName")
        .productNameAsUserAgent().connect {
            val releases: MutableMap<String, MutableList<FileInfo>> = mutableMapOf()
            ParserDelegator().parse(it.reader, object : HTMLEditorKit.ParserCallback() {
                var isATag = false
                var href: String? = null

                override fun handleStartTag(tag: HTML.Tag, attrs: MutableAttributeSet, pos: Int) {
                    if (HTML.Tag.A == tag) {
                        isATag = true
                        href = attrs.getAttribute(HTML.Attribute.HREF).toString()
                    }
                }

                override fun handleText(data: CharArray?, pos: Int) {
                    if (isATag) {
                        val fileName = String(data!!)
                        val packageFilePattern = ("^$packageName-(?<version>.*?)((.tar.gz|.zip)|-" +
                                "(?<pyversion>py2|py3|py2.py3)-([^-]+)-([^-]+).whl)\$").toRegex()
                        val matchResult = packageFilePattern.find(fileName)
                        if (matchResult != null) {
                            val version = matchResult.groups["version"]?.value!!
                            val pythonVersion = matchResult.groups["pyversion"]?.value
                            releases.getOrPut(version) { mutableListOf() }.add(
                                FileInfo(
                                    filename = fileName,
                                    url = href ?: "",
                                    requires_python = when (pythonVersion) {
                                        "py2" -> {
                                            "~=2.0"
                                        }
                                        "py3" -> {
                                            "~=3.0"
                                        }
                                        "py2.py3" -> {
                                            "~=2.0,~=3.0"
                                        }
                                        else -> {
                                            null
                                        }
                                    }
                                )
                            )
                        }
                    }
                }

                override fun handleEndTag(tag: HTML.Tag, pos: Int) {
                    if (HTML.Tag.A == tag) {
                        isATag = false
                        href = null
                    }
                }
            }, true)
            return@connect PackageInfo(
                Info(),
                releases
            )
        }
}

fun loadPackage(packageName: String, version: PyPackageVersion? = null): PackageInfo {
    val packageInfos: MutableList<PackageInfo> = mutableListOf()
    val packageService = PyPackageService.getInstance()
    val extraIndexes = getExtraIndexes()
    if (!packageService.PYPI_REMOVED || extraIndexes.isEmpty()) {
        packageInfos.add(loadPackageFromPyPi(packageName, version))
    }
    for (extraIndexUrl in extraIndexes) {
        packageInfos.add(loadPackageFromSimple(extraIndexUrl, packageName))
    }
    return mergePackageInfos(packageInfos)
}

fun getPackageInfo(packageName: String, version: PyPackageVersion? = null): PackageInfo? {
    val canonizedPackageName = canonicalizeName(packageName)
    val key = if (version != null)
        "$canonizedPackageName@${version.presentableText}"
    else canonizedPackageName

    // Check cache first with synchronized access
    synchronized(cache) {
        val cachedData = cache[key]
        if (cachedData != null) {
            val (packageInfo, instant) = cachedData
            if (instant.isAfter(Instant.now())) {
                return packageInfo
            }
        }
    }

    // Use try-with-resources pattern and better error handling
    try {
        val packageInfo = loadPackage(packageName, version)
        val expirationTime = Instant.now().plus(EXPIRATION_TIMEOUT)
        val data = packageInfo to expirationTime
        
        // Update cache with synchronized access
        synchronized(cache) {
            cache["$canonizedPackageName@${packageInfo.info.version}"] = data
            if (version == null) {
                cache[canonizedPackageName] = data
            }
        }
        
        return packageInfo
    } catch (e: IOException) {
        // Log the error for diagnostics
        e.printStackTrace()
        return null
    } catch (e: Exception) {
        // Handle other exceptions
        e.printStackTrace()
        return null
    }
}

val PYTHON_VERSION_PATTERN = "Python ([\\d.]+).*".toRegex()

fun getPythonVersion(sdk: Sdk): String? {
    val versionString = sdk.versionString ?: return null
    val matchResult = PYTHON_VERSION_PATTERN.find(versionString) ?: return null
    return matchResult.groups[1]?.value
}

fun getVersionsList(project: Project, sdk: Sdk, packageName: String): List<PyPackageVersion> {
    val pythonVersion = getPythonVersion(sdk)
    
    // Add progress indicator to prevent UI freezing
    val packageInfo = ProgressManager.getInstance().runProcess<PackageInfo?>(
        {
            ApplicationManager.getApplication()
                .executeOnPooledThread<PackageInfo?> {
                    return@executeOnPooledThread getPackageInfo(packageName)
                }.get()
        },
        null
    ) ?: return emptyList()

    val infoVersion = packageInfo.info.version

    val currentVersion = if (infoVersion != null) {
        PyPackageVersionNormalizer.normalize(infoVersion)
    } else {
        null
    }

    return packageInfo.releases
        .filter {
            it.value.any { fileInfo ->
                if (fileInfo.requires_python == null || pythonVersion == null) {
                    return@any true
                }
                var isActual = false
                ProgressManager.getInstance().runInReadActionWithWriteActionPriority({
                    isActual = createVersionspec(project, fileInfo.requires_python)
                        ?.isActual(pythonVersion) ?: true
                }, null)
                return@any isActual
            }
        }
        .mapNotNull {
            PyPackageVersionNormalizer.normalize(it.key)
        }
        .filter {
            currentVersion != null && it <= currentVersion
        }
        .sortedWith(PyPackageVersionComparator::compare)
        .reversed()
}

fun getVersionsAsync(project: Project, sdk: Sdk, packageName: String): Future<List<PyPackageVersion>> {
    return ApplicationManager.getApplication()
        .executeOnPooledThread<List<PyPackageVersion>> {
            return@executeOnPooledThread getVersionsList(project, sdk, packageName)
        }
}
