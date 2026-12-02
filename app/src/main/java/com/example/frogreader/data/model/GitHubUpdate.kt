package com.example.frogreader.data.model

import kotlinx.serialization.Serializable

@Serializable
internal data class GitHubReleaseEntry(
    val tagName: String,
    val title: String,
    val notes: String,
    val publishedAt: String? = null,
    val prerelease: Boolean = false,
    val versionCode: Long? = null,
    val isInstalled: Boolean = false,
)

@Serializable
internal data class GitHubUpdate(
    val assetId: Long,
    val versionCode: Long,
    val minSdk: Int,
    val title: String,
    val notes: String,
    val size: Long,
    val sha256: String,
    val url: String,
    val versionName: String = "",
    val publishedAt: String? = null,
    val prerelease: Boolean = false,
    val releases: List<GitHubReleaseEntry> = emptyList(),
)

@Serializable
internal data class GitHubReleaseCache(
    val etag: String?,
    val checkedAt: Long,
    val update: GitHubUpdate?,
    val installedCode: Long = 0L,
)
