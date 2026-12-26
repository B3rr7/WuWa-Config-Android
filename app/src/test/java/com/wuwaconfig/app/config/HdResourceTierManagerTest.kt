package com.wuwaconfig.app.config

import android.content.Context
import com.wuwaconfig.app.backend.AccessBackend
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import java.io.File

private class TierFakeBackend : AccessBackend {
    override val isConnected: Boolean = true

    var uidOutput: String = "0"
    var processOutput: String = "STOPPED"
    var currentStat: String = "10338:1015:660"
    var failOwnershipRestore: Boolean = false

    val files = mutableMapOf<String, ByteArray>()
    val events = mutableListOf<String>()
    val commands = mutableListOf<String>()
    val pushedFiles = mutableListOf<Pair<String, ByteArray>>()
    var backupCalls: Int = 0

    override suspend fun connect(): Result<Unit> = Result.success(Unit)

    override fun disconnect() = Unit

    override suspend fun executeShellCommand(command: String): Result<String> {
        commands.add(command)
        return when {
            command == "id -u" -> Result.success(uidOutput)
            command.contains("pidof") -> Result.success(processOutput)
            command.contains("stat -c") -> Result.success(currentStat)
            command.contains("chown") -> {
                if (failOwnershipRestore) {
                    Result.failure(Exception("chown: Operation not permitted"))
                } else {
                    val owner = Regex("""chown (\d+):(\d+)""").find(command)
                    val mode = Regex("""chmod ([0-7]+)""").find(command)
                    if (owner != null && mode != null) {
                        currentStat = "${owner.groupValues[1]}:${owner.groupValues[2]}:${mode.groupValues[1]}"
                    }
                    events.add("restore-owner")
                    Result.success("")
                }
            }
            else -> Result.success("")
        }
    }

    override suspend fun pushFile(
        sourcePath: String,
        targetPath: String,
    ): Result<String> {
        val bytes = File(sourcePath).readBytes()
        pushedFiles.add(targetPath to bytes)
        files[targetPath] = bytes
        events.add("push")
        return Result.success("pushed")
    }

    override suspend fun ensureDirectoryExists(dirPath: String): Result<String> = Result.success(dirPath)

    override suspend fun fileExists(path: String): Result<Boolean> = Result.success(files.containsKey(path))

    override suspend fun listDirectory(path: String): Result<List<String>> = Result.success(emptyList())

    override suspend fun backupFile(path: String): Result<String> {
        backupCalls += 1
        events.add("backup")
        return Result.success("$path.backup_1")
    }

    override suspend fun readFile(path: String): Result<String> = files[path]?.let { Result.success(it.decodeToString()) } ?: Result.failure(Exception("missing $path"))

    override suspend fun readFileBytes(path: String): Result<ByteArray> = files[path]?.let { Result.success(it.copyOf()) } ?: Result.failure(Exception("missing $path"))

    override suspend fun copyFile(
        sourcePath: String,
        targetPath: String,
    ): Result<String> = Result.success(targetPath)

    override suspend fun deleteFile(path: String): Result<Unit> {
        if (files.remove(path) == null) return Result.failure(Exception("missing $path"))
        events.add("delete:${path.substringAfterLast('/')}")
        return Result.success(Unit)
    }
}

class HdResourceTierManagerTest {
    private lateinit var tempDir: File
    private lateinit var backend: TierFakeBackend
    private lateinit var context: Context

    private val dbPath = "/remote/Client/Saved/DeviceSaved/DeviceStorage.db"
    private val journalPath = journalPathFor(dbPath)

    @Before
    fun setup() {
        tempDir =
            File.createTempFile("hd_tier", "tmp").also {
                it.delete()
                it.mkdirs()
            }
        backend = TierFakeBackend()
        context = Mockito.mock(Context::class.java)
        Mockito.`when`(context.cacheDir).thenReturn(tempDir)
    }

    @After
    fun teardown() {
        tempDir.deleteRecursively()
    }

    private fun manager(
        patch: (File, String, Int) -> String?,
        read: (File, String) -> String? = { _, _ -> null },
    ): HdResourceTierManager =
        HdResourceTierManager(
            context = context,
            backend = backend,
            dbPath = dbPath,
            tableName = "LocalStorage",
            gamePackage = "com.kurogame.wutheringwaves.global",
            patchDb = patch,
            readTier = read,
        )

    private val fakePatch: (File, String, Int) -> String? = { file, _, tier ->
        val previous = file.readText().substringAfter("tier=", "").trim().ifEmpty { null }
        file.writeText("tier=$tier")
        previous
    }

    @Test
    fun `reads current tier from DeviceStorage db`() =
        runBlocking {
            backend.files[dbPath] = "tier=2".toByteArray()
            val result = manager(fakePatch) { _, _ -> "2" }.readCurrentTier()
            assertTrue(result.isSuccess)
            assertEquals(2, result.getOrNull())
            assertEquals(0, backend.backupCalls)
            assertTrue(backend.pushedFiles.isEmpty())
            assertTrue(tempDir.listFiles()?.none { it.name.startsWith("hd_tier_read_") } == true)
        }

    @Test
    fun `read maps missing tier row to null and reports missing db`() =
        runBlocking {
            backend.files[dbPath] = "tier=1".toByteArray()
            assertTrue(manager(fakePatch) { _, _ -> null }.readCurrentTier().isSuccess)
            assertEquals(null, manager(fakePatch) { _, _ -> null }.readCurrentTier().getOrNull())

            backend.files.remove(dbPath)
            val missing = manager(fakePatch).readCurrentTier()
            assertTrue(missing.isFailure)
            assertTrue(missing.exceptionOrNull()?.message.orEmpty().contains("not found"))
        }

