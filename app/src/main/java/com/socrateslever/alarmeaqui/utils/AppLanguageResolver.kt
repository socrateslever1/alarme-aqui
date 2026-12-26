package com.socrateslever.alarmeaqui.utils

object AppLanguageResolver {
    const val PORTUGUESE = "pt"
    const val ENGLISH = "en"
    const val TRADITIONAL_CHINESE = "zh"

    fun resolve(
        applicationLanguageTags: String?,
        effectiveLanguage: String?,
    ): String {
        val language = applicationLanguageTags
            ?.takeIf(String::isNotBlank)
            ?.substringBefore(",")
            ?.substringBefore("-")
            ?: effectiveLanguage

        return when {
            language.equals(PORTUGUESE, ignoreCase = true) -> PORTUGUESE
            language.equals(TRADITIONAL_CHINESE, ignoreCase = true) -> TRADITIONAL_CHINESE
            else -> ENGLISH
        }
    }
}
