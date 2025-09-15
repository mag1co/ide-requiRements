package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.Logical
import dev.break1nbad.requiem.Or

interface MarkerOr : PsiElement {

    val markerAndList: List<MarkerAnd>

    fun logical(): Logical {
        val ands = mutableListOf<Logical>()
        for (marker in markerAndList) {
            ands.add(marker.logical())
        }
        return Or(*ands.toTypedArray())
    }
}
