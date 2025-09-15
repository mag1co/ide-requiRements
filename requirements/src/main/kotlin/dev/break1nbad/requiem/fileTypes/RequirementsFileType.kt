package dev.break1nbad.requiem.fileTypes

import com.intellij.openapi.fileTypes.LanguageFileType
import org.jetbrains.annotations.NonNls
import dev.break1nbad.requiem.AllIcons
import dev.break1nbad.requiem.lang.RequirementsLanguage
import javax.swing.Icon

object RequirementsFileType : LanguageFileType(RequirementsLanguage) {

    @NonNls
    private val DEFAULT_EXTENSION = "txt"

    override fun getName(): String {
        return RequirementsLanguage.id
    }

    override fun getDescription(): String {
        return "Requirements language"
    }

    override fun getDefaultExtension(): String {
        return DEFAULT_EXTENSION
    }

    override fun getIcon(): Icon {
        return AllIcons.FILE
    }

}
