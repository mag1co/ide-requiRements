package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface Segment : PsiElement {

    val pcharList: List<Pchar>

}
