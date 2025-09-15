package dev.break1nbad.requiem.psi

import com.intellij.psi.PsiElement
import dev.break1nbad.requiem.Logical

interface VersionOne : PsiElement {

    val versionCmp: VersionCmpStmt

    val version: VersionStmt

    fun logical(): Logical

}
