package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface MarkerVar : PsiElement {

    val pythonStr: PythonStr?

}
