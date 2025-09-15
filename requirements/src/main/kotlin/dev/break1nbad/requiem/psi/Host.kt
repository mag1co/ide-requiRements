package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface Host : PsiElement {

    val iPLiteral: IPLiteral?

    val iPv4Address: IPv4Address?

    val regName: RegName?

}
