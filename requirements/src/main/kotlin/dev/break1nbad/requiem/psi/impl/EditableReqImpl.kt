package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.util.IncorrectOperationException
import dev.break1nbad.requiem.psi.EditableReq
import dev.break1nbad.requiem.psi.UriReference
import dev.break1nbad.requiem.psi.Visitor

class EditableReqImpl(node: ASTNode) : ASTWrapperPsiElement(node), EditableReq {

    override val uriReference: UriReference?
        get() = findChildByClass(UriReference::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitEditableReq(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

    override fun setName(name: String): PsiElement {
        throw IncorrectOperationException()
    }

    override fun getName(): String? {
        return nameIdentifier?.text
    }

    override fun getNameIdentifier(): PsiElement? {
        return uriReference
    }

    override val requirement: String
        get() = "-$text"

}
