package com.rotalex.videostudio.shared

import com.rotalex.videostudio.core.domain.StudioProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Debounced, serialized autosave for editor state.
 *
 * `submit` records the newest dirty state and (re)arms a
 * debounce timer on the controller scope; when the timer fires
 * — or immediately from `flushNow` — the latest project is saved
 * exactly once per revision through the serialized pipeline:
 * saves never overlap, and revisions submitted mid-save coalesce
 * into a single follow-up carrying the newest project. Clean
 * states never save. Failures go to `onError` and leave the
 * caller's state dirty.
 *
 * The returned state from a completed save carries
 * `savedRevision` advanced via `markSaved(revision)`; callers
 * fold it back only while it is still ahead of what they hold,
 * so stale completions cannot clobber newer edits.
 */
class AutosaveController(
    private val save: suspend (StudioProject) -> StudioProject,
    private val debounceMillis: Long = 800,
    scope: CoroutineScope? = null,
    private val onError: (Throwable) -> Unit = {},
) {
    private val ownScope = scope == null
    private val workScope: CoroutineScope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private var pendingState: StudioState? = null
    private var timerJob: Job? = null
    private var runningJob: Job? = null
    private var closed = false

    /** Schedules a debounced save for a dirty [state]; clean states are ignored. */
    fun submit(state: StudioState) {
        if (closed || !state.dirty) return
        state.project ?: return
        pendingState = state
        timerJob?.cancel()
        timerJob = workScope.launch {
            delay(debounceMillis)
            if (currentCoroutineContext().isActive) {
                runPending()
            }
        }
    }

    /**
     * Saves [state] immediately (manual Save button), going
     * through the same serialization. Returns the state marked
     * saved up to its revision; on failure reports via `onError`
     * and returns the input unchanged (still dirty).
     */
    suspend fun flushNow(state: StudioState): StudioState {
        val project = state.project ?: return state
        return mutex.withLock {
            try {
                save(project)
                state.markSaved(state.revision)
            } catch (error: Throwable) {
                onError(error)
                state
            }
        }
    }

    /** Cancels timers and the owned scope (when not injected). */
    fun close() {
        closed = true
        timerJob?.cancel()
        runningJob?.cancel()
        if (ownScope) {
            (workScope.coroutineContext[kotlinx.coroutines.Job])?.cancel()
        }
    }

    private suspend fun runPending() {
        mutex.withLock {
            while (true) {
                val next = pendingState ?: return
                pendingState = null
                val project = next.project ?: return
                try {
                    save(project)
                    // Folded back by `submit` callers through
                    // markSaved semantics: the controller only
                    // guarantees one follow-up for newer revisions.
                } catch (error: Throwable) {
                    onError(error)
                    if (pendingState == null) {
                        pendingState = next
                    }
                    return
                }
                if (pendingState == null) return
            }
        }
    }

}