    @Test
    fun `switching back to SD writes tier 1 with a backup`() =
        runBlocking {
            backend.files[dbPath] = "tier=2".toByteArray()
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_SD) { }
            assertTrue(result.isSuccess)
            val message = result.getOrThrow()
            assertTrue(message.contains("SD resource tier restored"))
            assertTrue(message.contains("ResourceQualityTier=1"))
            assertTrue(message.contains("backup_1"))
            assertEquals(1, backend.backupCalls)
            assertEquals("tier=1", backend.files[dbPath]?.decodeToString())
            assertEquals("10338:1015:660", backend.currentStat)
        }

    @Test
    fun `ownership parser accepts unit-gid-mode and normalises leading zero`() {
        assertEquals(FileOwnership(10338, 1015, "660"), parseFileOwnership("10338:1015:660\n"))
        assertEquals(FileOwnership(10338, 1015, "660"), parseFileOwnership("10338:1015:0660"))
        assertEquals(null, parseFileOwnership(""))
        assertEquals(null, parseFileOwnership("10338:1015"))
        assertEquals(null, parseFileOwnership("u:g:660"))
    }

    @Test
    fun `process state parser treats only explicit markers as conclusive`() {
        assertEquals(GameProcessState.Running, parseGameProcessState("RUNNING\n"))
        assertEquals(GameProcessState.Stopped, parseGameProcessState("STOPPED"))
        assertEquals(GameProcessState.Unknown, parseGameProcessState("UNKNOWN"))
        assertEquals(GameProcessState.Unknown, parseGameProcessState(""))
        assertEquals(GameProcessState.Unknown, parseGameProcessState(null))
    }

    @Test
    fun `refuses without root before touching the database`() =
        runBlocking {
            backend.uidOutput = "2000"
            backend.files[dbPath] = "tier=1".toByteArray()
            var patchCalls = 0
            val result =
                manager(patch = { file, table, tier ->
                    patchCalls += 1
                    fakePatch(file, table, tier)
                }).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Root"))
            assertEquals(0, patchCalls)
            assertEquals(0, backend.backupCalls)
            assertTrue(backend.pushedFiles.isEmpty())
        }

    @Test
    fun `refuses while the game is running`() =
        runBlocking {
            backend.processOutput = "RUNNING"
            backend.files[dbPath] = "tier=1".toByteArray()
            var patchCalls = 0
            val result =
                manager(patch = { file, table, tier ->
                    patchCalls += 1
                    fakePatch(file, table, tier)
                }).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Close Wuthering Waves"))
            assertEquals(0, patchCalls)
            assertEquals(0, backend.backupCalls)
            assertTrue(backend.pushedFiles.isEmpty())
        }

    @Test
    fun `already HD is a no-op with no backup or write`() =
        runBlocking {
            backend.files[dbPath] = "tier=2".toByteArray()
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().contains("already"))
            assertEquals(0, backend.backupCalls)
            assertTrue(backend.pushedFiles.isEmpty())
            assertFalse(backend.commands.any { it.contains("chown") })
        }

    @Test
    fun `updates tier backs up removes journal pushes and restores ownership`() =
        runBlocking {
            backend.files[dbPath] = "tier=1".toByteArray()
            backend.files[journalPath] = "old-journal".toByteArray()
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isSuccess)
            assertTrue(result.getOrThrow().contains("ResourceQualityTier=2"))
            // DeviceStorage.db + the stale rollback journal are both backed up.
            assertEquals(2, backend.backupCalls)
            assertEquals(1, backend.pushedFiles.size)
            assertEquals("tier=2", backend.files[dbPath]?.decodeToString())
            assertFalse(backend.files.containsKey(journalPath))
            assertEquals("10338:1015:660", backend.currentStat)

            val lastBackupIndex = backend.events.lastIndexOf("backup")
            val pushIndex = backend.events.indexOf("push")
            val restoreIndex = backend.events.indexOf("restore-owner")
            val deleteIndex = backend.events.indexOf("delete:DeviceStorage.db-journal")
            assertTrue("all backups must happen before push", lastBackupIndex in 0 until pushIndex)
            assertTrue("push must happen before ownership restore", pushIndex < restoreIndex)
            assertTrue("journal delete must happen only after push + ownership restore", restoreIndex < deleteIndex)

            assertTrue(backend.commands.any { it.contains("chown 10338:1015") && it.contains("chmod 660") })
            assertTrue(tempDir.listFiles()?.none { it.name.startsWith("hd_tier_") } == true)
        }

    @Test
    fun `restore failure is surfaced with the backup path`() =
        runBlocking {
            backend.files[dbPath] = "tier=1".toByteArray()
            backend.failOwnershipRestore = true
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("restore failed"))
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("backup_1"))
        }

    @Test
    fun `stale journal is cleaned even when the tier is already HD`() =
        runBlocking {
            backend.files[dbPath] = "tier=2".toByteArray()
            backend.files[journalPath] = "old-journal".toByteArray()
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isSuccess)
            assertEquals(2, backend.backupCalls)
            assertEquals(1, backend.pushedFiles.size)
            assertFalse(backend.files.containsKey(journalPath))
        }

    @Test
    fun `missing database fails clearly`() =
        runBlocking {
            val result = manager(fakePatch).applyResourceQualityTier(RESOURCE_TIER_HD) { }
            assertTrue(result.isFailure)
            assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("not found"))
            assertEquals(0, backend.backupCalls)
        }
}
