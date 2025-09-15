package dev.break1nbad.requiem.psi

import com.intellij.psi.tree.IElementType
import org.jetbrains.annotations.NonNls
import dev.break1nbad.requiem.lang.RequirementsLanguage

class RequirementsElementType(@NonNls debugName: String) :
    IElementType(debugName, RequirementsLanguage)
