package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.PythonStr
import dev.break1nbad.requiem.psi.Visitor

class PythonStrImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), PythonStr {

    fun accept(visitor: Visitor) {
        visitor.visitPythonStr(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor) {
            accept(visitor)
        } else {
            super.accept(visitor)
        }
    }

}
