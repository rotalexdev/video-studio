@file:Suppress("TooManyFunctions")

package com.rotalex.videostudio.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
internal const val PROJECTS_PANE_WIDTH_DP: Int = 320
internal const val CONTENT_MAX_WIDTH_DP: Int = 720
internal const val PREVIEW_MAX_WIDTH_DP: Int = 400
internal const val PERCENT_FACTOR: Int = 100

internal enum class EditorSection(val label: String) {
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

internal class EditorShellState(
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
        FilledTonalButton(onClick = onClick, modifier = modifier) {
            Text(target.label, maxLines = 1)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = modifier) {
            Text(target.label, maxLines = 1)
        }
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

