package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.WordFinding
import com.rotalex.videostudio.core.domain.WordList
import java.nio.file.Files
import java.nio.file.Path

/**
 * One text to scan: a beat (or `-` for the topic, a caption file name for
 * captions), its field (`topic`, `voice`, `on_text`, `caption`), and the
 * original text.
 */
data class WordText(
    val beat: String,
    val field: String,
    val text: String,
)

/**
 * Scans texts against a [WordList], mirroring the legacy
 * `filtro_palabras.py`: normalized boundary matching, single-word
 * per-account whitelist, and deduplication by (slug, beat, field, term).
 */
class WordFilter(private val wordList: WordList) {
    fun scanScript(slug: String, script: Script): List<WordFinding> {
        val texts = mutableListOf(WordText(beat = "-", field = "topic", text = script.topic))
        for (beat in script.beats) {
            val beatId = beat.id.ifEmpty { "-" }
            if (beat.voice.isNotEmpty()) {
                texts += WordText(beat = beatId, field = "voice", text = beat.voice)
            }
            if (beat.onText.isNotEmpty()) {
                texts += WordText(beat = beatId, field = "on_text", text = beat.onText)
            }
        }
        return scanTexts(slug, script.account, texts)
    }

    fun scanTexts(slug: String, account: String, texts: List<WordText>): List<WordFinding> {
        val whitelist = wordList.whitelistByAccount[account].orEmpty().toSet()
        val findings = mutableListOf<WordFinding>()
        val seen = mutableSetOf<String>()
        for (sample in texts) {
            val normalized = normalizeLegacyText(sample.text)
            for (entry in wordList.entries) {
                val termWords = entry.term.split(WHITESPACE).filter { it.isNotEmpty() }
                if (termWords.size == 1 && entry.term in whitelist) continue
                val pattern = "\\b" + termWords.joinToString("\\s+") { Regex.escape(it) } + "\\b"
                if (!Regex(pattern).containsMatchIn(normalized)) continue
                val key = "$slug|${sample.beat}|${sample.field}|${entry.term}"
                if (!seen.add(key)) continue
                findings += WordFinding(
                    slug = slug,
                    account = account,
                    beat = sample.beat,
                    field = sample.field,
                    category = entry.category,
                    severity = entry.severity,
                    term = entry.term,
                    replacement = entry.replacement,
                    text = sample.text.take(TEXT_PREVIEW_LENGTH),
                )
            }
        }
        return findings
    }

    fun scanCaptions(slug: String, account: String, salidasDir: Path): List<WordFinding> {
        val publishDir = salidasDir.resolve(slug).resolve("publish")
        if (!Files.isDirectory(publishDir)) return emptyList()
        val files = Files.list(publishDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) }
                .filter {
                    val name = it.fileName.toString()
                    name.startsWith("caption-") && name.endsWith(".txt")
                }
                .sorted()
                .toList()
        }
        val texts = files.map { file ->
            WordText(beat = file.fileName.toString(), field = "caption", text = Files.readString(file))
        }
        return scanTexts(slug, account, texts)
    }

    private companion object {
        const val TEXT_PREVIEW_LENGTH = 90
        val WHITESPACE = Regex("\\s+")
    }
}
