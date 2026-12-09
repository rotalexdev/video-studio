package com.rotalex.videostudio.core.domain.ports

import com.rotalex.videostudio.core.domain.Account
import com.rotalex.videostudio.core.domain.AccountBundle
import com.rotalex.videostudio.core.domain.AccountValidation
import com.rotalex.videostudio.core.domain.LegacyImportResult
import java.nio.file.Path

/**
 * Persistence boundary for accounts.
 *
 * The CLI, TUI, and web studio all consume this interface. The file-backed
 * implementation lives in `core/accounts`.
 */
interface AccountStore {
    fun list(): List<Account>

    fun get(id: String): AccountBundle?

    fun create(bundle: AccountBundle)

    fun update(id: String, bundle: AccountBundle)

    fun delete(id: String)

    fun validate(bundle: AccountBundle): AccountValidation

    fun exportBundle(id: String): ByteArray

    fun importBundle(bytes: ByteArray, force: Boolean = false): AccountBundle

    fun importLegacy(payload: Path, force: Boolean = false): LegacyImportResult
}
