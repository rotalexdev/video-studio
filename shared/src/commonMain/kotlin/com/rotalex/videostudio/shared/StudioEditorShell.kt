@file:Suppress("TooManyFunctions")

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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.StudioProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val COMPACT_MAX_WIDTH_DP: Int = 600
private const val EXPANDED_MIN_WIDTH_DP: Int = 1100
private const val SIDE_NAV_WIDTH_DP: Int = 200
private const val PROJECTS_PANE_WIDTH_DP: Int = 320
private const val CONTENT_MAX_WIDTH_DP: Int = 720
private const val PREVIEW_MAX_WIDTH_DP: Int = 400
private const val PERCENT_FACTOR: Int = 100

private enum class EditorSection(val label: String) {
    Editor("Editor"),
    Cues("Cues"),
    Projects("Projects"),
    Style("Style"),
}

/** Optional knobs for [StudioEditorShell] beyond the API client. */
data class StudioEditorShellConfig(
    val initialState: StudioState = StudioState(),
    val loadOnStart: Boolean = true,
    val bundledAccounts: List<String> = listOf("estoico_diario"),
    val localThemeRoles: ((String) -> Map<String, String>)? = null,
)

private class EditorShellState(
    val apiClient: StudioApiClient,
    config: StudioEditorShellConfig,
    val scope: CoroutineScope,
) {
    var state by mutableStateOf(config.initialState)
    var projects by mutableStateOf<List<StudioProject>>(emptyList())
    var accounts by mutableStateOf<List<Account>>(emptyList())
    var bundled by mutableStateOf(config.bundledAccounts)
    var themeRoles by mutableStateOf<Map<String, String>>(emptyMap())
    var errorText by mutableStateOf<String?>(null)
    var draft by mutableStateOf("")

    val autosave = AutosaveController(
        save = { proj -> apiClient.saveProject(proj) },
        scope = scope,
        onError = { errorText = it.message },
    )

    val selectedCue get() = state.project?.cues?.firstOrNull { it.beatId == state.selectedBeatId }
    val themeAccount get() = themeAccountFor(state.themeAccount ?: state.project?.account, bundled)

    fun loadProject(project: StudioProject, scope: CoroutineScope) {
        scope.launch {
            runCatching { apiClient.getProject(project.id) }
                .onSuccess { loaded -> if (loaded != null) state = state.load(loaded) }
                .onFailure { errorText = it.message }
        }
    }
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
 * [StudioEditorShellConfig.localThemeRoles] to resolve them from
 * bundled token packs instead (shared cannot depend on the
 * JVM-only engine loader).
 */
@Composable
fun StudioEditorShell(
    apiClient: StudioApiClient,
    modifier: Modifier = Modifier,
    config: StudioEditorShellConfig = StudioEditorShellConfig(),
) {
    val scope = rememberCoroutineScope()
    val holder = remember(apiClient, config) { EditorShellState(apiClient, config, scope) }

    LaunchedEffect(holder.state) {
        holder.autosave.submit(holder.state)
    }
    LaunchedEffect(apiClient, config.loadOnStart) {
        runCatching { apiClient.listAccounts() }
            .onSuccess { holder.accounts = it }
        if (config.loadOnStart) {
            runCatching { apiClient.listProjects() }
                .onSuccess { holder.projects = it }
                .onFailure { holder.errorText = it.message }
        }
        if (config.localThemeRoles == null) {
            runCatching { apiClient.listThemeAccounts() }
                .onSuccess { if (it.isNotEmpty()) holder.bundled = it }
        }
    }
    val themeAccount = holder.themeAccount
    LaunchedEffect(apiClient, themeAccount) {
        holder.themeRoles = if (config.localThemeRoles != null) {
            config.localThemeRoles(themeAccount)
        } else {
            runCatching { apiClient.themeTokens(themeAccount) }
                .getOrNull()
                ?.let { paletteRolesFromTokens(it) }
                .orEmpty()
        }
    }
    LaunchedEffect(holder.state.selectedBeatId, holder.state.project) {
        holder.draft = holder.selectedCue?.onText.orEmpty()
    }

    var section by remember { mutableStateOf(EditorSection.Editor) }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        ShellLayout(holder, scope, section, maxWidth) { section = it }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShellLayout(
    holder: EditorShellState,
    scope: CoroutineScope,
    section: EditorSection,
    maxWidth: Dp,
    onSelect: (EditorSection) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        ShellTopBar(holder, scope)
        holder.errorText?.let { message ->
            Text(
                message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            maxWidth >= EXPANDED_MIN_WIDTH_DP.dp ->
                ExpandedLayout(holder, section, onSelect, Modifier.weight(1f))
            maxWidth >= COMPACT_MAX_WIDTH_DP.dp ->
                MediumLayout(holder, section, onSelect, Modifier.weight(1f))
            else -> CompactLayout(holder, section, Modifier.weight(1f))
        }
        if (maxWidth < COMPACT_MAX_WIDTH_DP.dp) {
            BottomNav(section, onSelect)
        }
    }
}

@Composable
private fun ShellTopBar(holder: EditorShellState, scope: CoroutineScope) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                text = holder.state.project?.name ?: "Video Studio",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("app-title"),
            )
            if (holder.state.dirty) {
                Text("unsaved", color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(12.dp))
            }
            OutlinedButton(
                onClick = { holder.state = holder.state.undo() },
                enabled = holder.state.undoStack.isNotEmpty(),
                modifier = Modifier.testTag("undo"),
            ) { Text("Undo") }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = { holder.state = holder.state.redo() },
                enabled = holder.state.redoStack.isNotEmpty(),
                modifier = Modifier.testTag("redo"),
            ) { Text("Redo") }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = {
                    if (holder.state.project != null) {
                        scope.launch { holder.state = holder.autosave.flushNow(holder.state) }
                    }
                },
                enabled = holder.state.project != null && holder.state.dirty,
                modifier = Modifier.testTag("save"),
            ) { Text("Save") }
        }
    }
}

