package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.IPLiteral
import dev.break1nbad.requiem.psi.IPv6Address
import dev.break1nbad.requiem.psi.IPvFuture
import dev.break1nbad.requiem.psi.Visitor

class IPLiteralImpl(node: ASTNode) : ASTWrapperPsiElement(node), IPLiteral {

    override val iPv6Address: IPv6Address?
        get() = findChildByClass(IPv6Address::class.java)

    override val iPvFuture: IPvFuture?
        get() = findChildByClass(IPvFuture::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitIPLiteral(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
