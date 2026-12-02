package com.example.frogreader.data.update

import android.content.Context

internal fun createUpdateBackend(context: Context): UpdateBackend? =
    GitHubReleaseUpdateBackend(context.applicationContext)
