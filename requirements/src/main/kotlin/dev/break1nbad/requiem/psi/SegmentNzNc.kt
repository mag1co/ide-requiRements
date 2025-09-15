package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement

interface SegmentNzNc : PsiElement {

    val pctEncodedList: List<PctEncoded>

    val unreservedList: List<Unreserved>

}
