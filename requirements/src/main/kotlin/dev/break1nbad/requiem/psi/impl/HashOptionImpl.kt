package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil.getChildrenOfTypeAsList
import dev.break1nbad.requiem.psi.HashOption
import dev.break1nbad.requiem.psi.Hexdig
import dev.break1nbad.requiem.psi.Visitor

class HashOptionImpl(node: ASTNode) : ASTWrapperPsiElement(node), HashOption {

    override val hexdigList: List<Hexdig>
        get() = getChildrenOfTypeAsList(this, Hexdig::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitHashOption(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
