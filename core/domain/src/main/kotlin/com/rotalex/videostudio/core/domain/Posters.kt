package com.rotalex.videostudio.core.domain

import kotlinx.serialization.Serializable

/**
 * The kinds of poster a script build produces: the statement cover
 * (the hook poster) and the follow endcard.
 */
@Serializable
enum class PosterKind {
    STATEMENT,
    ENDCARD_FOLLOW,
    ;

    val fileName: String
        get() = when (this) {
            STATEMENT -> "cover-stat.png"
            ENDCARD_FOLLOW -> "endcard-follow.png"
        }
}

/**
 * The outcome of one rendered poster: its kind, the PNG path written,
 * and the pixel dimensions of the image.
 */
@Serializable
data class PosterResult(
    val kind: PosterKind,
    val path: String,
    val width: Int,
    val height: Int,
)
