package com.rotalex.videostudio.studio.server

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.KSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/** How a route response body is carried on the wire. */
enum class ApiResponseKind {
    JSON,
    EVENT_STREAM,
    BINARY,
}

/** One query parameter documented for a route. */
data class ApiQueryParam(
    val name: String,
    val type: String = "string",
)

/**
 * One registered `/api/...` route as documented in the generated
 * OpenAPI spec. Declared next to the registration it describes;
 * the conformance test proves this set matches the real routing
 * tree in both directions.
 */
data class ApiRouteDescriptor(
    val method: String,
    val path: String,
    val summary: String,
    val request: KSerializer<*>? = null,
    val requestBinary: Boolean = false,
    val response: KSerializer<*>? = null,
    val responseKind: ApiResponseKind = ApiResponseKind.JSON,
    val binaryMediaType: String = "application/octet-stream",
    val successStatus: HttpStatusCode = HttpStatusCode.OK,
    val successDescription: String = "OK",
    val requiresAuth: Boolean = true,
    val queryParams: List<ApiQueryParam> = emptyList(),
    val errors: Map<HttpStatusCode, String> = emptyMap(),
)

/** The descriptor of `GET /api/openapi.json` itself. */
internal val openApiRouteDescriptor =
    ApiRouteDescriptor(
        method = "GET",
        path = "/api/openapi.json",
        summary = "Generated OpenAPI 3.1 specification for this API",
    )

/**
 * Builds the OpenAPI 3.1 document from route descriptors plus
 * the kotlinx serialization descriptors of the real DTOs.
 * Generated in-process on registration; no hand-maintained spec
 * file and no external service is involved.
 */
