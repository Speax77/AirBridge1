package com.airbridge.relay.i18n

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

object AppLanguage {
    const val current = "zh"

    fun wrap(base: Context): Context {
        val locale = Locale.SIMPLIFIED_CHINESE
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }

    fun translate(text: String): String = text
}
