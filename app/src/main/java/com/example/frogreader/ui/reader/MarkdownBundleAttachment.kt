package com.example.frogreader.ui.reader

internal enum class MarkdownBundleAttachmentKind(val embedKind: String) {
    PDF("bundle-pdf"),
    CANVAS("bundle-canvas"),
    BASE("bundle-base");

    companion object {
        fun fromEmbedKind(value: String?): MarkdownBundleAttachmentKind? =
            entries.firstOrNull { it.embedKind == value }
    }
}

internal data class MarkdownBundleAttachment(val kind: MarkdownBundleAttachmentKind, val target: String)

internal fun bundlePdfPageIndex(fragment: String): Int =
    fragment.splitToSequence('&').firstOrNull { it.startsWith("page=") }?.removePrefix("page=")
        ?.toIntOrNull()?.takeIf { it > 0 }?.minus(1) ?: 0
