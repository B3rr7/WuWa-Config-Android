package com.wuwaconfig.app.config

import android.content.Context
import com.wuwaconfig.app.backend.AccessBackend
import com.wuwaconfig.app.model.GamePaths
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import java.io.File

/**
 * Fake backend for HashMonitor: holds the hash file content in memory and
 * returns deterministic hashes for readFileBytes (so the ModifyCount logic is
 * testable without a real device). HashMonitor reads GamePaths.HASH_MONITOR_PATH
 * and GamePaths.TARGET_DIR/<file>; the fake maps those to in-memory state.
 */
private class FakeHashBackend : AccessBackend {
    override val isConnected: Boolean = true
    val hashFileContent = StringBuilder()
    val fileContents = mutableMapOf<String, ByteArray>()
    var readBytesFail = false

    fun setHashFile(content: String) {
        hashFileContent.setLength(0)
        hashFileContent.append(content)
    }

    override suspend fun connect(): Result<Unit> = Result.success(Unit)

    override fun disconnect() = Unit

    override suspend fun executeShellCommand(command: String): Result<String> = Result.success("")

    override suspend fun pushFile(
        sourcePath: String,
        targetPath: String,
    ): Result<String> {
        // The real refreshConfigHashes pushes the staged file to <path>.new, then
        // `mv`s it over. Mirror that in the fake so readFile() returns the new
        // content (the verify step compares readFile() against newContent).
        if (targetPath.endsWith(".new")) {
            hashFileContent.setLength(0)
            hashFileContent.append(File(sourcePath).readText())
        }
        return Result.success("ok")
    }

    override suspend fun ensureDirectoryExists(dirPath: String): Result<String> = Result.success(dirPath)

    override suspend fun fileExists(path: String): Result<Boolean> = Result.success(true)

    override suspend fun listDirectory(path: String): Result<List<String>> = Result.success(GamePaths.MONITORED_FILES.toList())

    override suspend fun readFile(path: String): Result<String> =
        if (path == GamePaths.HASH_MONITOR_PATH) {
            Result.success(hashFileContent.toString())
        } else {
            Result.success("")
        }

    val readFileBytesCallCount = mutableMapOf<String, Int>()

    override suspend fun readFileBytes(path: String): Result<ByteArray> {
        if (readBytesFail) return Result.failure(Exception("read failed"))
        val name = path.substringAfterLast("/")
        readFileBytesCallCount[name] = readFileBytesCallCount.getOrDefault(name, 0) + 1
        return Result.success(fileContents.getOrPut(name) { "content-for-$name".toByteArray() })
    }

    override suspend fun copyFile(
        sourcePath: String,
        targetPath: String,
    ): Result<String> = Result.success("ok")

    override suspend fun deleteFile(path: String): Result<Unit> = Result.success(Unit)

    override suspend fun backupFile(path: String): Result<String> = Result.success("backup-$path")
}

class HashMonitorTest {
    private lateinit var context: Context
    private lateinit var backend: FakeHashBackend
    private lateinit var monitor: HashMonitor

    private fun profile(version: String): GameProfile = GameProfile(java.util.Properties().apply { setProperty("gameVersion", version) })

