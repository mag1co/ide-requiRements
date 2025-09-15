package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil
import dev.break1nbad.requiem.psi.DecOctet
import dev.break1nbad.requiem.psi.IPv4Address
import dev.break1nbad.requiem.psi.Visitor

class IPv4AddressImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), IPv4Address {

    override val decOctetList: List<DecOctet>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, DecOctet::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitIPv4Address(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
