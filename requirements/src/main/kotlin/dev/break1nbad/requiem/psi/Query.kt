package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface Query : PsiElement {

    val pcharList: List<Pchar>

}
