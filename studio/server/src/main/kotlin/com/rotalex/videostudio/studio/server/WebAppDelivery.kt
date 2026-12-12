package com.rotalex.videostudio.studio.server

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Downloads bytes for webApp delivery. The production
 * implementation uses the Ktor CIO client; tests inject a fake so
 * CI never touches the network.
 */
fun interface WebAppFetcher {
    suspend fun fetch(url: String): ByteArray
}

/** Ktor CIO fetcher for GitHub Release assets. */
class KtorWebAppFetcher : WebAppFetcher {
    override suspend fun fetch(url: String): ByteArray = HttpClient(CIO).use { client ->
        client.get(url) {
            header("User-Agent", "video-studio")
            accept(ContentType.Any)
        }.body<ByteArray>()
    }
}

/**
 * Ensures the webApp bundle is installed and returns its directory.
 *
 * Precedence: a local developer build, then the per-version cache,
 * then a download from the matching GitHub Release verified against
 * the release `checksums.txt`. Snapshot builds resolve the latest
 * release instead of their own version. Nothing is served from an
 * unverified or partially extracted bundle.
 */
class WebAppDelivery(
    private val cacheRoot: Path,
    private val fetcher: WebAppFetcher,
    private val currentVersion: String,
) {
    suspend fun ensureInstalled(localAssets: Path?): Path {
        if (localAssets != null && isComplete(localAssets)) {
            return localAssets
        }
        val snapshot = currentVersion.contains("SNAPSHOT", ignoreCase = true)
        val version = if (snapshot) {
            resolveLatestVersion() ?: newestCached()?.let { return it }
            ?: throw unavailable("could not resolve the latest release and no cached bundle exists")
        } else {
            currentVersion.removePrefix("v")
        }
        val cached = cacheRoot.resolve(version)
        if (isComplete(cached)) {
            return cached
        }
        return try {
            downloadAndInstall(version)
        } catch (error: Exception) {
            if (snapshot) {
                newestCached()?.let { return it }
            }
            throw unavailable(error.message ?: error::class.simpleName.orEmpty())
        }
    }

    private suspend fun downloadAndInstall(version: String): Path {
        val asset = assetName(version)
        val base = downloadBase(version)
        val zipBytes = fetcher.fetch("$base/$asset")
        val checksums = fetcher.fetch("$base/checksums.txt").decodeToString()
        verifyChecksum(zipBytes, asset, checksums)
        return installZip(zipBytes, version)
    }

    private suspend fun resolveLatestVersion(): String? = try {
        val text = fetcher.fetch(LATEST_RELEASE_API).decodeToString()
        val tag = (Json.parseToJsonElement(text).jsonObject["tag_name"] as? JsonPrimitive)
            ?.contentOrNull
            ?: return null
        tag.removePrefix("v").takeIf { VERSION_REGEX.matches(it) }
    } catch (_: Exception) {
        null
    }

    private fun verifyChecksum(zipBytes: ByteArray, asset: String, checksums: String) {
        val actual = sha256Hex(zipBytes)
        val expected = checksums.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line -> line.split(Regex("\\s+")).filter { it.isNotEmpty() } }
            .firstOrNull { tokens -> tokens.size == 1 || tokens.getOrNull(1) == asset }
            ?.firstOrNull()
            ?.lowercase()
        check(expected == actual) { "checksum mismatch for $asset (expected $expected, got $actual)" }
    }

    private fun installZip(zipBytes: ByteArray, version: String): Path {
        require(VERSION_REGEX.matches(version)) { "invalid webApp version: $version" }
        Files.createDirectories(cacheRoot)
        val root = cacheRoot.toAbsolutePath().normalize()
        val target = root.resolve(version).normalize()
        check(target.parent == root) { "invalid webApp version: $version" }
        val staging = Files.createTempDirectory(root, ".install-")
        try {
            extract(zipBytes, staging)
            check(isComplete(staging)) { "webApp bundle $version has no index.html" }
            if (Files.exists(target)) {
                deleteRecursively(target)
            }
            Files.move(staging, target)
            return target
        } catch (error: Throwable) {
            deleteRecursivelyQuietly(staging)
            throw error
        }
    }

    private fun extract(zipBytes: ByteArray, destDir: Path) {
        val destRoot = destDir.toAbsolutePath().normalize()
        var entries = 0
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                require(entries <= MAX_ZIP_ENTRIES) {
                    "zip has too many entries (max $MAX_ZIP_ENTRIES)"
                }
                val target = destRoot.resolve(entry.name).normalize()
                check(target.startsWith(destRoot)) { "unsafe zip entry: ${entry.name}" }
                if (entry.isDirectory) {
                    Files.createDirectories(target)
                } else {
                    target.parent?.let { Files.createDirectories(it) }
                    var entryBytes = 0L
                    Files.newOutputStream(target).use { out ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= MAX_ZIP_ENTRY_BYTES) {
                                "zip entry too large: ${entry.name} exceeds ${MAX_ZIP_ENTRY_BYTES / 1024 / 1024} MiB"
                            }
                            require(totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                                "zip too large: exceeds ${MAX_ZIP_TOTAL_BYTES / 1024 / 1024} MiB uncompressed"
                            }
                            out.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
    }

    private fun newestCached(): Path? {
        if (!Files.isDirectory(cacheRoot)) return null
        return Files.list(cacheRoot).use { stream ->
            stream
                .filter { Files.isDirectory(it) && VERSION_REGEX.matches(it.fileName.toString()) && isComplete(it) }
                .max(compareByVersion)
                .orElse(null)
        }
    }

    private fun unavailable(detail: String): IllegalStateException = IllegalStateException(
        "webApp bundle unavailable ($detail). Connect once to download it from the " +
            "latest release, or build it locally with `./gradlew :studio:web:build`.",
    )

    companion object {
        // Zip-bomb guards for downloaded bundles (same pattern as the
        // account store). The real webApp bundle ships ~10 entries and
        // ~29 MiB total with a largest entry under 9 MiB, so these caps
        // leave generous headroom while bounding hostile archives.
        const val MAX_ZIP_ENTRIES: Int = 1024
        const val MAX_ZIP_ENTRY_BYTES: Long = 64L * 1024 * 1024
        const val MAX_ZIP_TOTAL_BYTES: Long = 256L * 1024 * 1024
        const val REPOSITORY = "rotalexdev/video-studio"
        const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPOSITORY/releases/latest"
        val VERSION_REGEX = Regex("^\\d+\\.\\d+\\.\\d+$")
        val compareByVersion: Comparator<Path> = Comparator { left, right ->
            val a = left.fileName.toString().split(".").map { it.toInt() }
            val b = right.fileName.toString().split(".").map { it.toInt() }
            var result = 0
            for (index in 0 until minOf(a.size, b.size)) {
                result = a[index].compareTo(b[index])
                if (result != 0) break
            }
            if (result == 0) a.size.compareTo(b.size) else result
        }

        fun assetName(version: String): String = "video-studio-webapp-$version.zip"

        fun downloadBase(version: String): String =
            "https://github.com/$REPOSITORY/releases/download/v$version"

        fun defaultCacheRoot(
            home: Path = Path.of(System.getProperty("user.home")),
        ): Path = home.resolve(".cache/video-studio/webapp")

        fun create(currentVersion: String): WebAppDelivery =
            WebAppDelivery(defaultCacheRoot(), KtorWebAppFetcher(), currentVersion)
    }
}

private fun isComplete(dir: Path): Boolean = Files.isRegularFile(dir.resolve("index.html"))

private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun deleteRecursivelyQuietly(path: Path) {
    try {
        deleteRecursively(path)
    } catch (_: Exception) {
        // Best-effort cleanup of the staging directory.
    }
}

private fun deleteRecursively(path: Path) {
    if (!Files.exists(path)) return
    Files.walk(path).use { stream ->
        stream.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
    }
}
