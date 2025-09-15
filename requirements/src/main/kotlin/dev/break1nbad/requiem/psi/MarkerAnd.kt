package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.And
import dev.break1nbad.requiem.Logical

interface MarkerAnd : PsiElement {

    val markerExprList: List<MarkerExpr>

    fun logical(): Logical {
        val expr = mutableListOf<Logical>()

        for (expression in markerExprList) {
            expr.add(expression.logical())
        }
        return And(*expr.toTypedArray())
    }
}
