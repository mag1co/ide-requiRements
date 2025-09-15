package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface IPv4Address : PsiElement {

    val decOctetList: List<DecOctet>

}
