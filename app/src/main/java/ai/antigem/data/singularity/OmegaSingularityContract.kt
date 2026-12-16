package ai.antigem.data.singularity

import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaBridgePaths
import ai.antigem.data.intake.OmegaIntake
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.security.MessageDigest
import java.util.Locale

data class ScoutCard(
    val id: String = "",
    val repo: String = "",
    val verdict: String = "",
    val stars: Int? = null,
    val summary: String = "",
    val url: String = "",
    val ts: Double = 0.0
)

data class SniperDeal(
    val id: String = "",
    val title: String = "",
    val source: String = "",
    val lane: String = "",
    val score: Int = 0,
    val budgetHint: String = "",
    val status: String = "",
    val url: String = "",
    val replyDraft: String = "",
    val demoPath: String = ""
)

data class ApiBlueprint(
    val slug: String = "",
    val host: String = "",
    val endpoint: String = "",
    val method: String = "",
    val score: Int = 0,
    val scraperPath: String = "",
    val actorDir: String = "",
    val createdTs: Double = 0.0
)

data class VScreenJob(
    val id: String = "",
    val kind: String = "",
    val targetPackage: String = "",
    val goal: String = "",
    val status: String = "",
    val itemsCaptured: Int = 0,
    val summary: String = ""
)

data class EvolutionCandidate(
    val id: String = "",
    val name: String = "",
    val sourceUrl: String = "",
    val verdict: String = "",
    val status: String = "",
    val testsPassed: Int = 0,
    val durationMs: Long = 0L,
    val summary: String = "",
    val integrationPlan: String = ""
)

data class LocalGateVerdict(
    val keep: Boolean,
    val score: Int,
    val category: String,
    val reason: String
)

data class ArsenalEngineStatus(
    val name: String,
    val ok: Boolean,
    val ms: Double = 0.0,
    val detail: String = ""
)

data class ArsenalHealth(
    val ok: Boolean = false,
    val healthy: Int = 0,
    val total: Int = 8,
    val engines: List<ArsenalEngineStatus> = emptyList()
)

data class ArsenalRun(
    val id: String,
    val engine: String,
    val ok: Boolean,
    val headline: String,
    val detail: String,
    val ts: Double
)

/**
 * Last feral-swarm run (omega_arsenal.py feral -> _persist("feral")) as the
 * Hub shows it: proven winner, unasked 100x survivor, guillotine fired
 * count. Defaults are the safe empty state before any run is persisted.
 */
data class FeralResult(
    val ok: Boolean = false,
    val mode: String = "",
    val provenWinnerGenerator: String = "",
    val provenWinnerText: String = "",
    val unaskedTag: String = "",
    val unaskedText: String = "",
    val firedCount: Int = 0
)

/**
 * Hard 5% quota floor verdict from vibe_shield.py: below the floor the
 * guard forces the free pool (FORCE_FREE_POOL) and sparing Neon is off;
 * at/above it, sparing Neon is ALLOW_NEON. Defaults are the safe ALLOW path
 * used when the kernel output is missing or malformed.
 */
data class QuotaGuardStatus(
    val action: String = "ALLOW_NEON",
    val minRemainingPct: Double? = null,
    val floorPct: Double = 5.0,
    val allowSparingNeon: Boolean = true
)

/**
 * One visible text node in screen coordinates (see
 * [OmegaSingularityContract.filterViewportLines]). Pure JVM on purpose: the
 * Android side only supplies text + bounds, the math stays unit-testable.
 */
data class ViewportTextNode(
    val text: String,
    val top: Int,
    val bottom: Int
)

/**
 * Pure-JVM contract for OMEGA Singularity OS (Waves 1-3): Wave 1 Mind Mirror
 * (scroll / clipboard signals, distilled into a bounded mind model), Wave 2
 * Deal Sniper + Netcap Ripper (buyer posts -> live proof, captured flows ->
 * scraper + Apify actor), Wave 3 VScreen Ghost jobs + sleep-mode evolution.
 *
 * Zero android.* imports on purpose: every function here is unit-testable on
 * the JVM (OmegaSingularityTest) and the sensitive-text / blocked-package
 * fences mirror the kernel's mind_mirror.py so the phone and the kernel
 * reject exactly the same things.
 */
object OmegaSingularityContract {
    const val MIN_DWELL_MS = 4_000L
    /** X answers instantly: capture after a short settle instead of the 4s dwell (user choice 2026-12-15). */
    const val INSTANT_CAPTURE_MS = 350L
    const val MAX_DWELL_MS = 45_000L
    const val AUTO_SCOUT_DWELL_MS = 6_000L
    const val MAX_MIND_MODEL_CHARS = 1_400

    /** Packages whose visible posts are captured instantly (short settle, no dwell wait): X + TikTok. */
    fun isInstantCapturePackage(pkg: String?): Boolean =
        pkg in setOf("com.twitter.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill")

    val ALLOWLIST_PACKAGES: Set<String> = setOf(
        "com.twitter.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.reddit.frontpage",
        "com.android.chrome",
        "com.brave.browser",
        "com.google.android.youtube",
        "org.mozilla.firefox",
        "com.linkedin.android",
        "org.telegram.messenger",
        "com.whatsapp",
        "com.discord",
        "com.github.android",
        "md.obsidian"
    )

    private val BLOCKED_PACKAGE_TOKENS = listOf(
        "bank", "wallet", "binance", "coinbase", "paypal", "wise", "revolut", "tbc", "bog",
        "bitwarden", "1password", "keepass", "authenticator", "keyguard", "systemui", "settings"
    )

