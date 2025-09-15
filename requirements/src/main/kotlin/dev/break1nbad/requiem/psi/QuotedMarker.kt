package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.Logical

interface QuotedMarker : PsiElement {

    val markerOr: MarkerOr

    fun logical(): Logical {
        return markerOr.logical()
    }

}
