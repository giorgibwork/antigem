package ai.antigem.data.intake

import java.io.File

data class OmegaBridgePaths(
    val exocortexDir: File,
    val sharedRoot: File,
    val queueFile: File,
    val actionQueueFile: File,
    val notesDbFile: File,
    val ledgerFile: File,
    val configFile: File,
    val checkpointFile: File,
    val incomingDir: File,
    val backupsDir: File,
    val usingSharedBridge: Boolean
)

object OmegaBridge {
    const val DEFAULT_SHARED_VAULT = "/sdcard/Documents/OmegaVault"

    fun resolve(homeDir: File, vaultRoot: File = File(DEFAULT_SHARED_VAULT)): OmegaBridgePaths {
        return if (File(vaultRoot, "omega_shared/exocortex/decree.py").isFile) {
            val sharedRoot = File(vaultRoot, "omega_shared")
            OmegaBridgePaths(
                exocortexDir = File(sharedRoot, "exocortex"),
                sharedRoot = sharedRoot,
                queueFile = File(sharedRoot, "queue/missions.json"),
                actionQueueFile = File(vaultRoot, "Inbox/ACTION_QUEUE.md"),
                notesDbFile = File(sharedRoot, "notes_fts5.db"),
                ledgerFile = File(sharedRoot, "ledger/claims.jsonl"),
                configFile = File(sharedRoot, "exocortex.json"),
                checkpointFile = File(sharedRoot, "queue/checkpoints.json"),
                incomingDir = File(vaultRoot, "Inbox/incoming"),
                backupsDir = File(vaultRoot, "backups"),
                usingSharedBridge = true
            )
        } else {
            val sharedRoot = File(homeDir, ".antigem/omega")
            OmegaBridgePaths(
                exocortexDir = File(homeDir, "projects/Absolute-max/exocortex"),
                sharedRoot = sharedRoot,
                queueFile = File(sharedRoot, "queue/missions.json"),
                actionQueueFile = File(homeDir, "Inbox/ACTION_QUEUE.md"),
                notesDbFile = File(sharedRoot, "notes_fts5.db"),
                ledgerFile = File(sharedRoot, "ledger/claims.jsonl"),
                configFile = File(sharedRoot, "exocortex.json"),
                checkpointFile = File(sharedRoot, "queue/checkpoints.json"),
                incomingDir = File(homeDir, "Inbox/incoming"),
                backupsDir = File(sharedRoot, "backups"),
                usingSharedBridge = false
            )
        }
    }

    fun envPrefix(paths: OmegaBridgePaths): String {
        return "TMPDIR=\$HOME " +
            "OMEGA_QUEUE=" + OmegaIntake.shellQuote(paths.queueFile.absolutePath) + " " +
            "OMEGA_ACTION_QUEUE=" + OmegaIntake.shellQuote(paths.actionQueueFile.absolutePath) + " " +
            "OMEGA_NOTES_DB=" + OmegaIntake.shellQuote(paths.notesDbFile.absolutePath) + " " +
            "OMEGA_LEDGER=" + OmegaIntake.shellQuote(paths.ledgerFile.absolutePath) + " " +
            "OMEGA_EXOCORTEX_CONFIG=" + OmegaIntake.shellQuote(paths.configFile.absolutePath) + " " +
            "OMEGA_CHECKPOINT=" + OmegaIntake.shellQuote(paths.checkpointFile.absolutePath)
    }

    fun buildDecreeCommand(paths: OmegaBridgePaths, goal: String, source: String = "share"): String {
        return "${envPrefix(paths)} python3 ${OmegaIntake.shellQuote(File(paths.exocortexDir, "decree.py").absolutePath)} --source ${OmegaIntake.shellQuote(source)} ${OmegaIntake.shellQuote(goal)}"
    }

    fun buildIngestCommand(paths: OmegaBridgePaths, filePath: String, source: String = "watcher"): String {
        return "${envPrefix(paths)} python3 ${OmegaIntake.shellQuote(File(paths.exocortexDir, "memory_door.py").absolutePath)} ingest ${OmegaIntake.shellQuote(filePath)} --source ${OmegaIntake.shellQuote(source)}"
    }

    fun buildApproveTier1Command(paths: OmegaBridgePaths, missionId: String, note: String = "Approved via notification shade"): String {
        return "${envPrefix(paths)} python3 ${OmegaIntake.shellQuote(File(paths.exocortexDir, "mission_queue.py").absolutePath)} approve ${OmegaIntake.shellQuote(missionId)} --note ${OmegaIntake.shellQuote(note)}"
    }

    fun buildRejectCommand(paths: OmegaBridgePaths, missionId: String, note: String = "Rejected via notification shade"): String {
        return "${envPrefix(paths)} python3 ${OmegaIntake.shellQuote(File(paths.exocortexDir, "mission_queue.py").absolutePath)} set ${OmegaIntake.shellQuote(missionId)} rejected --note ${OmegaIntake.shellQuote(note)}"
    }

    fun buildDeadlineSyncCommand(paths: OmegaBridgePaths): String {
        return "${envPrefix(paths)} python3 ${OmegaIntake.shellQuote(File(paths.exocortexDir, "deadline_sync.py").absolutePath)}"
    }
}
