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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.core.engine.render.ThemeTokensLoader
import com.rotalex.videostudio.render.CardRegistry
import com.rotalex.videostudio.render.Scene
import com.rotalex.videostudio.render.SceneCue as RenderSceneCue
import com.rotalex.videostudio.render.SceneRenderer
import com.rotalex.videostudio.shared.StudioApiClient
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.createStudioApiClient
import kotlinx.coroutines.launch

/**
 * Maps shared editor state to the cards `Scene` the native
 * renderer draws. Unknown accounts fall back to the first bundled
 * theme so the preview always has a palette; an empty state
 * yields the quiet-stage scene.
 */
fun sceneFromState(state: StudioState): Scene {
    val project = state.project
    val account = project?.account.orEmpty()
    val bundled = ThemeTokensLoader.bundledAccounts()
    val themeAccount = if (account in bundled) account else bundled.first()
    val roles = ThemeTokensLoader.paletteRoles(
        ThemeTokensLoader().loadBundled(themeAccount),
    )
    return Scene(
        slug = project?.id.orEmpty(),
        account = account,
        themeAccount = themeAccount,
        themeRoles = roles,
        cues = project?.cues.orEmpty().map { cue ->
            RenderSceneCue(
                beatId = cue.beatId,
                onScreen = cue.onScreen,
                onText = cue.onText,
                stack = cue.stack,
                startFrame = cue.startFrame,
                endFrame = cue.endFrame,
            )
        },
    )
}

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
    var errorText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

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
    val scene = sceneFromState(state)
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
                                    runCatching { client.saveProject(project) }
                                        .onSuccess { state = state.markSaved() }
                                        .onFailure { errorText = it.message }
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

                    Box(
                        modifier = Modifier
                            .size(270.dp, 480.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                            .background(Color.White),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = state.zoom,
                                    scaleY = state.zoom,
                                ),
                        ) {
                            SceneRenderer.render(
                                scene = scene,
                                frameIndex = state.playheadFrame,
                                registry = CardRegistry,
                            )
                        }
                    }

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
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            "Playhead frame ${state.playheadFrame}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Slider(
                            value = state.playheadFrame.toFloat(),
                            onValueChange = { state = state.setPlayhead(it.toInt()) },
                            valueRange = 0f..maxOf(maxFrame, 1).toFloat(),
                        )
                        Text(
                            "Preview renders natively from the shared Compose cards.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

internal fun defaultBaseUrl(): String =
    System.getenv("VIDEO_STUDIO_API_URL")?.takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8080"

internal fun defaultToken(): String? =
    System.getenv("VIDEO_STUDIO_TOKEN")?.takeIf { it.isNotBlank() }
