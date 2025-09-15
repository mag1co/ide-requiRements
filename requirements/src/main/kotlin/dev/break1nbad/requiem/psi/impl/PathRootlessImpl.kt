package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil
import dev.break1nbad.requiem.psi.PathRootless
import dev.break1nbad.requiem.psi.Segment
import dev.break1nbad.requiem.psi.SegmentNz
import dev.break1nbad.requiem.psi.Visitor

class PathRootlessImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), PathRootless {

    override val segmentList: List<Segment>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, Segment::class.java)

    override val segmentNz: SegmentNz
        get() = findNotNullChildByClass(SegmentNz::class.java)

    fun accept(visitor: Visitor) {
        visitor.visitPathRootless(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
