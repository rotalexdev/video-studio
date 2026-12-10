package com.rotalex.videostudio.webapp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import com.rotalex.videostudio.shared.AutosaveController
import com.rotalex.videostudio.shared.StudioApiClient
import com.rotalex.videostudio.shared.recipeForAccount
import com.rotalex.videostudio.shared.StudioPreview
import com.rotalex.videostudio.shared.StudioTimeline
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.paletteRolesFromTokens
import com.rotalex.videostudio.shared.themeAccountFor
import kotlinx.coroutines.launch

private val FALLBACK_BUNDLED = listOf("estoico_diario")

/**
 * Browser studio shell on the shared state/API client: project
 * loading, cue selection and editing with undo/redo, playhead
 * and zoom, save against the backend, and the native Compose
 * preview. The client is injected by the platform entry point
 * (same-origin by default).
 */
@Composable
fun WebStudioApp(apiClient: StudioApiClient) {
    var state by remember { mutableStateOf(StudioState()) }
    var projects by remember { mutableStateOf<List<StudioProject>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<Account>>(emptyList()) }
    var bundled by remember { mutableStateOf(FALLBACK_BUNDLED) }
    var themeRoles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val autosave = remember(apiClient) {
        AutosaveController(
            save = { proj -> apiClient.saveProject(proj) },
            scope = scope,
            onError = { errorText = it.message },
        )
    }
    LaunchedEffect(state) {
        autosave.submit(state)
    }
    LaunchedEffect(apiClient) {
        runCatching { apiClient.listAccounts() }
            .onSuccess { accounts = it }
    }

    LaunchedEffect(apiClient) {
        runCatching { apiClient.listProjects() }
            .onSuccess { projects = it }
            .onFailure { errorText = it.message }
        runCatching { apiClient.listThemeAccounts() }
            .onSuccess { if (it.isNotEmpty()) bundled = it }
    }

    val themeAccount = themeAccountFor(state.themeAccount ?: state.project?.account, bundled)
    LaunchedEffect(apiClient, themeAccount) {
        themeRoles = runCatching { apiClient.themeTokens(themeAccount) }
            .getOrNull()
            ?.let { paletteRolesFromTokens(it) }
            .orEmpty()
    }

    val selectedCue = state.project?.cues?.firstOrNull { it.beatId == state.selectedBeatId }
    var draft by remember(state.selectedBeatId, state.project) {
        mutableStateOf(selectedCue?.onText.orEmpty())
    }
    val maxFrame = state.project?.cues?.maxOfOrNull { it.endFrame } ?: 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = state.project?.name ?: "Video Studio",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("app-title"),
            )
            Spacer(modifier = Modifier.width(12.dp))
            if (state.dirty) {
                Text("unsaved", color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(12.dp))
            }
            OutlinedButton(
                onClick = { state = state.undo() },
                enabled = state.undoStack.isNotEmpty(),
                modifier = Modifier.testTag("undo"),
            ) { Text("Undo") }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = { state = state.redo() },
                enabled = state.redoStack.isNotEmpty(),
                modifier = Modifier.testTag("redo"),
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
                modifier = Modifier.testTag("save"),
            ) { Text("Save") }
        }
        errorText?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Projects", style = MaterialTheme.typography.titleMedium)
        projects.forEach { project ->
            OutlinedButton(
                onClick = {
                    scope.launch {
                        runCatching { apiClient.getProject(project.id) }
                            .onSuccess { loaded -> if (loaded != null) state = state.load(loaded) }
                            .onFailure { errorText = it.message }
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("project-${project.id}"),
            ) { Text(project.name) }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Playhead frame ${state.playheadFrame}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("playhead-label"),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { state = state.zoomOut() }) { Text("Zoom −") }
                    Text(" ${(state.zoom * 100).toInt()}% ")
                    OutlinedButton(onClick = { state = state.zoomIn() }) { Text("Zoom +") }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text("Cues", style = MaterialTheme.typography.titleMedium)
                state.project?.cues.orEmpty().forEach { cue ->
                    OutlinedButton(
                        onClick = {
                            state = state.selectCue(cue.beatId).setPlayhead(cue.startFrame)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("cue-${cue.beatId}"),
                    ) { Text("${cue.beatId}: ${cue.onText}") }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(state.selectedBeatId ?: "no cue selected") },
                    modifier = Modifier.fillMaxWidth().testTag("cue-text"),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        state.selectedBeatId?.let { beatId ->
                            state = state.editCueText(beatId, draft)
                        }
                    },
                    enabled = selectedCue != null && draft != selectedCue.onText,
                    modifier = Modifier.testTag("apply-text"),
                ) { Text("Apply text") }
                Spacer(modifier = Modifier.height(8.dp))
                Row {
                    OutlinedButton(
                        onClick = {
                            state.selectedBeatId?.let { beatId -> state = state.stackCard(beatId, "host/follow-cta") }
                        },
                        enabled = selectedCue != null,
                modifier = Modifier.testTag("stack-card"),
                    ) { Text("Stack card") }
                    OutlinedButton(
                        onClick = {
                            state.selectedBeatId?.let { beatId -> state = state.unstackCard(beatId, "host/follow-cta") }
                        },
                        enabled = selectedCue != null && selectedCue.stack.isNotEmpty(),
                modifier = Modifier.testTag("unstack-card"),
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
                modifier = Modifier.testTag("toggle-cue"),
                    ) { Text(if (selectedCue?.onScreen == null) "Show cue" else "Hide cue") }
                    OutlinedButton(
                        onClick = {
                            state.selectedBeatId?.let { beatId -> state = state.duplicateCue(beatId) }
                        },
                        enabled = selectedCue != null,
                modifier = Modifier.testTag("duplicate-cue"),
                    ) { Text("Duplicate") }
                    OutlinedButton(
                        onClick = {
                            state.selectedBeatId?.let { beatId -> state = state.deleteCue(beatId) }
                        },
                        enabled = selectedCue != null,
                modifier = Modifier.testTag("delete-cue"),
                    ) { Text("Delete") }
                }
            }
        }
        Text("Platform", style = MaterialTheme.typography.titleMedium)
        Row {
            OutlinedButton(onClick = { state = state.setPlatform("off") },
                modifier = Modifier.testTag("platform-off")) { Text("Off") }
            OutlinedButton(onClick = { state = state.setPlatform("tiktok") },
                modifier = Modifier.testTag("platform-tiktok")) { Text("TikTok") }
            OutlinedButton(onClick = { state = state.setPlatform("reels") },
                modifier = Modifier.testTag("platform-reels")) { Text("Reels") }
            OutlinedButton(onClick = { state = state.setPlatform("shorts") },
                modifier = Modifier.testTag("platform-shorts")) { Text("Shorts") }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("Soundtrack", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { state = state.toggleBand(!state.bandEnabled) },
            modifier = Modifier.testTag("band-toggle"),
            ) { Text(if (state.bandEnabled) "Band on" else "Band off") }
            Text(" style=" + state.bandStyle)
        }
        Text(
            "gain " + state.bandGainDb + " dB · duck " + state.bandDuckDb + " dB · sfx " + state.bandSfxDb + " dB",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(modifier = Modifier.height(16.dp))
        StudioTimeline(
            state = state,
            onStateChange = { state = it },
            modifier = Modifier.testTag("timeline"),
        )
    }
}
