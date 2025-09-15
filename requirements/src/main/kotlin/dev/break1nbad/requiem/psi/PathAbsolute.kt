package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface PathAbsolute : PsiElement {

    val segmentList: List<Segment>

    val segmentNz: SegmentNz?

}
