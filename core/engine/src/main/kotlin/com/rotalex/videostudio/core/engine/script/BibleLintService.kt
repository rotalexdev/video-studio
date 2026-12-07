package com.rotalex.videostudio.core.engine.script

import com.rotalex.videostudio.core.domain.BibleCheck
import com.rotalex.videostudio.core.domain.BibleScriptReport
import com.rotalex.videostudio.core.domain.Script
import com.rotalex.videostudio.core.domain.ports.AccountStore

/**
 * Lints scripts against the bibles of their accounts in an [AccountStore].
 *
 * A script whose account is unknown in the store reports a single failing
 * `account` check instead of checks against a bible. When [accountId] is
 * given, only scripts of that account are linted.
 */
class BibleLintService(private val accounts: AccountStore) {
    fun lint(
        scripts: List<Pair<String, Script>>,
        accountId: String? = null,
    ): List<BibleScriptReport> {
        val linter = BibleLinter()
        return scripts
            .filter { accountId == null || it.second.account == accountId }
            .map { (slug, script) ->
                val bible = accounts.get(script.account)?.bible
                if (bible == null) {
                    BibleScriptReport(
                        slug = slug,
                        account = script.account,
                        failures = listOf("account"),
                        checks = listOf(
                            BibleCheck(
                                check = "account",
                                ok = false,
                                detail = "unknown account: ${script.account}",
                            ),
                        ),
                    )
                } else {
                    val checks = linter.lint(script, bible)
                    BibleScriptReport(
                        slug = slug,
                        account = script.account,
                        failures = checks.filter { !it.ok }.map { it.check },
                        checks = checks,
                    )
                }
            }
    }

    companion object {
        /**
         * Maps a script file name to its report slug, following the legacy
         * rule: strip the `guion-` prefix, split the trailing `_account`
         * suffix, and drop a trailing account-shortness marker from the
         * theme (`-riqueza`, `-estoico`, `-mentalidad`).
         */
        fun slugOf(fileName: String): String {
            val base = fileName
                .removeSuffix(".yaml")
                .removeSuffix(".yml")
                .removePrefix("guion-")
            val split = base.lastIndexOf('_')
            val theme = if (split >= 0) base.substring(0, split) else base
            val account = if (split >= 0) base.substring(split + 1) else ""
            val cleaned = SHORTNESS.replace(theme, "")
            return if (account.isNotEmpty()) "$cleaned-$account" else cleaned
        }

        private val SHORTNESS = Regex("-(riqueza|estoico|mentalidad)$")
    }
}
