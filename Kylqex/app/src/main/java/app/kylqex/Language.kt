package app.kylqex

import androidx.core.content.edit
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale

enum class AppLanguage(val tag: String, val label: String) {
    CATALAN("ca", "Català"),
    SPANISH("es", "Castellano"),
    ENGLISH("en", "English");

    val locale: Locale get() = Locale.forLanguageTag(if (this == ENGLISH) tag else "$tag-ES")

    companion object {
        private const val KEY = "language"

        fun current(context: Context): AppLanguage {
            val saved = context.getSharedPreferences("kylqex", Context.MODE_PRIVATE).getString(KEY, null)
            return entries.find { it.tag == saved } ?: entries.find { it.tag == Locale.getDefault().language } ?: SPANISH
        }

        fun select(activity: Activity, language: AppLanguage) {
            if (current(activity) == language) return
            activity.getSharedPreferences("kylqex", Context.MODE_PRIVATE).edit { putString(KEY, language.tag) }
            activity.recreate()
        }

        // Se distribuye como APK, no como App Bundle: no hay división por idiomas de Play Core que hacer.
        fun localizedContext(context: Context): Context {
            val language = current(context)
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocales(LocaleList(language.locale))
            return context.createConfigurationContext(configuration)
        }
    }
}

@Composable
fun ui(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) stringResource(id) else stringResource(id, *args)
