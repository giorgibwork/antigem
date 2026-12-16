package ai.antigem.data.singularity

import ai.antigem.data.intake.OmegaBridge
import ai.antigem.data.intake.OmegaBridgePaths
import ai.antigem.data.intake.OmegaIntake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OmegaSingularityTest {

    private fun withPaths(block: (OmegaBridgePaths) -> Unit) {
        val home = Files.createTempDirectory("singularity-home").toFile()
        val vault = Files.createTempDirectory("singularity-vault").toFile()
        try {
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")
            block(OmegaBridge.resolve(home, vault))
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    // ---------------------------------------------------------------- constants & allowlist

    @Test fun constantsMatchSpec() {
        assertEquals(4_000L, OmegaSingularityContract.MIN_DWELL_MS)
        assertEquals(45_000L, OmegaSingularityContract.MAX_DWELL_MS)
        assertEquals(6_000L, OmegaSingularityContract.AUTO_SCOUT_DWELL_MS)
        assertEquals(1_400, OmegaSingularityContract.MAX_MIND_MODEL_CHARS)
        assertTrue("com.twitter.android" in OmegaSingularityContract.ALLOWLIST_PACKAGES)
        assertTrue("com.zhiliaoapp.musically" in OmegaSingularityContract.ALLOWLIST_PACKAGES)
        assertTrue("com.ss.android.ugc.trill" in OmegaSingularityContract.ALLOWLIST_PACKAGES)
        assertEquals(14, OmegaSingularityContract.ALLOWLIST_PACKAGES.size)
    }

    @Test fun allowlistAllowsXChromeRedditYoutubeAndTikTok() {
        for (pkg in listOf(
            "com.twitter.android", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
            "com.android.chrome", "com.reddit.frontpage",
            "com.google.android.youtube", "com.brave.browser", "org.mozilla.firefox", "com.linkedin.android"
        )) {
            assertTrue("$pkg should be allowed", OmegaSingularityContract.isScrollPackageAllowed(pkg))
        }
    }

    @Test fun allowlistBlocksBankingAndWalletApps() {
        for (pkg in listOf(
            "com.tbcbank.mobile", "ge.bank.mobile", "com.binaries.bankapp", "com.paypal.android.p2pmobile",
            "com.revolut.android", "com.wise.multiplatform", "com.binance.dev"
        )) {
            assertTrue("$pkg should be blocked", OmegaSingularityContract.isPackageBlocked(pkg))
            assertFalse("$pkg should not be scroll-allowed", OmegaSingularityContract.isScrollPackageAllowed(pkg))
        }
    }

    @Test fun allowlistIncludesUnblockedApps() {
        for (pkg in listOf(
            "com.whatsapp", "org.telegram.messenger", "com.discord",
            "com.github.android", "md.obsidian"
        )) {
            assertFalse("$pkg should not be blocked", OmegaSingularityContract.isPackageBlocked(pkg))
            assertTrue("$pkg should be scroll-allowed", OmegaSingularityContract.isScrollPackageAllowed(pkg))
        }
    }

    @Test fun allowlistBlocksPasswordManagersKeyguardSystemUiAndSettings() {
        for (pkg in listOf(
            "com.x8bit.bitwarden", "com.onepassword.android", "com.kot.Keeperx",
            "com.android.systemui", "com.android.settings", "com.samsung.android.keyguard"
        )) {
            assertFalse("$pkg should not be scroll-allowed", OmegaSingularityContract.isScrollPackageAllowed(pkg))
        }
        assertTrue(OmegaSingularityContract.isPackageBlocked("com.android.settings"))
        assertTrue(OmegaSingularityContract.isPackageBlocked("com.android.systemui"))
    }

    @Test fun allowlistRejectsUnknownPackagesAndBlank() {
        assertFalse(OmegaSingularityContract.isScrollPackageAllowed("com.example.unknown"))
        assertFalse(OmegaSingularityContract.isScrollPackageAllowed(""))
        assertFalse(OmegaSingularityContract.isPackageBlocked(""))
    }

    @Test fun packageChecksAreCaseInsensitive() {
        assertTrue(OmegaSingularityContract.isPackageBlocked("COM.TBCBANK.MOBILE"))
        assertFalse(OmegaSingularityContract.isScrollPackageAllowed("COM.TBCBANK.MOBILE"))
        assertTrue(OmegaSingularityContract.isScrollPackageAllowed("COM.TWITTER.ANDROID"))
    }

    @Test fun customAllowlistIsRespected() {
        val custom = setOf("com.example.reader")
        assertTrue(OmegaSingularityContract.isScrollPackageAllowed("com.example.reader", custom))
        assertFalse(OmegaSingularityContract.isScrollPackageAllowed("com.twitter.android", custom))
        // The hard blocklist wins even over a custom allowlist.
        assertFalse(OmegaSingularityContract.isScrollPackageAllowed("com.tbcbank.mobile", setOf("com.tbcbank.mobile")))
    }

    // ---------------------------------------------------------------- sensitive fence

    @Test fun sensitiveDetectsOpenAiKey() {
        assertNotNull(
            OmegaSingularityContract.detectSensitiveReason(
                "deploying with sk-proj-abcdefghijklmnopqrstuvwxyz1234567890 today"
            )
        )
    }

    @Test fun sensitiveDetectsGithubTokens() {
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("ghp_" + "1234567890abcdefghij"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("gho_1234567890abcdefghij"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("ghu_1234567890abcdefghij"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("github_pat_11ABCDEFG0aBcDeFgHiJkL"))
    }

    @Test fun sensitiveDetectsGoogleAndApifyKeys() {
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("AIza" + "SyD1234567890abcdefghij12"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("apify_api_abcdef1234567890abcd"))
    }

    @Test fun sensitiveDetectsPrivateKeyAndBearerToken() {
        assertNotNull(
            OmegaSingularityContract.detectSensitiveReason("-----BEGIN RSA PRIVATE KEY----- abcdef")
        )
        assertNotNull(
            OmegaSingularityContract.detectSensitiveReason("Authorization: Bearer abcdefghijklmnopqrstuvwx123456")
        )
    }

    @Test fun sensitiveDetectsOtpShortAndMentionedCodes() {
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("Your verification code is 483920"))
        assertNotNull(
            OmegaSingularityContract.detectSensitiveReason(
                "Please enter the otp we just sent you to finish signing in right now 739201"
            )
        )
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("482916"))
    }

    @Test fun sensitiveDetectsCreditCardsWithAndWithoutSeparators() {
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("card 4111 1111 1111 1111 expires soon ok"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("4111111111111111"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("pay with 5500-0055-5555-5559 today please"))
    }

    @Test fun sensitiveDetectsIban() {
        assertEquals(
            "iban",
            OmegaSingularityContract.detectSensitiveReason("send it to GB29NWBK60161331926819 please")
        )
    }

    @Test fun sensitiveDetectsPasswordAssignment() {
        assertEquals(
            "password_assignment",
            OmegaSingularityContract.detectSensitiveReason("password=hunter2")
        )
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("Password: correct horse battery"))
        assertNotNull(OmegaSingularityContract.detectSensitiveReason("passwd = s3cret-value"))
    }

    @Test fun sensitiveAllowsNormalAiTweetAndRepoText() {
        assertNull(
            OmegaSingularityContract.detectSensitiveReason(
                "Check this amazing tool for android agents at github.com/someone/awesome and tell me what you think"
            )
        )
        assertNull(
            OmegaSingularityContract.detectSensitiveReason(
                "Stocks were calm today while the market waited for the central bank announcement this afternoon"
            )
        )
        assertNull(OmegaSingularityContract.detectSensitiveReason(""))
        assertNull(OmegaSingularityContract.detectSensitiveReason("   "))
    }

    // ---------------------------------------------------------------- dwell

    @Test fun dwellBelowMinimumReturnsNull() {
        assertNull(OmegaSingularityContract.clampDwellMs(0L))
        assertNull(OmegaSingularityContract.clampDwellMs(3_999L))
        assertNull(OmegaSingularityContract.clampDwellMs(-5L))
    }

    @Test fun dwellInsideRangeIsExactAndAboveRangeClamps() {
        assertEquals(4_000L, OmegaSingularityContract.clampDwellMs(4_000L))
        assertEquals(12_500L, OmegaSingularityContract.clampDwellMs(12_500L))
        assertEquals(45_000L, OmegaSingularityContract.clampDwellMs(45_000L))
        assertEquals(45_000L, OmegaSingularityContract.clampDwellMs(90_000L))
    }

    // ---------------------------------------------------------------- Tier-0 gatekeeper

    @Test fun classifyRepoSignal() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "Spotted github.com/someone/coolrepo — a tiny tool worth watching closely today", "scroll", 8_000L
        )
        assertTrue(verdict.keep)
        assertEquals("REPO", verdict.category)
        assertTrue(verdict.score > 0)
    }

    @Test fun classifyMoneyBuyerSignal() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "[hiring] Looking for a developer to build this for us, budget $500, paying promptly for freelance work",
            "clipboard", 10_000L
        )
        assertTrue(verdict.keep)
        assertEquals("MONEY_BUYER", verdict.category)
    }

    @Test fun classifyAiTechSignal() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "This benchmark compares every llm agent harness on android with its mcp prompt and accessibility stack",
            "scroll", 6_000L
        )
        assertTrue(verdict.keep)
        assertEquals("AI_TECH", verdict.category)
    }

    @Test fun classifyShortTextIsNoise() {
        val verdict = OmegaSingularityContract.classifyLocally("nice lol", "scroll")
        assertFalse(verdict.keep)
        assertEquals("NOISE", verdict.category)
        assertEquals(0, verdict.score)
    }

    @Test fun classifySensitiveTextIsBlocked() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "here is my key " + "sk-" + "abcdefghijklmnopqrstuvwxyz0123456789 for testing purposes today", "clipboard"
        )
        assertFalse(verdict.keep)
        assertEquals("BLOCKED", verdict.category)
        assertEquals(0, verdict.score)
    }

    @Test fun classifyLongGenericTextIsGeneral() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "The morning light fell across the quiet street while people walked their dogs and drank their coffee slowly",
            "scroll"
        )
        assertTrue(verdict.keep)
        assertEquals("GENERAL", verdict.category)
    }

    // ---------------------------------------------------------------- mind model context

    @Test fun formatMindModelTruncatesAt1400Chars() {
        val formatted = OmegaSingularityContract.formatMindModelContext("a".repeat(2_000))
        assertEquals(1_400, formatted?.length)
        assertEquals("a".repeat(1_400), formatted)
    }

    @Test fun formatMindModelBlankReturnsNullAndTrims() {
        assertNull(OmegaSingularityContract.formatMindModelContext(""))
        assertNull(OmegaSingularityContract.formatMindModelContext("   \n\t  "))
        assertEquals("# Mind", OmegaSingularityContract.formatMindModelContext("  # Mind  \n"))
    }

    @Test fun textHashIsDeterministicAndWhitespaceNormalized() {
        val a = OmegaSingularityContract.textHash("Hello   brave\nnew world")
        val b = OmegaSingularityContract.textHash("hello brave new world")
        assertEquals(a, b)
        assertEquals(64, a.length)
        assertNotEquals(a, OmegaSingularityContract.textHash("something else entirely"))
    }

    // ---------------------------------------------------------------- parsers

    @Test fun parseScoutCardsJsonlSkipsBlankAndMalformedLines() {
        val jsonl = """
            {"id":"c1","repo":"foo/bar","verdict":"HIGH_SIGNAL","stars":512,"summary":"tiny scraper","url":"https://github.com/foo/bar","ts":1700000000.5}
            {"bad json
            {"id":"c2","repo":"baz/qux","verdict":"UNVERIFIED_OFFLINE","stars":null,"description":"no net","url":"https://github.com/baz/qux","created_ts":1700000060.0}
        """.trimIndent()
        val cards = OmegaSingularityContract.parseScoutCards(jsonl)
        assertEquals(2, cards.size)
        assertEquals("c1", cards[0].id)
        assertEquals("foo/bar", cards[0].repo)
        assertEquals("HIGH_SIGNAL", cards[0].verdict)
        assertEquals(512, cards[0].stars)
        assertEquals("tiny scraper", cards[0].summary)
        assertEquals(1_700_000_000.5, cards[0].ts, 0.001)
        assertEquals("baz/qux", cards[1].repo)
        assertNull(cards[1].stars)
        assertEquals("no net", cards[1].summary)
        assertEquals(1_700_000_060.0, cards[1].ts, 0.001)
    }

    @Test fun parseScoutCardsSingleLineAndEmptyInputs() {
        val single = OmegaSingularityContract.parseScoutCards(
            """{"id":"only","repo":"a/b","verdict":"WATCH","stars":7}"""
        )
        assertEquals(1, single.size)
        assertEquals("a/b", single[0].repo)
        assertEquals(7, single[0].stars)
        assertTrue(OmegaSingularityContract.parseScoutCards("").isEmpty())
        assertTrue(OmegaSingularityContract.parseScoutCards("not json").isEmpty())
        assertTrue(OmegaSingularityContract.parseScoutCards("[]").isEmpty())
        assertTrue(OmegaSingularityContract.parseScoutCards("{}").isEmpty())
    }

    @Test fun parseDealsArrayWithSnakeCaseAliases() {
        val json = """
            [{"id":"d1","title":"Need a scraper","source":"reddit","lane":"lead-gen","score":87,
              "budget_hint":"$300","status":"proof_ready","url":"https://example.com/post",
              "reply_draft":"line1\nline2\nline3","demo_path":"/tmp/demo1"},
             {"id":"d2","title":"Shop scraper","score":41,"status":"scanned"}]
        """.trimIndent()
        val deals = OmegaSingularityContract.parseDeals(json)
        assertEquals(2, deals.size)
        assertEquals("d1", deals[0].id)
        assertEquals("Need a scraper", deals[0].title)
        assertEquals("reddit", deals[0].source)
        assertEquals("lead-gen", deals[0].lane)
        assertEquals(87, deals[0].score)
        assertEquals("$300", deals[0].budgetHint)
        assertEquals("proof_ready", deals[0].status)
        assertEquals("line1\nline2\nline3", deals[0].replyDraft)
        assertEquals("/tmp/demo1", deals[0].demoPath)
        assertEquals("", deals[1].budgetHint)
        assertEquals("", deals[1].replyDraft)
    }

    @Test fun parseDealsWrapperObjectAndMalformedInputs() {
        val wrapped = OmegaSingularityContract.parseDeals("""{"deals":[{"id":"d9","title":"Wrapped"}]}""")
        assertEquals(1, wrapped.size)
        assertEquals("d9", wrapped[0].id)
        assertTrue(OmegaSingularityContract.parseDeals("").isEmpty())
        assertTrue(OmegaSingularityContract.parseDeals("garbage\n{bad").isEmpty())
        assertTrue(OmegaSingularityContract.parseDeals("{}").isEmpty())
        assertTrue(OmegaSingularityContract.parseDeals("""{"nope":1}""").isEmpty())
    }

    @Test fun parseBlueprintsArray() {
        val json = """
            [{"slug":"acme-api","host":"api.acme.test","endpoint":"/v1/items","method":"GET","score":92,
              "scraper_path":"/out/acme-api/scraper.py","actor_dir":"/out/acme-api/apify_actor","created_ts":1700000000.0}]
        """.trimIndent()
        val blueprints = OmegaSingularityContract.parseBlueprints(json)
        assertEquals(1, blueprints.size)
        assertEquals("acme-api", blueprints[0].slug)
        assertEquals("api.acme.test", blueprints[0].host)
        assertEquals("/v1/items", blueprints[0].endpoint)
        assertEquals("GET", blueprints[0].method)
        assertEquals(92, blueprints[0].score)
        assertEquals("/out/acme-api/scraper.py", blueprints[0].scraperPath)
        assertEquals("/out/acme-api/apify_actor", blueprints[0].actorDir)
        assertEquals(1_700_000_000.0, blueprints[0].createdTs, 0.001)
        assertTrue(OmegaSingularityContract.parseBlueprints("").isEmpty())
        assertTrue(OmegaSingularityContract.parseBlueprints("nope").isEmpty())
    }

    @Test fun parseVScreenJobsArray() {
        val json = """
            [{"id":"j1","kind":"scroll","target_package":"com.twitter.android","goal":"scout repos",
              "status":"queued","items_captured":0,"summary":""},
             {"id":"j2","kind":"browse","targetPackage":"com.android.chrome","goal":"buyer scan",
              "status":"done","itemsCaptured":12,"summary":"12 cards"}]
        """.trimIndent()
        val jobs = OmegaSingularityContract.parseVScreenJobs(json)
        assertEquals(2, jobs.size)
        assertEquals("scroll", jobs[0].kind)
        assertEquals("com.twitter.android", jobs[0].targetPackage)
        assertEquals("scout repos", jobs[0].goal)
        assertEquals("com.android.chrome", jobs[1].targetPackage)
        assertEquals(12, jobs[1].itemsCaptured)
        assertTrue(OmegaSingularityContract.parseVScreenJobs("").isEmpty())
        assertTrue(OmegaSingularityContract.parseVScreenJobs("[]").isEmpty())
    }

    @Test fun parseEvolutionCandidatesArray() {
        val json = """
            [{"id":"e1","name":"faster-distill","source_url":"https://github.com/x/y","verdict":"PASS",
              "status":"STAGED_FOR_APPROVAL","tests_passed":14,"duration_ms":4820,
              "summary":"verified","integration_plan":"patch mind_mirror.py distill()"}]
        """.trimIndent()
        val candidates = OmegaSingularityContract.parseEvolutionCandidates(json)
        assertEquals(1, candidates.size)
        assertEquals("e1", candidates[0].id)
        assertEquals("faster-distill", candidates[0].name)
        assertEquals("https://github.com/x/y", candidates[0].sourceUrl)
        assertEquals("PASS", candidates[0].verdict)
        assertEquals("STAGED_FOR_APPROVAL", candidates[0].status)
        assertEquals(14, candidates[0].testsPassed)
        assertEquals(4_820L, candidates[0].durationMs)
        assertEquals("patch mind_mirror.py distill()", candidates[0].integrationPlan)
        assertTrue(OmegaSingularityContract.parseEvolutionCandidates("not json").isEmpty())
    }

    @Test fun parsersTolerateMissingFieldsWithDefaults() {
        val scout = OmegaSingularityContract.parseScoutCards("""[{"repo":"only/repo"}]""")
        assertEquals(1, scout.size)
        assertEquals("only/repo", scout[0].repo)
        assertEquals("", scout[0].verdict)
        assertNull(scout[0].stars)
        assertEquals(0.0, scout[0].ts, 0.001)

        val deal = OmegaSingularityContract.parseDeals("""[{"id":"dx"}]""")
        assertEquals(1, deal.size)
        assertEquals(0, deal[0].score)
        assertEquals("", deal[0].title)

        val job = OmegaSingularityContract.parseVScreenJobs("""{"jobs":[{"id":"j9"}]}""")
        assertEquals(1, job.size)
        assertEquals(0, job[0].itemsCaptured)
    }

    // ---------------------------------------------------------------- paths

    @Test fun pathHelpersPointUnderSharedRoot() = withPaths { paths ->
        assertEquals(File(paths.sharedRoot, "mind/events.jsonl"), OmegaSingularityContract.mindEventsFile(paths))
        assertEquals(File(paths.sharedRoot, "mind/MIND_MODEL.md"), OmegaSingularityContract.mindModelFile(paths))
        assertEquals(File(paths.sharedRoot, "mind/scout_cards.jsonl"), OmegaSingularityContract.scoutCardsFile(paths))
        assertEquals("deals.json", OmegaSingularityContract.dealsFile(paths).name)
        assertEquals("blueprints.json", OmegaSingularityContract.ripperBlueprintsFile(paths).name)
        assertEquals("netcap_exports", OmegaSingularityContract.netcapExportsDir(paths).name)
        assertTrue(OmegaSingularityContract.vscreenJobsFile(paths).absolutePath.startsWith(paths.sharedRoot.absolutePath))
        assertTrue(OmegaSingularityContract.evolutionCandidatesFile(paths).absolutePath.startsWith(paths.sharedRoot.absolutePath))
        assertTrue(OmegaSingularityContract.singularityStatusFile(paths).absolutePath.startsWith(paths.sharedRoot.absolutePath))
    }

    // ---------------------------------------------------------------- command builders

    @Test fun mindIngestCommandQuotesEveryArgument() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildMindIngestCommand(
            paths, "scroll", "com.twitter.android", "it's a cool repo", "https://github.com/a/b", 6_000L
        )
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "mind_mirror.py").absolutePath)))
        assertTrue(cmd.contains(" ingest --source 'scroll' --package 'com.twitter.android'"))
        assertTrue(cmd.contains("--text " + OmegaIntake.shellQuote("it's a cool repo")))
        assertTrue(cmd.contains("--url 'https://github.com/a/b'"))
        assertTrue(cmd.contains("--dwell-ms 6000"))
    }

    @Test fun mindDistillAndScoutCommandChainsBothSteps() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildMindDistillAndScoutCommand(paths)
        assertTrue(cmd.contains("mind_mirror.py' distill &&"))
        assertTrue(cmd.contains("mind_mirror.py' scout"))
        assertEquals(2, cmd.split("mind_mirror.py").size - 1)
    }

    @Test fun dealScanAndProofCommands() = withPaths { paths ->
        val scan = OmegaSingularityContract.buildDealScanCommand(paths)
        assertTrue(scan.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "deal_sniper.py").absolutePath)))
        assertTrue(scan.contains(" scan"))
        val proof = OmegaSingularityContract.buildDealProofCommand(paths, "deal-42")
        assertTrue(proof.contains(" build-proof --deal-id 'deal-42'"))
    }

    @Test fun customDealProofCommandAddsThenBuilds() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildCustomDealProofCommand(
            paths, "[hiring] need scraper", "Buyer wants leads, budget $300"
        )
        assertTrue(cmd.contains(" add-custom --title '[hiring] need scraper'"))
        assertTrue(cmd.contains("--body 'Buyer wants leads, budget $300'"))
        assertTrue(cmd.contains("&&"))
        assertTrue(cmd.contains(" build-proof --title '[hiring] need scraper'"))
    }

    @Test fun dealStatusCommandsDismissAndMarkSent() = withPaths { paths ->
        val dismiss = OmegaSingularityContract.buildDealStatusCommand(paths, "d1", "dismiss")
        assertTrue(dismiss.contains(" dismiss --deal-id 'd1'"))
        val sent = OmegaSingularityContract.buildDealStatusCommand(paths, "d1", "mark-sent")
        assertTrue(sent.contains(" mark-sent --deal-id 'd1'"))
    }

    @Test fun netcapRipCommandGenerateWithQuotedPathAndSlug() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildNetcapRipCommand(
            paths, "/tmp/my flows/session 1.json", "acme-api"
        )
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "netcap_ripper.py").absolutePath)))
        assertTrue(cmd.contains(" generate '/tmp/my flows/session 1.json' --slug 'acme-api'"))
    }

    @Test fun vscreenEnqueueCommandQuotesGoal() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildVScreenEnqueueCommand(
            paths, "scroll", "com.reddit.frontpage", "find buyer posts, don't buy anything"
        )
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "vscreen_missions.py").absolutePath)))
        assertTrue(cmd.contains(" enqueue --kind 'scroll' --target-package 'com.reddit.frontpage'"))
        assertTrue(cmd.contains("--goal " + OmegaIntake.shellQuote("find buyer posts, don't buy anything")))
        assertTrue(cmd.contains("'\\''"))
    }

    @Test fun sleepAndEvolutionCommands() = withPaths { paths ->
        val sleep = OmegaSingularityContract.buildSleepRunCommand(paths)
        assertTrue(sleep.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "self_evolve.py").absolutePath)))
        assertTrue(sleep.contains(" sleep-run"))
        val approve = OmegaSingularityContract.buildEvolutionActionCommand(paths, "e7", true)
        assertTrue(approve.contains(" approve --id 'e7'"))
        val reject = OmegaSingularityContract.buildEvolutionActionCommand(paths, "e7", false)
        assertTrue(reject.contains(" reject --id 'e7'"))
    }

    @Test fun everyBuilderStartsWithBridgeEnvPrefix() = withPaths { paths ->
        val env = OmegaBridge.envPrefix(paths)
        val commands = listOf(
            OmegaSingularityContract.buildMindIngestCommand(paths, "scroll", "com.twitter.android", "hello there world"),
            OmegaSingularityContract.buildMindDistillAndScoutCommand(paths),
            OmegaSingularityContract.buildDealScanCommand(paths),
            OmegaSingularityContract.buildDealProofCommand(paths, "d1"),
            OmegaSingularityContract.buildCustomDealProofCommand(paths, "t", "b"),
            OmegaSingularityContract.buildDealStatusCommand(paths, "d1", "dismiss"),
            OmegaSingularityContract.buildNetcapRipCommand(paths, "/tmp/f.json", "slug"),
            OmegaSingularityContract.buildVScreenEnqueueCommand(paths, "scroll", "com.android.chrome", "goal"),
            OmegaSingularityContract.buildSleepRunCommand(paths),
            OmegaSingularityContract.buildEvolutionActionCommand(paths, "e1", true),
            OmegaSingularityContract.buildEvolutionActionCommand(paths, "e1", false)
        )
        commands.forEach { cmd -> assertTrue("missing env prefix: $cmd", cmd.startsWith(env)) }
        commands.forEach { cmd -> assertTrue("missing shared root: $cmd", cmd.contains("OMEGA_SHARED_ROOT=")) }
    }

    // ---------------------------------------------------------------- arsenal contract (Stage B2)

    @Test fun arsenalPathHelpersPointUnderSharedRoot() = withPaths { paths ->
        assertEquals(
            File(paths.sharedRoot, "arsenal/health.json"),
            OmegaSingularityContract.arsenalHealthFile(paths)
        )
        assertEquals(
            File(paths.sharedRoot, "arsenal/history.jsonl"),
            OmegaSingularityContract.arsenalHistoryFile(paths)
        )
    }

    @Test fun parseArsenalHealthValidEightOfEight() {
        val json = """
            {"ok":true,"healthy":8,"total":8,"ts":1700000000.0,"engines":[
              {"name":"alien_space","ok":true,"ms":12.345,"detail":"axes=6 banned=4"},
              {"name":"bayesian_engine","ok":true,"ms":3.0,"detail":"top=H1"},
              {"name":"decision_engines","ok":true,"ms":1.0,"detail":"eig_best=t1"},
              {"name":"veriharness","ok":true,"ms":2.0,"detail":"claims=1"},
              {"name":"rlm_engine","ok":true,"ms":4.0,"detail":"chunks=1"},
              {"name":"prm_harness","ok":true,"ms":5.0,"detail":"verdict=PASS"},
              {"name":"context_fold","ok":true,"ms":6.0,"detail":"ratio=0.5"},
              {"name":"skill_crystal","ok":true,"ms":7.0,"detail":"hits=1"}
            ]}
        """.trimIndent()
        val health = OmegaSingularityContract.parseArsenalHealth(json)
        assertTrue(health.ok)
        assertEquals(8, health.healthy)
        assertEquals(8, health.total)
        assertEquals(8, health.engines.size)
        assertEquals(
            listOf(
                "alien_space", "bayesian_engine", "decision_engines", "veriharness",
                "rlm_engine", "prm_harness", "context_fold", "skill_crystal"
            ),
            health.engines.map { it.name }
        )
        assertTrue(health.engines.all { it.ok })
        assertEquals(12.345, health.engines[0].ms, 0.001)
        assertEquals("axes=6 banned=4", health.engines[0].detail)
    }

    @Test fun parseArsenalHealthPartialWithErrorDetail() {
        val json = """{"ok":false,"healthy":1,"total":8,"engines":[
            {"name":"alien_space","ok":true,"ms":1.5,"detail":"axes=6"},
            {"name":"veriharness","ok":false,"error":"RuntimeError: boom"}
        ]}"""
        val health = OmegaSingularityContract.parseArsenalHealth(json)
        assertFalse(health.ok)
        assertEquals(1, health.healthy)
        assertEquals(8, health.total)
        assertEquals(2, health.engines.size)
        assertTrue(health.engines[0].ok)
        assertEquals(1.5, health.engines[0].ms, 0.001)
        assertFalse(health.engines[1].ok)
        assertEquals("RuntimeError: boom", health.engines[1].detail)
        assertEquals(0.0, health.engines[1].ms, 0.001)
    }

    @Test fun parseArsenalHealthMalformedAndEmptyNeverThrow() {
        for (input in listOf("", "   ", "not json", "{bad", "[]", "{}")) {
            val health = OmegaSingularityContract.parseArsenalHealth(input)
            assertFalse("ok for '$input'", health.ok)
            assertEquals("healthy for '$input'", 0, health.healthy)
            assertEquals("total for '$input'", 8, health.total)
            assertTrue("engines for '$input'", health.engines.isEmpty())
        }
    }

    @Test fun parseArsenalHistoryValidMultiEngineNewestFirst() {
        val jsonl = """
            {"engine":"verify","cmd":"verify","ok":true,"text":"All 12 tests pass in 30 ms","claims":["12 tests pass in 30 ms"],"ts":100.0}
            {"engine":"bayes","ok":true,"topic":"ship feature vs wait","posteriors":{"H1":0.7,"H2":0.3},"ts":200.0}
            {"ts":300.0,"kind":"alien","ok":true,"result":{"ok":true,"goal":"launch scraper service","banned_consensus":["sell courses"],"survivors":[{"move":"podcast tour","mechanism":"borrow trust"}]}}
        """.trimIndent()
        val runs = OmegaSingularityContract.parseArsenalHistory(jsonl)
        assertEquals(3, runs.size)
        assertEquals(listOf("alien", "bayes", "verify"), runs.map { it.engine })
        assertEquals(300.0, runs[0].ts, 0.001)
        assertTrue(runs[0].ok)
        assertEquals("launch scraper service", runs[0].headline)
        assertTrue(runs[0].detail.contains("sell courses"))
        assertTrue(runs[0].detail.contains("podcast tour"))
        assertEquals("ship feature vs wait", runs[1].headline)
        assertTrue(runs[1].detail.contains("H1=0.7"))
        assertEquals("", runs[1].id)
        assertEquals("All 12 tests pass in 30 ms", runs[2].headline)
        assertTrue(runs[2].detail.contains("12 tests pass in 30 ms"))
    }

    @Test fun parseArsenalHistorySkipsMalformedLinesAndCapsAtTwenty() {
        val valid = (0..24).joinToString("\n") { i ->
            """{"engine":"decide","ok":true,"ts":$i,"verdict":"v$i"}"""
        }
        val runs = OmegaSingularityContract.parseArsenalHistory("{bad json\n\n$valid\nnot json")
        assertEquals(20, runs.size)
        assertEquals(24.0, runs.first().ts, 0.001)
        assertEquals("v24", runs.first().headline)
        assertTrue(runs.first().detail.contains("verdict: v24"))
        assertEquals(5.0, runs.last().ts, 0.001)
        assertTrue(OmegaSingularityContract.parseArsenalHistory("").isEmpty())
        assertTrue(OmegaSingularityContract.parseArsenalHistory("{bad\nnope").isEmpty())
    }

    @Test fun parseArsenalHistoryFlatAliasesVerdictAndSummary() {
        val jsonl = """
            {"cmd":"decide","ok":true,"headline":"Should we ship?","verdict":"PASS-ish","ts":30}
            {"kind":"crystal","ok":false,"text":"decision-1 claim","summary":"3 seed crystals hit","ts":20}
            {"engine":"alien","ok":true,"goal":"win a tender","banned_defaults":["buy ads"],"ts":10}
        """.trimIndent()
        val runs = OmegaSingularityContract.parseArsenalHistory(jsonl)
        assertEquals(listOf("decide", "crystal", "alien"), runs.map { it.engine })
        assertEquals("Should we ship?", runs[0].headline)
        assertTrue(runs[0].detail.contains("PASS-ish"))
        assertFalse(runs[1].ok)
        assertEquals("decision-1 claim", runs[1].headline)
        assertTrue(runs[1].detail.contains("3 seed crystals hit"))
        assertEquals("win a tender", runs[2].headline)
        assertTrue(runs[2].detail.contains("banned: buy ads"))
    }

    @Test fun arsenalHealthCommandRunsHealthSubcommand() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildArsenalHealthCommand(paths)
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "omega_arsenal.py").absolutePath)))
        assertTrue(cmd.endsWith(" health"))
        assertFalse(cmd.contains("--goal"))
    }

    @Test fun arsenalAlienCommandOnlineAndOfflineWithQuoting() = withPaths { paths ->
        val online = OmegaSingularityContract.buildArsenalAlienCommand(paths, "it's a remote coup")
        assertTrue(online.contains(" alien --goal " + OmegaIntake.shellQuote("it's a remote coup")))
        assertTrue(online.contains("'\\''"))
        assertFalse(online.contains("--offline"))
        val offline = OmegaSingularityContract.buildArsenalAlienCommand(paths, "plain goal", offline = true)
        assertTrue(offline.contains(" alien --goal 'plain goal'"))
        assertTrue(offline.endsWith(" --offline"))
    }

    @Test fun arsenalBayesAndVerifyCommandsQuoteInput() = withPaths { paths ->
        val bayes = OmegaSingularityContract.buildArsenalBayesCommand(paths, "ship it, don't wait")
        assertTrue(bayes.contains(" bayes --topic " + OmegaIntake.shellQuote("ship it, don't wait")))
        val verify = OmegaSingularityContract.buildArsenalVerifyCommand(paths, "all 12 tests pass")
        assertTrue(verify.contains(" verify --text 'all 12 tests pass'"))
    }

    @Test fun arsenalDecideCommandWhitelistAndSafeFallback() = withPaths { paths ->
        assertTrue(
            OmegaSingularityContract.buildArsenalDecideCommand(paths, "ergodicity")
                .contains(" decide --mode ergodicity")
        )
        assertTrue(
            OmegaSingularityContract.buildArsenalDecideCommand(paths, "SPRT")
                .contains(" decide --mode sprt")
        )
        val invalid = OmegaSingularityContract.buildArsenalDecideCommand(paths, "yolo; rm -rf /")
        assertTrue(invalid.contains(" decide --mode eig"))
        assertFalse(invalid.contains("yolo"))
        assertTrue(
            OmegaSingularityContract.buildArsenalDecideCommand(paths, "  ")
                .contains(" decide --mode eig")
        )
    }

    @Test fun arsenalCrystalCommandAndEveryBuilderHasEnvPrefix() = withPaths { paths ->
        val crystal = OmegaSingularityContract.buildArsenalCrystalCommand(paths)
        assertTrue(crystal.contains(" crystal --action status"))
        val env = OmegaBridge.envPrefix(paths)
        val script = OmegaIntake.shellQuote(File(paths.exocortexDir, "omega_arsenal.py").absolutePath)
        val commands = listOf(
            OmegaSingularityContract.buildArsenalHealthCommand(paths),
            OmegaSingularityContract.buildArsenalAlienCommand(paths, "goal"),
            OmegaSingularityContract.buildArsenalAlienCommand(paths, "goal", offline = true),
            OmegaSingularityContract.buildArsenalBayesCommand(paths, "topic"),
            OmegaSingularityContract.buildArsenalVerifyCommand(paths, "text"),
            OmegaSingularityContract.buildArsenalDecideCommand(paths, "eig"),
            crystal
        )
        commands.forEach { cmd ->
            assertTrue("missing env prefix: $cmd", cmd.startsWith(env))
            assertTrue("missing arsenal script: $cmd", cmd.contains(script))
            assertTrue("missing shared root: $cmd", cmd.contains("OMEGA_SHARED_ROOT="))
        }
    }

    @Test fun customDealProofCommandPassesBodyToBuildProofToo() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildCustomDealProofCommand(paths, "t", "body text")
        assertEquals(2, cmd.split("--body").size - 1)
        assertTrue(cmd.contains(" build-proof --title 't' --body 'body text'"))
    }

    // ---------------------------------------------------------------- viewport post isolation

    @Test fun filterViewportLinesStripsTopStatusBar() {
        val out = OmegaSingularityContract.filterViewportLines(
            listOf(
                ViewportTextNode("Status bar clock battery and signal icons", 0, 80),
                ViewportTextNode("App bar title with the back arrow only", 120, 240),
                ViewportTextNode("Centered post body that is worth keeping here", 1_100, 1_250)
            ),
            2_400
        )
        assertFalse(out.contains("Status bar"))
        assertFalse(out.contains("App bar"))
        assertTrue(out.contains("Centered post body"))
    }

    @Test fun filterViewportLinesStripsBottomNav() {
        val out = OmegaSingularityContract.filterViewportLines(
            listOf(
                ViewportTextNode("Centered post body that is worth keeping here", 1_100, 1_250),
                ViewportTextNode("Bottom navigation Home Search Profile tabs", 2_200, 2_320)
            ),
            2_400
        )
        assertTrue(out.contains("Centered post body"))
        assertFalse(out.contains("Bottom navigation"))
    }

    @Test fun filterViewportLinesDropsShortChromeAndTimestamps() {
        val chrome = listOf("Like", "Reply", "Share", "Home", "Search", "Back", "More", "2m", "3h", "12m", "1,234", "OK", "x")
            .map { ViewportTextNode(it, 1_000, 1_080) }
        val out = OmegaSingularityContract.filterViewportLines(
            chrome + ViewportTextNode("A real post about android agents and scrapers today", 990, 1_070),
            2_400
        )
        assertEquals("A real post about android agents and scrapers today", out)
    }

    @Test fun filterViewportLinesKeepsCenteredPostInReadingOrder() {
        val out = OmegaSingularityContract.filterViewportLines(
            listOf(
                ViewportTextNode("tail line of the focused post with the repo link", 1_500, 1_600),
                ViewportTextNode("@builderdev shipped a tiny scraper: github.com/x/y check it out", 1_150, 1_250),
                ViewportTextNode("context line above the focused post in band", 600, 700)
            ),
            2_400
        )
        assertEquals(
            listOf(
                "context line above the focused post in band",
                "@builderdev shipped a tiny scraper: github.com/x/y check it out",
                "tail line of the focused post with the repo link"
            ).joinToString("\n"),
            out
        )
    }

    @Test fun filterViewportLinesEmptyBlankAndInvalidHeightFallback() {
        assertEquals("", OmegaSingularityContract.filterViewportLines(emptyList(), 2_400))
        assertEquals(
            "",
            OmegaSingularityContract.filterViewportLines(listOf(ViewportTextNode("   ", 1_100, 1_200)), 2_400)
        )
        val fallback = OmegaSingularityContract.filterViewportLines(
            listOf(ViewportTextNode("Centered post body kept under the fallback height", 1_150, 1_250)),
            0
        )
        assertTrue(fallback.contains("fallback height"))
    }

    @Test fun filterViewportLinesOverflowPrefersCenter() {
        val nodes = (0..24).map { i ->
            ViewportTextNode("post line number $i with enough words here", 400 + i * 64, 420 + i * 64)
        }
        val out = OmegaSingularityContract.filterViewportLines(nodes, 2_400)
        val lines = out.lineSequence().toList()
        assertEquals(20, lines.size)
        assertTrue(lines.any { it.contains("number 12 ") })
        assertFalse(lines.any { it.contains("number 0 ") })
    }

    // ---------------------------------------------------------------- header redaction

    @Test fun redactSensitiveHeadersRedactsSecretsWithEnvPlaceholders() {
        val redacted = OmegaSingularityContract.redactSensitiveHeaders(
            mapOf(
                "Authorization" to "Bearer abcdefghijklmnopqrstuvwx",
                "Cookie" to "session=topsecretvalue",
                "X-Api-Key" to "key-1234567890",
                "X-Auth-Token" to "token-1234567890",
                "X-Csrf-Token" to "csrf-1234567890",
                "Set-Cookie" to "id=topsecretvalue; Path=/",
                "proxy-authorization" to "Basic dXNlcjpwYXNz"
            )
        )
        assertEquals("\${AUTHORIZATION}", redacted["Authorization"])
        assertEquals("\${COOKIE}", redacted["Cookie"])
        assertEquals("\${X_API_KEY}", redacted["X-Api-Key"])
        assertEquals("\${X_AUTH_TOKEN}", redacted["X-Auth-Token"])
        assertEquals("\${X_CSRF_TOKEN}", redacted["X-Csrf-Token"])
        assertEquals("\${SET_COOKIE}", redacted["Set-Cookie"])
        assertEquals("\${PROXY_AUTHORIZATION}", redacted["proxy-authorization"])
        val joined = redacted.values.joinToString(" ")
        assertFalse(joined.contains("topsecretvalue"))
        assertFalse(joined.contains("Bearer"))
        assertFalse(joined.contains("dXNlcjpwYXNz"))
    }

    @Test fun redactSensitiveHeadersKeepsSafeHeadersAndEmptyMap() {
        val headers = mapOf(
            "Accept" to "application/json",
            "Content-Type" to "application/json; charset=utf-8",
            "User-Agent" to "AntiGemNetcap/1.0"
        )
        assertEquals(headers, OmegaSingularityContract.redactSensitiveHeaders(headers))
        assertTrue(OmegaSingularityContract.redactSensitiveHeaders(emptyMap()).isEmpty())
    }

    // ---------------------------------------------------------------- arsenal apex extras

    @Test fun parseArsenalHealthFourApexEnginesValid() {
        val json = """{"ok":true,"healthy":4,"total":4,"engines":[
            {"name":"alien_space","ok":true,"ms":1.0,"detail":"axes=6"},
            {"name":"bayesian_engine","ok":true,"ms":2.0,"detail":"top=H1"},
            {"name":"decision_engines","ok":true,"ms":3.0,"detail":"eig_best=t1"},
            {"name":"veriharness","ok":true,"ms":4.0,"detail":"claims=1"}
        ]}"""
        val health = OmegaSingularityContract.parseArsenalHealth(json)
        assertTrue(health.ok)
        assertEquals(4, health.healthy)
        assertEquals(4, health.total)
        assertEquals(
            listOf("alien_space", "bayesian_engine", "decision_engines", "veriharness"),
            health.engines.map { it.name }
        )
        assertTrue(health.engines.all { it.ok })
        val wrapped = OmegaSingularityContract.parseArsenalHealth("""{"result":$json}""")
        assertEquals(4, wrapped.engines.size)
        assertTrue(wrapped.ok)
    }

    @Test fun parseArsenalHistoryApexFieldsNewestFirstMalformedSkipped() {
        val jsonl = """
            {bad json
            {"engine":"bayes","ok":true,"topic":"older topic here","ts":100.0}
            {"ts":200.0,"kind":"apex","ok":true,"result":{"ok":true,"goal":"launch scraper service","banned_defaults":["sell courses","buy ads"],"survivors":[{"move":"podcast tour"}],"posteriors":{"ship":0.8,"wait":0.2},"verdict":"ruin-floor pass","first_48h_test":"DM 5 buyers in 24h"}}
        """.trimIndent()
        val runs = OmegaSingularityContract.parseArsenalHistory(jsonl)
        assertEquals(2, runs.size)
        assertEquals("apex", runs[0].engine)
        assertTrue(runs[0].ok)
        assertEquals("launch scraper service", runs[0].headline)
        assertTrue(runs[0].detail.contains("sell courses"))
        assertTrue(runs[0].detail.contains("podcast tour"))
        assertTrue(runs[0].detail.contains("ship=0.8"))
        assertTrue(runs[0].detail.contains("ruin-floor pass"))
        assertTrue(runs[0].detail.contains("48h test: DM 5 buyers in 24h"))
        assertEquals("bayes", runs[1].engine)
    }

    @Test fun arsenalApexCommandOnlineOfflineAndQuoting() = withPaths { paths ->
        val online = OmegaSingularityContract.buildArsenalApexCommand(paths, "it's a remote coup")
        assertTrue(online.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(online.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "omega_arsenal.py").absolutePath)))
        assertTrue(online.contains(" apex --goal " + OmegaIntake.shellQuote("it's a remote coup")))
        assertTrue(online.contains("'\\''"))
        assertFalse(online.contains("--offline"))
        val offline = OmegaSingularityContract.buildArsenalApexCommand(paths, "plain goal", offline = true)
        assertTrue(offline.contains(" apex --goal 'plain goal'"))
        assertTrue(offline.endsWith(" --offline"))
    }

    @Test fun vscreenCompleteCommandQuotesJobSummaryAndClampsCount() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildVScreenCompleteCommand(
            paths, "job-42", 3, "captured 3, don't tap anything"
        )
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "vscreen_missions.py").absolutePath)))
        assertTrue(cmd.contains(" complete 'job-42' --items-count 3 --summary "))
        assertTrue(cmd.contains(OmegaIntake.shellQuote("captured 3, don't tap anything")))
        val clamped = OmegaSingularityContract.buildVScreenCompleteCommand(paths, "j1", -2, "s")
        assertTrue(clamped.contains("--items-count 0"))
    }

    @Test fun instantCaptureIsXOnlyShortSettle() {
        assertTrue(OmegaSingularityContract.INSTANT_CAPTURE_MS < OmegaSingularityContract.MIN_DWELL_MS)
        assertTrue(OmegaSingularityContract.isInstantCapturePackage("com.twitter.android"))
        assertTrue(OmegaSingularityContract.isInstantCapturePackage("com.zhiliaoapp.musically"))
        assertTrue(OmegaSingularityContract.isInstantCapturePackage("com.ss.android.ugc.trill"))
        assertFalse(OmegaSingularityContract.isInstantCapturePackage("com.reddit.frontpage"))
        assertFalse(OmegaSingularityContract.isInstantCapturePackage("com.android.chrome"))
        assertFalse(OmegaSingularityContract.isInstantCapturePackage(null))
    }

    @Test fun viewportStripsXAndTikTokUiChromeAndCompactCounters() {
        val nodes = listOf(
            ViewportTextNode("Post options", 400, 440),
            ViewportTextNode("Explain this post with Grok", 450, 490),
            ViewportTextNode("Impressions", 500, 530),
            ViewportTextNode("179K", 540, 570),
            ViewportTextNode("Verified Business", 580, 610),
            ViewportTextNode("For You", 620, 650),
            ViewportTextNode("ByteDance DeerFlow 2.0 SuperAgent Harness", 900, 980)
        )
        val filtered = OmegaSingularityContract.filterViewportLines(nodes, 2400)
        assertEquals("ByteDance DeerFlow 2.0 SuperAgent Harness", filtered)
    }

    @Test fun apiPricingAdDoesNotMisclassifyAsMoneyBuyer() {
        val verdict = OmegaSingularityContract.classifyLocally(
            "HappyWan Reference to Video API from $0.0269 a second at 480p with llm benchmark",
            "scroll", 5_000L
        )
        assertTrue(verdict.keep)
        assertEquals("AI_TECH", verdict.category)
    }

    @Test fun singularityConnectCommandOnlineAndOffline() = withPaths { paths ->
        val online = OmegaSingularityContract.buildSingularityConnectCommand(paths)
        assertTrue(online.contains("singularity_hub.py"))
        assertTrue(online.endsWith(" connect"))
        val offline = OmegaSingularityContract.buildSingularityConnectCommand(paths, offline = true)
        assertTrue(offline.endsWith(" connect --offline"))
    }

    // ---------------------------------------------------------------- Observational Memory (Build #1)

    @Test fun omSyncCommandRunsSyncSubcommand() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildOmSyncCommand(paths)
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "observational_memory.py").absolutePath)))
        assertTrue(cmd.endsWith(" sync"))
        assertTrue(cmd.contains("OMEGA_SHARED_ROOT="))
    }

    @Test fun omReflectCommandForceDefaultAndExplicitUnforced() = withPaths { paths ->
        val forced = OmegaSingularityContract.buildOmReflectCommand(paths, force = true)
        assertTrue(forced.contains("observational_memory.py"))
        assertTrue(forced.endsWith(" reflect --force"))
        val defaulted = OmegaSingularityContract.buildOmReflectCommand(paths)
        assertTrue(defaulted.endsWith(" reflect --force"))
        val unforced = OmegaSingularityContract.buildOmReflectCommand(paths, force = false)
        assertTrue(unforced.endsWith(" reflect"))
        assertFalse(unforced.contains("--force"))
    }

    @Test fun omQueryCommandQuotesQueryAndBlocksShellInjection() = withPaths { paths ->
        val evil = "x'; rm -rf /; echo 'pwned"
        val cmd = OmegaSingularityContract.buildOmQueryCommand(paths, evil)
        assertTrue(cmd.contains(" query --q " + OmegaIntake.shellQuote(evil)))
        assertTrue(cmd.contains("'\\''"))
        assertFalse(cmd.contains(" --q x'"))
        val plain = OmegaSingularityContract.buildOmQueryCommand(paths, "tomato prices July")
        assertTrue(plain.contains(" query --q 'tomato prices July'"))
    }

    @Test fun omObserveCommandQuotesTextAndBlocksShellInjection() = withPaths { paths ->
        val evil = "note $(rm -rf /) `whoami` it's done"
        val cmd = OmegaSingularityContract.buildOmObserveCommand(paths, evil)
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(" observe --text " + OmegaIntake.shellQuote(evil)))
        assertTrue(cmd.contains("'\\''"))
        assertFalse(cmd.contains(" --text note $(rm -rf /)"))
    }

    // ------------------------------------------------ DeerFlow 2.0 Artifact Sandbox & Trajectory Diff (Build #2)

    @Test fun sandboxStatusCommandRunsStatusSubcommand() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildSandboxStatusCommand(paths)
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "artifact_sandbox.py").absolutePath)))
        assertTrue(cmd.endsWith(" status"))
    }

    @Test fun sandboxSelftestCommandRunsSelftestSubcommand() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildSandboxSelftestCommand(paths)
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "artifact_sandbox.py").absolutePath)))
        assertTrue(cmd.endsWith(" selftest"))
        assertFalse(cmd.contains(" status"))
    }

    @Test fun sandboxReplayCommandQuotesRunIdAndClampsStartStep() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildSandboxReplayCommand(paths, "run-42", 3)
        assertTrue(cmd.contains(" replay 'run-42' --start-step 3"))
        val defaulted = OmegaSingularityContract.buildSandboxReplayCommand(paths, "run-42")
        assertTrue(defaulted.endsWith(" replay 'run-42' --start-step 1"))
        val clamped = OmegaSingularityContract.buildSandboxReplayCommand(paths, "run-42", 0)
        assertTrue(clamped.endsWith(" replay 'run-42' --start-step 1"))
        val negative = OmegaSingularityContract.buildSandboxReplayCommand(paths, "run-42", -9)
        assertTrue(negative.endsWith(" --start-step 1"))
        val evil = OmegaSingularityContract.buildSandboxReplayCommand(paths, "r'; rm -rf /; echo 'x", 2)
        assertTrue(evil.contains(OmegaIntake.shellQuote("r'; rm -rf /; echo 'x")))
        assertTrue(evil.contains("'\\''"))
    }

    // ------------------------------------ Vibe-to-Spec, Frustration Shield & Quota Floor Guard (Build #3)

    @Test fun vibeTranslateCommandQuotesMessyText() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildVibeTranslateCommand(paths, "make it, don't break it: $(nope)")
        assertTrue(cmd.startsWith(OmegaBridge.envPrefix(paths)))
        assertTrue(cmd.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "vibe_shield.py").absolutePath)))
        assertTrue(cmd.contains(" translate --text " + OmegaIntake.shellQuote("make it, don't break it: $(nope)")))
        assertTrue(cmd.contains("'\\''"))
        val plain = OmegaSingularityContract.buildVibeTranslateCommand(paths, "build a scraper for shops")
        assertTrue(plain.contains(" translate --text 'build a scraper for shops'"))
    }

    @Test fun vibeDetectCommandQuotesText() = withPaths { paths ->
        val cmd = OmegaSingularityContract.buildVibeDetectCommand(paths, "ugh i'm stuck again, don't give up")
        assertTrue(cmd.contains(" detect --text " + OmegaIntake.shellQuote("ugh i'm stuck again, don't give up")))
        assertTrue(cmd.contains("'\\''"))
        val plain = OmegaSingularityContract.buildVibeDetectCommand(paths, "all good here today")
        assertTrue(plain.contains(" detect --text 'all good here today'"))
    }

    @Test fun quotaGuardCommandFormatsFloorAndClampsRange() = withPaths { paths ->
        val def = OmegaSingularityContract.buildQuotaGuardCommand(paths)
        assertTrue(def.contains(OmegaIntake.shellQuote(File(paths.exocortexDir, "vibe_shield.py").absolutePath)))
        assertTrue(def.endsWith(" quota --floor 5.0"))
        val explicit = OmegaSingularityContract.buildQuotaGuardCommand(paths, 5.0)
        assertTrue(explicit.endsWith(" quota --floor 5.0"))
        val low = OmegaSingularityContract.buildQuotaGuardCommand(paths, 0.2)
        assertTrue(low.endsWith(" quota --floor 1.0"))
        val high = OmegaSingularityContract.buildQuotaGuardCommand(paths, 99.0)
        assertTrue(high.endsWith(" quota --floor 50.0"))
        val fractional = OmegaSingularityContract.buildQuotaGuardCommand(paths, 7.5)
        assertTrue(fractional.endsWith(" quota --floor 7.5"))
    }

    @Test fun parseQuotaGuardJsonForceFreePoolAtFourPointTwoPct() {
        val status = OmegaSingularityContract.parseQuotaGuardJson(
            """{"action":"FORCE_FREE_POOL","min_remaining_pct":4.2,"floor_pct":5.0,"allow_sparing_neon":false}"""
        )
        assertEquals("FORCE_FREE_POOL", status.action)
        assertEquals(4.2, status.minRemainingPct ?: -1.0, 0.001)
        assertEquals(5.0, status.floorPct, 0.001)
        assertFalse(status.allowSparingNeon)
    }

    @Test fun parseQuotaGuardJsonAllowNeonAtTwentyFivePct() {
        val status = OmegaSingularityContract.parseQuotaGuardJson(
            """{"action":"ALLOW_NEON","min_remaining_pct":25.0,"floor_pct":5.0,"allow_sparing_neon":true}"""
        )
        assertEquals("ALLOW_NEON", status.action)
        assertEquals(25.0, status.minRemainingPct ?: -1.0, 0.001)
        assertEquals(5.0, status.floorPct, 0.001)
        assertTrue(status.allowSparingNeon)
    }

    @Test fun parseQuotaGuardJsonMalformedAndEmptyFallBackToSafeDefault() {
        for (input in listOf("", "   ", "not json", "{bad", "[]", "{}", "null", "42")) {
            val status = OmegaSingularityContract.parseQuotaGuardJson(input)
            assertEquals("action for '$input'", "ALLOW_NEON", status.action)
            assertNull("minRemainingPct for '$input'", status.minRemainingPct)
            assertEquals("floorPct for '$input'", 5.0, status.floorPct, 0.001)
            assertTrue("allowSparingNeon for '$input'", status.allowSparingNeon)
        }
        assertEquals(QuotaGuardStatus(), OmegaSingularityContract.parseQuotaGuardJson("garbage{{{"))
    }

    @Test fun parseQuotaGuardJsonCamelCaseWrapperAndForceDerivedLock() {
        val wrapped = OmegaSingularityContract.parseQuotaGuardJson(
            """{"result":{"action":"ALLOW_NEON","minRemainingPct":12.5,"floorPct":5.0,"allowSparingNeon":true}}"""
        )
        assertEquals("ALLOW_NEON", wrapped.action)
        assertEquals(12.5, wrapped.minRemainingPct ?: -1.0, 0.001)
        assertEquals(5.0, wrapped.floorPct, 0.001)
        assertTrue(wrapped.allowSparingNeon)
        val derived = OmegaSingularityContract.parseQuotaGuardJson(
            """{"action":"force_free_pool","min_remaining_pct":3.0}"""
        )
        assertEquals("FORCE_FREE_POOL", derived.action)
        assertFalse(derived.allowSparingNeon)
        assertEquals(5.0, derived.floorPct, 0.001)
    }

    @Test fun everyNewBuilderStartsWithBridgeEnvPrefix() = withPaths { paths ->
        val env = OmegaBridge.envPrefix(paths)
        val commands = listOf(
            OmegaSingularityContract.buildOmSyncCommand(paths),
            OmegaSingularityContract.buildOmReflectCommand(paths, true),
            OmegaSingularityContract.buildOmReflectCommand(paths, false),
            OmegaSingularityContract.buildOmQueryCommand(paths, "q"),
            OmegaSingularityContract.buildOmObserveCommand(paths, "t"),
            OmegaSingularityContract.buildSandboxStatusCommand(paths),
            OmegaSingularityContract.buildSandboxSelftestCommand(paths),
            OmegaSingularityContract.buildSandboxReplayCommand(paths, "r1", 1),
            OmegaSingularityContract.buildVibeTranslateCommand(paths, "vibe"),
            OmegaSingularityContract.buildVibeDetectCommand(paths, "text"),
            OmegaSingularityContract.buildQuotaGuardCommand(paths, 5.0)
        )
        commands.forEach { cmd ->
            assertTrue("missing env prefix: $cmd", cmd.startsWith(env))
            assertTrue("missing shared root: $cmd", cmd.contains("OMEGA_SHARED_ROOT="))
            assertTrue("missing python3: $cmd", cmd.contains(" python3 "))
        }
    }

    // ------------------------------------------------- Stage B: feral swarm + prescreen + battery guard

    @Test fun feralAndPrescreenCommandBuilders() {
        withPaths { paths ->
            val offline = OmegaSingularityContract.buildArsenalFeralCommand(paths, "speed it up")
            assertTrue(offline.contains(" feral 'speed it up'"))
            assertTrue(offline.endsWith(" --offline"))
            val online = OmegaSingularityContract.buildArsenalFeralCommand(paths, "it's fast", offline = false)
            assertTrue(online.contains(" feral " + OmegaIntake.shellQuote("it's fast")))
            assertTrue(online.contains("'\\''"))
            assertFalse(online.contains("--offline"))
            val pre = OmegaSingularityContract.buildPrescreenCommand(paths, "clip text")
            assertTrue(pre.contains(" prescreen --text 'clip text'"))
        }
    }

    @Test fun parseFeralResultFromLastRuns() {
        val json = """{"updated_ts":1.0,"runs":{"feral":{"ts":2.0,"ok":true,"result":{"ok":true,"mode":"offline","fired_count":3,"proven_winner":{"generator":"unasked_100x_wildcard","mechanism":"wild mechanism"},"unasked_100x_leap":{"tag":"[UNASKED 100x LEAP — SURVIVED GUILLOTINE]","mechanism":"wild mechanism"}}}}}"""
        val r = OmegaSingularityContract.parseFeralResult(json)
        assertTrue(r.ok)
        assertEquals("offline", r.mode)
        assertEquals("unasked_100x_wildcard", r.provenWinnerGenerator)
        assertEquals("wild mechanism", r.provenWinnerText)
        assertEquals("[UNASKED 100x LEAP — SURVIVED GUILLOTINE]", r.unaskedTag)
        assertEquals(3, r.firedCount)
        assertEquals("", OmegaSingularityContract.parseFeralResult("").provenWinnerGenerator)
        assertEquals(0, OmegaSingularityContract.parseFeralResult("not json").firedCount)
        assertEquals(0, OmegaSingularityContract.parseFeralResult("{}").firedCount)
    }

    @Test fun parsePrescreenVerdictFailOpenCases() {
        fun verdict(hash: String, kept: Boolean): String =
            """{"runs":{"prescreen":{"ok":true,"result":{"text_hash":"$hash","kept":$kept}}}}"""
        assertTrue(OmegaSingularityContract.parsePrescreenVerdict(verdict("abc", true), "abc"))
        assertFalse(OmegaSingularityContract.parsePrescreenVerdict(verdict("abc", false), "abc"))
        // Hash race / malformed / missing all fail open (keep the clip).
        assertTrue(OmegaSingularityContract.parsePrescreenVerdict(verdict("xyz", false), "abc"))
        assertTrue(OmegaSingularityContract.parsePrescreenVerdict("", "abc"))
        assertTrue(OmegaSingularityContract.parsePrescreenVerdict("not json", "abc"))
        assertTrue(OmegaSingularityContract.parsePrescreenVerdict("{}", "abc"))
    }

    @Test fun batteryTooLowBoundaries() {
        assertTrue(OmegaSingularityContract.isBatteryTooLow(0))
        assertTrue(OmegaSingularityContract.isBatteryTooLow(19))
        assertFalse(OmegaSingularityContract.isBatteryTooLow(20))
        assertFalse(OmegaSingularityContract.isBatteryTooLow(100))
        assertFalse(OmegaSingularityContract.isBatteryTooLow(-1))
    }
}
