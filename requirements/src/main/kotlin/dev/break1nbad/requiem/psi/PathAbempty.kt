package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface PathAbempty : PsiElement {

    val segmentList: List<Segment>

}
