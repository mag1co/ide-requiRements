package dev.break1nbad.requiem.psi

import com.intellij.extapi.psi.PsiFileBase
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.psi.FileViewProvider
import dev.break1nbad.requiem.fileTypes.RequirementsFileType
import dev.break1nbad.requiem.getPythonInfo
import dev.break1nbad.requiem.getPythonSdk
import dev.break1nbad.requiem.lang.RequirementsLanguage

class RequirementsFile(viewProvider: FileViewProvider) :
    PsiFileBase(viewProvider, RequirementsLanguage) {

    override fun getFileType(): FileType {
        return RequirementsFileType
    }

    override fun toString(): String {
        return "Requiem File"
    }

    // Use a capacity hint for better memory performance
    private var cachedRequirements: List<Requirement>? = null
    
    fun requirements(): List<Requirement> {
        // Return cached results if available
        cachedRequirements?.let { return it }
        
        // Estimate initial capacity to avoid resizing
        val childCount = children.count()
        val requirements = ArrayList<Requirement>(childCount)
        
        for (child in this.children) {
            when (child) {
                is Requirement -> requirements.add(child)
                is Option -> {
                    child.editableReq?.let { requirements.add(it) }
                    ?: child.referReq?.let { requirements.add(it) }
                }
            }
        }
        
        // Cache the result
        cachedRequirements = requirements
        return requirements
    }
    
    override fun subtreeChanged() {
        super.subtreeChanged()
        // Invalidate cache when file is modified
        cachedRequirements = null
    }

    val sdk: Sdk?
        get() {
            return getPythonSdk(this)
        }

    // Cache for enabled/disabled requirements
    private var cachedEnabledRequirements: List<Requirement>? = null
    private var cachedDisabledRequirements: List<Requirement>? = null
    
    fun enabledRequirements(): List<Requirement> {
        // Return cached results if available
        cachedEnabledRequirements?.let { return it }
        
        val sdk = sdk ?: return emptyList()
        val pythonInfo = getPythonInfo(sdk).map
        val enabled = requirements().filter { it.enabled(pythonInfo) }
        
        // Cache the result
        cachedEnabledRequirements = enabled
        return enabled
    }

    fun disabledRequirements(): List<Requirement> {
        // Return cached results if available
        cachedDisabledRequirements?.let { return it }
        
        val sdk = sdk
        if (sdk == null) {
            val allReqs = requirements()
            cachedDisabledRequirements = allReqs
            return allReqs
        }
        
        val pythonInfo = getPythonInfo(sdk).map
        val disabled = requirements().filter { !it.enabled(pythonInfo) }
        
        // Cache the result
        cachedDisabledRequirements = disabled
        return disabled
    }
    
    // Clear all caches when Python SDK changes
    fun clearRequirementCaches() {
        cachedRequirements = null
        cachedEnabledRequirements = null
        cachedDisabledRequirements = null
    }

}
