package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface HashOption : PsiElement {

    val hexdigList: List<Hexdig?>

}
