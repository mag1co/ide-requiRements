package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.util.IncorrectOperationException
import dev.break1nbad.requiem.psi.Host
import dev.break1nbad.requiem.psi.Port
import dev.break1nbad.requiem.psi.TrustedHostReq
import dev.break1nbad.requiem.psi.Visitor

class TrustedHostReqImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), TrustedHostReq {
    fun accept(visitor: Visitor) {
        visitor.visitTrustedHostReq(this)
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

    override val host: Host?
        get() = findChildByClass(Host::class.java)

    override val port: Port?
        get() = findChildByClass(Port::class.java)
}
