package ai.antigem.data.singularity

import android.content.Context
import ai.antigem.data.teams.TeamCore
import ai.antigem.data.vscreen.VScreen
import kotlinx.coroutines.flow.StateFlow

/**
 * Wave 3 bridge for the Ghost tab: the virtual screen's live state and
 * start/stop controls, plus the Pocket Company (Teams) headcount, in the
 * shape the Singularity Hub renders. All calls delegate to [VScreen] /
 * [TeamCore] — this object owns no state of its own.
 */
object OmegaVScreenBridge {

    val state: StateFlow<VScreen.State> get() = VScreen.state

    fun isEnabled(context: Context): Boolean = VScreen.isEnabled(context)

    fun setEnabled(context: Context, on: Boolean) = VScreen.setEnabled(context, on)

    /** Enables the virtual screen (its Settings switch) and starts it if needed. */
    suspend fun ensureRunning(context: Context): Result<VScreen.State> {
        VScreen.setEnabled(context, true)
        return VScreen.ensureRunning(context)
    }

    suspend fun stop() = VScreen.stop()

    val teamAttached: Boolean get() = TeamCore.attached

    val teamMemberCount: Int get() = TeamCore.members.value.size

    val teamTeamCount: Int get() = TeamCore.teams.value.size

    fun teamStatusLine(): String =
        if (!TeamCore.attached) {
            "Pocket Company: Teams not attached yet"
        } else {
            "Pocket Company: $teamMemberCount members · $teamTeamCount teams"
        }
}
