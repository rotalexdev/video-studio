package com.rotalex.videostudio.core.accounts

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.rotalex.videostudio.core.accounts.legacy.LegacyAccountReader
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.AccountValidation
import com.rotalex.videostudio.core.domain.LegacyImportResult
import com.rotalex.videostudio.core.domain.Series
import com.rotalex.videostudio.core.domain.StyleBible
import com.rotalex.videostudio.core.domain.ports.AccountStore
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * File-backed account store.
 *
 * Layout:
 * ```
 * accounts/<id>/account.yml
 * accounts/<id>/bible.yml
 * accounts/<id>/series/<series-id>.yml
 * ```
 *
 * The store never creates a default account. An empty `accounts/` directory is
 * a valid workspace and is the normal state of a fresh checkout.
 */
class FileAccountStore(private val root: Path) : AccountStore {
    private val accountsDir: Path = root.resolve("accounts")
    private val yaml = Yaml(
        configuration = YamlConfiguration(encodeDefaults = true),
    )
    private val slug = Regex("^[a-z0-9][a-z0-9_-]{1,62}[a-z0-9]$")

    override fun list(): List<Account> {
        if (!Files.isDirectory(accountsDir)) return emptyList()
        val dirs = Files.list(accountsDir).use { stream ->
            stream.filter { Files.isDirectory(it) }.toList()
        }
        return dirs.mapNotNull { readAccount(it) }.sortedBy { it.id }
    }

    override fun get(id: String): AccountBundle? {
        val dir = accountDir(id)
        val account = readAccount(dir) ?: return null
        val bible = readBible(dir)
        val series = readSeries(dir)
        return AccountBundle(account = account, bible = bible, series = series)
    }

    override fun create(bundle: AccountBundle) {
        val validation = validate(bundle)
        require(validation.valid) { "Invalid account: ${validation.errors.joinToString("; ")}" }
        val dir = accountDir(bundle.account.id)
        require(!Files.exists(dir)) { "Account already exists: ${bundle.account.id}" }
        writeBundle(dir, bundle)
    }

    override fun update(id: String, bundle: AccountBundle) {
        require(bundle.account.id == id) {
            "Account id mismatch: expected $id, got ${bundle.account.id}"
        }
        val dir = accountDir(id)
        require(Files.isDirectory(dir)) { "Account not found: $id" }
        val validation = validate(bundle)
        require(validation.valid) { "Invalid account: ${validation.errors.joinToString("; ")}" }
        deleteRecursively(dir.resolve("series"))
        writeBundle(dir, bundle)
    }

    override fun delete(id: String) {
        val dir = accountDir(id)
        require(Files.isDirectory(dir)) { "Account not found: $id" }
        deleteRecursively(dir)
    }

    override fun validate(bundle: AccountBundle): AccountValidation {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val account = bundle.account

        if (!slug.matches(account.id)) {
            errors += "id must match ${slug.pattern}"
        }
        if (account.label.isBlank()) errors += "label must not be blank"
        if (account.seed.isBlank()) errors += "seed must not be blank"
        if (account.voiceId.isBlank()) errors += "voice must not be blank"
        if (account.recipe.name.isBlank()) errors += "recipe.name must not be blank"
        if (account.band.style.isBlank()) errors += "band.style must not be blank"
        if (bundle.bible.account != account.id) {
            errors += "bible.account must equal ${account.id}"
        }
        if (bundle.bible.name.isBlank()) errors += "bible.name must not be blank"

        val seriesIds = mutableSetOf<String>()
        bundle.series.forEach { series ->
            if (series.account != account.id) {
                errors += "series ${series.id}: account must equal ${account.id}"
            }
            if (!slug.matches(series.id)) {
                errors += "series ${series.id}: id must match ${slug.pattern}"
            }
            if (!seriesIds.add(series.id)) {
                errors += "series ${series.id}: duplicate id"
            }
            if (series.name.isBlank()) errors += "series ${series.id}: name must not be blank"
            if (series.premise.isBlank()) warnings += "series ${series.id}: premise is empty"
        }

        if (bundle.bible.tone.isBlank()) warnings += "bible.tone is empty"
        if (bundle.bible.treatment.isBlank()) warnings += "bible.treatment is empty"
        if (account.publication == null) warnings += "publication is not configured"

        return AccountValidation(
            valid = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
        )
    }

