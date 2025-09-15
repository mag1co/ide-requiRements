package dev.break1nbad.requiem.psi.impl

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil
import dev.break1nbad.requiem.Logical
import dev.break1nbad.requiem.psi.*

class MarkerExprImpl(node: ASTNode) :
    ASTWrapperPsiElement(node), MarkerExpr {

    // Private field to hold the cached logical expression
    private var _cachedLogical: Logical? = null

    override val markerOr: MarkerOr?
        get() = findChildByClass(MarkerOr::class.java)

    override val markerOp: MarkerOp?
        get() = findChildByClass(MarkerOp::class.java)

    override val markerVarList: List<MarkerVar>
        get() = PsiTreeUtil.getChildrenOfTypeAsList(this, MarkerVar::class.java)
        
    override fun getCachedLogical(): Logical? = _cachedLogical
    
    override fun setCachedLogical(logical: Logical?) {
        _cachedLogical = logical
    }

    fun accept(visitor: Visitor) {
        visitor.visitMarkerExpr(this)
    }

    override fun accept(visitor: PsiElementVisitor) {
        if (visitor is Visitor)
            accept(visitor)
        else
            super.accept(visitor)
    }

}
