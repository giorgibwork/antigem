package ai.antigem.data.intake

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OmegaIntakeTest {
    @Test fun goalPrefersFullText() = assertEquals("Check this out", OmegaIntake.buildGoal(null, "  Check this out  ", "n"))
    @Test fun goalJoinsSubjectAndBody() = assertEquals("Subject\n\nBody", OmegaIntake.buildGoal("Subject", "Body", "n"))
    @Test fun goalAvoidsDuplicatedSubject() = assertEquals("Subject", OmegaIntake.buildGoal("Subject", "Subject", "n"))
    @Test fun goalFallsBackToName() = assertEquals("file.md", OmegaIntake.buildGoal(null, null, "file.md"))
    @Test fun goalNeverBlank() = assertEquals("Shared item", OmegaIntake.buildGoal(null, "  ", null))
    @Test fun quoteWrapsSimple() = assertEquals("'hello world'", OmegaIntake.shellQuote("hello world"))
    @Test fun quoteEscapesSingleQuotes() = assertTrue(OmegaIntake.shellQuote("it's").contains("'\\''"))

    // (a) OmegaBridge.resolve + envPrefix + command builders

    @Test fun bridgeUsesSharedVaultWhenDecreeExists() {
        val home = Files.createTempDirectory("omega-home").toFile()
        val vault = Files.createTempDirectory("omega-vault").toFile()
        try {
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")
            val paths = OmegaBridge.resolve(home, vault)
            assertTrue(paths.usingSharedBridge)
            assertEquals(File(vault, "omega_shared"), paths.sharedRoot)
            assertEquals(File(vault, "omega_shared/exocortex"), paths.exocortexDir)
            assertEquals(File(vault, "omega_shared/queue/missions.json"), paths.queueFile)
            assertEquals(File(vault, "Inbox/ACTION_QUEUE.md"), paths.actionQueueFile)
            assertEquals(File(vault, "omega_shared/notes_fts5.db"), paths.notesDbFile)
            assertEquals(File(vault, "omega_shared/ledger/claims.jsonl"), paths.ledgerFile)
            assertEquals(File(vault, "omega_shared/exocortex.json"), paths.configFile)
            assertEquals(File(vault, "omega_shared/queue/checkpoints.json"), paths.checkpointFile)
            assertEquals(File(vault, "Inbox/incoming"), paths.incomingDir)
            assertEquals(File(vault, "backups"), paths.backupsDir)
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    @Test fun bridgeFallsBackToHomeWhenSharedVaultMissing() {
        val home = Files.createTempDirectory("omega-home").toFile()
        val vault = Files.createTempDirectory("omega-vault-empty").toFile()
        try {
            val paths = OmegaBridge.resolve(home, vault)
            assertFalse(paths.usingSharedBridge)
            val sharedRoot = File(home, ".antigem/omega")
            assertEquals(sharedRoot, paths.sharedRoot)
            assertEquals(File(home, "projects/Absolute-max/exocortex"), paths.exocortexDir)
            assertEquals(File(sharedRoot, "queue/missions.json"), paths.queueFile)
            assertEquals(File(home, "Inbox/ACTION_QUEUE.md"), paths.actionQueueFile)
            assertEquals(File(sharedRoot, "notes_fts5.db"), paths.notesDbFile)
            assertEquals(File(sharedRoot, "ledger/claims.jsonl"), paths.ledgerFile)
            assertEquals(File(sharedRoot, "exocortex.json"), paths.configFile)
            assertEquals(File(sharedRoot, "queue/checkpoints.json"), paths.checkpointFile)
            assertEquals(File(home, "Inbox/incoming"), paths.incomingDir)
            assertEquals(File(sharedRoot, "backups"), paths.backupsDir)
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    @Test fun bridgeEnvPrefixQuotesEveryPath() {
        val home = Files.createTempDirectory("omega-home").toFile()
        val vault = Files.createTempDirectory("omega-vault").toFile()
        try {
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")
            val paths = OmegaBridge.resolve(home, vault)
            val expected = "TMPDIR=\$HOME " +
                "OMEGA_QUEUE=" + OmegaIntake.shellQuote(paths.queueFile.absolutePath) + " " +
                "OMEGA_ACTION_QUEUE=" + OmegaIntake.shellQuote(paths.actionQueueFile.absolutePath) + " " +
                "OMEGA_NOTES_DB=" + OmegaIntake.shellQuote(paths.notesDbFile.absolutePath) + " " +
                "OMEGA_LEDGER=" + OmegaIntake.shellQuote(paths.ledgerFile.absolutePath) + " " +
                "OMEGA_EXOCORTEX_CONFIG=" + OmegaIntake.shellQuote(paths.configFile.absolutePath) + " " +
                "OMEGA_CHECKPOINT=" + OmegaIntake.shellQuote(paths.checkpointFile.absolutePath)
            assertEquals(expected, OmegaBridge.envPrefix(paths))
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    @Test fun bridgeCommandBuildersMatchSpec() {
        val home = Files.createTempDirectory("omega-home").toFile()
        val vault = Files.createTempDirectory("omega-vault").toFile()
        try {
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")
            val paths = OmegaBridge.resolve(home, vault)
            val env = OmegaBridge.envPrefix(paths)

            val decreeCmd = OmegaBridge.buildDecreeCommand(paths, "my goal", "share")
            assertEquals(
                "$env python3 " + OmegaIntake.shellQuote(File(paths.exocortexDir, "decree.py").absolutePath) +
                    " --source " + OmegaIntake.shellQuote("share") + " " + OmegaIntake.shellQuote("my goal"),
                decreeCmd
            )

            val ingestCmd = OmegaBridge.buildIngestCommand(paths, "/tmp/some file.md")
            assertEquals(
                "$env python3 " + OmegaIntake.shellQuote(File(paths.exocortexDir, "memory_door.py").absolutePath) +
                    " ingest " + OmegaIntake.shellQuote("/tmp/some file.md") +
                    " --source " + OmegaIntake.shellQuote("watcher"),
                ingestCmd
            )

            val approveCmd = OmegaBridge.buildApproveTier1Command(paths, "m-1")
            assertEquals(
                "$env python3 " + OmegaIntake.shellQuote(File(paths.exocortexDir, "mission_queue.py").absolutePath) +
                    " approve " + OmegaIntake.shellQuote("m-1") +
                    " --note " + OmegaIntake.shellQuote("Approved via notification shade"),
                approveCmd
            )

            val rejectCmd = OmegaBridge.buildRejectCommand(paths, "m-1")
            assertEquals(
                "$env python3 " + OmegaIntake.shellQuote(File(paths.exocortexDir, "mission_queue.py").absolutePath) +
                    " set " + OmegaIntake.shellQuote("m-1") + " rejected" +
                    " --note " + OmegaIntake.shellQuote("Rejected via notification shade"),
                rejectCmd
            )
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    // (b) + (c) OmegaMissionParser

    private val queueJson = """
        [
          {"id":"m-t1","goal":"Approve me","tier":1,"status":"queued","domain":"dev"},
          {"id":"m-t1-delivered","goal":"Done","tier":1,"status":"delivered","domain":"dev"},
          {"id":"m-t1-progress","goal":"Running","tier":1,"status":"in_progress","domain":"dev"},
          {"id":"m-t1-rejected","goal":"No","tier":1,"status":"rejected","domain":"dev"},
          {"id":"m-t2","goal":"Autonomous two","tier":2,"status":"queued","domain":"ops"},
          {"id":"m-t2-delivered","goal":"Done two","tier":2,"status":"delivered","domain":"ops"},
          {"id":"m-t0","goal":"Autonomous zero","tier":0,"status":"queued","domain":"general"},
          {"id":"m-t3","goal":"Autonomous three","tier":3,"status":"queued"},
          {"id":"m-notier","goal":"No tier field","status":"queued"},
          {"id":"m-nostatus","goal":"No status","tier":1,"domain":"dev"}
        ]
    """.trimIndent()

    @Test fun parseDigestCountsOnlyQueuedAndSeparatesTiers() {
        val digest = OmegaMissionParser.parseDigest(queueJson)
        assertEquals(5, digest.queuedTotal)
        assertEquals(2, digest.tier0Count)
        assertEquals(listOf("m-t1"), digest.tier1Queued.map { it.id })
        assertEquals(listOf("m-t2", "m-t3"), digest.tier2Queued.map { it.id })
        assertEquals("queued", digest.tier1Queued.single().status)
        assertEquals("dev", digest.tier1Queued.single().domain)
        assertEquals("general", digest.tier2Queued.first { it.id == "m-t3" }.domain)
    }

    @Test fun parseDigestIsSafeOnBlankAndMalformedJson() {
        for (bad in listOf("", "   ", "not json", "{\"a\":1}", "[{\"id\":}]", "[]")) {
            val digest = OmegaMissionParser.parseDigest(bad)
            assertEquals(0, digest.queuedTotal)
            assertEquals(0, digest.tier0Count)
            assertTrue(digest.tier1Queued.isEmpty())
            assertTrue(digest.tier2Queued.isEmpty())
        }
    }

    @Test fun isOneTapActionAllowedOnlyForQueuedTier1() {
        assertTrue(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t1"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t2"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t3"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t0"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-notier"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t1-delivered"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t1-progress"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t1-rejected"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "m-t2-delivered"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "unknown-id"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, ""))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed(queueJson, "   "))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed("not json", "m-t1"))
        assertFalse(OmegaMissionParser.isOneTapActionAllowed("", "m-t1"))
    }

    // (d) OmegaBackupSnapshot

    @Test fun snapshotEmptyStateIsOkWithNoArchive() {
        val stateRoot = Files.createTempDirectory("omega-state").toFile()
        val backupsDir = Files.createTempDirectory("omega-backups").toFile()
        try {
            val result = OmegaBackupSnapshot.createVerifiedSnapshot(
                stateRoot, backupsDir, timestamp = "20260101_000000"
            )
            assertTrue(result.ok)
            assertNull(result.archive)
            assertEquals(0, result.entries)
        } finally {
            stateRoot.deleteRecursively()
            backupsDir.deleteRecursively()
        }
    }

    @Test fun snapshotRestoreRoundTripIsByteExactAndPrunesToKeepLast2() {
        val stateRoot = Files.createTempDirectory("omega-state").toFile()
        val backupsDir = Files.createTempDirectory("omega-backups").toFile()
        val restoreRoot = Files.createTempDirectory("omega-restore").toFile()
        try {
            val missionsBytes = "[{\"id\":\"m1\"}]".toByteArray(Charsets.UTF_8)
            val ledgerBytes = "claim-one\nclaim-two\n".toByteArray(Charsets.UTF_8)
            val dbBytes = byteArrayOf(0, 1, 2, 3, 127, -128, 42)
            File(stateRoot, "queue").mkdirs()
            File(stateRoot, "ledger").mkdirs()
            File(stateRoot, "queue/missions.json").writeBytes(missionsBytes)
            File(stateRoot, "ledger/claims.jsonl").writeBytes(ledgerBytes)
            File(stateRoot, "notes_fts5.db").writeBytes(dbBytes)

            val first = OmegaBackupSnapshot.createVerifiedSnapshot(
                stateRoot, backupsDir, keepLast = 2, timestamp = "20260101_000001"
            )
            assertTrue(first.ok)
            assertEquals(3, first.entries)
            assertEquals(File(backupsDir, "omega_shared_20260101_000001.zip"), first.archive)
            assertTrue(first.archive!!.isFile)
            assertFalse(File(backupsDir, "omega_shared_20260101_000001.zip.tmp").exists())

            val second = OmegaBackupSnapshot.createVerifiedSnapshot(
                stateRoot, backupsDir, keepLast = 2, timestamp = "20260101_000002"
            )
            assertTrue(second.ok)
            val third = OmegaBackupSnapshot.createVerifiedSnapshot(
                stateRoot, backupsDir, keepLast = 2, timestamp = "20260101_000003"
            )
            assertTrue(third.ok)

            val remaining = backupsDir.listFiles()
                ?.filter { it.name.startsWith("omega_shared_") && it.name.endsWith(".zip") }
                ?.map { it.name }
                ?.sorted()
                .orEmpty()
            assertEquals(
                listOf("omega_shared_20260101_000002.zip", "omega_shared_20260101_000003.zip"),
                remaining
            )
            assertFalse(File(backupsDir, "omega_shared_20260101_000001.zip").exists())

            val extracted = OmegaBackupSnapshot.restoreSnapshot(third.archive!!, restoreRoot)
            assertEquals(3, extracted)
            assertArrayEquals(missionsBytes, File(restoreRoot, "queue/missions.json").readBytes())
            assertArrayEquals(ledgerBytes, File(restoreRoot, "ledger/claims.jsonl").readBytes())
            assertArrayEquals(dbBytes, File(restoreRoot, "notes_fts5.db").readBytes())
        } finally {
            stateRoot.deleteRecursively()
            backupsDir.deleteRecursively()
            restoreRoot.deleteRecursively()
        }
    }

    @Test fun restoreSnapshotRejectsZipSlip() {
        val dir = Files.createTempDirectory("omega-zipslip").toFile()
        try {
            val evilZip = File(dir, "evil.zip")
            ZipOutputStream(FileOutputStream(evilZip)).use { zip ->
                zip.putNextEntry(ZipEntry("queue/missions.json"))
                zip.write("harmless".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("../evil.txt"))
                zip.write("pwned".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            val target = File(dir, "target")
            try {
                OmegaBackupSnapshot.restoreSnapshot(evilZip, target)
                fail("expected SecurityException for Zip Slip entry")
            } catch (expected: SecurityException) {
                // expected
            }
            assertFalse(File(dir, "evil.txt").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    // (e) OmegaWatcherLogic.processUnseen

    @Test fun watcherDoesNotMarkFailedSeenAndRetriesIt() = runTest {
        val dir = Files.createTempDirectory("omega-incoming").toFile()
        try {
            File(dir, "a.txt").writeText("a")
            File(dir, "b.txt").writeText("b")
            File(dir, "c.txt").writeText("c")
            File(dir, ".hidden").writeText("hidden")

            val callsFirst = mutableListOf<String>()
            val first = OmegaWatcherLogic.processUnseen(dir, emptySet()) { file ->
                callsFirst.add(file.name)
                file.name != "b.txt"
            }
            assertEquals(listOf("a.txt", "b.txt", "c.txt"), callsFirst)
            assertEquals(setOf("a.txt", "c.txt"), first.succeeded)
            assertEquals(setOf("b.txt"), first.failed)
            assertTrue(first.updatedSeen.containsAll(setOf("a.txt", "c.txt")))
            assertFalse(first.updatedSeen.contains("b.txt"))
            assertFalse(first.updatedSeen.contains(".hidden"))

            val callsSecond = mutableListOf<String>()
            val second = OmegaWatcherLogic.processUnseen(dir, first.updatedSeen) { file ->
                callsSecond.add(file.name)
                true
            }
            assertEquals(listOf("b.txt"), callsSecond)
            assertEquals(setOf("b.txt"), second.succeeded)
            assertTrue(second.failed.isEmpty())
            assertTrue(second.updatedSeen.containsAll(setOf("a.txt", "b.txt", "c.txt")))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun watcherMissingDirReturnsAlreadySeenUnchanged() = runTest {
        val parent = Files.createTempDirectory("omega-missing-parent").toFile()
        try {
            val missing = File(parent, "no-such-dir")
            val seen = setOf("already.txt")
            val result = OmegaWatcherLogic.processUnseen(missing, seen) { true }
            assertTrue(result.succeeded.isEmpty())
            assertTrue(result.failed.isEmpty())
            assertEquals(seen, result.updatedSeen)
        } finally {
            parent.deleteRecursively()
        }
    }

    // (f) OmegaMissionBoard

    @Test fun missionBoardCountsStatusesTiersAndExcludesRejectedFromCompletion() {
        val json = """
            [
              {"id":"d1","goal":"Done one","tier":1,"status":"delivered","domain":"dev","created":"2026-12-01","budget_minutes":45,"attempts":2},
              {"id":"d2","goal":"Done two","tier":0,"status":"delivered","domain":"ops","created":"2026-12-02","deadline":"2026-12-20"},
              {"id":"p1","goal":"Running","tier":1,"status":"in_progress","domain":"dev","created":"2026-12-03"},
              {"id":"q0","goal":"Auto","tier":0,"status":"queued","domain":"general","created":"2026-12-04","notes":["plain note"]},
              {"id":"q1","goal":"Tap me","tier":1,"status":"queued","domain":"dev","created":"2026-12-05","deadline":null,"budget_minutes":30,"evidence":["c1"],"notes":[{"note":"Needs tap"},{"note":"Second note"}]},
              {"id":"q2","goal":"Deep","tier":2,"status":"queued","domain":"ops","created":"2026-12-06"},
              {"id":"e1","goal":"Stuck","tier":1,"status":"escalated","domain":"dev","created":"2026-12-07","notes":[{"note":"Kernel gave up"}]},
              {"id":"r1","goal":"Nope","tier":0,"status":"rejected","domain":"general","created":"2026-12-08"}
            ]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(json, "")
        assertEquals(8, board.total)
        assertEquals(2, board.delivered)
        assertEquals(1, board.inProgress)
        assertEquals(1, board.queuedTier0)
        assertEquals(1, board.queuedTier1)
        assertEquals(1, board.queuedTier2)
        assertEquals(1, board.escalated)
        assertEquals(1, board.rejected)
        // active total = 8 - 1 rejected = 7; 2 * 100 / 7 = 28
        assertEquals(28, board.completionPct)

        val q1 = board.missions.single { it.id == "q1" }
        assertEquals(listOf("Needs tap", "Second note"), q1.notes)
        assertNull(q1.deadline)
        assertEquals(30, q1.budgetMinutes)
        assertEquals(listOf("c1"), q1.evidenceIds)

        val q0 = board.missions.single { it.id == "q0" }
        assertEquals(listOf("plain note"), q0.notes)
        assertEquals(60, q0.budgetMinutes)
        assertEquals(0, q0.attempts)

        val d2 = board.missions.single { it.id == "d2" }
        assertEquals("2026-12-20", d2.deadline)

        val empty = OmegaMissionBoard.parseBoard("", "")
        assertEquals(0, empty.total)
        assertEquals(0, empty.completionPct)
        assertTrue(empty.missions.isEmpty())
        val bad = OmegaMissionBoard.parseBoard("not json", "also not jsonl")
        assertEquals(0, bad.total)
        assertTrue(bad.missions.isEmpty())
        assertTrue(bad.claimsById.isEmpty())
    }

    @Test fun missionBoardSortsByPriorityThenNewestFirst() {
        val json = """
            [
              {"id":"delivered","goal":"Done","tier":0,"status":"delivered","created":"2026-01-06"},
              {"id":"rejected","goal":"No","tier":0,"status":"rejected","created":"2026-01-07"},
              {"id":"q0","goal":"Auto","tier":0,"status":"queued","created":"2026-01-05"},
              {"id":"prog","goal":"Running","tier":1,"status":"in_progress","created":"2026-01-04"},
              {"id":"q1","goal":"Tap","tier":1,"status":"queued","created":"2026-01-03"},
              {"id":"q2","goal":"Deep","tier":2,"status":"queued","created":"2026-01-02"},
              {"id":"esc-old","goal":"Stuck old","tier":1,"status":"escalated","created":"2026-01-01"},
              {"id":"esc-new","goal":"Stuck new","tier":0,"status":"escalated","created":"2026-01-08"}
            ]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(json, "")
        assertEquals(
            listOf("esc-new", "esc-old", "q2", "q1", "prog", "q0", "delivered", "rejected"),
            board.missions.map { it.id }
        )
    }

    @Test fun parseClaimsLinksEvidenceAndSkipsMalformedLines() {
        val claimsJsonl = """
            {"id":"c1","ts":"2026-12-01T10:00:00","claim":"Tests passed","command":"pytest -q","exit_code":0,"output_hash":"abc123def456"}

            not json at all
            {"id":"c2","ts":"2026-12-01T11:00:00","claim":"Built","command":"make","exitCode":2,"outputHash":"zzz999"}
            {"no_id":true}
        """.trimIndent()
        val claims = OmegaMissionBoard.parseClaims(claimsJsonl)
        assertEquals(setOf("c1", "c2"), claims.keys)
        assertEquals("Tests passed", claims.getValue("c1").claim)
        assertEquals("pytest -q", claims.getValue("c1").command)
        assertEquals(0, claims.getValue("c1").exitCode)
        assertEquals("abc123def456", claims.getValue("c1").outputHash)
        assertEquals("2026-12-01T10:00:00", claims.getValue("c1").ts)
        assertEquals(2, claims.getValue("c2").exitCode)
        assertEquals("zzz999", claims.getValue("c2").outputHash)
        assertTrue(OmegaMissionBoard.parseClaims("").isEmpty())
        assertTrue(OmegaMissionBoard.parseClaims("garbage\n\n{bad").isEmpty())

        val missionsJson = """
            [{"id":"m-x","goal":"Linked","tier":0,"status":"delivered","created":"2026-12-02","evidence":["c1","c2","c-missing"]}]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(missionsJson, claimsJsonl)
        val mission = board.missions.single()
        assertEquals(listOf("c1", "c2", "c-missing"), mission.evidenceIds)
        assertEquals("Tests passed", board.claimsById[mission.evidenceIds[0]]?.claim)
        assertEquals("Built", board.claimsById[mission.evidenceIds[1]]?.claim)
        assertNull(board.claimsById[mission.evidenceIds[2]])
    }

    @Test fun filterMissionsSelectsEachWorkingSet() {
        val json = """
            [
              {"id":"rej","goal":"No","tier":1,"status":"rejected","created":"2026-02-07"},
              {"id":"done","goal":"Done","tier":0,"status":"delivered","created":"2026-02-06"},
              {"id":"q0","goal":"Auto","tier":0,"status":"queued","created":"2026-02-05"},
              {"id":"prog","goal":"Running","tier":1,"status":"in_progress","created":"2026-02-04"},
              {"id":"q1","goal":"Tap","tier":1,"status":"queued","created":"2026-02-03"},
              {"id":"q2","goal":"Deep","tier":2,"status":"queued","created":"2026-02-02"},
              {"id":"esc","goal":"Stuck","tier":1,"status":"escalated","created":"2026-02-01"}
            ]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(json, "")
        assertEquals(
            listOf("esc", "q2", "q1", "prog", "q0", "done", "rej"),
            OmegaMissionBoard.filterMissions(board, MissionFilter.ALL).map { it.id }
        )
        assertEquals(
            listOf("esc", "q2", "q1"),
            OmegaMissionBoard.filterMissions(board, MissionFilter.NEEDS_TAP).map { it.id }
        )
        assertEquals(
            listOf("q2", "q1", "prog", "q0"),
            OmegaMissionBoard.filterMissions(board, MissionFilter.ACTIVE).map { it.id }
        )
        assertEquals(
            listOf("done"),
            OmegaMissionBoard.filterMissions(board, MissionFilter.DELIVERED).map { it.id }
        )
        assertEquals(
            listOf("esc", "rej"),
            OmegaMissionBoard.filterMissions(board, MissionFilter.FAILED).map { it.id }
        )
    }

    // (g) EgoCdpProtocol

    @Test fun egoNormalizeUrlHandlesBlankSchemesDomainsAndSearch() {
        assertEquals("about:blank", EgoCdpProtocol.normalizeUrl("   "))
        assertEquals("about:blank", EgoCdpProtocol.normalizeUrl("about:blank"))
        assertEquals("https://github.com/login", EgoCdpProtocol.normalizeUrl("https://github.com/login"))
        assertEquals("https://x.com/home", EgoCdpProtocol.normalizeUrl("x.com/home"))
        assertEquals("https://duckduckgo.com/?q=micro1+apply", EgoCdpProtocol.normalizeUrl("micro1 apply"))
    }

    @Test fun egoParseTargetsFiltersPagesOnlyAndGuardsMalformedJson() {
        val raw = """
            [
              {"id":"p1","type":"page","title":"GitHub","url":"https://github.com","webSocketDebuggerUrl":"ws://127.0.0.1:19333/devtools/page/p1"},
              {"id":"w1","type":"service_worker","title":"SW","url":"https://github.com/sw.js","webSocketDebuggerUrl":"ws://127.0.0.1:19333/devtools/page/w1"},
              {"id":"p2","type":"page","title":"Missing WS","url":"https://example.com"},
              {"id":"p3","type":"page","title":"X","url":"https://x.com","webSocketDebuggerUrl":"ws://127.0.0.1:19333/devtools/page/p3"}
            ]
        """.trimIndent()
        val tabs = EgoCdpProtocol.parseTargetsJson(raw)
        assertEquals(listOf("p1", "p3"), tabs.map { it.id })
        assertEquals("GitHub", tabs[0].title)
        assertTrue(EgoCdpProtocol.parseTargetsJson("").isEmpty())
        assertTrue(EgoCdpProtocol.parseTargetsJson("not json").isEmpty())
    }

    @Test fun egoParseVersionBrowserExtractsBrowserSafely() {
        assertEquals(
            "Chrome/159.0.8154.58",
            EgoCdpProtocol.parseVersionBrowser("""{"Browser":"Chrome/159.0.8154.58","Protocol-Version":"1.3"}""")
        )
        assertNull(EgoCdpProtocol.parseVersionBrowser(""))
        assertNull(EgoCdpProtocol.parseVersionBrowser("{bad"))
    }

    @Test fun egoMapTouchToViewportMapsProportionallyAndGuardsZero() {
        assertEquals(ViewportPoint(0, 0), EgoCdpProtocol.mapTouchToViewport(50f, 50f, 0f, 100f, 412, 780))
        assertEquals(ViewportPoint(206, 390), EgoCdpProtocol.mapTouchToViewport(500f, 1000f, 1000f, 2000f, 412, 780))
        assertEquals(ViewportPoint(411, 779), EgoCdpProtocol.mapTouchToViewport(1200f, 2400f, 1000f, 2000f, 412, 780))
    }

    @Test fun egoCdpCommandBuildersEmitValidJsonRpc() {
        val start = Json.parseToJsonElement(EgoCdpProtocol.buildStartScreencastCommand(7, 412, 780, 70)).jsonObject
        assertEquals(7, start["id"]?.jsonPrimitive?.intOrNull)
        assertEquals("Page.startScreencast", start["method"]?.jsonPrimitive?.contentOrNull)
        assertEquals("jpeg", start["params"]?.jsonObject?.get("format")?.jsonPrimitive?.contentOrNull)

        val ack = Json.parseToJsonElement(EgoCdpProtocol.buildScreencastAckCommand(8, 42)).jsonObject
        assertEquals("Page.screencastFrameAck", ack["method"]?.jsonPrimitive?.contentOrNull)
        assertEquals(42, ack["params"]?.jsonObject?.get("sessionId")?.jsonPrimitive?.intOrNull)

        val wheel = Json.parseToJsonElement(
            EgoCdpProtocol.buildMouseEventCommand(9, "mouseWheel", 100, 200, "none", 0, deltaY = 120.5)
        ).jsonObject
        assertEquals("Input.dispatchMouseEvent", wheel["method"]?.jsonPrimitive?.contentOrNull)
        assertEquals(120.5, wheel["params"]?.jsonObject?.get("deltaY")?.jsonPrimitive?.double ?: 0.0, 0.001)

        val text = Json.parseToJsonElement(EgoCdpProtocol.buildInsertTextCommand(10, "hello@example.com")).jsonObject
        assertEquals("Input.insertText", text["method"]?.jsonPrimitive?.contentOrNull)
        assertEquals("hello@example.com", text["params"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull)
    }

    @Test fun egoBuildChromiumLaunchCommandQuotesProfileAndSetsFlags() {
        val cmd = EgoCdpProtocol.buildChromiumLaunchCommand("/data/user/0/ai.antidev/files/home", 19333)
        assertTrue(cmd.contains("--remote-debugging-port=19333"))
        assertTrue(cmd.contains("--disable-blink-features=AutomationControlled"))
        assertTrue(cmd.contains("--user-data-dir='/data/user/0/ai.antidev/files/home/.agent-browser-profile'"))
    }

    // (h) OmegaApexPack

    @Test fun apexPackEmptySelectionReturnsSkipMarker() {
        assertEquals(
            "echo '[APEX_PACK_SKIP] nothing selected'",
            OmegaApexPack.buildInstallCommand(emptySet(), "/data/home")
        )
    }

    @Test fun apexPackDefaultSelectionCommandContainsAllPacks() {
        val cmd = OmegaApexPack.buildInstallCommand(
            OmegaApexPack.defaultSelection(),
            "/data/home",
            "/sdcard/Documents/OmegaVault"
        )
        assertTrue(cmd.contains("chromium"))
        assertTrue(cmd.contains("ripgrep"))
        assertTrue(cmd.contains("scrapling"))
        assertTrue(cmd.contains("opencode"))
        assertTrue(cmd.contains("omega_shared"))
        assertTrue(cmd.contains("[APEX_PACK_DONE]"))
    }

    @Test fun apexPackSinglePackCliWeaponsOnlyIncludesRipgrepJqAndOmitsChromiumScrapling() {
        val cmd = OmegaApexPack.buildInstallCommand(
            setOf(ApexPackId.CLI_WEAPONS),
            "/data/home",
            "/sdcard/Documents/OmegaVault"
        )
        assertTrue(cmd.contains("ripgrep"))
        assertTrue(cmd.contains("jq"))
        assertFalse(cmd.contains("chromium"))
        assertFalse(cmd.contains("scrapling"))
        assertFalse(cmd.contains("omega_shared"))
        assertFalse(cmd.contains("opencode"))
    }

    @Test fun apexPackProbeInstalledDetectsSimulatedUsrBinAndSharedBridge() {
        val root = Files.createTempDirectory("apex-probe-root").toFile()
        val vault = Files.createTempDirectory("apex-probe-vault").toFile()
        try {
            val home = File(root, "home")
            home.mkdirs()
            val usrBin = File(root, "usr/bin")
            usrBin.mkdirs()
            File(usrBin, "chromium-browser").writeText("")
            File(usrBin, "rg").writeText("")
            File(usrBin, "jq").writeText("")
            File(usrBin, "opencode").writeText("")
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")

            val probe = OmegaApexPack.probeInstalled(home, vault)
            assertTrue(probe[ApexPackId.SHARED_BRIDGE] == true)
            assertTrue(probe[ApexPackId.CHROMIUM_EGO] == true)
            assertTrue(probe[ApexPackId.CLI_WEAPONS] == true)
            assertTrue(probe[ApexPackId.FREE_CODER] == true)
            assertFalse(probe[ApexPackId.RESEARCH_PYTHON] == true)
        } finally {
            root.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    // (i) Phase 2: deadline math, deadline sync, Ego Agent Spaces

    @Test fun daysUntilDeadlineAndOverdueActiveMissionsFloatToTopWithAccurateOverdueCount() {
        assertEquals(-5, OmegaMissionBoard.daysUntilDeadline("2026-12-08", "2026-12-13"))
        assertEquals(0, OmegaMissionBoard.daysUntilDeadline("2026-12-13", "2026-12-13"))
        assertEquals(7, OmegaMissionBoard.daysUntilDeadline("2026-12-20T09:00:00", "2026-12-13"))
        assertNull(OmegaMissionBoard.daysUntilDeadline(null, "2026-12-13"))
        assertNull(OmegaMissionBoard.daysUntilDeadline("", "2026-12-13"))
        assertNull(OmegaMissionBoard.daysUntilDeadline("not-a-date", "2026-12-13"))
        assertNull(OmegaMissionBoard.daysUntilDeadline("2026-12-08", "garbage"))

        val json = """
            [
              {"id":"future","goal":"Future","tier":0,"status":"queued","created":"2026-12-12","deadline":"2026-12-20"},
              {"id":"overdue-old","goal":"Old overdue","tier":0,"status":"queued","created":"2026-12-10","deadline":"2026-12-08"},
              {"id":"progress-overdue","goal":"Running overdue","tier":1,"status":"in_progress","created":"2026-12-11","deadline":"2026-12-11"},
              {"id":"esc-overdue","goal":"Escalated overdue","tier":1,"status":"escalated","created":"2026-12-09","deadline":"2026-12-01"},
              {"id":"esc-new","goal":"Escalated no deadline","tier":0,"status":"escalated","created":"2026-12-12"}
            ]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(json, "", todayIso = "2026-12-13")
        assertEquals(3, board.overdueCount)
        assertEquals(listOf("esc-overdue", "overdue-old", "progress-overdue"), board.missions.take(3).map { it.id })
        assertEquals(-12, board.missions.single { it.id == "esc-overdue" }.daysUntilDeadline)
        assertEquals(-5, board.missions.single { it.id == "overdue-old" }.daysUntilDeadline)
        assertEquals(-2, board.missions.single { it.id == "progress-overdue" }.daysUntilDeadline)
        assertEquals(7, board.missions.single { it.id == "future" }.daysUntilDeadline)
        assertNull(board.missions.single { it.id == "esc-new" }.daysUntilDeadline)
    }

    @Test fun bridgeDeadlineSyncCommandContainsDeadlineSyncAndQueueEnv() {
        val home = Files.createTempDirectory("omega-home").toFile()
        val vault = Files.createTempDirectory("omega-vault").toFile()
        try {
            val decree = File(vault, "omega_shared/exocortex/decree.py")
            decree.parentFile.mkdirs()
            decree.writeText("# decree\n")
            val paths = OmegaBridge.resolve(home, vault)
            val cmd = OmegaBridge.buildDeadlineSyncCommand(paths)
            assertTrue(cmd.contains("deadline_sync.py"))
            assertTrue(cmd.contains("OMEGA_QUEUE"))
            assertEquals(
                "${OmegaBridge.envPrefix(paths)} python3 " +
                    OmegaIntake.shellQuote(File(paths.exocortexDir, "deadline_sync.py").absolutePath),
                cmd
            )
        } finally {
            home.deleteRecursively()
            vault.deleteRecursively()
        }
    }

    @Test fun egoParseSpacesJsonInvertsMapAndHandlesMalformedSafely() {
        assertEquals(mapOf("T1" to "agent-1"), EgoCdpProtocol.parseSpacesJson("""{"agent-1":"T1"}"""))
        assertEquals(
            mapOf("T1" to "agent-1", "T2" to "agent-2"),
            EgoCdpProtocol.parseSpacesJson("""{"agent-1":"T1","agent-2":"T2"}""")
        )
        assertTrue(EgoCdpProtocol.parseSpacesJson("").isEmpty())
        assertTrue(EgoCdpProtocol.parseSpacesJson("not json").isEmpty())
        assertTrue(EgoCdpProtocol.parseSpacesJson("{bad").isEmpty())
        assertTrue(EgoCdpProtocol.parseSpacesJson("""["agent-1"]""").isEmpty())
        assertTrue(EgoCdpProtocol.parseSpacesJson("""{"agent-1":123}""").isEmpty())
    }

    @Test fun egoBuildChromiumLaunchCommandIncludesAutoInstallGuard() {
        val cmd = EgoCdpProtocol.buildChromiumLaunchCommand("/data/user/0/ai.antidev/files/home", 19333)
        assertTrue(cmd.contains("pkg install -y x11-repo"))
        assertTrue(cmd.contains("pkg update -y"))
        assertTrue(cmd.contains("pkg install -y chromium nodejs-lts curl"))
        assertTrue(cmd.contains("chromium"))
        assertTrue(cmd.contains("command -v chromium-browser"))
        assertTrue(cmd.contains("--remote-debugging-port=19333"))
    }

    @Test fun parseBoardDoesNotMarkDeliveredOrRejectedPastDeadlineAsOverdue() {
        val json = """
            [
              {"id":"done-past","goal":"Done past deadline","tier":0,"status":"delivered","created":"2026-12-01","deadline":"2026-12-05"},
              {"id":"rej-past","goal":"Rejected past deadline","tier":0,"status":"rejected","created":"2026-12-02","deadline":"2026-12-04"},
              {"id":"active-past","goal":"Active past deadline","tier":0,"status":"queued","created":"2026-12-03","deadline":"2026-12-06"}
            ]
        """.trimIndent()
        val board = OmegaMissionBoard.parseBoard(json, "", todayIso = "2026-12-13")
        assertEquals(1, board.overdueCount)
        assertEquals(-8, board.missions.single { it.id == "done-past" }.daysUntilDeadline)
        assertEquals(-9, board.missions.single { it.id == "rej-past" }.daysUntilDeadline)
        assertEquals(-7, board.missions.single { it.id == "active-past" }.daysUntilDeadline)
        assertEquals("active-past", board.missions.first().id)
    }

    @Test fun captureWidgetIntentActionsAreDistinctAndNonBlank() {
        val actions = listOf(
            ai.antigem.ui.homescreen.OmegaCaptureWidget.ACTION_OMEGA_SPEAK,
            ai.antigem.ui.homescreen.OmegaCaptureWidget.ACTION_OMEGA_QUEUE,
            ai.antigem.ui.homescreen.OmegaCaptureWidget.ACTION_OMEGA_EGO,
        )
        assertTrue(actions.all { it.isNotBlank() })
        assertEquals(3, actions.toSet().size)
    }
}
