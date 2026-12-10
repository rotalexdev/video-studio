package com.rotalex.videostudio.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.shared.StudioPreview
import com.rotalex.videostudio.shared.StudioTimeline
import com.rotalex.videostudio.shared.themeAccountFor
import com.rotalex.videostudio.shared.AutosaveController
import com.rotalex.videostudio.shared.StudioApiClient
import com.rotalex.videostudio.shared.recipeForAccount
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.createStudioApiClient
import kotlinx.coroutines.launch

/**
 * The desktop studio shell: project/cue panels, cue editor with
 * shared undo/redo, playhead/zoom controls, and a native preview
 * rendered by the same Compose cards that produce MP4 frames.
 */
@Composable
fun DesktopStudioApp(
    initialState: StudioState = StudioState(),
    loadOnStart: Boolean = true,
    apiClient: StudioApiClient? = null,
    baseUrl: String = defaultBaseUrl(),
    token: String? = defaultToken(),
) {
    var state by remember { mutableStateOf(initialState) }
    val client = remember(apiClient, baseUrl, token) {
        apiClient ?: createStudioApiClient(baseUrl = baseUrl, tokenProvider = { token })
    }
    var projects by remember { mutableStateOf<List<StudioProject>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<Account>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val autosave = remember(client) {
        AutosaveController(
            save = { proj -> client.saveProject(proj) },
            scope = scope,
            onError = { errorText = it.message },
        )
    }
    LaunchedEffect(state) {
        autosave.submit(state)
    }
    LaunchedEffect(client) {
        runCatching { client.listAccounts() }
            .onSuccess { accounts = it }
    }

    LaunchedEffect(client, loadOnStart) {
        if (loadOnStart) {
            runCatching { client.listProjects() }
                .onSuccess { projects = it }
                .onFailure { errorText = it.message }
        }
    }

    val selectedCue = state.project?.cues?.firstOrNull { it.beatId == state.selectedBeatId }
    var draft by remember(state.selectedBeatId, state.project) {
        mutableStateOf(selectedCue?.onText.orEmpty())
    }
    val themeAccount = themeAccountFor(state.themeAccount ?: state.project?.account, ThemeTokensLoader.bundledAccounts())
    val themeRoles = remember(themeAccount) {
        ThemeTokensLoader.paletteRoles(ThemeTokensLoader().loadBundled(themeAccount))
    }
    val maxFrame = state.project?.cues?.maxOfOrNull { it.endFrame } ?: 0

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        text = state.project?.name ?: "Video Studio",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    if (state.dirty) {
                        Text("unsaved", color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    OutlinedButton(
                        onClick = { state = state.undo() },
                        enabled = state.undoStack.isNotEmpty(),
                    ) { Text("Undo") }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { state = state.redo() },
                        enabled = state.redoStack.isNotEmpty(),
                    ) { Text("Redo") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val project = state.project
                            if (project != null) {
                                scope.launch {
                                    state = autosave.flushNow(state)
                                }
                            }
                        },
                        enabled = state.project != null && state.dirty,
                    ) { Text("Save") }
                    Spacer(modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { state = state.zoomOut() }) { Text("Zoom −") }
                    Text(
                        text = " ${(state.zoom * 100).toInt()}% ",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedButton(onClick = { state = state.zoomIn() }) { Text("Zoom +") }
                }

                errorText?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(message, color = MaterialTheme.colorScheme.error)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Column(modifier = Modifier.width(220.dp).fillMaxHeight()) {
                        Text("Projects", style = MaterialTheme.typography.titleMedium)
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(projects) { project ->
                                Text(
                                    text = project.name,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                runCatching { client.getProject(project.id) }
                                                    .onSuccess { loaded ->
                                                        if (loaded != null) state = state.load(loaded)
                                                    }
                                                    .onFailure { errorText = it.message }
                                            }
                                        }
                                        .padding(vertical = 6.dp),
                                )
                            }
                        }
                        Text("Cues", style = MaterialTheme.typography.titleMedium)
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(state.project?.cues.orEmpty()) { cue ->
                                val selected = cue.beatId == state.selectedBeatId
                                Text(
                                    text = "${cue.beatId}: ${cue.onText}",
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            state = state
                                                .selectCue(cue.beatId)
                                                .setPlayhead(cue.startFrame)
                                        }
                                        .padding(vertical = 6.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                        Text("Recipes", style = MaterialTheme.typography.titleMedium)
                        accounts.forEach { account ->
                            val recipe = account.recipe
                            OutlinedButton(
                                onClick = { state = state.applyRecipe(recipe) },
                                enabled = state.project != null
                            ) { Text(recipe.name) }
                        }
                        Text("Theme: " + (state.themeAccount ?: "default"), style = MaterialTheme.typography.bodySmall)
                    StudioPreview(
                        state = state,
                        themeAccount = themeAccount,
                        themeRoles = themeRoles,
                    )

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.width(300.dp).fillMaxHeight()) {
                        Text("Cue text", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            label = { Text(state.selectedBeatId ?: "no cue selected") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                state.selectedBeatId?.let { beatId ->
                                    state = state.editCueText(beatId, draft)
                                }
                            },
                            enabled = selectedCue != null && draft != selectedCue.onText,
                        ) { Text("Apply text") }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row {
                            OutlinedButton(
                                onClick = {
                                    state.selectedBeatId?.let { beatId -> state = state.stackCard(beatId, "host/follow-cta") }
                                },
                                enabled = selectedCue != null,
                            ) { Text("Stack card") }
                            OutlinedButton(
                                onClick = {
                                    state.selectedBeatId?.let { beatId -> state = state.unstackCard(beatId, "host/follow-cta") }
                                },
                                enabled = selectedCue != null && selectedCue.stack.isNotEmpty(),
                            ) { Text("Clear stack") }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row {
                            OutlinedButton(
                                onClick = {
                                    state.selectedBeatId?.let { beatId ->
                                        state = if (selectedCue?.onScreen == null) state.showCue(beatId) else state.hideCue(beatId)
                                    }
                                },
                                enabled = selectedCue != null,
                            ) { Text(if (selectedCue?.onScreen == null) "Show cue" else "Hide cue") }
                            OutlinedButton(
                                onClick = {
                                    state.selectedBeatId?.let { beatId -> state = state.duplicateCue(beatId) }
                                },
                                enabled = selectedCue != null,
                            ) { Text("Duplicate") }
                            OutlinedButton(
                                onClick = {
                                    state.selectedBeatId?.let { beatId -> state = state.deleteCue(beatId) }
                                },
                                enabled = selectedCue != null,
                            ) { Text("Delete") }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Playhead frame ${state.playheadFrame}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "Preview renders natively from the shared Compose cards.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text("Platform", style = MaterialTheme.typography.titleMedium)
                Row {
                    OutlinedButton(onClick = { state = state.setPlatform("off") }) { Text("Off") }
                    OutlinedButton(onClick = { state = state.setPlatform("tiktok") }) { Text("TikTok") }
                    OutlinedButton(onClick = { state = state.setPlatform("reels") }) { Text("Reels") }
                    OutlinedButton(onClick = { state = state.setPlatform("shorts") }) { Text("Shorts") }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Soundtrack", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { state = state.toggleBand(!state.bandEnabled) },
                    ) { Text(if (state.bandEnabled) "Band on" else "Band off") }
                    Text(" style=" + state.bandStyle)
                }
                Text(
                    "gain " + state.bandGainDb + " dB · duck " + state.bandDuckDb + " dB · sfx " + state.bandSfxDb + " dB",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                StudioTimeline(state = state, onStateChange = { state = it })
            }
        }
    }
}

internal fun defaultBaseUrl(): String =
    System.getenv("VIDEO_STUDIO_API_URL")?.takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8080"

internal fun defaultToken(): String? =
    System.getenv("VIDEO_STUDIO_TOKEN")?.takeIf { it.isNotBlank() }
