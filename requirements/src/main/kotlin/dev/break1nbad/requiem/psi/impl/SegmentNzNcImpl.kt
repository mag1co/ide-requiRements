package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil
import dev.break1nbad.requiem.psi.PctEncoded
import dev.break1nbad.requiem.psi.SegmentNzNc
import dev.break1nbad.requiem.psi.Unreserved
import dev.break1nbad.requiem.psi.Visitor

class SegmentNzNcImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), SegmentNzNc {

    override val pctEncodedList: List<PctEncoded>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, PctEncoded::class.java)

    override val unreservedList: List<Unreserved>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, Unreserved::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitSegmentNzNc(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
