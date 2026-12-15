package ai.antigem.data.singularity

import ai.antigem.data.localllm.LocalLlmEngine

/**
 * The local gatekeeper in front of every signal: wraps the pure Tier-0
 * heuristic classifier ([OmegaSingularityContract.classifyLocally]) and
 * records its kept/dropped telemetry. When a local LLM model happens to be
 * loaded its name is surfaced by [engineStatusLabel]; classification itself
 * never waits on it (0 cloud tokens, <1ms).
 *
 * Turning the gatekeeper off never unblocks a BLOCKED verdict: sensitive
 * text (keys, OTPs, cards, IBANs, passwords) stays dropped as a hard floor.
 */
object OmegaLocalGatekeeper {

    fun evaluate(text: String, source: String, dwellMs: Long = 5_000L): LocalGateVerdict {
        val verdict = OmegaSingularityContract.classifyLocally(text, source, dwellMs)
        val enabled = OmegaSingularityPrefs.settings.value.localGatekeeperEnabled
        val effective = if (!enabled && verdict.category != "BLOCKED") {
            verdict.copy(keep = true, reason = verdict.reason + " (gatekeeper off)")
        } else {
            verdict
        }
        OmegaSingularityPrefs.recordGateDecision(effective.keep)
        return effective
    }

    /** "gemma-… · gpu" while a model is loaded, else the heuristic engine's label. */
    fun engineStatusLabel(): String {
        val state = LocalLlmEngine.state.value
        val model = state.loadedModel?.trim().orEmpty()
        if (model.isEmpty()) return "Heuristic Tier-0 (0 tokens, <1ms)"
        val backend = state.backend?.trim().orEmpty()
        return if (backend.isEmpty()) model else "$model · $backend"
    }
}
