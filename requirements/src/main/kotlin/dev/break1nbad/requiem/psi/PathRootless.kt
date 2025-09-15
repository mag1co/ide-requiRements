package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface PathRootless : PsiElement {

    val segmentList: List<Segment>

    val segmentNz: SegmentNz

}
