package ai.antigem.data.intake

import java.io.File

enum class ApexPackId { CHROMIUM_EGO, RESEARCH_PYTHON, CLI_WEAPONS, FREE_CODER, SHARED_BRIDGE }

data class ApexPackSpec(val id: ApexPackId, val title: String, val subtitle: String, val sizeHint: String, val defaultEnabled: Boolean = true)

/**
 * The 1-tap OMEGA Apex Pack installer specs and command builders.
 * Pure JVM (java.io.File only, no Android imports) so 100% unit-testable.
 */
object OmegaApexPack {

    const val TERMUX_MAIN_MIRROR = "deb https://packages-cf.termux.dev/apt/termux-main stable main"
    const val APT_KEEP_CONFIGS = "-o Dpkg::Options::=--force-confold"
    const val PREBUILT_PY314_TARBALL = "omega_shared/omega_py314_antidev.tar.gz"

    val ALL_PACKS: List<ApexPackSpec> = listOf(
        ApexPackSpec(ApexPackId.SHARED_BRIDGE, "OMEGA Shared Bridge", "Links /sdcard/Documents/OmegaVault/omega_shared + ego-browser CLI", "~1 MB"),
        ApexPackSpec(ApexPackId.CHROMIUM_EGO, "Ego Chromium 159", "Real Termux Chromium + Node + CDP daemon on :19333 (not WebView)", "~180 MB"),
        ApexPackSpec(ApexPackId.CLI_WEAPONS, "CLI Weapons", "ripgrep, fd, jq, gh, ffmpeg, python", "~45 MB"),
        ApexPackSpec(ApexPackId.RESEARCH_PYTHON, "Research & Scrape Venv", "scrapling, curl_cffi, trafilatura, pypdf, yt-dlp", "~90 MB"),
        ApexPackSpec(ApexPackId.FREE_CODER, "Free OpenCode Coder", "opencode CLI via Settings -> Agents -> OpenCode (Muse Ember free multi-file coder)", "~35 MB")
    )

    fun defaultSelection(): Set<ApexPackId> = ALL_PACKS.filter { it.defaultEnabled }.map { it.id }.toSet()

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    fun buildInstallCommand(selected: Set<ApexPackId>, homePath: String, vaultRoot: String = OmegaBridge.DEFAULT_SHARED_VAULT): String {
        if (selected.isEmpty()) return "echo '[APEX_PACK_SKIP] nothing selected'"
        val parts = mutableListOf<String>()
        parts.add("set -e; export DEBIAN_FRONTEND=noninteractive TMPDIR=\"\$HOME\"; mkdir -p \"\$HOME/.local/bin\"")
        val vault = File(vaultRoot)
        val egoBrowser = File(vault, "omega_shared/ego_android/ego_browser.mjs")
        val egoLink = "if [ -f " + shellQuote(egoBrowser.absolutePath) + " ]; then chmod +x " + shellQuote(egoBrowser.absolutePath) +
            "; ln -sf " + shellQuote(egoBrowser.absolutePath) + " \"\$HOME/.local/bin/ego-browser\"; fi"
        if (ApexPackId.CHROMIUM_EGO in selected || ApexPackId.CLI_WEAPONS in selected) {
            parts.add(
                "echo '$TERMUX_MAIN_MIRROR' > \"\$PREFIX/etc/apt/sources.list\"; " +
                    "apt-get update -o Acquire::AllowInsecureRepositories=true && " +
                    "apt-get install -y --allow-unauthenticated $APT_KEEP_CONFIGS termux-keyring && apt-get update"
            )
        }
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
            parts.add("apt-get install -y $APT_KEEP_CONFIGS x11-repo && apt-get update && apt-get install -y $APT_KEEP_CONFIGS chromium nodejs-lts curl")
            parts.add(egoLink)
        }
        if (ApexPackId.CLI_WEAPONS in selected) {
            parts.add("apt-get install -y $APT_KEEP_CONFIGS ripgrep fd jq gh ffmpeg python")
        }
        if (ApexPackId.RESEARCH_PYTHON in selected) {
            val tarball = File(vault, PREBUILT_PY314_TARBALL).absolutePath
            parts.add(
                "if [ -f " + shellQuote(tarball) + " ]; then tar -xzf " + shellQuote(tarball) +
                    " -C \"\$PREFIX/lib/python3.14/site-packages/\"; else python3 -m pip install trafilatura pypdf yt-dlp cssselect 'w3lib<2.5'; fi"
            )
        }
        if (ApexPackId.FREE_CODER in selected) {
            parts.add("if [ -x \"\$HOME/.opencode/bin/opencode\" ]; then ln -sf \"\$HOME/.opencode/bin/opencode\" \"\$HOME/.local/bin/opencode\"; elif ! command -v opencode >/dev/null 2>&1; then echo '[OPENCODE] Install native Android binary via Settings -> Agents -> OpenCode'; fi")
        }
        parts.add("echo '[APEX_PACK_DONE]'")
        return parts.joinToString("; ")
    }

    fun probeInstalled(homeDir: File, vaultRoot: File = File(OmegaBridge.DEFAULT_SHARED_VAULT)): Map<ApexPackId, Boolean> {
        val usrBin = File(homeDir.parentFile, "usr/bin")
        val usrLib = File(homeDir.parentFile, "usr/lib")
        return mapOf(
            ApexPackId.SHARED_BRIDGE to File(vaultRoot, "omega_shared/exocortex/decree.py").isFile,
            ApexPackId.CHROMIUM_EGO to (File(usrBin, "chromium-browser").exists() || File(usrBin, "chromium").exists()),
            ApexPackId.CLI_WEAPONS to (File(usrBin, "rg").exists() && File(usrBin, "jq").exists()),
            ApexPackId.RESEARCH_PYTHON to (File(usrLib, "python3.14/site-packages/scrapling").isDirectory || File(homeDir, "projects/Absolute-max/.venv").isDirectory || File(usrBin, "yt-dlp").exists()),
            ApexPackId.FREE_CODER to (File(homeDir, ".opencode/bin/opencode").exists() || File(usrBin, "opencode").exists() || File(homeDir, ".local/bin/opencode").exists())
        )
    }
}
