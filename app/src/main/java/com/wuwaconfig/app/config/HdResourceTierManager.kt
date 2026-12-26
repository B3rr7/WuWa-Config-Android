package com.wuwaconfig.app.config

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.wuwaconfig.app.backend.AccessBackend
import com.wuwaconfig.app.backend.PUSH_RETRY_COUNT
import com.wuwaconfig.app.backend.retryIO
import com.wuwaconfig.app.backend.shQuote
import com.wuwaconfig.app.model.GamePaths
import com.wuwaconfig.app.model.LogLevel
import com.wuwaconfig.app.model.LogRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal const val RESOURCE_TIER_KEY = "ResourceQualityTier"
internal const val RESOURCE_TIER_SD = 1
internal const val RESOURCE_TIER_HD = 2

internal enum class GameProcessState {
    Running,
    Stopped,
    Unknown,
}

internal data class FileOwnership(
    val uid: Int,
    val gid: Int,
    val mode: String,
)

private val SQL_IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
private val FILE_MODE = Regex("[0-7]{3,4}")

internal fun gameProcessCheckCommand(packageName: String): String {
    val pkg = shQuote(packageName)
    return "if command -v pidof >/dev/null 2>&1; then " +
        "if pidof $pkg >/dev/null 2>&1; then echo RUNNING; else echo STOPPED; fi; " +
        "else echo UNKNOWN; fi"
}

internal fun parseGameProcessState(output: String?): GameProcessState =
    when (output?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }) {
        "RUNNING" -> GameProcessState.Running
        "STOPPED" -> GameProcessState.Stopped
        else -> GameProcessState.Unknown
    }

internal fun ownershipReadCommand(path: String): String = "stat -c '%u:%g:%a' ${shQuote(path)} 2>/dev/null"

internal fun parseFileOwnership(output: String?): FileOwnership? {
    val line = output?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() } ?: return null
    val parts = line.split(':')
    if (parts.size != 3) return null
    val uid = parts[0].toIntOrNull() ?: return null
    val gid = parts[1].toIntOrNull() ?: return null
    val rawMode = parts[2].trim()
    if (!FILE_MODE.matches(rawMode)) return null
    val mode = rawMode.trimStart('0').ifEmpty { "0" }
    return FileOwnership(uid = uid, gid = gid, mode = mode)
}

internal fun ownershipRestoreCommand(
    path: String,
    ownership: FileOwnership,
): String =
    "chown ${ownership.uid}:${ownership.gid} ${shQuote(path)} && " +
        "chmod ${ownership.mode} ${shQuote(path)}"

internal fun shellUid(output: String?): Int? = output?.lineSequence()?.map { it.trim() }?.lastOrNull { it.isNotEmpty() }?.toIntOrNull()

/**
 * Opens the staged copy of the game's [DeviceStorage.db] read-write (so SQLite can
 * recover a hot journal), sets [RESOURCE_TIER_KEY] to [targetTier], and verifies the
 * row before returning. The previous raw value is returned so callers can tell
 * "already HD" from an actual change.
 */
