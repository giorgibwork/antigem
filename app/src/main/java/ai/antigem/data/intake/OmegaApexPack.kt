package ai.antigem.data.intake

import java.io.File

enum class ApexPackId { CHROMIUM_EGO, RESEARCH_PYTHON, CLI_WEAPONS, FREE_CODER, SHARED_BRIDGE }

data class ApexPackSpec(val id: ApexPackId, val title: String, val subtitle: String, val sizeHint: String, val defaultEnabled: Boolean = true)

/**
 * The 1-tap OMEGA Apex Pack installer specs and command builders.
 * Pure JVM (java.io.File only, no Android imports) so 100% unit-testable.
 */
object OmegaApexPack {

    val ALL_PACKS: List<ApexPackSpec> = listOf(
        ApexPackSpec(ApexPackId.SHARED_BRIDGE, "OMEGA Shared Bridge", "Links /sdcard/Documents/OmegaVault/omega_shared + ego-browser CLI", "~1 MB"),
        ApexPackSpec(ApexPackId.CHROMIUM_EGO, "Ego Chromium 159", "Real Termux Chromium + Node + CDP daemon on :19333 (not WebView)", "~180 MB"),
        ApexPackSpec(ApexPackId.CLI_WEAPONS, "CLI Weapons", "ripgrep, fd, jq, gh, ffmpeg, python", "~45 MB"),
        ApexPackSpec(ApexPackId.RESEARCH_PYTHON, "Research & Scrape Venv", "scrapling, curl_cffi, trafilatura, pypdf, duckdb, yt-dlp", "~90 MB"),
        ApexPackSpec(ApexPackId.FREE_CODER, "Free OpenCode Coder", "opencode CLI (Muse Ember free multi-file coder)", "~35 MB")
    )

    fun defaultSelection(): Set<ApexPackId> = ALL_PACKS.filter { it.defaultEnabled }.map { it.id }.toSet()

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun buildInstallCommand(selected: Set<ApexPackId>, homePath: String, vaultRoot: String = OmegaBridge.DEFAULT_SHARED_VAULT): String {
        if (selected.isEmpty()) return "echo '[APEX_PACK_SKIP] nothing selected'"
        val parts = mutableListOf<String>()
        parts.add("set -e; export TMPDIR=\"\$HOME\"; mkdir -p \"\$HOME/.local/bin\"")
        val vault = File(vaultRoot)
        val egoBrowser = File(vault, "omega_shared/ego_android/ego_browser.mjs")
        val egoLink = "if [ -f " + shellQuote(egoBrowser.absolutePath) + " ]; then chmod +x " + shellQuote(egoBrowser.absolutePath) +
            "; ln -sf " + shellQuote(egoBrowser.absolutePath) + " \"\$HOME/.local/bin/ego-browser\"; fi"
        if (ApexPackId.SHARED_BRIDGE in selected) {
            val dirs = listOf(
                File(vault, "omega_shared/exocortex"),
                File(vault, "omega_shared/queue"),
                File(vault, "omega_shared/ledger"),
                File(vault, "omega_shared/ego_android"),
                File(vault, "Inbox/incoming"),
                File(vault, "backups")
            )
            parts.add("mkdir -p " + dirs.joinToString(" ") { shellQuote(it.absolutePath) })
            parts.add(egoLink)
        }
        if (ApexPackId.CHROMIUM_EGO in selected) {
            parts.add("pkg update -y && pkg install -y x11-repo && pkg install -y chromium nodejs-lts curl")
            parts.add(egoLink)
        }
        if (ApexPackId.CLI_WEAPONS in selected) {
            parts.add("pkg install -y ripgrep fd jq gh ffmpeg python")
        }
        if (ApexPackId.RESEARCH_PYTHON in selected) {
            parts.add("python3 -m pip install --upgrade pip && python3 -m pip install scrapling curl_cffi trafilatura pypdf duckdb yt-dlp")
        }
        if (ApexPackId.FREE_CODER in selected) {
            parts.add("command -v opencode >/dev/null 2>&1 || npm install -g opencode-ai")
        }
        parts.add("echo '[APEX_PACK_DONE]'")
        return parts.joinToString("; ")
    }

    fun probeInstalled(homeDir: File, vaultRoot: File = File(OmegaBridge.DEFAULT_SHARED_VAULT)): Map<ApexPackId, Boolean> {
        val usrBin = File(homeDir.parentFile, "usr/bin")
        return mapOf(
            ApexPackId.SHARED_BRIDGE to File(vaultRoot, "omega_shared/exocortex/decree.py").isFile,
            ApexPackId.CHROMIUM_EGO to (File(usrBin, "chromium-browser").exists() || File(usrBin, "chromium").exists()),
            ApexPackId.CLI_WEAPONS to (File(usrBin, "rg").exists() && File(usrBin, "jq").exists()),
            ApexPackId.RESEARCH_PYTHON to (File(homeDir, "projects/Absolute-max/.venv").isDirectory || File(usrBin, "yt-dlp").exists()),
            ApexPackId.FREE_CODER to (File(usrBin, "opencode").exists() || File(homeDir, ".local/bin/opencode").exists())
        )
    }
}
