package com.rotalex.videostudio.shared


/**
 * Blocked areas of a publishing platform over the 9:16 stage,
 * as percentages (top/bottom of viewport height, left/right of
 * viewport width). Values port the legacy T20 overlay geometry.
 */
data class SafeZones(
    val topPct: Double,
    val bottomPct: Double,
    val rightPct: Double,
    val leftPct: Double = 0.0,
)

/** The free rectangle left after insetting by [SafeZones]. */
data class SafeRect(
    val topPct: Double,
    val leftPct: Double,
    val widthPct: Double,
    val heightPct: Double,
)

/** Platform overlays by id (`off` has no zones and is not listed). */
val PLATFORM_ZONES: Map<String, SafeZones> = mapOf(
    "tiktok" to SafeZones(topPct = 6.8, bottomPct = 25.2, rightPct = 13.0),
    "reels" to SafeZones(topPct = 14.0, bottomPct = 35.0, rightPct = 6.0),
    "shorts" to SafeZones(topPct = 10.0, bottomPct = 30.0, rightPct = 12.0),
)

fun safeRectPct(zones: SafeZones): SafeRect = SafeRect(
    topPct = zones.topPct,
    leftPct = zones.leftPct,
    widthPct = 100.0 - zones.leftPct - zones.rightPct,
    heightPct = 100.0 - zones.topPct - zones.bottomPct,
)

/**
 * Human label for an overlay at a concrete pixel size, e.g.
 * `"TikTok · top 130px · bottom 484px · right 140px"` on the
 * 1080x1920 render stage — the same numbers the legacy T20
 * checks assert.
 */
fun safeZonesLabel(platform: String, widthPx: Int, heightPx: Int): String {
    val zones = PLATFORM_ZONES[platform] ?: return platform
    val topPx = (zones.topPct / 100.0 * heightPx).toInt()
    val bottomPx = (zones.bottomPct / 100.0 * heightPx).toInt()
    val rightPx = (zones.rightPct / 100.0 * widthPx).toInt()
    val name = when (platform) {
        "tiktok" -> "TikTok"
        "reels" -> "Reels"
        "shorts" -> "Shorts"
        else -> platform.replaceFirstChar { it.uppercase() }
    }
    return buildString {
        append(name)
        append(" · top ").append(topPx).append("px")
        append(" · bottom ").append(bottomPx).append("px")
        append(" · right ").append(rightPx).append("px")
        if (zones.leftPct > 0.0) {
            append(" · left ").append((zones.leftPct / 100.0 * widthPx).toInt()).append("px")
        }
    }
}
