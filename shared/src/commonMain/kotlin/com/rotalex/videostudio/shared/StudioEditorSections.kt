package com.rotalex.videostudio.shared
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProjectsPane(holder: EditorShellState) {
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


@Composable
internal fun EditorSectionContent(holder: EditorShellState, showProjectStrip: Boolean) {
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
internal fun CuesSectionContent(holder: EditorShellState) {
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
internal fun CueEditorContent(holder: EditorShellState) {
    CueTextEditor(holder)
    CueActionRows(holder)
}


@Composable
internal fun CueTextEditor(holder: EditorShellState) {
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
internal fun CueActionRows(holder: EditorShellState) {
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
internal fun ProjectsSectionContent(holder: EditorShellState) {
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
internal fun StyleSectionContent(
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
internal fun StyleFields(holder: EditorShellState) {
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


@Composable
internal fun ProjectStrip(holder: EditorShellState) {
    if (holder.projects.isNotEmpty()) {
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
}

@Composable
internal fun SelectedCueCard(holder: EditorShellState) {
    val cue = holder.selectedCue
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp),
    ) {
        Text(
            "Selected cue" + (cue?.beatId?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelSmall,
        )
        if (cue != null) {
            Text(
                cue.onText,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
            )
        } else {
            Text(
                "No cue selected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        CueEditorContent(holder)
    }
}
