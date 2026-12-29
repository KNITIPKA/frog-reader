package com.example.frogreader.ui.settings

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import com.example.frogreader.R

/** A place to write to or to look at. */
internal data class ContactLink(
    @StringRes val title: Int,
    @StringRes val subtitle: Int?,
    val uri: String,
    @DrawableRes val icon: Int,
)

private const val Repository = "https://github.com/KNITIPKA/frog-reader"

internal object ContactLinks {
    /** Straight to the developer. */
    val direct = listOf(
        ContactLink(R.string.settings_about_telegram, null, "https://t.me/knitipka", R.drawable.ic_about_telegram),
        ContactLink(
            R.string.settings_about_signal, null,
            "https://signal.me/#eu/gXfCfTAgdX8qNuAaZ-L3ozxFAJ0qb1ObkD9t2TNTVr6iPYYMhVVOSrXw-5pjdEjb",
            R.drawable.ic_about_signal,
        ),
        ContactLink(R.string.settings_about_email, null, "mailto:knitipka@proton.me", R.drawable.ic_fr_mail),
    )

    val repository = ContactLink(
        R.string.settings_about_github, R.string.settings_about_github_subtitle, Repository, R.drawable.ic_about_github,
    )

    val issues = ContactLink(
        R.string.contact_issues, R.string.contact_issues_subtitle, "$Repository/issues", R.drawable.ic_about_github,
    )

    val releases = ContactLink(
        R.string.settings_about_releases, R.string.settings_about_releases_subtitle, "$Repository/releases", R.drawable.ic_fr_tag,
    )

    val channel = ContactLink(
        R.string.settings_about_channel, R.string.settings_about_channel_subtitle, "https://t.me/frogreader", R.drawable.ic_fr_megaphone,
    )

    /** The project's jar at monobank. */
    val donate = ContactLink(
        R.string.contact_donate, R.string.contact_donate_subtitle, "https://send.monobank.ua/jar/25FVZDGSDN", R.drawable.ic_fr_heart,
    )
}

/** Opens [link] in the app that knows it. Returns the message to show when that did not work. */
@StringRes
internal fun Context.openContact(link: ContactLink): Int? {
    val intent = if (link.uri.startsWith("mailto:")) {
        Intent(Intent.ACTION_SENDTO, link.uri.toUri()).putExtra(Intent.EXTRA_SUBJECT, getString(R.string.settings_about_email_subject))
    } else {
        Intent(Intent.ACTION_VIEW, link.uri.toUri())
    }
    return if (runCatching { startActivity(intent) }.isSuccess) null else R.string.settings_link_failed
}
