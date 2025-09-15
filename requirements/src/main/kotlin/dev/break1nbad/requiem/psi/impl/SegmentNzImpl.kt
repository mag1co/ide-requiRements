package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil
import dev.break1nbad.requiem.psi.Pchar
import dev.break1nbad.requiem.psi.SegmentNz
import dev.break1nbad.requiem.psi.Visitor

class SegmentNzImpl(node: ASTNode) : ASTWrapperPsiElement(node), SegmentNz {

    override val pcharList: List<Pchar>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, Pchar::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitSegmentNz(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
