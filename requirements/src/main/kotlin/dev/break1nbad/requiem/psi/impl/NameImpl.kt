package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.paths.WebReference
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiReference
import dev.break1nbad.requiem.psi.Name
import dev.break1nbad.requiem.psi.Visitor
import dev.break1nbad.requiem.pypi.PYPI_URL

class NameImpl(node: ASTNode) : ASTWrapperPsiElement(node), Name {

    fun accept(visitor: Visitor) {
        visitor.visitName(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

    override fun getReference(): PsiReference {
        val url = "$PYPI_URL/project/$text"
        val textRange = TextRange(0, textLength)
        return WebReference(this, textRange, url)
    }

}
