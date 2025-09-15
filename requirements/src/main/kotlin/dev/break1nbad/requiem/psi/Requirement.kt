package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.RequirementType

interface Requirement : PsiElement {

    val type: RequirementType

    val displayName: String

    val requirement: String

    fun enabled(values: Map<String, String?>): Boolean

}
