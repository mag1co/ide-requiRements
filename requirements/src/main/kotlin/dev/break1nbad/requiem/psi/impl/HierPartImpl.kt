package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.*

class HierPartImpl(node: ASTNode) : ASTWrapperPsiElement(node), HierPart {

    override val authority: Authority?
        get() = findChildByClass(Authority::class.java)

    override val pathAbempty: PathAbempty?
        get() = findChildByClass(PathAbempty::class.java)

    override val pathAbsolute: PathAbsolute?
        get() = findChildByClass(PathAbsolute::class.java)

    override val pathEmpty: PathEmpty?
        get() = findChildByClass(PathEmpty::class.java)

    override val pathRootless: PathRootless?
        get() = findChildByClass(PathRootless::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitHierPart(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
