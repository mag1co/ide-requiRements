package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface EnvVariable : PsiElement {

    val variableName: VariableName

}
