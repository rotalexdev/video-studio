package com.rotalex.videostudio.core.engine.render

import com.rotalex.videostudio.core.domain.Publication
import com.rotalex.videostudio.core.domain.PublishFiles
import com.rotalex.videostudio.core.domain.PublishKit
import com.rotalex.videostudio.core.domain.PublishPlatform
import com.rotalex.videostudio.core.domain.PublishPlatforms
import com.rotalex.videostudio.core.domain.Script
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/**
 * The built kit plus its caption texts (kept out of the serialized
 * kit, exactly like the legacy files: captions live in their own
 * per-platform text files).
 */
data class PublishKitResult(
    val kit: PublishKit,
    val tiktok: String,
    val reels: String,
    val shortsTitle: String,
    val shortsDescription: String,
)

/**
 * Builds publish kits from a script, mirroring the legacy
 * `publish_kit.py` (T8): hook/dato/verdad/cta first sentences from the
 * real script text, hashtags and schedule from the account
 * publication, covers from the package posters.
 */
class PublishKitBuilder {
    fun build(
        script: Script,
        slug: String,
        scriptSha256: String,
        packageDir: Path,
        durationS: Double,
        publication: Publication?,
    ): PublishKitResult {
        require(script.beats.isNotEmpty()) { "script has no beats" }
        val hook = script.beats.first()
        val cta = script.beats.last()
        val dato = script.beats.firstOrNull { it.id.startsWith("dato") }
        val verdad = script.beats.firstOrNull { it.id.startsWith("verdad") }

        val hashtags = publication?.hashtags.orEmpty()
        val tagLine = hashtags.joinToString(" ") { "#$it" }
        val schedule = publication?.schedule?.takeIf { it.isNotBlank() } ?: DEFAULT_SCHEDULE

        val cuerpo = listOfNotNull(dato, verdad)
            .map { firstSentence(it.voice) }
            .filter { it.isNotBlank() }
            .joinToString(" ")
        val ctaText = firstSentence(cta.voice)

        val tiktok = lines(
            hook.onText.ifBlank { hook.voice }.trim(),
            cuerpo,
            ctaText,
            tagLine,
        )
        val reels = lines(
            hook.voice.ifBlank { hook.onText }.trim(),
            cuerpo,
            (ctaText + " Guardalo para cuando lo necesites.").trim(),
            tagLine,
        )
        val shortsTitle = hook.onText.ifBlank { hook.voice }.trim().take(TITLE_LIMIT)
        val shortsDescription = lines(cuerpo, ctaText, tagLine)

        if (tiktok.length > CAPTION_LIMIT) {
            throw IllegalArgumentException(
                "caption-tiktok.txt exceeds $CAPTION_LIMIT chars (${tiktok.length})",
            )
        }
        if (reels.length > CAPTION_LIMIT) {
            throw IllegalArgumentException(
                "caption-reels.txt exceeds $CAPTION_LIMIT chars (${reels.length})",
            )
        }

        val covers = coversOf(packageDir, slug)
        val kit = PublishKit(
            slug = slug,
            scriptSha256 = scriptSha256,
            account = script.account,
            style = script.style,
            topic = script.topic,
            durationS = durationS,
            files = PublishFiles(
                video = "salidas/$slug/render.mp4",
                covers = covers,
                captionsSrt = "salidas/$slug/captions.srt",
            ),
            platforms = PublishPlatforms(
                tiktok = PublishPlatform(
                    caption = "caption-tiktok.txt",
                    schedule = schedule,
                    charLimit = CAPTION_LIMIT,
                ),
                instagramReels = PublishPlatform(
                    caption = "caption-reels.txt",
                    schedule = hhmmPlus(schedule, STAGGER_MINUTES),
                    charLimit = CAPTION_LIMIT,
                ),
                youtubeShorts = PublishPlatform(
                    caption = "caption-shorts.txt",
                    schedule = hhmmPlus(schedule, 2 * STAGGER_MINUTES),
                    titleCharLimit = TITLE_LIMIT,
                ),
            ),
            hashtags = hashtags,
            captionTone = publication?.captionTone.orEmpty(),
            checklist = CHECKLIST,
        )
        return PublishKitResult(
            kit = kit,
            tiktok = tiktok,
            reels = reels,
            shortsTitle = shortsTitle,
            shortsDescription = shortsDescription,
        )
    }

    private fun coversOf(packageDir: Path, slug: String): List<String> {
        val postersDir = packageDir.resolve("posters")
        if (!Files.isDirectory(postersDir)) return emptyList()
        return Files.list(postersDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".png") }
                .map { it.fileName.toString() }
                .sorted()
                .toList()
        }.map { name -> "salidas/$slug/posters/$name" }
    }

    private fun firstSentence(text: String): String {
        val collapsed = text.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
        val match = FIRST_SENTENCE.find(collapsed)
        return (match?.groupValues?.get(1) ?: collapsed).trim()
    }

    private fun lines(vararg parts: String): String =
        parts.filter { it.isNotBlank() }.joinToString("\n")

    companion object {
        const val CAPTION_LIMIT = 2200
        const val TITLE_LIMIT = 100
        const val STAGGER_MINUTES = 30
        const val DEFAULT_SCHEDULE = "09:00"
        val WHITESPACE = Regex("\\s+")
        val FIRST_SENTENCE = Regex("^(.+?[.!?])\\s")
        val CHECKLIST = listOf(
            "cover: choose one from posters/ (the statement cover is the farm default)",
            "paste each platform caption in schedule order",
            "first comment with the long context if the caption came up short",
            "verify the video is the manifest master (script sha)",
        )

        fun hhmmPlus(schedule: String, minutes: Int): String {
            val parts = schedule.split(":")
            val total = (parts[0].toInt() * 60 + parts[1].toInt() + minutes) % 1440
            return String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60)
        }

        fun findPackageBySha(salidasDir: Path, sha256: String): Path? {
            if (!Files.isDirectory(salidasDir)) return null
            val dirs = Files.list(salidasDir).use { stream ->
                stream.filter { Files.isDirectory(it) }.sorted().toList()
            }
            for (dir in dirs) {
                val manifestPath = dir.resolve("manifest.json")
                if (!Files.isRegularFile(manifestPath)) continue
                val root = try {
                    Json.parseToJsonElement(Files.readString(manifestPath)) as? JsonObject
                } catch (error: SerializationException) {
                    null
                } ?: continue
                val guion = root["guion"] as? JsonObject
                val fileSha = ((guion?.get("sha256")) as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (fileSha == sha256) return dir
            }
            return null
        }
    }
}
