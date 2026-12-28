package com.socrateslever.alarmeaqui.util

import android.content.Context
import android.os.Build

object SamsungNowBarGuide {
    private const val BASE_URL =
        "https://socrateslever1.github.io/alarme-aqui/samsung-now-bar.html"

    fun isSupportedDevice(
        manufacturer: String = Build.MANUFACTURER,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean {
        return manufacturer.equals("samsung", ignoreCase = true) &&
            sdkInt >= Build.VERSION_CODES.BAKLAVA
    }

    fun urlForLanguageTag(languageTag: String): String = BASE_URL

    fun url(context: Context): String {
        val languageTag = context.resources.configuration.locales[0].toLanguageTag()
        return urlForLanguageTag(languageTag)
    }
}
