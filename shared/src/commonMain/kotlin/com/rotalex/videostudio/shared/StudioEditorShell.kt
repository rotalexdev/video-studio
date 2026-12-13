package com.rotalex.videostudio.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import kotlinx.coroutines.launch

private enum class EditorSection(val label: String) {
    Editor("Editor"),
    Cues("Cues"),
    Projects("Projects"),
    Style("Style"),
}

/**
 * The adaptive studio editor shell shared by every CMP client
 * (web, Android, desktop). One state/API wiring, laid out by
 * available width:
 *
 * - compact (< 600dp): single section with a bottom navigation bar;
 *   the Editor section leads with a horizontal project strip.
 * - medium (600–1099dp): side navigation (200dp) plus one section,
 *   content capped at a readable width.
 * - expanded (>= 1100dp): two panes — Projects + Style always
 *   visible on the left (320dp), Editor/Cues switchable on the
 *   right.
 *
 * Theme roles come from the API by default; desktop passes
 * [localThemeRoles] to resolve them from bundled token packs
 * instead (shared cannot depend on the JVM-only engine loader).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioEditorShell(
    apiClient: StudioApiClient,
    modifier: Modifier = Modifier,
    initialState: StudioState = StudioState(),
    loadOnStart: Boolean = true,
    bundledAccounts: List<String> = listOf("estoico_diario"),
    localThemeRoles: ((String) -> Map<String, String>)? = null,
) {
    var state by remember { mutableStateOf(initialState) }
    var projects by remember { mutableStateOf<List<StudioProject>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<Account>>(emptyList()) }
    var bundled by remember { mutableStateOf(bundledAccounts) }
    var themeRoles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var section by remember { mutableStateOf(EditorSection.Editor) }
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
    LaunchedEffect(apiClient, loadOnStart) {
        if (loadOnStart) {
            runCatching { apiClient.listProjects() }
                .onSuccess { projects = it }
                .onFailure { errorText = it.message }
        }
        if (localThemeRoles == null) {
            runCatching { apiClient.listThemeAccounts() }
                .onSuccess { if (it.isNotEmpty()) bundled = it }
        }
    }

    val themeAccount = themeAccountFor(state.themeAccount ?: state.project?.account, bundled)
    LaunchedEffect(apiClient, themeAccount, localThemeRoles) {
        themeRoles = if (localThemeRoles != null) {
            localThemeRoles(themeAccount)
        } else {
            runCatching { apiClient.themeTokens(themeAccount) }
                .getOrNull()
                ?.let { paletteRolesFromTokens(it) }
                .orEmpty()
        }
    }

    val selectedCue = state.project?.cues?.firstOrNull { it.beatId == state.selectedBeatId }
    var draft by remember(state.selectedBeatId, state.project) {
        mutableStateOf(selectedCue?.onText.orEmpty())
    }

    fun loadProject(project: StudioProject) {
        scope.launch {
            runCatching { apiClient.getProject(project.id) }
                .onSuccess { loaded -> if (loaded != null) state = state.load(loaded) }
                .onFailure { errorText = it.message }
        }
    }

    @Composable
    fun TopBar() {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = state.project?.name ?: "Video Studio",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).testTag("app-title"),
                )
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
                        if (state.project != null) {
                            scope.launch { state = autosave.flushNow(state) }
                        }
                    },
                    enabled = state.project != null && state.dirty,
                    modifier = Modifier.testTag("save"),
                ) { Text("Save") }
            }
        }
    }

    @Composable
    fun NavButton(target: EditorSection, modifier: Modifier = Modifier) {
        val selected = section == target
        if (selected) {
            FilledTonalButton(
                onClick = { section = target },
                modifier = modifier,
            ) { Text(target.label) }
        } else {
            OutlinedButton(
                onClick = { section = target },
                modifier = modifier,
            ) { Text(target.label) }
        }
    }

    @Composable
    fun BottomNav() {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                EditorSection.entries.forEach { target ->
                    NavButton(target, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    fun SideNav() {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .width(200.dp)
                .fillMaxHeight()
                .padding(12.dp),
        ) {
            Text(
                "Studio",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            EditorSection.entries.forEach { target ->
                NavButton(target, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    @Composable
    fun ProjectStrip() {
        if (projects.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(projects) { project ->
                    OutlinedButton(onClick = { loadProject(project) }) {
                        Text(project.name)
                    }
                }
            }
        }
    }

    @Composable
    fun EditorSectionContent(showProjectStrip: Boolean) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            if (showProjectStrip) {
                ProjectStrip()
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                StudioPreview(
                    state = state,
                    themeAccount = themeAccount,
                    themeRoles = themeRoles,
                    modifier = Modifier.widthIn(max = 400.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Playhead frame ${state.playheadFrame}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("playhead-label"),
                )
                OutlinedButton(onClick = { state = state.zoomOut() }) { Text("Zoom −") }
                Text("${(state.zoom * 100).toInt()}%")
                OutlinedButton(onClick = { state = state.zoomIn() }) { Text("Zoom +") }
            }
            StudioTimeline(
                state = state,
                onStateChange = { state = it },
                modifier = Modifier.fillMaxWidth().testTag("timeline"),
            )
        }
    }

    @Composable
    fun CuesSectionContent() {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 720.dp),
        ) {
            Text("Cues", style = MaterialTheme.typography.titleMedium)
            state.project?.cues.orEmpty().forEach { cue ->
                val selected = cue.beatId == state.selectedBeatId
                if (selected) {
                    Button(
                        onClick = {
                            state = state.selectCue(cue.beatId).setPlayhead(cue.startFrame)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("cue-${cue.beatId}"),
                    ) { Text("${cue.beatId}: ${cue.onText}") }
                } else {
                    OutlinedButton(
                        onClick = {
                            state = state.selectCue(cue.beatId).setPlayhead(cue.startFrame)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("cue-${cue.beatId}"),
                    ) { Text("${cue.beatId}: ${cue.onText}") }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text(state.selectedBeatId ?: "no cue selected") },
                modifier = Modifier.fillMaxWidth().testTag("cue-text"),
            )
            Button(
                onClick = {
                    state.selectedBeatId?.let { beatId ->
                        state = state.editCueText(beatId, draft)
                    }
                },
                enabled = selectedCue != null && draft != selectedCue.onText,
                modifier = Modifier.testTag("apply-text"),
            ) { Text("Apply text") }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        state.selectedBeatId?.let { beatId ->
                            state = if (selectedCue?.onScreen == null) {
                                state.showCue(beatId)
                            } else {
                                state.hideCue(beatId)
                            }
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

    @Composable
    fun ProjectsSectionContent() {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 720.dp),
        ) {
            Text("Projects", style = MaterialTheme.typography.titleMedium)
            if (projects.isEmpty()) {
                Text(
                    "No projects yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            projects.forEach { project ->
                OutlinedButton(
                    onClick = { loadProject(project) },
                    modifier = Modifier.fillMaxWidth().testTag("project-${project.id}"),
                ) { Text(project.name) }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text("Recipes", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                accounts.forEach { account ->
                    val recipe = account.recipe
                    OutlinedButton(
                        onClick = { state = state.applyRecipe(recipe) },
                        enabled = state.project != null,
                    ) { Text(recipe.name) }
                }
            }
            Text(
                "Theme: " + (state.themeAccount ?: "default"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    @Composable
    fun StyleSectionContent() {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .widthIn(max = 720.dp),
        ) {
            Text("Platform", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { state = state.setPlatform("off") },
                    modifier = Modifier.testTag("platform-off"),
                ) { Text("Off") }
                OutlinedButton(
                    onClick = { state = state.setPlatform("tiktok") },
                    modifier = Modifier.testTag("platform-tiktok"),
                ) { Text("TikTok") }
                OutlinedButton(
                    onClick = { state = state.setPlatform("reels") },
                    modifier = Modifier.testTag("platform-reels"),
                ) { Text("Reels") }
                OutlinedButton(
                    onClick = { state = state.setPlatform("shorts") },
                    modifier = Modifier.testTag("platform-shorts"),
                ) { Text("Shorts") }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("Soundtrack", style = MaterialTheme.typography.titleMedium)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { state = state.toggleBand(!state.bandEnabled) },
                    modifier = Modifier.testTag("band-toggle"),
                ) { Text(if (state.bandEnabled) "Band on" else "Band off") }
                Text("style=" + state.bandStyle)
            }
            Text(
                "gain " + state.bandGainDb + " dB · duck " + state.bandDuckDb +
                    " dB · sfx " + state.bandSfxDb + " dB",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    @Composable
    fun SectionContent(showProjectStrip: Boolean) {
        when (section) {
            EditorSection.Editor -> EditorSectionContent(showProjectStrip)
            EditorSection.Cues -> CuesSectionContent()
            EditorSection.Projects -> ProjectsSectionContent()
            EditorSection.Style -> StyleSectionContent()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val expanded = maxWidth >= 1100.dp
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar()
            errorText?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            when {
                expanded -> {
                    Row(modifier = Modifier.weight(1f)) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .width(320.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(16.dp),
                        ) {
                            Text("Projects", style = MaterialTheme.typography.titleMedium)
                            projects.forEach { project ->
                                OutlinedButton(
                                    onClick = { loadProject(project) },
                                    modifier = Modifier.fillMaxWidth().testTag("project-${project.id}"),
                                ) { Text(project.name) }
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Recipes", style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                accounts.forEach { account ->
                                    val recipe = account.recipe
                                    OutlinedButton(
                                        onClick = { state = state.applyRecipe(recipe) },
                                        enabled = state.project != null,
                                    ) { Text(recipe.name) }
                                }
                            }
                            Text(
                                "Theme: " + (state.themeAccount ?: "default"),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("Platform", style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { state = state.setPlatform("off") },
                                    modifier = Modifier.testTag("platform-off"),
                                ) { Text("Off") }
                                OutlinedButton(
                                    onClick = { state = state.setPlatform("tiktok") },
                                    modifier = Modifier.testTag("platform-tiktok"),
                                ) { Text("TikTok") }
                                OutlinedButton(
                                    onClick = { state = state.setPlatform("reels") },
                                    modifier = Modifier.testTag("platform-reels"),
                                ) { Text("Reels") }
                                OutlinedButton(
                                    onClick = { state = state.setPlatform("shorts") },
                                    modifier = Modifier.testTag("platform-shorts"),
                                ) { Text("Shorts") }
                            }
                        }
                        VerticalDivider()
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp),
                            ) {
                                if (section == EditorSection.Editor) {
                                    FilledTonalButton(onClick = { section = EditorSection.Editor }) { Text("Editor") }
                                } else {
                                    OutlinedButton(onClick = { section = EditorSection.Editor }) { Text("Editor") }
                                }
                                if (section == EditorSection.Cues) {
                                    FilledTonalButton(onClick = { section = EditorSection.Cues }) { Text("Cues") }
                                } else {
                                    OutlinedButton(onClick = { section = EditorSection.Cues }) { Text("Cues") }
                                }
                            }
                            HorizontalDivider()
                            Box(modifier = Modifier.weight(1f)) {
                                if (section == EditorSection.Cues) {
                                    CuesSectionContent()
                                } else {
                                    EditorSectionContent(showProjectStrip = false)
                                }
                            }
                        }
                    }
                }
                wide -> {
                    Row(modifier = Modifier.weight(1f)) {
                        SideNav()
                        VerticalDivider()
                        Box(modifier = Modifier.weight(1f)) {
                            SectionContent(showProjectStrip = true)
                        }
                    }
                }
                else -> {
                    Box(modifier = Modifier.weight(1f)) {
                        SectionContent(showProjectStrip = true)
                    }
                }
            }
            if (!wide) {
                BottomNav()
            }
        }
    }
}
