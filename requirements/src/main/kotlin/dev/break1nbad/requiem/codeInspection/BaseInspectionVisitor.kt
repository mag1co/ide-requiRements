@file:Suppress("unused")

package dev.break1nbad.requiem.codeInspection

import com.intellij.codeInspection.LocalInspectionToolSession
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import dev.break1nbad.requiem.getPythonInfo
import dev.break1nbad.requiem.getPythonSdk
import dev.break1nbad.requiem.psi.NameReq
import dev.break1nbad.requiem.psi.RequirementsFile
import dev.break1nbad.requiem.psi.UriReference

open class BaseInspectionVisitor(
    val holder: ProblemsHolder,
    val onTheFly: Boolean,
    val session: LocalInspectionToolSession
) : PsiElementVisitor() {

    protected val sdk by lazy { getPythonSdk(holder.file) }
    protected val pythonInfo by lazy { getPythonInfo(sdk ?: return@lazy null) }

    override fun visitElement(element: PsiElement) {
        when (element) {
            is RequirementsFile -> visitRequirementsFile(element)
            is UriReference -> visitUriReference(element)
            is NameReq -> visitNameReq(element)
            else -> super.visitElement(element)
        }
    }

    open fun visitUriReference(element: UriReference) {
        super.visitElement(element)
    }

    open fun visitNameReq(element: NameReq) {
        super.visitElement(element)
    }

    open fun visitRequirementsFile(element: RequirementsFile) {
        super.visitElement(element)
    }
}
