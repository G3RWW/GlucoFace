package com.g3rww.glucoface.shared.i18n

import java.util.Locale

/**
 * Lithuanian and Russian for the phone and watch apps.
 *
 * Code writes English and wraps it: `tr("Watch not reachable")`, `tr("Last %1$s hours", h)`.
 * The English text is the key into [StringsLt] / [StringsRu]; a missing key shows English.
 * Arguments use String.format positions (%1$s, %2$d…), so a translation can reorder them.
 * I18nTest fails when a tr("…") in the code has no translation, so add both when adding text.
 *
 * The language follows the device, unless the app's language setting ([override]) picks one.
 */
object I18n {

    /**
     * Language picked in the phone app (Data → Language): "en", "lt", "ru", or null to follow
     * the device. Set at start-up from AppCompat's per-app locale.
     */
    @Volatile var override: String? = null

    /** "lt", "ru" or anything else for English. Read on each call: the user can switch language. */
    val language: String get() = override ?: Locale.getDefault().language

    fun table(lang: String): Map<String, String>? = when (lang) {
        "lt" -> StringsLt.map
        "ru" -> StringsRu.map
        else -> null
    }

    fun t(en: String, args: Array<out Any?>): String {
        val text = table(language)?.get(en) ?: en
        return if (args.isEmpty()) text else String.format(Locale.getDefault(), text, *args)
    }
}

/** English text in, the user's language out. See [I18n]. */
fun tr(en: String, vararg args: Any?): String = I18n.t(en, args)
