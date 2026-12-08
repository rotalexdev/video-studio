package com.rotalex.videostudio.studio.server

import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.domain.StudioProjectDraft
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server/plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import java.nio.file.Path
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class ApiError(val error: String)

@Serializable
private data class Health(val status: String = "ok")

/**
 * The studio API routes (§14.5, first slice): health plus the
 * projects CRUD over [store]. Auth, jobs/SSE, accounts, and static
 * assets land in later Phase 4 units.
 */
fun Application.registerStudioRoutes(store: ProjectStore) {
    install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true })
    }
    routing {
        get("/api/health") {
            call.respond(Health())
        }
        get("/api/projects") {
            call.respond(store.list())
        }
        post("/api/projects") {
            try {
                val draft = call.receive<StudioProjectDraft>()
                call.respond(HttpStatusCode.Created, store.create(draft))
            } catch (error: IllegalArgumentException) {
                call.respond(HttpStatusCode.BadRequest, ApiError(error.message ?: "bad request"))
            }
        }
        get("/api/projects/{id}") {
            val id = call.parameters["id"].orEmpty()
            try {
                val project = store.get(id)
                if (project == null) {
                    call.respond(HttpStatusCode.NotFound, ApiError("project not found: $id"))
                } else {
                    call.respond(project)
                }
            } catch (error: IllegalArgumentException) {
                call.respond(HttpStatusCode.BadRequest, ApiError(error.message ?: "bad request"))
            }
        }
        put("/api/projects/{id}") {
            val id = call.parameters["id"].orEmpty()
            try {
                val body = call.receive<StudioProject>()
                call.respond(store.save(body.copy(id = id)))
            } catch (error: IllegalArgumentException) {
                call.respond(HttpStatusCode.BadRequest, ApiError(error.message ?: "bad request"))
            }
        }
        delete("/api/projects/{id}") {
            val id = call.parameters["id"].orEmpty()
            try {
                if (store.delete(id)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.NotFound, ApiError("project not found: $id"))
                }
            } catch (error: IllegalArgumentException) {
                call.respond(HttpStatusCode.BadRequest, ApiError(error.message ?: "bad request"))
            }
        }
    }
}

/**
 * Blocking Ktor CIO server for the studio API, bound to localhost
 * by default (§14.6: public/tunnel/token come in a later unit).
 */
class StudioServer(
    private val projectsDir: Path,
    private val port: Int = DEFAULT_PORT,
    private val host: String = DEFAULT_HOST,
) {
    fun start() {
        val store = ProjectStore(projectsDir)
        embeddedServer(CIO, port = port, host = host) {
            registerStudioRoutes(store)
        }.start(wait = true)
    }

    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_HOST = "127.0.0.1"
    }
}
