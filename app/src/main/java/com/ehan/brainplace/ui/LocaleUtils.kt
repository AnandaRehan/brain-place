package com.ehan.brainplace.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import com.ehan.brainplace.R
import com.ehan.brainplace.data.settings.AppLanguage
import java.util.Locale

/** Returns a context configured for the chosen in-app language, or [base] for system. */
fun localizedContext(base: Context, language: AppLanguage): Context {
    val tag = language.code ?: return base
    val locale = Locale.forLanguageTag(tag)
    val configuration = Configuration(base.resources.configuration)
    configuration.setLocale(locale)
    configuration.setLayoutDirection(locale)
    return base.createConfigurationContext(configuration)
}

fun defaultSystemPrompt(context: Context, language: AppLanguage): String =
    localizedContext(context, language).getString(R.string.default_system_prompt)

fun localizedResources(base: Context, language: AppLanguage): Resources =
    localizedContext(base, language).resources
