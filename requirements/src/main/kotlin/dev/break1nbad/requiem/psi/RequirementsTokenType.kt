package dev.break1nbad.requiem.psi


import com.intellij.psi.tree.IElementType
import org.jetbrains.annotations.NonNls
import dev.break1nbad.requiem.lang.RequirementsLanguage

class RequirementsTokenType(@NonNls debugName: String) :
    IElementType(debugName, RequirementsLanguage) {

    override fun toString(): String {
        return "RequirementsTokenType.${super.toString()}"
    }
}
