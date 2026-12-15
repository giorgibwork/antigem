package ai.antigem.data.singularity

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class SingularitySettings(
    val scrollVisionEnabled: Boolean = false,
    val clipboardAutopilotEnabled: Boolean = true,
    val localGatekeeperEnabled: Boolean = true,
    val sleepModeEnabled: Boolean = true,
    val localKeptCount: Int = 0,
    val localDroppedCount: Int = 0,
    val allowlistPackages: Set<String> = OmegaSingularityContract.ALLOWLIST_PACKAGES
)

/**
 * Singularity OS switches and Tier-0 gatekeeper telemetry, in their own
 * SharedPreferences file ("omega_singularity"). Clean defaults: Scroll-Vision
 * is opt-in (it reads other apps' screens), clipboard autopilot and the
 * local gatekeeper start on, sleep-mode R&D starts on.
 */
object OmegaSingularityPrefs {
    private const val PREFS = "omega_singularity"
    private const val KEY_SCROLL = "scroll_vision_enabled"
    private const val KEY_CLIPBOARD = "clipboard_autopilot_enabled"
    private const val KEY_GATEKEEPER = "local_gatekeeper_enabled"
    private const val KEY_SLEEP = "sleep_mode_enabled"
    private const val KEY_KEPT = "local_kept_count"
    private const val KEY_DROPPED = "local_dropped_count"
    private const val KEY_ALLOWLIST = "allowlist_packages"

    private var sp: SharedPreferences? = null

    private val _settings = MutableStateFlow(SingularitySettings())
    val settings: StateFlow<SingularitySettings> = _settings.asStateFlow()

    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = p
        val allowlist = p.getStringSet(KEY_ALLOWLIST, null)
            ?.takeIf { it.isNotEmpty() }?.toSet()
            ?: OmegaSingularityContract.ALLOWLIST_PACKAGES
        _settings.value = SingularitySettings(
            scrollVisionEnabled = p.getBoolean(KEY_SCROLL, false),
            clipboardAutopilotEnabled = p.getBoolean(KEY_CLIPBOARD, true),
            localGatekeeperEnabled = p.getBoolean(KEY_GATEKEEPER, true),
            sleepModeEnabled = p.getBoolean(KEY_SLEEP, true),
            localKeptCount = p.getInt(KEY_KEPT, 0).coerceAtLeast(0),
            localDroppedCount = p.getInt(KEY_DROPPED, 0).coerceAtLeast(0),
            allowlistPackages = allowlist
        )
    }

    fun setScrollVision(on: Boolean) {
        _settings.update { it.copy(scrollVisionEnabled = on) }
        sp?.edit()?.putBoolean(KEY_SCROLL, on)?.apply()
    }

    fun setClipboardAutopilot(on: Boolean) {
        _settings.update { it.copy(clipboardAutopilotEnabled = on) }
        sp?.edit()?.putBoolean(KEY_CLIPBOARD, on)?.apply()
    }

    fun setLocalGatekeeper(on: Boolean) {
        _settings.update { it.copy(localGatekeeperEnabled = on) }
        sp?.edit()?.putBoolean(KEY_GATEKEEPER, on)?.apply()
    }

    fun setSleepMode(on: Boolean) {
        _settings.update { it.copy(sleepModeEnabled = on) }
        sp?.edit()?.putBoolean(KEY_SLEEP, on)?.apply()
    }

    /** Live Tier-0 telemetry: one kept / dropped decision at a time, persisted as it lands. */
    fun recordGateDecision(kept: Boolean) {
        _settings.update {
            if (kept) it.copy(localKeptCount = it.localKeptCount + 1)
            else it.copy(localDroppedCount = it.localDroppedCount + 1)
        }
        val now = _settings.value
        sp?.edit()
            ?.putInt(KEY_KEPT, now.localKeptCount)
            ?.putInt(KEY_DROPPED, now.localDroppedCount)
            ?.apply()
    }
}