    @Before
    fun setup() {
        backend = FakeHashBackend()
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "wuwa-hash-test")
        cacheDir.mkdirs()
        context = Mockito.mock(Context::class.java)
        Mockito.`when`(context.cacheDir).thenReturn(cacheDir)
        // Always enabled so the toggle doesn't short-circuit the test path.
        // Legacy 3.9 profile preserves the raw-MD5 refresh behaviour under test;
        // 4.0.0+ is game-managed and covered separately below.
        monitor = HashMonitor(context, backend, { true }) { profile("3.9.0") }
    }

    @After
    fun teardown() {
        File(System.getProperty("java.io.tmpdir"), "wuwa-hash-test").deleteRecursively()
    }

    /**
     * Every `Hash=` value written to the file must be a real 32-char MD5. A bare `Hash=`
     * with an empty value was persisted when computeIniHash failed, and since the drift
     * detector compares the stored value against the recomputed one, "" != actualHash
     * marked the file as drifted PERMANENTLY.
     */
    private fun assertAllHashesAre32Hex(text: String) {
        val values = hashValues(text)
        assertTrue("expected at least one Hash= line, got none in:\n$text", values.isNotEmpty())
        for (value in values) {
            assertTrue(
                "Hash value must be 32 lowercase hex chars, got '$value' in:\n$text",
                Regex("[0-9a-f]{32}").matches(value),
            )
        }
    }

    private fun hashValues(text: String): List<String> =
        text.lines().mapNotNull { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("Hash=")) trimmed.removePrefix("Hash=").trim() else null
        }

    @Test
    fun `refreshConfigHashes builds the hash file from scratch on first run`() =
        runBlocking {
            val result = monitor.refreshConfigHashes()
            assertTrue(result.isSuccess)
            val out = backend.hashFileContent.toString()
            for (name in GamePaths.MONITORED_FILES) {
                assertTrue("section for $name missing", out.contains("[$name]"))
                assertTrue("Hash line for $name missing", out.contains("Hash="))
                assertTrue("ModifyCount line for $name missing", out.contains("ModifyCount=0"))
            }
            // Tightened from a bare contains("Hash="): an empty value used to satisfy it.
            assertAllHashesAre32Hex(out)
        }

    @Test
    fun `a failed hash computation aborts the refresh instead of writing an empty Hash`() =
        runBlocking {
            // Pre-seed a valid hash file so a partial write would be visible.
            val seed =
                """
                [Engine.ini]
                Hash=${"a".repeat(32)}
                ModifyCount=2
                LastModifiedTime=2024-01-01 00:00:00
                """.trimIndent() + "\n"
            backend.setHashFile(seed)
            backend.readBytesFail = true

            val result = monitor.refreshConfigHashes()

            // The refresh must abort as a FAILURE, not report success and leave a
            // half-updated file behind.
            assertFalse("a failed computeIniHash must abort the refresh", result.isSuccess)

            // Nothing may have been pushed: the file on the device is untouched.
            assertEquals("the hash file must be left untouched after a failure", seed, backend.hashFileContent.toString())

            // And in particular no section may carry a bare `Hash=` with an empty value.
            for (value in hashValues(backend.hashFileContent.toString())) {
                assertTrue("a bare 'Hash=' must never be persisted, got '$value'", value.isNotBlank())
            }
        }

    @Test
    fun `a failed hash computation aborts before writing any new section`() =
        runBlocking {
            // Same failure, but starting from an empty (absent) hash file. Building from
            // scratch requires a hash for every monitored file, so the abort must happen
            // before anything is written.
            backend.setHashFile("")
            backend.readBytesFail = true

            val result = monitor.refreshConfigHashes()

            assertFalse(result.isSuccess)
            assertEquals("nothing may be written when the hash cannot be computed", "", backend.hashFileContent.toString())
        }

    @Test
    fun `hash file section counts stay consistent after a failed refresh`() =
        runBlocking {
            // The abort happens inside the monitored-file loop, so it must not leave a
            // partially-populated set of sections behind.
            backend.setHashFile("[Engine.ini]\nHash=${"b".repeat(32)}\nModifyCount=1\n")
            backend.readBytesFail = true

            monitor.refreshConfigHashes()

            val out = backend.hashFileContent.toString()
            assertEquals("only the pre-existing section should remain", 1, Regex("\\[Engine\\.ini\\]").findAll(out).count())
        }

    @Test
    fun `refreshConfigHashes increments ModifyCount when asked`() =
        runBlocking {
            // Pre-seed with a ModifyCount of 3 for Engine.ini.
            backend.setHashFile(
                """
                [Engine.ini]
                Hash=oldhash
                ModifyCount=3
                LastModifiedTime=2024-01-01 00:00:00
                """.trimIndent(),
            )
            val result = monitor.refreshConfigHashes(incrementModifyCount = true)
            assertTrue(result.isSuccess)
            val out = backend.hashFileContent.toString()
            // 3 + 1 = 4; legacy ModifyCount increments normally.
            assertTrue("ModifyCount should be 4 after increment", out.contains("ModifyCount=4"))
            // Hash is recomputed from the (fake) file content.
            assertTrue("Hash should be refreshed", out.contains("Hash=") && !out.contains("Hash=oldhash"))
            // Tightened from a bare contains("Hash="): an empty value used to satisfy it.
            assertAllHashesAre32Hex(out)
        }

    @Test
    fun `refreshConfigHashes does not cap ModifyCount above 8`() =
        runBlocking {
            backend.setHashFile(
                """
                [Engine.ini]
                ModifyCount=9
                LastModifiedTime=2024-01-01 00:00:00
                """.trimIndent(),
            )
            monitor.refreshConfigHashes(incrementModifyCount = true)
            val out = backend.hashFileContent.toString()
            // The game itself writes ModifyCount=9 on 4.0.0; never clamp or wrap.
            assertTrue("ModifyCount should increment to 10", out.contains("ModifyCount=10"))
        }

    @Test
    fun `4_0_0 leaves the game-owned hash file untouched`() =
        runBlocking {
            val seed =
                """
                [Engine.ini]
                Hash=game-owned-hash
                ModifyCount=9
                LastModifiedTime=2026-01-01 00:00:00
                """.trimIndent() + "\n"
            backend.setHashFile(seed)
            val gameManaged = HashMonitor(context, backend, { true }) { profile("4.0.0") }

            val refresh = gameManaged.refreshConfigHashes(incrementModifyCount = true)
            assertTrue(refresh.isSuccess)
            assertTrue(refresh.getOrThrow().contains("skipped"))
            assertEquals("refresh must not rewrite the game hash file", seed, backend.hashFileContent.toString())
            assertTrue("refresh must not read config bytes", backend.readFileBytesCallCount.isEmpty())

            val reconcile = gameManaged.reconcileAfterModify(HashMonitor.HashFileSnapshot(seed, 0L))
            assertTrue(reconcile.isSuccess)
            assertEquals("reconcile must not rewrite the game hash file", seed, backend.hashFileContent.toString())
            assertTrue("reconcile must not read config bytes", backend.readFileBytesCallCount.isEmpty())
        }

    @Test
    fun `refreshConfigHashes does not increment when incrementModifyCount is false`() =
        runBlocking {
            backend.setHashFile(
                """
                [Engine.ini]
                ModifyCount=5
                LastModifiedTime=2024-01-01 00:00:00
                """.trimIndent(),
            )
            monitor.refreshConfigHashes(incrementModifyCount = false)
            val out = backend.hashFileContent.toString()
            assertTrue("ModifyCount should stay at 5", out.contains("ModifyCount=5"))
        }

    @Test
    fun `disabled toggle skips the sync entirely`() =
        runBlocking {
            val disabled = HashMonitor(context, backend, hashMonitorEnabled = { false }) { profile("3.9.0") }
            backend.setHashFile("[Engine.ini]\nModifyCount=2\n")
            val result = disabled.refreshConfigHashes()
            assertTrue(result.isSuccess)
            // The file must be untouched — no new sections, no hash recomputation.
            assertEquals("[Engine.ini]\nModifyCount=2\n", backend.hashFileContent.toString())
        }

    @Test
    fun `hash file is written atomically via the new rename pattern`() =
        runBlocking {
            // The hash file content is the source of truth for what was written; if the
            // write were truncated mid-way the content would be missing sections.
            monitor.refreshConfigHashes()
            val out = backend.hashFileContent.toString()
            // Every monitored file appears exactly once.
            for (name in GamePaths.MONITORED_FILES) {
                val count = Regex("\\[$name\\]").findAll(out).count()
                assertEquals("section $name should appear exactly once", 1, count)
            }
        }

    @Test
    fun `refreshConfigHashes reads each config file exactly once on first run`() =
        runBlocking {
            // Bug: the first-time hash creation path previously recomputed
            // computeIniHash in the else-branch, causing each file to be
            // read from the device twice. This test guards against regression.
            monitor.refreshConfigHashes()
            for (name in GamePaths.MONITORED_FILES) {
                val calls = backend.readFileBytesCallCount[name] ?: 0
                assertEquals(
                    "config file $name should be read exactly once (not double-read)",
                    1,
                    calls,
                )
            }
        }

    @Test
    fun `reconcileAfterModify with no prior snapshot does not double-read`() =
        runBlocking {
            // Simulate a deploy: no hash file exists on device → snapshot is null →
            // reconcileAfterModify calls refreshConfigHashes() (incrementModifyCount=false).
            // The hash file should be written once, each config file read exactly once.
            val result = monitor.reconcileAfterModify(null)
            assertTrue(result.isSuccess)
            val out = backend.hashFileContent.toString()
            for (name in GamePaths.MONITORED_FILES) {
                val calls = backend.readFileBytesCallCount[name] ?: 0
                assertEquals(
                    "config file $name should be read exactly once during reconcile",
                    1,
                    calls,
                )
                // First-time after null snapshot → incrementModifyCount=false → ModifyCount=0.
                assertTrue(
                    "ModifyCount for $name should be 0 (first-time, no increment)",
                    out.contains("[$name]") && out.contains("ModifyCount=0"),
                )
            }
        }
}