@Composable
private fun NavButton(
    target: EditorSection,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selected) {
        FilledTonalButton(onClick = onClick, modifier = modifier) { Text(target.label) }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(target.label) }
    }
}

@Composable
private fun BottomNav(current: EditorSection, onSelect: (EditorSection) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            EditorSection.entries.forEach { target ->
                NavButton(
                    target = target,
                    selected = current == target,
                    onClick = { onSelect(target) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SideNav(current: EditorSection, onSelect: (EditorSection) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(SIDE_NAV_WIDTH_DP.dp)
            .fillMaxHeight()
            .padding(12.dp),
    ) {
        Text(
            "Studio",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        EditorSection.entries.forEach { target ->
            NavButton(
                target = target,
                selected = current == target,
                onClick = { onSelect(target) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompactLayout(
    holder: EditorShellState,
    section: EditorSection,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        SectionContent(holder, section, showProjectStrip = true)
    }
}

@Composable
private fun MediumLayout(
    holder: EditorShellState,
    section: EditorSection,
    onSelect: (EditorSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        SideNav(section, onSelect)
        VerticalDivider()
        Box(modifier = Modifier.weight(1f)) {
            SectionContent(holder, section, showProjectStrip = true)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectsPane(holder: EditorShellState) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(PROJECTS_PANE_WIDTH_DP.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("Projects", style = MaterialTheme.typography.titleMedium)
        holder.projects.forEach { project ->
            OutlinedButton(
                onClick = { holder.loadProject(project, holder.scope) },
                modifier = Modifier.fillMaxWidth().testTag("project-${project.id}"),
            ) { Text(project.name) }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("Recipes", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            holder.accounts.forEach { account ->
                val recipe = account.recipe
                OutlinedButton(
                    onClick = { holder.state = holder.state.applyRecipe(recipe) },
                    enabled = holder.state.project != null,
                ) { Text(recipe.name) }
            }
        }
        Text(
            "Theme: " + (holder.state.themeAccount ?: "default"),
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(modifier = Modifier.height(16.dp))
        StyleSectionContent(holder, Modifier.fillMaxWidth(), scrollable = false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpandedLayout(
    holder: EditorShellState,
    section: EditorSection,
    onSelect: (EditorSection) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier) {
        ProjectsPane(holder)
        VerticalDivider()
        Column(modifier = Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                NavButton(
                    target = EditorSection.Editor,
                    selected = section != EditorSection.Cues,
                    onClick = { onSelect(EditorSection.Editor) },
                )
                NavButton(
                    target = EditorSection.Cues,
                    selected = section == EditorSection.Cues,
                    onClick = { onSelect(EditorSection.Cues) },
                )
            }
            HorizontalDivider()
            Box(modifier = Modifier.weight(1f)) {
                if (section == EditorSection.Cues) {
                    CuesSectionContent(holder)
                } else {
                    EditorSectionContent(holder, showProjectStrip = false)
                }
            }
        }
    }
}

@Composable
private fun SectionContent(
    holder: EditorShellState,
    section: EditorSection,
    showProjectStrip: Boolean,
) {
    when (section) {
        EditorSection.Editor -> EditorSectionContent(holder, showProjectStrip)
        EditorSection.Cues -> CuesSectionContent(holder)
        EditorSection.Projects -> ProjectsSectionContent(holder)
        EditorSection.Style -> StyleSectionContent(holder)
    }
}

@Composable
private fun EditorSectionContent(holder: EditorShellState, showProjectStrip: Boolean) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        if (showProjectStrip && holder.projects.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(holder.projects) { project ->
                    OutlinedButton(onClick = { holder.loadProject(project, holder.scope) }) {
                        Text(project.name)
                    }
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = PREVIEW_MAX_WIDTH_DP.dp)
                    .aspectRatio(STAGE_ASPECT_RATIO),
            ) {
                StudioPreview(
                    state = holder.state,
                    themeAccount = holder.themeAccount,
                    themeRoles = holder.themeRoles,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Playhead frame ${holder.state.playheadFrame}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag("playhead-label"),
            )
            OutlinedButton(onClick = { holder.state = holder.state.zoomOut() }) { Text("Zoom −") }
            Text("${(holder.state.zoom * PERCENT_FACTOR).toInt()}%")
            OutlinedButton(onClick = { holder.state = holder.state.zoomIn() }) { Text("Zoom +") }
        }
        StudioTimeline(
            state = holder.state,
            onStateChange = { holder.state = it },
            modifier = Modifier.fillMaxWidth().testTag("timeline"),
        )
    }
}

@Composable
private fun CuesSectionContent(holder: EditorShellState) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .widthIn(max = CONTENT_MAX_WIDTH_DP.dp),
    ) {
        Text("Cues", style = MaterialTheme.typography.titleMedium)
        holder.state.project?.cues.orEmpty().forEach { cue ->
            val selected = cue.beatId == holder.state.selectedBeatId
            val onSelect = {
                holder.state = holder.state.selectCue(cue.beatId).setPlayhead(cue.startFrame)
            }
            if (selected) {
                Button(
                    onClick = onSelect,
                    modifier = Modifier.fillMaxWidth().testTag("cue-${cue.beatId}"),
                ) { Text("${cue.beatId}: ${cue.onText}") }
            } else {
                OutlinedButton(
                    onClick = onSelect,
                    modifier = Modifier.fillMaxWidth().testTag("cue-${cue.beatId}"),
                ) { Text("${cue.beatId}: ${cue.onText}") }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        CueEditorContent(holder)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CueEditorContent(holder: EditorShellState) {
    CueTextEditor(holder)
    CueActionRows(holder)
}

@Composable
private fun CueTextEditor(holder: EditorShellState) {
    val selectedCue = holder.selectedCue
    OutlinedTextField(
        value = holder.draft,
        onValueChange = { holder.draft = it },
        label = { Text(holder.state.selectedBeatId ?: "no cue selected") },
        modifier = Modifier.fillMaxWidth().testTag("cue-text"),
    )
    Button(
        onClick = {
            holder.state.selectedBeatId?.let { beatId ->
                holder.state = holder.state.editCueText(beatId, holder.draft)
            }
        },
        enabled = selectedCue != null && holder.draft != selectedCue.onText,
        modifier = Modifier.testTag("apply-text"),
    ) { Text("Apply text") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CueActionRows(holder: EditorShellState) {
    val selectedCue = holder.selectedCue
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                holder.state.selectedBeatId?.let { beatId ->
                    holder.state = holder.state.stackCard(beatId, "host/follow-cta")
                }
            },
            enabled = selectedCue != null,
            modifier = Modifier.testTag("stack-card"),
        ) { Text("Stack card") }
        OutlinedButton(
            onClick = {
                holder.state.selectedBeatId?.let { beatId ->
                    holder.state = holder.state.unstackCard(beatId, "host/follow-cta")
                }
            },
            enabled = selectedCue != null && selectedCue.stack.isNotEmpty(),
            modifier = Modifier.testTag("unstack-card"),
        ) { Text("Clear stack") }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                holder.state.selectedBeatId?.let { beatId ->
                    holder.state = if (selectedCue?.onScreen == null) {
                        holder.state.showCue(beatId)
                    } else {
                        holder.state.hideCue(beatId)
                    }
                }
            },
            enabled = selectedCue != null,
            modifier = Modifier.testTag("toggle-cue"),
        ) { Text(if (selectedCue?.onScreen == null) "Show cue" else "Hide cue") }
        OutlinedButton(
            onClick = {
                holder.state.selectedBeatId?.let { beatId -> holder.state = holder.state.duplicateCue(beatId) }
            },
            enabled = selectedCue != null,
            modifier = Modifier.testTag("duplicate-cue"),
        ) { Text("Duplicate") }
        OutlinedButton(
            onClick = {
                holder.state.selectedBeatId?.let { beatId -> holder.state = holder.state.deleteCue(beatId) }
            },
            enabled = selectedCue != null,
            modifier = Modifier.testTag("delete-cue"),
        ) { Text("Delete") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectsSectionContent(holder: EditorShellState) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .widthIn(max = CONTENT_MAX_WIDTH_DP.dp),
    ) {
        Text("Projects", style = MaterialTheme.typography.titleMedium)
        if (holder.projects.isEmpty()) {
            Text(
                "No projects yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        holder.projects.forEach { project ->
            OutlinedButton(
                onClick = { holder.loadProject(project, holder.scope) },
                modifier = Modifier.fillMaxWidth().testTag("project-${project.id}"),
            ) { Text(project.name) }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("Recipes", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            holder.accounts.forEach { account ->
                val recipe = account.recipe
                OutlinedButton(
                    onClick = { holder.state = holder.state.applyRecipe(recipe) },
                    enabled = holder.state.project != null,
                ) { Text(recipe.name) }
            }
        }
        Text(
            "Theme: " + (holder.state.themeAccount ?: "default"),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleSectionContent(
    holder: EditorShellState,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
) {
    var columnModifier = modifier
    if (scrollable) {
        columnModifier = columnModifier.verticalScroll(rememberScrollState())
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = columnModifier
            .padding(16.dp)
            .widthIn(max = CONTENT_MAX_WIDTH_DP.dp),
    ) {
        StyleFields(holder)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StyleFields(holder: EditorShellState) {
    Text("Platform", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { holder.state = holder.state.setPlatform("off") },
            modifier = Modifier.testTag("platform-off"),
        ) { Text("Off") }
        OutlinedButton(
            onClick = { holder.state = holder.state.setPlatform("tiktok") },
            modifier = Modifier.testTag("platform-tiktok"),
        ) { Text("TikTok") }
        OutlinedButton(
            onClick = { holder.state = holder.state.setPlatform("reels") },
            modifier = Modifier.testTag("platform-reels"),
        ) { Text("Reels") }
        OutlinedButton(
            onClick = { holder.state = holder.state.setPlatform("shorts") },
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
            onClick = { holder.state = holder.state.toggleBand(!holder.state.bandEnabled) },
            modifier = Modifier.testTag("band-toggle"),
        ) { Text(if (holder.state.bandEnabled) "Band on" else "Band off") }
        Text("style=" + holder.state.bandStyle)
    }
    Text(
        "gain " + holder.state.bandGainDb + " dB · duck " + holder.state.bandDuckDb +
            " dB · sfx " + holder.state.bandSfxDb + " dB",
        style = MaterialTheme.typography.bodySmall,
    )
}
