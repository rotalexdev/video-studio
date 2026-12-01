package com.rotalex.videostudio.core.engine

import com.rotalex.videostudio.core.domain.ports.AccountStore

/**
 * Placeholder for the pipeline engine.
 *
 * Phase 0 only proves that the module graph and the account boundary compile.
 * The script, audio, and render stages land in later phases.
 */
class Engine(private val accounts: AccountStore) {
    fun accountCount(): Int = accounts.list().size
}
