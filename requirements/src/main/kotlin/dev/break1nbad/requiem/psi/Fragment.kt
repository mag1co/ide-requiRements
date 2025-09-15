package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface Fragment : PsiElement {

    val pcharList: List<Pchar>

}
