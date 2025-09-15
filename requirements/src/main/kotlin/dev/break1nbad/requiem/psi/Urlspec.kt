package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface Urlspec : PsiElement {

    val uriReference: UriReference

}