internal fun patchDeviceStorageTierSqlite(
    dbFile: File,
    table: String,
    targetTier: Int,
): String? {
    require(SQL_IDENTIFIER.matches(table)) { "Unsafe table name: $table" }
    val db =
        SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        )
    try {
        val previous =
            db.rawQuery("SELECT value FROM $table WHERE key=?", arrayOf(RESOURCE_TIER_KEY)).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        val target = targetTier.toString()
        if (previous == target) return previous

        db.beginTransaction()
        try {
            val values =
                ContentValues().apply {
                    put("key", RESOURCE_TIER_KEY)
                    put("value", target)
                }
            val updated = db.update(table, values, "key=?", arrayOf(RESOURCE_TIER_KEY))
            if (updated == 0) {
                db.insertOrThrow(table, null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        val actual =
            db.rawQuery("SELECT value FROM $table WHERE key=?", arrayOf(RESOURCE_TIER_KEY)).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        if (actual != target) {
            throw IllegalStateException("DeviceStorage.db tier verification failed: expected $target, read $actual")
        }
        return previous
    } finally {
        db.close()
    }
}

internal fun readDeviceStorageTierSqlite(
    dbFile: File,
    table: String,
): String? {
    require(SQL_IDENTIFIER.matches(table)) { "Unsafe table name: $table" }
    val db =
        SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        )
    try {
        return db.rawQuery("SELECT value FROM $table WHERE key=?", arrayOf(RESOURCE_TIER_KEY)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } finally {
        db.close()
    }
}

/**
 * Applies the second half of the HD resource-tier override on deploy:
 *
 *  1. `DeviceProfiles.ini` (generated by [ConfigGenerator]) lifts the `_Lowest`
 *     profile chain to `Android_Mid`, so the launcher reports HD as supported.
 *  2. `DeviceStorage.db` must store `LocalStorage.ResourceQualityTier = 2`.
 *
 * This manager handles step 2. It requires a root shell so it can prove the game
 * process is stopped, back up the database, replace it atomically through the
 * backend, and restore the original owner/group/mode. The game tolerates a clean
 * `DELETE`-mode database; any stale rollback journal is removed only after the
 * updated copy is ready, and a pending cold journal is staged and recovered in the
 * local copy before editing.
 */
class HdResourceTierManager(
    private val context: Context,
    private val backend: AccessBackend,
    private val dbPath: String = GamePaths.DEVICE_STORAGE_DB_PATH,
    private val tableName: String = gameProfile().deviceStorageTable,
    private val gamePackage: String = GamePaths.packageName,
    private val patchDb: (File, String, Int) -> String? = ::patchDeviceStorageTierSqlite,
    private val readTier: (File, String) -> String? = ::readDeviceStorageTierSqlite,
) {
    suspend fun readCurrentTier(): Result<Int?> =
        withContext(Dispatchers.IO) {
            try {
                if (!backend.isConnected) {
                    throw Exception("Connect to the device first to read the current resource tier.")
                }
                if (!backend.fileExists(dbPath).getOrElse { false }) {
                    throw Exception("DeviceStorage.db not found at $dbPath. Launch the game once, close it, then retry.")
                }
                val stageDir = File(context.cacheDir, "hd_tier_read_${UUID.randomUUID()}").also { it.mkdirs() }
                try {
                    val localDb = File(stageDir, "DeviceStorage.db")
                    val localJournal = File(journalPathFor(localDb.absolutePath))
                    localJournal.delete()
                    localDb.writeBytes(backend.readFileBytes(dbPath).getOrThrow())
                    val journalPath = journalPathFor(dbPath)
                    if (backend.fileExists(journalPath).getOrElse { false }) {
                        val journalBytes =
                            backend.readFileBytes(journalPath).getOrElse { e ->
                                throw Exception("Could not read pending DeviceStorage.db journal: ${e.message}")
                            }
                        localJournal.writeBytes(journalBytes)
                    }
                    val raw = readTier(localDb, tableName)
                    Result.success(raw?.trim()?.toIntOrNull())
                } finally {
                    stageDir.deleteRecursively()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun applyResourceQualityTier(
        targetTier: Int,
        onProgress: (String) -> Unit,
    ): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (targetTier != RESOURCE_TIER_SD && targetTier != RESOURCE_TIER_HD) {
                    throw Exception("Unsupported resource tier $targetTier (expected 1=SD or 2=HD).")
                }
                val targetName = if (targetTier == RESOURCE_TIER_HD) "HD" else "SD"
                LogRepository.add("ResourceTier: starting $targetName tier update")
                onProgress("Checking root access...")
                val uidOutput =
                    backend.executeShellCommand("id -u").getOrElse { e ->
                        throw Exception(
                            "Resource tier override needs Root access so the game can be verified stopped and " +
                                "DeviceStorage.db ownership restored (${e.message}).",
                        )
                    }
                if (shellUid(uidOutput) != 0) {
                    throw Exception(
                        "Resource tier override needs Root access (shell uid ${shellUid(uidOutput) ?: "unknown"}). " +
                            "Switch to Root mode and retry.",
                    )
                }

                onProgress("Checking that Wuthering Waves is stopped...")
                val stateOutput =
                    backend.executeShellCommand(gameProcessCheckCommand(gamePackage)).getOrElse { e ->
                        throw Exception("Could not check whether the game is running: ${e.message}")
                    }
                when (parseGameProcessState(stateOutput)) {
                    GameProcessState.Stopped -> Unit
                    GameProcessState.Running ->
                        throw Exception(
                            "Close Wuthering Waves completely before changing the resource tier. " +
                                "DeviceStorage.db was not changed.",
                        )
                    GameProcessState.Unknown ->
                        throw Exception("Could not verify that Wuthering Waves is stopped; DeviceStorage.db was not changed.")
                }

                if (!backend.fileExists(dbPath).getOrElse { false }) {
                    throw Exception("DeviceStorage.db not found at $dbPath. Launch the game once, close it, then retry.")
                }

                val ownership =
                    parseFileOwnership(backend.executeShellCommand(ownershipReadCommand(dbPath)).getOrNull())
                        ?: throw Exception(
                            "Could not read DeviceStorage.db owner/mode; refusing to replace the database.",
                        )

                val journalPath = journalPathFor(dbPath)
                val remoteJournalExists = backend.fileExists(journalPath).getOrElse { false }
                val stageDir = File(context.cacheDir, "hd_tier_${UUID.randomUUID()}").also { it.mkdirs() }
                try {
                    onProgress("Reading DeviceStorage.db...")
                    val localDb = File(stageDir, "DeviceStorage.db")
                    val localJournal = File(journalPathFor(localDb.absolutePath))
                    localJournal.delete()
                    localDb.writeBytes(backend.readFileBytes(dbPath).getOrThrow())
                    if (remoteJournalExists) {
                        val journalBytes =
                            backend.readFileBytes(journalPath).getOrElse { e ->
                                throw Exception("Could not read pending DeviceStorage.db journal: ${e.message}")
                            }
                        localJournal.writeBytes(journalBytes)
                    }

                    onProgress("Patching resource tier to $targetName...")
                    val previous = patchDb(localDb, tableName, targetTier)
                    // SQLite closes a normal DELETE-mode database cleanly; remove any
                    // leftover local journal so it is never pushed beside the new DB.
                    if (localJournal.exists()) localJournal.delete()

                    if (previous == targetTier.toString() && !remoteJournalExists) {
                        LogRepository.add(
                            "ResourceTier: DeviceStorage.db already has ResourceQualityTier=$targetTier ($targetName); no write needed",
                        )
                        return@withContext Result.success(
                            "$targetName resource tier already active (ResourceQualityTier=$targetTier)",
                        )
                    }

                    onProgress("Backing up DeviceStorage.db...")
                    val backupPath =
                        backend.backupFile(dbPath).getOrElse { e ->
                            throw Exception("Backup of DeviceStorage.db failed; refusing to modify it: ${e.message}")
                        }
                    LogRepository.add("ResourceTier: backed up DeviceStorage.db to $backupPath")
                    if (remoteJournalExists) {
                        val journalBackup =
                            backend.backupFile(journalPath).getOrElse { e ->
                                throw Exception(
                                    "Backup of DeviceStorage.db-journal failed; refusing to modify the database: ${e.message}",
                                )
                            }
                        LogRepository.add("ResourceTier: backed up DeviceStorage.db-journal to $journalBackup")
                    }

                    onProgress("Writing updated DeviceStorage.db...")
                    retryIO(times = PUSH_RETRY_COUNT + 1, backoffMs = 300L) {
                        backend.pushFile(localDb.absolutePath, dbPath).getOrThrow()
                    }

                    val restore =
                        backend.executeShellCommand(ownershipRestoreCommand(dbPath, ownership)).getOrElse { e ->
                            throw Exception(
                                "DeviceStorage.db was written, but owner/mode restore failed: ${e.message}. " +
                                    "Restore backup: $backupPath",
                            )
                        }
                    if (restore.isNotEmpty()) {
                        LogRepository.add("ResourceTier: ownership restore output: ${restore.take(120)}")
                    }
                    val restored =
                        parseFileOwnership(backend.executeShellCommand(ownershipReadCommand(dbPath)).getOrNull())
                    if (restored != ownership) {
                        val actual = restored?.let { "${it.uid}:${it.gid}:${it.mode}" } ?: "unknown"
                        throw Exception(
                            "DeviceStorage.db owner/mode changed after write " +
                                "(expected ${ownership.uid}:${ownership.gid}:${ownership.mode}, got $actual). " +
                                "Backup: $backupPath",
                        )
                    }

                    // Delete the stale rollback journal only AFTER the updated database
                    // is in place and its ownership verified. Deleting it first would turn
                    // a failed push into an unrecoverable half-written database.
                    if (backend.fileExists(journalPath).getOrElse { false }) {
                        retryIO(times = PUSH_RETRY_COUNT + 1, backoffMs = 300L) {
                            backend.deleteFile(journalPath).getOrThrow()
                        }
                        LogRepository.add("ResourceTier: removed stale DeviceStorage.db-journal")
                    }

                    LogRepository.add(
                        "ResourceTier: ResourceQualityTier=$previous -> $targetTier ($targetName) written; " +
                            "owner/mode ${ownership.uid}:${ownership.gid}:${ownership.mode} restored",
                        LogLevel.SUCCESS,
                    )
                    val detail =
                        if (targetTier == RESOURCE_TIER_HD) {
                            "HD resource tier enabled (ResourceQualityTier=2). " +
                                "Download the HD resource pack from the in-game resource update. " +
                                "Backup: $backupPath"
                        } else {
                            "SD resource tier restored (ResourceQualityTier=1). " +
                                "Regenerate and deploy DeviceProfiles.ini to return the profile chain to Android_Lowest. " +
                                "Backup: $backupPath"
                        }
                    Result.success(detail)
                } finally {
                    stageDir.deleteRecursively()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogRepository.add("ResourceTier: update failed: ${e.message}", LogLevel.ERROR)
                Result.failure(e)
            }
        }
}
