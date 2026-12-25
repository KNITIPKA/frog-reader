package com.example.frogreader.data.model

import kotlinx.serialization.Serializable

/** Stable saved identifiers; DEFAULT is green, and is what quotes without a color get. */
@Serializable
enum class QuoteColor { DEFAULT, BLUE, ROSE, AMBER, VIOLET }
