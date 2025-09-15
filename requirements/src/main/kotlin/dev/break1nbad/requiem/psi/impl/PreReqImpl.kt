package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.PreReq
import dev.break1nbad.requiem.psi.Visitor

class PreReqImpl(node: ASTNode) : ASTWrapperPsiElement(node), PreReq {
    fun accept(visitor: Visitor) {
        visitor.visitPreReq(this)
    }


    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor) {
            accept(visitor)
        } else {
            super.accept(visitor)
        }
    }
}
