package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.Hexdig
import dev.break1nbad.requiem.psi.PctEncoded
import dev.break1nbad.requiem.psi.Visitor

class PctEncodedImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), PctEncoded {

    override val hexdig: Hexdig
        get() = findNotNullChildByClass(Hexdig::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitPctEncoded(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