internal class OpenApiGenerator(
    private val descriptors: List<ApiRouteDescriptor>,
) {
    private val schemas = OpenApiSchemaGenerator()

    fun generate(): JsonObject {
        schemas.schemaFor(ApiError.serializer())
        val paths =
            descriptors
                .groupBy { it.path }
                .toSortedMap()
                .mapValues { (_, pathDescriptors) ->
                    val operations =
                        pathDescriptors
                            .sortedBy { METHOD_ORDER.indexOf(it.method) }
                            .associate { it.method.lowercase() to operation(it) }
                    JsonObject(operations)
                }
        return buildJsonObject {
            put("openapi", JsonPrimitive("3.1.0"))
            put(
                "info",
                buildJsonObject {
                    put("title", JsonPrimitive("video-studio studio API"))
                    put("version", JsonPrimitive(studioVersion()))
                },
            )
            put("servers", buildJsonArray { add(buildJsonObject { put("url", JsonPrimitive("/")) }) })
            put(
                "security",
                buildJsonArray { add(buildJsonObject { put("StudioToken", buildJsonArray {}) }) },
            )
            put("paths", JsonObject(paths))
            put(
                "components",
                buildJsonObject {
                    put("schemas", JsonObject(schemas.components.toSortedMap()))
                    put(
                        "securitySchemes",
                        buildJsonObject {
                            put(
                                "StudioToken",
                                buildJsonObject {
                                    put("type", JsonPrimitive("apiKey"))
                                    put("in", JsonPrimitive("header"))
                                    put("name", JsonPrimitive(STUDIO_TOKEN_HEADER))
                                },
                            )
                        },
                    )
                    put("responses", standardErrorResponses())
                },
            )
        }
    }

    private fun operation(descriptor: ApiRouteDescriptor): JsonObject =
        buildJsonObject {
            put("summary", JsonPrimitive(descriptor.summary))
            if (!descriptor.requiresAuth) {
                put("security", JsonArray(emptyList()))
            }
            val parameters = parametersFor(descriptor)
            if (parameters.isNotEmpty()) {
                put("parameters", JsonArray(parameters))
            }
            requestBodyFor(descriptor)?.let { put("requestBody", it) }
            put("responses", responsesFor(descriptor))
        }

    private fun parametersFor(descriptor: ApiRouteDescriptor): List<JsonObject> {
        val pathParams =
            PATH_PARAM_REGEX.findAll(descriptor.path).map { match ->
                val raw = match.groupValues[1]
                val tailcard = raw.endsWith("...")
                val optional = raw.endsWith("?")
                val name = raw.removeSuffix("...").removeSuffix("?")
                buildJsonObject {
                    put("name", JsonPrimitive(name))
                    put("in", JsonPrimitive("path"))
                    put("required", JsonPrimitive(!tailcard && !optional))
                    put("schema", buildJsonObject { put("type", JsonPrimitive("string")) })
                }
            }
        val queryParams =
            descriptor.queryParams.map { param ->
                buildJsonObject {
                    put("name", JsonPrimitive(param.name))
                    put("in", JsonPrimitive("query"))
                    put("required", JsonPrimitive(false))
                    put("schema", buildJsonObject { put("type", JsonPrimitive(param.type)) })
                }
            }
        return pathParams.toList() + queryParams
    }

    private fun requestBodyFor(descriptor: ApiRouteDescriptor): JsonObject? =
        when {
            descriptor.request != null ->
                buildJsonObject {
                    put("required", JsonPrimitive(true))
                    put(
                        "content",
                        buildJsonObject {
                            put(
                                "application/json",
                                buildJsonObject { put("schema", schemas.schemaFor(descriptor.request)) },
                            )
                        },
                    )
                }
            descriptor.requestBinary ->
                buildJsonObject {
                    put("required", JsonPrimitive(true))
                    put(
                        "content",
                        buildJsonObject {
                            put(
                                "application/octet-stream",
                                buildJsonObject {
                                    put(
                                        "schema",
                                        buildJsonObject {
                                            put("type", JsonPrimitive("string"))
                                            put("format", JsonPrimitive("binary"))
                                        },
                                    )
                                },
                            )
                        },
                    )
                }
            else -> null
        }

    private fun responsesFor(descriptor: ApiRouteDescriptor): JsonObject {
        val responses = linkedMapOf<Int, JsonElement>()
        responses[descriptor.successStatus.value] = successResponse(descriptor)
        if (descriptor.requiresAuth) {
            responses[HttpStatusCode.Unauthorized.value] = errorRef("Unauthorized")
            responses[HttpStatusCode.TooManyRequests.value] = errorRef("TooManyRequests")
        }
        if (descriptor.request != null || descriptor.requestBinary) {
            responses[HttpStatusCode.PayloadTooLarge.value] = errorRef("PayloadTooLarge")
        }
        for ((code, description) in descriptor.errors) {
            responses[code.value] = STANDARD_ERRORS[code.value]?.let { errorRef(it) }
                ?: buildJsonObject {
                    put("description", JsonPrimitive(description))
                    put("content", errorContent())
                }
        }
        return JsonObject(responses.entries.sortedBy { it.key }.associate { it.key.toString() to it.value })
    }

    private fun successResponse(descriptor: ApiRouteDescriptor): JsonObject =
        buildJsonObject {
            put("description", JsonPrimitive(descriptor.successDescription))
            when (descriptor.responseKind) {
                ApiResponseKind.EVENT_STREAM ->
                    put(
                        "content",
                        buildJsonObject {
                            put(
                                "text/event-stream",
                                buildJsonObject {
                                    put("schema", buildJsonObject { put("type", JsonPrimitive("string")) })
                                },
                            )
                        },
                    )
                ApiResponseKind.BINARY ->
                    put(
                        "content",
                        buildJsonObject {
                            put(
                                descriptor.binaryMediaType,
                                buildJsonObject {
                                    put(
                                        "schema",
                                        buildJsonObject {
                                            put("type", JsonPrimitive("string"))
                                            put("format", JsonPrimitive("binary"))
                                        },
                                    )
                                },
                            )
                        },
                    )
                ApiResponseKind.JSON -> {
                    val schema =
                        descriptor.response?.let { schemas.schemaFor(it) }
                            ?: if (descriptor.successStatus == HttpStatusCode.NoContent) {
                                null
                            } else {
                                buildJsonObject { put("type", JsonPrimitive("object")) }
                            }
                    if (schema != null) {
                        put(
                            "content",
                            buildJsonObject {
                                put("application/json", buildJsonObject { put("schema", schema) })
                            },
                        )
                    }
                }
            }
        }

    private fun errorRef(name: String): JsonElement =
        buildJsonObject {
            put("\$ref", JsonPrimitive("#/components/responses/$name"))
        }

    private fun errorContent(): JsonObject =
        buildJsonObject {
            put(
                "application/json",
                buildJsonObject { put("schema", schemas.refSchema("ApiError")) },
            )
        }

    private fun standardErrorResponses(): JsonObject {
        schemas.schemaFor(ApiError.serializer())
        return JsonObject(
            STANDARD_ERRORS.entries.sortedBy { it.key }.associate { (code, name) ->
                name to
                    buildJsonObject {
                        put("description", JsonPrimitive(STANDARD_DESCRIPTIONS.getValue(code)))
                        put("content", errorContent())
                    }
            },
        )
    }

    private companion object {
        val METHOD_ORDER = listOf("GET", "POST", "PUT", "DELETE", "PATCH")
        val PATH_PARAM_REGEX = Regex("\\{([^}]+)\\}")
        val STANDARD_ERRORS =
            mapOf(
                400 to "BadRequest",
                401 to "Unauthorized",
                404 to "NotFound",
                409 to "Conflict",
                413 to "PayloadTooLarge",
                429 to "TooManyRequests",
                500 to "InternalServerError",
                503 to "ServiceUnavailable",
            )
        val STANDARD_DESCRIPTIONS =
            mapOf(
                400 to "Bad Request",
                401 to "Unauthorized",
                404 to "Not Found",
                409 to "Conflict",
                413 to "Payload Too Large",
                429 to "Too Many Requests",
                500 to "Internal Server Error",
                503 to "Service Unavailable",
            )
    }
}

/**
 * The `GET /api/openapi.json` route: the generated OpenAPI 3.1
 * document for exactly the routes registered in this
 * application, behind the same token guard and rate limit as
 * every other `/api/...` route.
 */
@Suppress("UnreachableCode") // detekt false positive after checkStudioToken in routing lambdas
fun Route.studioOpenApiRoutes(
    descriptors: List<ApiRouteDescriptor>,
    authToken: String?,
    json: Json,
) {
    val specJson = Json { encodeDefaults = true }.encodeToString(OpenApiGenerator(descriptors).generate())
    get("/api/openapi.json") {
        if (!call.checkStudioToken(authToken, json)) return@get
        call.respondText(specJson, ContentType.Application.Json)
    }
}

/**
 * The application version from the build-time `version.txt`
 * classpath resource (the same source the CLI `AppVersion`
 * reads), or `unknown` outside a Gradle-built artifact.
 */
internal fun studioVersion(): String =
    ApiRouteDescriptor::class.java
        .getResourceAsStream("/version.txt")
        ?.bufferedReader()
        ?.use { it.readText().trim() }
        ?.takeIf { it.isNotBlank() }
        ?: "unknown"
