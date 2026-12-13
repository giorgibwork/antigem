package ai.antigem.data.intake

import kotlinx.coroutines.test.runTest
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
}
