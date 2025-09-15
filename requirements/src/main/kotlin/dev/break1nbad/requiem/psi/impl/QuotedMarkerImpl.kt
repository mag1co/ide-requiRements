package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.MarkerOr
import dev.break1nbad.requiem.psi.QuotedMarker
import dev.break1nbad.requiem.psi.Visitor

class QuotedMarkerImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), QuotedMarker {

    override val markerOr: MarkerOr
        get() = findNotNullChildByClass(MarkerOr::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitQuotedMarker(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
