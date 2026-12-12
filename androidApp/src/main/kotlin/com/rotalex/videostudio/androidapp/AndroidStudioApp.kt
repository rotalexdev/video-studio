package com.rotalex.videostudio.androidapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.rotalex.videostudio.shared.StudioState
import com.rotalex.videostudio.shared.StudioPreview
import com.rotalex.videostudio.shared.StudioTimeline
import com.rotalex.videostudio.shared.createStudioApiClient
import com.rotalex.videostudio.shared.paletteRolesFromTokens
import com.rotalex.videostudio.shared.themeAccountFor
import kotlinx.coroutines.launch

private val FALLBACK_BUNDLED = listOf("estoico_diario")

/**
 * Android studio shell on the shared state/client: load a
 * project, scrub the playhead over the native preview, edit the
 * selected cue text, undo/redo, and save back to the backend.
 * Theme palettes come from the API token packs.
 *
 * [baseUrl] and [token] are resolved by MainActivity from stored
 * configuration (see StudioEndpointResolver); there is deliberately
 * no default endpoint here so release builds can never silently
 * fall back to a development address.
 */
@Composable
fun AndroidStudioApp(
    baseUrl: String,
    token: String?,
) {
    var state by remember { mutableStateOf(StudioState()) }
    val client = remember(baseUrl, token) {
        createStudioApiClient(baseUrl = baseUrl, tokenProvider = { token })
    }
    var projects by remember { mutableStateOf<List<StudioProject>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<Account>>(emptyList()) }
    var bundled by remember { mutableStateOf(FALLBACK_BUNDLED) }
    var themeRoles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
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

    LaunchedEffect(client) {
        runCatching { client.listProjects() }
            .onSuccess { projects = it }
            .onFailure { errorText = it.message }
        runCatching { client.listThemeAccounts() }
            .onSuccess { if (it.isNotEmpty()) bundled = it }
    }

    val themeAccount = themeAccountFor(state.themeAccount ?: state.project?.account, bundled)
    LaunchedEffect(client, themeAccount) {
        themeRoles = runCatching { client.themeTokens(themeAccount) }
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
        Text(
            text = state.project?.name ?: "Video Studio",
            style = MaterialTheme.typography.headlineSmall,
        )
        if (state.dirty) {
            Text("unsaved changes", color = MaterialTheme.colorScheme.error)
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
                        runCatching { client.getProject(project.id) }
                            .onSuccess { loaded -> if (loaded != null) state = state.load(loaded) }
                            .onFailure { errorText = it.message }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(project.name) }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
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
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Playhead frame ${state.playheadFrame}", style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(16.dp))
        Text("Platform", style = MaterialTheme.typography.titleMedium)
        Row {
            OutlinedButton(onClick = { state = state.setPlatform("off") }) { Text("Off") }
            OutlinedButton(onClick = { state = state.setPlatform("tiktok") }) { Text("TikTok") }
            OutlinedButton(onClick = { state = state.setPlatform("reels") }) { Text("Reels") }
            OutlinedButton(onClick = { state = state.setPlatform("shorts") }) { Text("Shorts") }
        }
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
        StudioTimeline(state = state, onStateChange = { state = it })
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
                modifier = Modifier.fillMaxWidth(),
            ) { Text("${cue.beatId}: ${cue.onText}") }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(state.selectedBeatId ?: "no cue selected") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row {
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
            Spacer(modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = { state = state.undo() },
                enabled = state.undoStack.isNotEmpty(),
            ) { Text("Undo") }
            OutlinedButton(
                onClick = { state = state.redo() },
                enabled = state.redoStack.isNotEmpty(),
            ) { Text("Redo") }
        }
        Spacer(modifier = Modifier.height(8.dp))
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
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save project") }
    }
}
