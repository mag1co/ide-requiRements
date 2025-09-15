package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.Pchar
import dev.break1nbad.requiem.psi.PctEncoded
import dev.break1nbad.requiem.psi.Unreserved
import dev.break1nbad.requiem.psi.Visitor

class PcharImpl(node: ASTNode) : ASTWrapperPsiElement(node), Pchar {

    override val pctEncoded: PctEncoded?
        get() = findChildByClass(PctEncoded::class.java)

    override val unreserved: Unreserved?
        get() = findChildByClass(Unreserved::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitPchar(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
