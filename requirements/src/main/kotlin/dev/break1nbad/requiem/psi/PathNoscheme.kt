package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface PathNoscheme : PsiElement {

    val segmentList: List<Segment>

    val segmentNzNc: SegmentNzNc

}
