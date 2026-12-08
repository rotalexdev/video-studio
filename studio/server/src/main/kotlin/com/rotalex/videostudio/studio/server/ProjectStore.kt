package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Disk persistence of studio projects (`projects/<id>.json`, §14.2).
 * Ids are slugified names (numeric suffixes on collision) and are
 * validated on every access, so a client-supplied id can never
 * escape the projects directory.
 */
class ProjectStore(
    private val dir: Path,
) {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    init {
        Files.createDirectories(dir)
    }

    fun list(): List<StudioProject> = Files.list(dir).use { stream ->
        stream
            .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }
            .sorted()
            .map { read(it) }
            .toList()
    }.sortedBy { it.id }

    fun get(id: String): StudioProject? {
        validateId(id)
        val file = file(id)
        return if (Files.isRegularFile(file)) read(file) else null
    }

    fun create(draft: StudioProjectDraft): StudioProject {
        require(draft.name.isNotBlank()) { "project name is blank" }
        val slug = slugify(draft.name)
        var candidate = slug
        var suffix = 2
        while (Files.isRegularFile(file(candidate))) {
            candidate = "$slug-$suffix"
            suffix++
        }
        val project = StudioProject(
            id = candidate,
            name = draft.name.trim(),
            account = draft.account,
            cues = draft.cues,
        )
        return save(project)
    }

    fun save(project: StudioProject): StudioProject {
        validateId(project.id)
        require(project.name.isNotBlank()) { "project name is blank" }
        val target = file(project.id)
        val temp = dir.resolve("${project.id}.json.tmp")
        Files.writeString(temp, json.encodeToString(project) + "\n")
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return project
    }

    fun delete(id: String): Boolean {
        validateId(id)
        return Files.deleteIfExists(file(id))
    }

    private fun read(file: Path): StudioProject = try {
        json.decodeFromString<StudioProject>(Files.readString(file))
    } catch (error: Exception) {
        throw IllegalStateException("Unreadable project file: ${file.fileName}: ${error.message}", error)
    }

    private fun file(id: String): Path = dir.resolve("$id.json")

    private fun validateId(id: String) {
        require(ID_REGEX.matches(id)) { "Invalid project id: $id" }
    }

    companion object {
        val ID_REGEX = Regex("[a-z0-9][a-z0-9_-]*")

        fun slugify(name: String): String {
            val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            return slug.ifEmpty { "project" }
        }
    }
}
