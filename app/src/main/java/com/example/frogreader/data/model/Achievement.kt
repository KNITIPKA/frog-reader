package com.example.frogreader.data.model

import kotlinx.serialization.Serializable

/**
 * Persisted progress state for an achievement.
 *
 * Human-readable titles and descriptions live in Android string resources rather than SQLite so
 * switching the UI language (English today; Ukrainian, Arabic, and Hebrew later) never leaves
 * stale strings in the database.
 */
@Serializable
data class AchievementProgress(
    val achievementId: String,
    val currentValue: Long = 0L,
    val unlocked: Boolean = false,
    val unlockedAtMillis: Long? = null,
)
