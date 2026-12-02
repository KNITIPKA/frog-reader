package com.example.frogreader.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

/**
 * Categories shown in Profile Global Search, supporting user-defined ordering and visibility.
 */
@Serializable
enum class ProfileSearchCategory {
    QUOTES,
    BOOKMARKS,
    READING_QUEUE,
    READING_LOG;

    companion object {
        val DEFAULT_ORDER: List<ProfileSearchCategory> = entries.toList()

        fun normalizeOrder(raw: List<ProfileSearchCategory>): List<ProfileSearchCategory> {
            val result = ArrayList<ProfileSearchCategory>(entries.size)
            for (cat in raw) {
                if (cat !in result) result += cat
            }
            for (cat in entries) {
                if (cat !in result) result += cat
            }
            return result
        }
    }
}

internal object ProfileSearchCategoryOrderSerializer : JsonTransformingSerializer<List<ProfileSearchCategory>>(
    ListSerializer(ProfileSearchCategory.serializer()),
) {
    override fun transformDeserialize(element: JsonElement): JsonElement = discardRetiredCategory(element)
}

internal object ProfileSearchHiddenCategoriesSerializer : JsonTransformingSerializer<Set<ProfileSearchCategory>>(
    SetSerializer(ProfileSearchCategory.serializer()),
) {
    override fun transformDeserialize(element: JsonElement): JsonElement = discardRetiredCategory(element)
}

// Older backups can include ACHIEVEMENTS in the order and visibility preferences.
private fun discardRetiredCategory(element: JsonElement): JsonElement =
    if (element is JsonArray) JsonArray(element.filterNot { it == JsonPrimitive("ACHIEVEMENTS") }) else element
