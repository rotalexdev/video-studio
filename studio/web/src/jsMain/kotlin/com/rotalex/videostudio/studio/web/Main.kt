package com.rotalex.videostudio.studio.web

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.html.ButtonType
import kotlinx.html.InputType
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.dom.append
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.ul
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLInputElement
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit

private const val TOKEN_KEY = "studio.token"
private const val LANG_KEY = "studio.lang"
private const val TOKEN_HEADER = "X-Studio-Token"

private val FALLBACK_EN = mapOf(
    "title" to "Video Studio",
    "projects" to "Projects",
    "emptyProjects" to "No projects yet. Create your first project to get started.",
    "createProject" to "New project",
    "loading" to "Loading…",
    "tokenLabel" to "Access token",
    "tokenSave" to "Save token",
    "tokenRequired" to "Enter your studio token to load projects.",
    "unauthorized" to "Token rejected. Check the token and try again.",
    "loadFailed" to "Could not load projects.",
    "language" to "Language",
)

/**
 * §14.4 language detection: persisted override wins, then the first
 * `navigator.languages` entry (`es*` → Spanish, everything else
 * English), then `navigator.language`, falling back to English.
 */
private fun detectLanguage(): String {
    val saved = window.localStorage?.getItem(LANG_KEY)
    if (saved == "en" || saved == "es") return saved
    val languages: dynamic = js("window.navigator.languages")
    var primary: String? = null
    if (languages != null && languages.length > 0) {
        primary = languages[0] as? String
    }
    if (primary.isNullOrEmpty()) {
        primary = window.navigator.language
    }
    return if (primary?.lowercase()?.startsWith("es") == true) "es" else "en"
}

private suspend fun loadStrings(lang: String): Map<String, String> = try {
    val text = window.fetch("/assets/i18n/$lang.json").await().text().await()
    Json.parseToJsonElement(text).jsonObject.mapValues { (_, value) ->
        (value as? JsonPrimitive)?.contentOrNull ?: ""
    }
} catch (_: Throwable) {
    FALLBACK_EN
}

private fun renderShell(strings: Map<String, String>, scope: CoroutineScope) {
    val body = document.body ?: return
    document.title = strings["title"] ?: FALLBACK_EN.getValue("title")
    body.innerHTML = ""
    body.append {
        div {
            h1 {
                id = "app-title"
                +(strings["title"] ?: FALLBACK_EN.getValue("title"))
            }
            div {
                span { +(strings["language"] ?: "") }
                button {
                    type = ButtonType.button
                    id = "lang-en"
                    +"EN"
                }
                button {
                    type = ButtonType.button
                    id = "lang-es"
                    +"ES"
                }
            }
        }
        section {
            label {
                attributes["for"] = "token"
                +(strings["tokenLabel"] ?: "")
            }
            input {
                type = InputType.password
                id = "token"
            }
            button {
                type = ButtonType.button
                id = "token-save"
                +(strings["tokenSave"] ?: "")
            }
        }
        section {
            h2 { +(strings["projects"] ?: "") }
            p {
                id = "projects-status"
                +(strings["loading"] ?: "")
            }
            ul { id = "projects-list" }
        }
    }
    (document.getElementById("token") as? HTMLInputElement)?.value =
        window.localStorage?.getItem(TOKEN_KEY) ?: ""
    document.getElementById("lang-en")?.addEventListener("click") {
        scope.launch { applyLanguage("en", scope) }
    }
    document.getElementById("lang-es")?.addEventListener("click") {
        scope.launch { applyLanguage("es", scope) }
    }
    document.getElementById("token-save")?.addEventListener("click") {
        val input = document.getElementById("token") as? HTMLInputElement
        window.localStorage?.setItem(TOKEN_KEY, input?.value ?: "")
        scope.launch { refreshProjects(strings) }
    }
}

private suspend fun applyLanguage(lang: String, scope: CoroutineScope) {
    window.localStorage?.setItem(LANG_KEY, lang)
    val strings = loadStrings(lang)
    renderShell(strings, scope)
    // Re-wire the token input with the persisted value after re-render.
    (document.getElementById("token") as? HTMLInputElement)?.value =
        window.localStorage?.getItem(TOKEN_KEY) ?: ""
    refreshProjects(strings)
}

private suspend fun refreshProjects(strings: Map<String, String>) {
    val status = document.getElementById("projects-status")
    val list = document.getElementById("projects-list")
    val token = window.localStorage?.getItem(TOKEN_KEY)
    if (token.isNullOrEmpty()) {
        status?.textContent = strings["tokenRequired"]
        list?.innerHTML = ""
        return
    }
    status?.textContent = strings["loading"]
    try {
        val headers = Headers()
        headers.append(TOKEN_HEADER, token)
        val response = window.fetch("/api/projects", RequestInit(headers = headers)).await()
        if (response.status.toInt() == 401) {
            status?.textContent = strings["unauthorized"]
            list?.innerHTML = ""
            return
        }
        if (response.status.toInt() != 200) {
            status?.textContent = strings["loadFailed"]
            return
        }
        val projects = Json.parseToJsonElement(response.text().await()).jsonArray
        list?.innerHTML = ""
        if (projects.isEmpty()) {
            status?.textContent = strings["emptyProjects"]
        } else {
            status?.textContent = ""
            projects.forEach { item ->
                val name = ((item as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull ?: ""
                val li = document.createElement("li")
                li.textContent = name
                list?.appendChild(li)
            }
        }
    } catch (_: Throwable) {
        status?.textContent = strings["loadFailed"]
    }
}

fun main() {
    val scope = CoroutineScope(Dispatchers.Main)
    scope.launch {
        val lang = detectLanguage()
        val strings = loadStrings(lang)
        renderShell(strings, scope)
        refreshProjects(strings)
    }
}
