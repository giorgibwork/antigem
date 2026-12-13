package ai.antigem.data.intake

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private const val WORK_NAME = "omega_nightly_backup"

object OmegaBackupSnapshot {
    data class SnapshotResult(
        val ok: Boolean,
        val archive: File?,
        val entries: Int,
        val error: String? = null
    )

    val STATE_FILES = listOf(
        "queue/missions.json",
        "queue/checkpoints.json",
        "ledger/claims.jsonl",
        "notes_fts5.db",
        "exocortex.json"
    )

    fun createVerifiedSnapshot(
        stateRoot: File,
        backupsDir: File,
        keepLast: Int = 14,
        timestamp: String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    ): SnapshotResult {
        val collected = STATE_FILES.mapNotNull { relative ->
            val file = File(stateRoot, relative)
            if (file.isFile) file to relative.replace(File.separatorChar, '/') else null
        }
        if (collected.isEmpty()) {
            return SnapshotResult(ok = true, archive = null, entries = 0)
        }
        val tmpFile = File(backupsDir, "omega_shared_$timestamp.zip.tmp")
        val finalZip = File(backupsDir, "omega_shared_$timestamp.zip")
        try {
            backupsDir.mkdirs()
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { zip ->
                for ((file, entryName) in collected) {
                    zip.putNextEntry(ZipEntry(entryName))
                    file.inputStream().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            // Verify the .tmp archive before it becomes the real snapshot.
            ZipFile(tmpFile).use { verified ->
                val entries = verified.entries().toList()
                if (entries.size != collected.size) {
                    throw IOException("snapshot entry count ${entries.size} != ${collected.size}")
                }
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                for (entry in entries) {
                    verified.getInputStream(entry).use { input ->
                        while (input.read(buffer) != -1) {
                            // Read every entry to its end so a truncated/corrupt entry fails here.
                        }
                    }
                }
            }
            if (finalZip.exists()) {
                finalZip.delete()
            }
            if (!tmpFile.renameTo(finalZip)) {
                throw IOException("could not rename snapshot tmp file to $finalZip")
            }
        } catch (e: Exception) {
            runCatching { tmpFile.delete() }
            return SnapshotResult(ok = false, archive = null, entries = 0, error = e.message)
        }
        val archives = backupsDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("omega_shared_") && it.name.endsWith(".zip") }
            ?.sortedByDescending { it.name }
            .orEmpty()
        archives.drop(keepLast.coerceAtLeast(0)).forEach { it.delete() }
        return SnapshotResult(ok = true, archive = finalZip, entries = collected.size)
    }

    fun restoreSnapshot(archive: File, targetRoot: File): Int {
        targetRoot.mkdirs()
        val rootCanonical = targetRoot.canonicalFile
        ZipFile(archive).use { zip ->
            val entries = zip.entries().toList()
            // Validate every destination first so a Zip Slip entry aborts before anything is written.
            for (entry in entries) {
                if (entry.isDirectory) continue
                val destCanonical = File(targetRoot, entry.name).canonicalFile
                val inside = destCanonical.path == rootCanonical.path ||
                    destCanonical.path.startsWith(rootCanonical.path + File.separator)
                if (!inside) {
                    throw SecurityException("Zip Slip rejected entry: ${entry.name}")
                }
            }
            var extracted = 0
            for (entry in entries) {
                if (entry.isDirectory) continue
                val dest = File(targetRoot, entry.name)
                dest.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                extracted++
            }
            return extracted
        }
    }
}

/** F5 — nightly kernel backup through the kernel's own backup tool. */
class OmegaBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val paths = OmegaBridge.resolve(File(OmegaIntake.homePath(applicationContext)))
        val snap = OmegaBackupSnapshot.createVerifiedSnapshot(paths.sharedRoot, paths.backupsDir)
        if (!snap.ok) return Result.retry()
        val pyScript = File(OmegaIntake.homePath(applicationContext), "tools/omega_backup.py")
        if (pyScript.isFile) {
            val res = OmegaIntake.runKernelCommandSuspend(
                applicationContext, "omega-backup",
                "python3 " + OmegaIntake.shellQuote(pyScript.absolutePath)
            )
            if (!res.ok) return Result.retry()
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<OmegaBackupWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
