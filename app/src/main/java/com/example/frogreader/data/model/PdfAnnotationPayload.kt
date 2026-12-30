package com.example.frogreader.data.model

import kotlinx.serialization.Serializable

/** Descriptor transport to the permissionless writer, independent of the backup format. */
@Serializable
internal data class PdfAnnotationPayload(
    val bookId: String = "",
    val quotes: List<Quote> = emptyList(),
    /** Pages that may still carry highlights of the last writing, null when nobody remembers. */
    val writtenPages: Set<Int>? = null,
)
