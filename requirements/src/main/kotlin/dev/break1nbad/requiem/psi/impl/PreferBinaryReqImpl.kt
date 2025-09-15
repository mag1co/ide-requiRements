package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.PreferBinaryReq
import dev.break1nbad.requiem.psi.Visitor

class PreferBinaryReqImpl(node: ASTNode) : ASTWrapperPsiElement(node), PreferBinaryReq {
    fun accept(visitor: Visitor) {
        visitor.visitPreferBinaryReq(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor) {
            accept(visitor)
        } else {
            super.accept(visitor)
        }
    }
}