    private val API_KEY_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""BEGIN .*PRIVATE KEY""") to "private_key",
        Regex("""\bsk-[A-Za-z0-9_\-]{4,}""") to "api_key",
        Regex("""\bgh[pousr]_[A-Za-z0-9]{4,}""") to "api_key",
        Regex("""\bgithub_pat_[A-Za-z0-9_]{4,}""") to "api_key",
        Regex("""\bapify_api_[A-Za-z0-9]{4,}""") to "api_key",
        Regex("""\bAIza[0-9A-Za-z\-_]{20,}""") to "api_key",
        Regex("""\bBearer\s+[A-Za-z0-9._\-]{20,}""") to "bearer_token"
    )

    private val PASSWORD_ASSIGNMENT = Regex("""(?i)\b(?:password|passwd)\s*[:=]""")
    private val IBAN = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b""")
    private val CREDIT_CARD_CANDIDATE = Regex("""\b(?:\d[ \-]?){12,18}\d\b""")
    private val DIGIT_RUN = Regex("""\d{4,8}""")
    private val CODE_MENTION = Regex("""(?i)\b(otp|verification code|2fa|pin|code)\b""")

    private val REPO_MARKERS = listOf("github.com/", "arxiv.org/", "huggingface.co/")
    private val MONEY_MARKERS = listOf(
        "[hiring]", "[task]", "forhire", "for hire", "looking for a developer",
        "looking for someone", "budget", "paying $", "paying promptly", "need a scraper",
        "need someone to build", "hiring a ", "freelance"
    )
    private val AI_MARKERS = listOf(
        "agent", "llm", "mcp", "chromium", "scrapling", "android", "accessibility",
        "apify", "harness", "prompt", "benchmark", "deerflow", "openclaw", "mastra", "ocr", "ffmpeg"
    )

    // Whole-node chrome labels (nav tabs, icon captions, X/TikTok UI boilerplate):
    // a node whose entire text is one of these is never post content.
    private val VIEWPORT_CHROME_LABELS = setOf(
        "like", "reply", "share", "home", "search", "back", "more", "comment", "comments",
        "repost", "retweet", "send", "follow", "following", "profile", "notifications",
        "notification", "messages", "message", "explore", "bookmarks", "bookmark", "menu",
        "close", "cancel", "settings", "create", "inbox", "shorts", "you", "subscriptions",
        "post options", "explain this post with grok", "explain this", "impressions",
        "verified", "verified business", "relevant", "view quotes", "show original",
        "post your reply", "show more", "video", "play", "unmute", "mute", "image",
        "quote", "for you", "community", "friends", "live", "order now"
    )
    private val TIMESTAMP_LABEL = Regex("""^·?\s*\d{1,3}\s*(s|sec|secs|m|min|mins|h|hr|hrs|d|w)$""")
    private val CLOCK_LABEL = Regex("""^\d{1,2}:\d{2}\s*([ap]m)?(\s*[•·].*views)?$""")
    private val NUMERIC_LABEL = Regex("""^\d[\d,.\s]*([kmb])?(\s+(views|impressions|likes|reposts))?$""", RegexOption.IGNORE_CASE)
    private const val MAX_VIEWPORT_LINES = 20

    // Mirrors SECRET_HEADERS in the kernel's netcap_ripper.py exactly.
    private val SECRET_HEADER_NAMES = setOf(
        "authorization", "cookie", "x-api-key", "x-auth-token", "x-csrf-token",
        "proxy-authorization", "set-cookie"
    )

    // ------------------------------------------------------------------ privacy fences

    fun isPackageBlocked(pkg: String): Boolean {
        val normalized = pkg.trim().lowercase(Locale.US)
        if (normalized.isEmpty()) return false
        return BLOCKED_PACKAGE_TOKENS.any { it in normalized }
    }

    fun isScrollPackageAllowed(
        pkg: String,
        customAllowlist: Set<String> = ALLOWLIST_PACKAGES
    ): Boolean {
        val normalized = pkg.trim().lowercase(Locale.US)
        if (normalized.isEmpty() || isPackageBlocked(normalized)) return false
        return customAllowlist.any { it.equals(normalized, ignoreCase = true) }
    }

    /**
     * The sensitive-text fence, checked before anything is stored or sent to
     * the kernel: API keys / bearer tokens / private keys, OTPs and PINs,
     * credit cards, IBANs and password assignments never become signals.
     * Returns a short reason ("api_key", "otp", ...) or null when clean.
     */
    fun detectSensitiveReason(text: String): String? {
        if (text.isBlank()) return null
        for ((pattern, reason) in API_KEY_PATTERNS) {
            if (pattern.containsMatchIn(text)) return reason
        }
        if (PASSWORD_ASSIGNMENT.containsMatchIn(text)) return "password_assignment"
        if (IBAN.containsMatchIn(text)) return "iban"
        if (isCreditCard(text)) return "credit_card"
        if (DIGIT_RUN.containsMatchIn(text)) {
            // A short snippet carrying a 4-8 digit run is treated as a code;
            // in a longer text only an explicit code mention counts.
            if (text.trim().length < 45) return "otp"
            if (CODE_MENTION.containsMatchIn(text)) return "otp"
        }
        return null
    }

    private fun isCreditCard(text: String): Boolean {
        for (match in CREDIT_CARD_CANDIDATE.findAll(text)) {
            val digits = match.value.count { it.isDigit() }
            if (digits in 13..19) return true
        }
        return false
    }

    fun clampDwellMs(dwellMs: Long): Long? {
        if (dwellMs < MIN_DWELL_MS) return null
        return dwellMs.coerceAtMost(MAX_DWELL_MS)
    }

    /** Normalized SHA-256 of a snippet (the dedup key for captures and clipboard). */
    fun textHash(text: String): String {
        val normalized = text.lowercase(Locale.US).split(Regex("""\s+""")).filter { it.isNotEmpty() }
            .joinToString(" ")
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Viewport-centered post isolation (pure JVM math, unit-tested): keeps
     * the text nodes whose center sits in the safe content band between the
     * top status/app bars (above 13% of the screen) and the bottom nav tabs
     * (below 88%), drops chrome labels / timestamps / 1-2 char nodes, and
     * dedupes. When more than [MAX_VIEWPORT_LINES] nodes survive, the ones
     * closest to the vertical center win (the focused post), but the output
     * always reads top-to-bottom so the post block stays cohesive. A
     * non-positive [screenHeight] falls back to 2400 (1080x2400 phones).
     */
    fun filterViewportLines(items: List<ViewportTextNode>, screenHeight: Int): String {
        val height = if (screenHeight > 0) screenHeight else 2_400
        val topCut = (height * 0.13f).toInt()
        val bottomCut = (height * 0.88f).toInt()
        val centerY = height / 2
        fun centerOf(node: ViewportTextNode): Int =
            if (node.bottom > node.top) (node.top + node.bottom) / 2 else node.top
        val kept = items.filter { node ->
            val text = node.text.trim()
            if (text.isEmpty()) return@filter false
            val lower = text.lowercase(Locale.US)
            if (lower in VIEWPORT_CHROME_LABELS) return@filter false
            if (text.length <= 2) return@filter false
            if (TIMESTAMP_LABEL.matches(lower)) return@filter false
            if (CLOCK_LABEL.matches(lower)) return@filter false
            if (NUMERIC_LABEL.matches(text)) return@filter false
            centerOf(node) in topCut..bottomCut
        }
        val deduped = kept.distinctBy { it.text.trim().lowercase(Locale.US) }
        val selected = if (deduped.size > MAX_VIEWPORT_LINES) {
            deduped.sortedBy { kotlin.math.abs(centerOf(it) - centerY) }.take(MAX_VIEWPORT_LINES)
        } else {
            deduped
        }
        return selected.sortedBy { it.top }.joinToString("\n") { it.text.trim() }
    }

    /**
     * Pre-export secret redaction, mirroring the kernel ripper's
     * `redact_headers` 1:1: secret header values (Authorization, Cookie,
     * X-Api-Key, X-Auth-Token, X-Csrf-Token, ...) become `${ENV_VAR}`
     * placeholders so raw secrets never reach /sdcard or generated code.
     * Header-name matching is case-insensitive; safe headers pass through.
     */
    fun redactSensitiveHeaders(headers: Map<String, String>): Map<String, String> =
        headers.mapValues { (name, value) ->
            if (name.trim().lowercase(Locale.US) in SECRET_HEADER_NAMES) {
                "$" + "{${envVarForHeader(name)}}"
            } else {
                value
            }
        }

    private fun envVarForHeader(name: String): String =
        Regex("""[^A-Za-z0-9]+""").replace(name, "_").trim('_').uppercase(Locale.US)

    // ------------------------------------------------------------------ Tier-0 local gatekeeper

    /**
     * Deterministic offline classifier (the local gatekeeper): runs in <1ms
     * with 0 cloud tokens. Sensitive text is always BLOCKED; snippets under
     * 15 chars are NOISE. Otherwise the strongest signal wins, with ties
     * broken REPO > MONEY_BUYER > AI_TECH > GENERAL.
     */
    fun classifyLocally(text: String, source: String, dwellMs: Long = 5_000L): LocalGateVerdict {
        val trimmed = text.trim()
        detectSensitiveReason(trimmed)?.let { reason ->
            return LocalGateVerdict(keep = false, score = 0, category = "BLOCKED", reason = "sensitive:$reason")
        }
        if (trimmed.length < 15) {
            return LocalGateVerdict(keep = false, score = 0, category = "NOISE", reason = "too_short")
        }
        val lower = trimmed.lowercase(Locale.US)
        val repoHits = REPO_MARKERS.count { it in lower }
        val moneyHits = MONEY_MARKERS.count { it in lower }
        val aiHits = AI_MARKERS.count { it in lower }
        val repoScore = repoHits * 40
        val moneyScore = moneyHits * 25
        val aiScore = aiHits * 15
        val best = maxOf(repoScore, moneyScore, aiScore)
        if (best <= 0) {
            return LocalGateVerdict(keep = true, score = 10, category = "GENERAL", reason = "general_signal")
        }
        val category = when {
            repoScore == best -> "REPO"
            moneyScore == best -> "MONEY_BUYER"
            else -> "AI_TECH"
        }
        val reason = when (category) {
            "REPO" -> "repo_signal"
            "MONEY_BUYER" -> "money_signal"
            else -> "ai_tech_signal"
        }
        return LocalGateVerdict(
            keep = true,
            score = best.coerceAtMost(100),
            category = category,
            reason = reason
        )
    }

    // ------------------------------------------------------------------ kernel file layout

    fun mindEventsFile(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "mind"), "events.jsonl")

    fun mindModelFile(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "mind"), "MIND_MODEL.md")

    fun scoutCardsFile(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "mind"), "scout_cards.jsonl")

    fun dealsFile(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "sniper"), "deals.json")

    fun ripperBlueprintsFile(paths: OmegaBridgePaths): File =
        File(File(paths.sharedRoot, "ripper"), "blueprints.json")

    fun netcapExportsDir(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "ripper"), "netcap_exports")

    fun vscreenJobsFile(paths: OmegaBridgePaths): File = File(File(paths.sharedRoot, "ghost"), "vscreen_jobs.json")

    fun evolutionCandidatesFile(paths: OmegaBridgePaths): File =
        File(File(paths.sharedRoot, "evolve"), "candidates.json")

    fun singularityStatusFile(paths: OmegaBridgePaths): File =
        File(File(paths.sharedRoot, "singularity"), "status.json")

    fun arsenalHealthFile(paths: OmegaBridgePaths): File = File(paths.sharedRoot, "arsenal/health.json")

    fun arsenalHistoryFile(paths: OmegaBridgePaths): File = File(paths.sharedRoot, "arsenal/history.jsonl")

    fun arsenalLastRunsFile(paths: OmegaBridgePaths): File = File(paths.sharedRoot, "arsenal/last_runs.json")

    /** What every chat is handed: the distilled mind model, trimmed and bounded to 1400 chars. */
    fun formatMindModelContext(rawMarkdown: String): String? {
        val trimmed = rawMarkdown.trim()
        if (trimmed.isEmpty()) return null
        return trimmed.take(MAX_MIND_MODEL_CHARS)
    }

    // ------------------------------------------------------------------ lenient JSON parsers

    fun parseScoutCards(jsonl: String): List<ScoutCard> =
        objectList(jsonl, setOf("id", "repo", "verdict", "stars", "summary", "description", "url", "ts"))
            .map { obj ->
                ScoutCard(
                    id = obj.stringField("id") ?: obj.stringField("repo") ?: "",
                    repo = obj.stringField("repo") ?: "",
                    verdict = obj.stringField("verdict") ?: obj.stringField("status") ?: "",
                    stars = obj.intField("stars") ?: obj.intField("stargazers_count"),
                    summary = obj.stringField("summary") ?: obj.stringField("description") ?: "",
                    url = obj.stringField("url") ?: obj.stringField("html_url") ?: "",
                    ts = obj.doubleField("ts") ?: obj.doubleField("created_ts") ?: 0.0
                )
            }

    fun parseDeals(json: String): List<SniperDeal> =
        objectList(json, setOf("id", "title", "source", "lane", "score", "status", "url", "budget_hint"))
            .map { obj ->
                SniperDeal(
                    id = obj.stringField("id") ?: "",
                    title = obj.stringField("title") ?: obj.stringField("name") ?: "",
                    source = obj.stringField("source") ?: "",
                    lane = obj.stringField("lane") ?: "",
                    score = obj.intField("score") ?: 0,
                    budgetHint = obj.stringField("budget_hint") ?: obj.stringField("budgetHint")
                        ?: obj.stringField("budget") ?: "",
                    status = obj.stringField("status") ?: "",
                    url = obj.stringField("url") ?: "",
                    replyDraft = obj.stringField("reply_draft") ?: obj.stringField("replyDraft")
                        ?: obj.stringField("reply") ?: "",
                    demoPath = obj.stringField("demo_path") ?: obj.stringField("demoPath")
                        ?: obj.stringField("demo") ?: ""
                )
            }

    fun parseBlueprints(json: String): List<ApiBlueprint> =
        objectList(json, setOf("slug", "host", "endpoint", "method", "score", "scraper_path"))
            .map { obj ->
                ApiBlueprint(
                    slug = obj.stringField("slug") ?: obj.stringField("id") ?: "",
                    host = obj.stringField("host") ?: "",
                    endpoint = obj.stringField("endpoint") ?: obj.stringField("url") ?: "",
                    method = obj.stringField("method") ?: "",
                    score = obj.intField("score") ?: 0,
                    scraperPath = obj.stringField("scraper_path") ?: obj.stringField("scraperPath")
                        ?: obj.stringField("scraper_py") ?: "",
                    actorDir = obj.stringField("actor_dir") ?: obj.stringField("actorDir")
                        ?: obj.stringField("apify_actor") ?: "",
                    createdTs = obj.doubleField("created_ts") ?: obj.doubleField("createdTs")
                        ?: obj.doubleField("ts") ?: 0.0
                )
            }

    fun parseVScreenJobs(json: String): List<VScreenJob> =
        objectList(json, setOf("id", "kind", "target_package", "targetPackage", "goal", "status"))
            .map { obj ->
                VScreenJob(
                    id = obj.stringField("id") ?: "",
                    kind = obj.stringField("kind") ?: "",
                    targetPackage = obj.stringField("target_package") ?: obj.stringField("targetPackage")
                        ?: obj.stringField("package") ?: "",
                    goal = obj.stringField("goal") ?: "",
                    status = obj.stringField("status") ?: "",
                    itemsCaptured = obj.intField("items_captured") ?: obj.intField("itemsCaptured")
                        ?: obj.intField("captured") ?: 0,
                    summary = obj.stringField("summary") ?: ""
                )
            }

    fun parseEvolutionCandidates(json: String): List<EvolutionCandidate> =
        objectList(json, setOf("id", "name", "verdict", "status", "source_url", "integration_plan"))
            .map { obj ->
                EvolutionCandidate(
                    id = obj.stringField("id") ?: "",
                    name = obj.stringField("name") ?: obj.stringField("title") ?: "",
                    sourceUrl = obj.stringField("source_url") ?: obj.stringField("sourceUrl")
                        ?: obj.stringField("url") ?: "",
                    verdict = obj.stringField("verdict") ?: "",
                    status = obj.stringField("status") ?: "",
                    testsPassed = obj.intField("tests_passed") ?: obj.intField("testsPassed") ?: 0,
                    durationMs = obj.longField("duration_ms") ?: obj.longField("durationMs") ?: 0L,
                    summary = obj.stringField("summary") ?: "",
                    integrationPlan = obj.stringField("integration_plan")
                        ?: obj.stringField("integrationPlan") ?: obj.stringField("plan") ?: ""
                )
            }

    fun parseArsenalHealth(jsonText: String): ArsenalHealth {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return ArsenalHealth()
        val root = try {
            Json.parseToJsonElement(trimmed) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return ArsenalHealth()
        val src = if (root["engines"] == null && root["result"] is JsonObject) {
            root["result"] as JsonObject
        } else {
            root
        }
        val engines = (src["engines"] as? JsonArray)?.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            ArsenalEngineStatus(
                name = obj.stringField("name") ?: "",
                ok = obj.boolField("ok") ?: false,
                ms = obj.numberField("ms") ?: 0.0,
                detail = obj.stringField("detail") ?: obj.stringField("error") ?: ""
            )
        } ?: emptyList()
        val healthy = src.intField("healthy") ?: engines.count { it.ok }
        val total = src.intField("total") ?: 8
        val ok = src.boolField("ok") ?: (total > 0 && healthy >= total)
        return ArsenalHealth(ok = ok, healthy = healthy, total = total, engines = engines)
    }

    /**
     * Parses arsenal/last_runs.json -> runs.feral.result (omega_arsenal.py
     * feral, persisted by _persist). Malformed/missing input yields the
     * safe empty FeralResult.
     */
    fun parseFeralResult(jsonText: String): FeralResult {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return FeralResult()
        val root = try {
            Json.parseToJsonElement(trimmed) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return FeralResult()
        val runs = root["runs"] as? JsonObject ?: return FeralResult()
        val record = runs["feral"] as? JsonObject ?: return FeralResult()
        val result = record["result"] as? JsonObject ?: return FeralResult()
        val winner = result["proven_winner"] as? JsonObject
        val leap = result["unasked_100x_leap"] as? JsonObject
        return FeralResult(
            ok = result.boolField("ok") ?: record.boolField("ok") ?: false,
            mode = result.stringField("mode") ?: "",
            provenWinnerGenerator = winner?.stringField("generator") ?: "",
            provenWinnerText = winner?.stringField("mechanism")
                ?: winner?.stringField("text") ?: "",
            unaskedTag = leap?.stringField("tag") ?: "",
            unaskedText = leap?.stringField("mechanism")
                ?: leap?.stringField("text") ?: "",
            firedCount = result.intField("fired_count") ?: 0
        )
    }

    /**
     * Decision-2 clipboard pre-screen verdict from last_runs.json
     * (omega_arsenal.py prescreen). Fail-open: malformed output, a missing
     * verdict, or a hash mismatch (a newer clip won the race) all keep the
     * clip — the local sensitive/gatekeeper fences already ran first.
     */
    fun parsePrescreenVerdict(jsonText: String, expectedHash: String): Boolean {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) return true
        val root = try {
            Json.parseToJsonElement(trimmed) as? JsonObject
        } catch (e: Exception) {
            return true
        } ?: return true
        val runs = root["runs"] as? JsonObject ?: return true
        val record = runs["prescreen"] as? JsonObject ?: return true
        val result = record["result"] as? JsonObject ?: return true
        if (result.stringField("text_hash") != expectedHash) return true
        return result.boolField("kept") ?: true
    }

    /** Battery guard: pause heavy background workers below 20% (unknown -1 never pauses). */
    fun isBatteryTooLow(levelPercent: Int): Boolean = levelPercent in 0..19

    /**
     * Parses arsenal/history.jsonl. Real kernel lines are
     * {"ts":..., "kind":..., "ok":..., "result": {...engine output...}}; flat
     * lines carrying engine/cmd + goal/topic/text/headline directly are also
     * accepted. Sorted newest-first, capped at 20, malformed lines skipped.
     */
    fun parseArsenalHistory(jsonl: String): List<ArsenalRun> =
        jsonlObjects(jsonl).map { obj ->
            val result = obj["result"] as? JsonObject
            val engine = obj.arcFirstString(result, "engine", "cmd", "kind") ?: "unknown"
            val headline = obj.arcFirstString(
                result, "goal", "topic", "text", "headline", "title", "label", "query", "path"
            ) ?: obj.arcFirstString(result, "verdict")
            ?: result?.arcSummaryText() ?: obj.arcSummaryText() ?: engine
            ArsenalRun(
                id = obj.arcFirstString(result, "id", "run_id") ?: "",
                engine = engine,
                ok = obj.boolField("ok") ?: result?.boolField("ok") ?: false,
                headline = headline,
                detail = arsenalDetail(obj, result, engine),
                ts = obj.numberField("ts") ?: obj.numberField("timestamp")
                    ?: result?.numberField("ts") ?: result?.numberField("timestamp") ?: 0.0
            )
        }.sortedByDescending { it.ts }.take(20)

    private fun arsenalDetail(obj: JsonObject, result: JsonObject?, engine: String): String {
        fun arcList(name: String): List<String> =
            ((result?.arcStringList(name) ?: emptyList()) + obj.arcStringList(name)).distinct()

        val snippets = mutableListOf<String>()
        val banned = arcList("banned_defaults") + arcList("banned_consensus")
        if (banned.isNotEmpty()) snippets += "banned: " + banned.take(3).joinToString("; ")
        val survivors = arcList("survivors")
        if (survivors.isNotEmpty()) snippets += "survivors: " + survivors.take(3).joinToString("; ")
        val posteriors = result?.arcPosteriors() ?: obj.arcPosteriors()
        if (!posteriors.isNullOrBlank()) snippets += "posteriors: $posteriors"
        val verdict = result?.stringField("verdict") ?: obj.stringField("verdict")
        if (!verdict.isNullOrBlank()) snippets += "verdict: $verdict"
        val claims = arcList("claims")
        if (claims.isNotEmpty()) snippets += "claims: " + claims.take(3).joinToString("; ")
        val summary = result?.arcSummaryText() ?: obj.arcSummaryText()
        if (!summary.isNullOrBlank()) snippets += "summary: $summary"
        val error = result?.stringField("error") ?: obj.stringField("error")
        if (!error.isNullOrBlank()) snippets += "error: $error"
        val topHypothesis = result?.stringField("top_hypothesis") ?: obj.stringField("top_hypothesis")
        if (!topHypothesis.isNullOrBlank()) snippets += "top: $topHypothesis"
        val answer = result?.stringField("answer") ?: obj.stringField("answer")
        if (!answer.isNullOrBlank()) snippets += "answer: " + answer.take(200)
        val firstTest = result?.stringField("first_48h_test") ?: obj.stringField("first_48h_test")
        if (!firstTest.isNullOrBlank()) snippets += "48h test: $firstTest"
        if (engine == "health") {
            val healthy = result?.intField("healthy") ?: obj.intField("healthy")
            val total = result?.intField("total") ?: obj.intField("total") ?: 8
            if (healthy != null && total > 0) snippets += "$healthy/$total online"
        }
        return snippets.joinToString(" · ")
    }

    private val WRAPPER_KEYS = listOf("items", "cards", "deals", "blueprints", "jobs", "candidates", "results", "data")

    /**
     * Lenient record extraction: a JSON array, a wrapper object
     * {"deals": [...]}, a single record object, or JSONL lines. Anything
     * malformed or blank yields an empty list, never a crash.
     */
    private fun objectList(json: String, recordKeys: Set<String>): List<JsonObject> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()
        val root = try {
            Json.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            return jsonlObjects(trimmed)
        }
        return when (root) {
            is JsonArray -> root.mapNotNull { it as? JsonObject }
            is JsonObject -> {
                val wrapped = WRAPPER_KEYS.firstNotNullOfOrNull { key ->
                    (root[key] as? JsonArray)?.mapNotNull { it as? JsonObject }
                }
                when {
                    wrapped != null -> wrapped
                    root.keys.any { it in recordKeys } -> listOf(root)
                    else -> emptyList()
                }
            }
            else -> emptyList()
        }
    }

    private fun jsonlObjects(text: String): List<JsonObject> =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
            try {
                Json.parseToJsonElement(line) as? JsonObject
            } catch (e: Exception) {
                null
            }
        }.toList()

    private fun JsonObject.stringField(name: String): String? {
        val prim = this[name] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }

    private fun JsonObject.intField(name: String): Int? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.intOrNull ?: prim.doubleOrNull?.toInt()
    }

    private fun JsonObject.longField(name: String): Long? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.doubleOrNull?.toLong()
    }

    private fun JsonObject.doubleField(name: String): Double? {
        val prim = this[name] as? JsonPrimitive ?: return null
        if (prim.isString) return null
        return prim.doubleOrNull
    }

    private fun JsonObject.boolField(name: String): Boolean? {
        val prim = this[name] as? JsonPrimitive ?: return null
        return when (prim.content.trim().lowercase(Locale.US)) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }

    private fun JsonObject.numberField(name: String): Double? {
        val prim = this[name] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content.trim().toDoubleOrNull() else prim.doubleOrNull
    }

    private fun JsonObject.arcFirstString(other: JsonObject?, vararg names: String): String? {
        for (name in names) {
            other?.stringField(name)?.takeIf { it.isNotBlank() }?.let { return it }
            stringField(name)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private fun JsonObject.arcStringList(name: String): List<String> {
        val element = this[name] ?: return emptyList()
        return when (element) {
            is JsonArray -> element.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.content.takeIf { it.isNotBlank() }
                    is JsonObject -> listOf(
                        "move", "label", "title", "name", "option", "text", "claim", "value", "mechanism"
                    ).firstNotNullOfOrNull { item.stringField(it)?.takeIf { s -> s.isNotBlank() } }
                    else -> null
                }
            }
            is JsonPrimitive -> if (element.isString) {
                listOf(element.content).filter { it.isNotBlank() }
            } else {
                emptyList()
            }
            else -> emptyList()
        }
    }

    private fun JsonObject.arcPosteriors(): String? =
        when (val element = this["posteriors"]) {
            is JsonObject -> element.entries.mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.doubleOrNull?.let { key to it }
            }.sortedByDescending { it.second }.take(3)
                .joinToString(", ") { (key, value) -> "$key=$value" }.takeIf { it.isNotBlank() }
            is JsonArray -> element.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val label = listOf("id", "label", "name", "hypothesis")
                    .firstNotNullOfOrNull { obj.stringField(it)?.takeIf { s -> s.isNotBlank() } }
                    ?: return@mapNotNull null
                val value = listOf("posterior", "p", "probability", "value", "prob")
                    .firstNotNullOfOrNull { obj.numberField(it) } ?: return@mapNotNull null
                "$label=$value"
            }.joinToString(", ").takeIf { it.isNotBlank() }
            is JsonPrimitive -> element.content.takeIf { element.isString && it.isNotBlank() }
            else -> null
        }

    private fun JsonObject.arcSummaryText(): String? =
        when (val element = this["summary"]) {
            is JsonPrimitive -> element.content.takeIf { element.isString && it.isNotBlank() }
            is JsonArray -> arcStringList("summary").joinToString("; ").takeIf { it.isNotBlank() }
            is JsonObject -> listOf("verdict", "text", "summary", "result", "detail")
                .firstNotNullOfOrNull { element.stringField(it)?.takeIf { s -> s.isNotBlank() } }
            else -> null
        }

    // ------------------------------------------------------------------ kernel command builders

    private fun env(paths: OmegaBridgePaths): String =
        "${OmegaBridge.envPrefix(paths)} OMEGA_SHARED_ROOT=${OmegaIntake.shellQuote(paths.sharedRoot.absolutePath)}"

    private fun script(paths: OmegaBridgePaths, name: String): String =
        OmegaIntake.shellQuote(File(paths.exocortexDir, name).absolutePath)

    private fun py(paths: OmegaBridgePaths, name: String, args: String): String =
        "${env(paths)} python3 ${script(paths, name)} $args".trimEnd()

    fun buildMindIngestCommand(
        paths: OmegaBridgePaths,
        source: String,
        pkg: String,
        text: String,
        url: String = "",
        dwellMs: Long = 5_000L
    ): String =
        py(
            paths, "mind_mirror.py",
            "ingest --source ${OmegaIntake.shellQuote(source)} --package ${OmegaIntake.shellQuote(pkg)} " +
                "--text ${OmegaIntake.shellQuote(text)} --url ${OmegaIntake.shellQuote(url)} --dwell-ms $dwellMs"
        )

    /** Distills the taste graph, then scouts repos spotted in the fresh events. */
    fun buildMindDistillAndScoutCommand(paths: OmegaBridgePaths): String {
        val mirror = script(paths, "mind_mirror.py")
        val prefix = env(paths)
        return "$prefix python3 $mirror distill && $prefix python3 $mirror scout"
    }

    fun buildDealScanCommand(paths: OmegaBridgePaths): String =
        py(paths, "deal_sniper.py", "scan")

    fun buildDealProofCommand(paths: OmegaBridgePaths, dealId: String): String =
        py(paths, "deal_sniper.py", "build-proof --deal-id ${OmegaIntake.shellQuote(dealId)}")

    /** Adds a pasted buyer post as a custom deal, then builds its live proof in the same run. */
    fun buildCustomDealProofCommand(paths: OmegaBridgePaths, title: String, body: String): String {
        val sniper = script(paths, "deal_sniper.py")
        val prefix = env(paths)
        return "$prefix python3 $sniper add-custom --title ${OmegaIntake.shellQuote(title)} " +
            "--body ${OmegaIntake.shellQuote(body)} && $prefix python3 $sniper build-proof " +
            "--title ${OmegaIntake.shellQuote(title)} --body ${OmegaIntake.shellQuote(body)}"
    }

    /** [verb] is "dismiss" or "mark-sent" (the strict human send gate stays in the UI). */
    fun buildDealStatusCommand(paths: OmegaBridgePaths, dealId: String, verb: String): String {
        val safeVerb = verb.trim().lowercase(Locale.US)
            .takeIf { it.matches(Regex("""[a-z][a-z\-]*""")) } ?: "dismiss"
        return py(paths, "deal_sniper.py", "$safeVerb --deal-id ${OmegaIntake.shellQuote(dealId)}")
    }

    fun buildNetcapRipCommand(paths: OmegaBridgePaths, flowsJsonPath: String, slug: String): String =
        py(
            paths, "netcap_ripper.py",
            "generate ${OmegaIntake.shellQuote(flowsJsonPath)} --slug ${OmegaIntake.shellQuote(slug)}"
        )

    fun buildVScreenEnqueueCommand(
        paths: OmegaBridgePaths,
        kind: String,
        targetPackage: String,
        goal: String
    ): String =
        py(
            paths, "vscreen_missions.py",
            "enqueue --kind ${OmegaIntake.shellQuote(kind)} " +
                "--target-package ${OmegaIntake.shellQuote(targetPackage)} --goal ${OmegaIntake.shellQuote(goal)}"
        )

    /** Records a finished Ghost Scout run against its enqueued job id (kernel `complete` subcommand). */
    fun buildVScreenCompleteCommand(
        paths: OmegaBridgePaths,
        jobId: String,
        itemsCaptured: Int,
        summary: String
    ): String =
        py(
            paths, "vscreen_missions.py",
            "complete ${OmegaIntake.shellQuote(jobId)} " +
                "--items-count ${itemsCaptured.coerceAtLeast(0)} --summary ${OmegaIntake.shellQuote(summary)}"
        )

    fun buildSleepRunCommand(paths: OmegaBridgePaths): String =
        py(paths, "self_evolve.py", "sleep-run")

    fun buildEvolutionActionCommand(paths: OmegaBridgePaths, candId: String, approve: Boolean): String =
        py(
            paths, "self_evolve.py",
            "${if (approve) "approve" else "reject"} --id ${OmegaIntake.shellQuote(candId)}"
        )

    fun buildArsenalHealthCommand(paths: OmegaBridgePaths): String =
        py(paths, "omega_arsenal.py", "health")

    fun buildArsenalApexCommand(paths: OmegaBridgePaths, goal: String, offline: Boolean = false): String {
        val base = py(paths, "omega_arsenal.py", "apex --goal ${OmegaIntake.shellQuote(goal)}")
        return if (offline) "$base --offline" else base
    }

    fun buildArsenalAlienCommand(paths: OmegaBridgePaths, goal: String, offline: Boolean = false): String {
        val base = py(paths, "omega_arsenal.py", "alien --goal ${OmegaIntake.shellQuote(goal)}")
        return if (offline) "$base --offline" else base
    }

    fun buildArsenalFeralCommand(paths: OmegaBridgePaths, goal: String, offline: Boolean = true): String {
        val base = py(paths, "omega_arsenal.py", "feral ${OmegaIntake.shellQuote(goal)}")
        return if (offline) "$base --offline" else base
    }

    fun buildArsenalBayesCommand(paths: OmegaBridgePaths, topic: String): String =
        py(paths, "omega_arsenal.py", "bayes --topic ${OmegaIntake.shellQuote(topic)}")

    fun buildArsenalVerifyCommand(paths: OmegaBridgePaths, text: String): String =
        py(paths, "omega_arsenal.py", "verify --text ${OmegaIntake.shellQuote(text)}")

    fun buildPrescreenCommand(paths: OmegaBridgePaths, text: String): String =
        py(paths, "omega_arsenal.py", "prescreen --text ${OmegaIntake.shellQuote(text)}")

    fun buildArsenalDecideCommand(paths: OmegaBridgePaths, mode: String): String {
        val safeMode = mode.trim().lowercase(Locale.US)
            .takeIf { it in setOf("eig", "sprt", "ergodicity", "conformal", "fermi") } ?: "eig"
        return py(paths, "omega_arsenal.py", "decide --mode $safeMode")
    }

    fun buildArsenalCrystalCommand(paths: OmegaBridgePaths): String =
        py(paths, "omega_arsenal.py", "crystal --action status")

    /** Full closed-loop OS sync: purify & distill Mind Mirror -> Scout repos/tools -> scan Deal-Sniper -> verify 4/4 Apex Arsenal. */
    fun buildSingularityConnectCommand(paths: OmegaBridgePaths, offline: Boolean = false): String {
        val base = py(paths, "singularity_hub.py", "connect")
        return if (offline) "$base --offline" else base
    }

    // ------------------------------------------------------------------ Observational Memory (Build #1)

    fun buildOmSyncCommand(paths: OmegaBridgePaths): String =
        py(paths, "observational_memory.py", "sync")

    fun buildOmReflectCommand(paths: OmegaBridgePaths, force: Boolean = true): String =
        py(paths, "observational_memory.py", if (force) "reflect --force" else "reflect")

    fun buildOmQueryCommand(paths: OmegaBridgePaths, query: String): String =
        py(paths, "observational_memory.py", "query --q ${OmegaIntake.shellQuote(query)}")

    fun buildOmObserveCommand(paths: OmegaBridgePaths, text: String): String =
        py(paths, "observational_memory.py", "observe --text ${OmegaIntake.shellQuote(text)}")

    // ------------------------------------------------- DeerFlow 2.0 Artifact Sandbox & Trajectory Diff (Build #2)

    fun buildSandboxStatusCommand(paths: OmegaBridgePaths): String =
        py(paths, "artifact_sandbox.py", "status")

    fun buildSandboxSelftestCommand(paths: OmegaBridgePaths): String =
        py(paths, "artifact_sandbox.py", "selftest")

    fun buildSandboxReplayCommand(paths: OmegaBridgePaths, runId: String, startStep: Int = 1): String =
        py(
            paths, "artifact_sandbox.py",
            "replay ${OmegaIntake.shellQuote(runId)} --start-step ${startStep.coerceAtLeast(1)}"
        )

    // -------------------------------------- Vibe-to-Spec Translator, Frustration Shield & Quota Floor Guard (Build #3)

    fun buildVibeTranslateCommand(paths: OmegaBridgePaths, vibeText: String): String =
        py(paths, "vibe_shield.py", "translate --text ${OmegaIntake.shellQuote(vibeText)}")

    fun buildVibeDetectCommand(paths: OmegaBridgePaths, text: String): String =
        py(paths, "vibe_shield.py", "detect --text ${OmegaIntake.shellQuote(text)}")

    fun buildQuotaGuardCommand(paths: OmegaBridgePaths, floorPct: Double = 5.0): String =
        py(
            paths, "vibe_shield.py",
            String.format(Locale.US, "quota --floor %.1f", floorPct.coerceIn(1.0, 50.0))
        )

    /**
     * Lenient parser for vibe_shield.py quota output, e.g.
     * {"action":"FORCE_FREE_POOL","min_remaining_pct":4.2,"floor_pct":5.0,
     *  "allow_sparing_neon":false} or the ALLOW_NEON equivalent. CamelCase
     * aliases are accepted; a "result" wrapper is unwrapped. Malformed or
     * empty input falls back to the safe default [QuotaGuardStatus], never
     * throws.
     */
    fun parseQuotaGuardJson(rawJson: String): QuotaGuardStatus {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return QuotaGuardStatus()
        val root = try {
            Json.parseToJsonElement(trimmed) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return QuotaGuardStatus()
        val src = if (root["action"] == null && root["result"] is JsonObject) {
            root["result"] as JsonObject
        } else {
            root
        }
        val action = (src.stringField("action") ?: src.stringField("verdict")
            ?: src.stringField("decision") ?: "ALLOW_NEON")
            .trim().uppercase(Locale.US).takeIf { it.isNotEmpty() } ?: "ALLOW_NEON"
        val minRemainingPct = src.numberField("min_remaining_pct")
            ?: src.numberField("minRemainingPct")
            ?: src.numberField("min_remaining")
            ?: src.numberField("minRemaining")
            ?: src.numberField("remaining_pct")
            ?: src.numberField("remainingPct")
        val floorPct = src.numberField("floor_pct")
            ?: src.numberField("floorPct")
            ?: src.numberField("floor")
            ?: 5.0
        val allowSparingNeon = src.boolField("allow_sparing_neon")
            ?: src.boolField("allowSparingNeon")
            ?: (action != "FORCE_FREE_POOL" && action != "FORCE_FREE")
        return QuotaGuardStatus(
            action = action,
            minRemainingPct = minRemainingPct,
            floorPct = floorPct,
            allowSparingNeon = allowSparingNeon
        )
    }
}