    override fun exportBundle(id: String): ByteArray {
        val bundle = get(id) ?: throw IllegalArgumentException("Account not found: $id")
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            writeZipEntry(zip, "account.yml", yaml.encodeToString(Account.serializer(), bundle.account))
            writeZipEntry(zip, "bible.yml", yaml.encodeToString(StyleBible.serializer(), bundle.bible))
            bundle.series.sortedBy { it.id }.forEach { series ->
                writeZipEntry(zip, "series/${series.id}.yml", yaml.encodeToString(Series.serializer(), series))
            }
        }
        return out.toByteArray()
    }

    override fun importLegacy(payload: Path, force: Boolean): LegacyImportResult {
        val result = LegacyAccountReader(yaml).read(payload)
        val errors = result.accounts.flatMap { bundle ->
            validate(bundle).errors.map { "${bundle.account.id}: $it" }
        }
        require(errors.isEmpty()) {
            "Invalid legacy payload: ${errors.joinToString("; ")}"
        }

        result.accounts.forEach { bundle ->
            val dir = accountDir(bundle.account.id)
            if (Files.exists(dir)) {
                require(force) { "Account already exists: ${bundle.account.id} (use --force)" }
                update(bundle.account.id, bundle)
            } else {
                create(bundle)
            }
        }
        return LegacyImportResult(accounts = result.accounts, warnings = result.warnings)
    }

    override fun importBundle(bytes: ByteArray, force: Boolean): AccountBundle {
        val entries = readZip(bytes)
        val accountText = entries["account.yml"]
            ?: throw IllegalArgumentException("Missing account.yml")
        val bibleText = entries["bible.yml"]
            ?: throw IllegalArgumentException("Missing bible.yml")

        val account = yaml.decodeFromString(Account.serializer(), accountText)
        val bible = yaml.decodeFromString(StyleBible.serializer(), bibleText)
        val series = entries
            .filterKeys { it.startsWith("series/") && it.endsWith(".yml") }
            .toSortedMap()
            .map { (_, text) -> yaml.decodeFromString(Series.serializer(), text) }

        val bundle = AccountBundle(account = account, bible = bible, series = series)
        val validation = validate(bundle)
        require(validation.valid) {
            "Invalid account bundle: ${validation.errors.joinToString("; ")}"
        }

        val dir = accountDir(account.id)
        if (Files.exists(dir)) {
            require(force) { "Account already exists: ${account.id} (use --force)" }
            update(account.id, bundle)
        } else {
            create(bundle)
        }
        return bundle
    }

    private fun accountDir(id: String): Path {
        require(slug.matches(id)) { "Invalid account id: $id" }
        return accountsDir.resolve(id)
    }

    private fun readAccount(dir: Path): Account? {
        val file = dir.resolve("account.yml")
        if (!Files.isRegularFile(file)) return null
        return runCatching {
            yaml.decodeFromString(Account.serializer(), Files.readString(file))
        }.getOrNull()
    }

    private fun readBible(dir: Path): StyleBible {
        val file = dir.resolve("bible.yml")
        check(Files.isRegularFile(file)) { "Missing bible.yml in $dir" }
        return yaml.decodeFromString(StyleBible.serializer(), Files.readString(file))
    }

    private fun readSeries(dir: Path): List<Series> {
        val seriesDir = dir.resolve("series")
        if (!Files.isDirectory(seriesDir)) return emptyList()
        return Files.list(seriesDir).use { stream ->
            stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".yml") }
                .map { yaml.decodeFromString(Series.serializer(), Files.readString(it)) }
                .sorted(compareBy { it.id })
                .toList()
        }
    }

    private fun writeBundle(dir: Path, bundle: AccountBundle) {
        Files.createDirectories(dir.resolve("series"))
        Files.writeString(
            dir.resolve("account.yml"),
            yaml.encodeToString(Account.serializer(), bundle.account),
        )
        Files.writeString(
            dir.resolve("bible.yml"),
            yaml.encodeToString(StyleBible.serializer(), bundle.bible),
        )
        bundle.series.forEach { series ->
            Files.writeString(
                dir.resolve("series").resolve("${series.id}.yml"),
                yaml.encodeToString(Series.serializer(), series),
            )
        }
    }

    private fun deleteRecursively(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        val entry = ZipEntry(name)
        entry.time = 0L
        zip.putNextEntry(entry)
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun readZip(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                require(entries.size < MAX_ZIP_ENTRIES) {
                    "zip bundle has too many entries (max $MAX_ZIP_ENTRIES)"
                }
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var entryBytes = 0L
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    entryBytes += read
                    totalBytes += read
                    require(entryBytes <= MAX_ZIP_ENTRY_BYTES) {
                        "zip entry too large: ${entry.name} exceeds ${MAX_ZIP_ENTRY_BYTES / 1024 / 1024} MiB"
                    }
                    require(totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                        "zip bundle too large: exceeds ${MAX_ZIP_TOTAL_BYTES / 1024 / 1024} MiB uncompressed"
                    }
                    out.write(buffer, 0, read)
                }
                entries[entry.name] = out.toString(Charsets.UTF_8)
            }
        }
        return entries
    }

    companion object {
        const val MAX_ZIP_ENTRIES: Int = 256
        const val MAX_ZIP_ENTRY_BYTES: Long = 5L * 1024 * 1024
        const val MAX_ZIP_TOTAL_BYTES: Long = 20L * 1024 * 1024
    }
}
