package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.Expression
import dev.break1nbad.requiem.False
import dev.break1nbad.requiem.Logical
import dev.break1nbad.requiem.True

interface MarkerExpr : PsiElement {

    val markerOp: MarkerOp?

    val markerOr: MarkerOr?

    val markerVarList: List<MarkerVar>

    /**
     * Returns a cached logical expression if available
     * This should be implemented by concrete classes
     */
    fun getCachedLogical(): Logical?
    
    /**
     * Updates the cached logical expression
     * This should be implemented by concrete classes
     */
    fun setCachedLogical(logical: Logical?)
    
    /**
     * Computes and returns the logical expression for this marker
     */
    fun logical(): Logical {
        // Return cached result if available
        getCachedLogical()?.let { return it }
        
        val result = computeLogical()
        setCachedLogical(result)
        return result
    }
    
    /**
     * Invalidate cache when tree changes
     */
    fun invalidateCache() {
        setCachedLogical(null)
    }
}

/**
 * Private extension function to compute logical expressions for MarkerExpr
 */
private fun MarkerExpr.computeLogical(): Logical {
    // Fast path for marker OR
    val marker = markerOr
    if (marker != null) {
        return marker.logical()
    }

    // Fast failure paths
    if (markerVarList.isEmpty()) {
        return False()
    }
    
    if (markerVarList.size == 1) {
        return True()
    }
    
    val operation = markerOp?.text ?: return False()
    
    // Extract variable and value only once
    val variable = markerVarList[0].text
    val valueWithQuotes = markerVarList[1].text
    val value = valueWithQuotes.substring(1, valueWithQuotes.length - 1)

    return Expression(variable, operation, value)
}
