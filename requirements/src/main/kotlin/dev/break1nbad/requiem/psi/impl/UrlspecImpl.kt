package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.UriReference
import dev.break1nbad.requiem.psi.Urlspec
import dev.break1nbad.requiem.psi.Visitor

class UrlspecImpl(node: ASTNode) : ASTWrapperPsiElement(node), Urlspec {

    override val uriReference: UriReference
        get() = findNotNullChildByClass(UriReference::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitUrlspec(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
