package com.example.frogreader.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/**
 * A count in the words of the app. Its strings are English on every phone, but Android picks "day" or "days" by
 * the language of the phone, and on a Ukrainian one 21 would come out as "21 day". When strings of another
 * language are added, that language has to choose its own forms here.
 */
@Composable
internal fun pluralText(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    LocalContext.current.pluralText(id, count, *args)

/** The same outside of composition. */
internal fun Context.pluralText(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    englishResources(applicationContext ?: this).getQuantityString(id, count, *args)

/** Kept for the whole app: the text of a page counter asks for it on every page. */
@Volatile private var english: Pair<Context, Resources>? = null

private fun englishResources(app: Context): Resources {
    english?.let { (owner, resources) -> if (owner === app) return resources }
    // Only the language differs, so the app itself and its direction stay as they are.
    val resources = app.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) }).resources
    english = app to resources
    return resources
}
