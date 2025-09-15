package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.util.IncorrectOperationException
import dev.break1nbad.requiem.psi.RequireHashesReq
import dev.break1nbad.requiem.psi.Visitor

class RequireHashesReqImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), RequireHashesReq {
    fun accept(visitor: Visitor) {
        visitor.visitRequireHashesReq(this)
    }


    override fun getNameIdentifier(): PsiElement {
        return this
    }

    override fun setName(name: String): PsiElement {
        throw IncorrectOperationException()
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor) {
            accept(visitor)
        } else super.accept(visitor)
    }
}
