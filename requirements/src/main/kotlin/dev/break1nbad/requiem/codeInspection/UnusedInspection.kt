package dev.break1nbad.requiem.codeInspection

import com.intellij.codeInspection.LocalInspectionToolSession
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.psi.RequirementsFile
import dev.break1nbad.requiem.quickfix.RemoveUnusedQuickFix


class UnusedInspection : RequirementsInspection() {
    override fun buildVisitor(
        holder: ProblemsHolder,
        isOnTheFly: Boolean,
        session: LocalInspectionToolSession
    ): PsiElementVisitor {
        return UnusedInspectionVisitor(holder, isOnTheFly, session)
    }
}

private class UnusedInspectionVisitor(
    holder: ProblemsHolder,
    onTheFly: Boolean,
    session: LocalInspectionToolSession
) : BaseInspectionVisitor(holder, onTheFly, session) {
    override fun visitRequirementsFile(element: RequirementsFile) {
        for (req in element.disabledRequirements()) {
            val message = "Unused ${req.displayName}"
            holder.registerProblem(
                req, message,
                ProblemHighlightType.LIKE_UNUSED_SYMBOL,
                RemoveUnusedQuickFix(req, "Remove unused: ${req.displayName}")
            )
        }
    }
}
