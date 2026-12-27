package com.wuwaconfig.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wuwaconfig.app.PREFS_NAME
import com.wuwaconfig.app.WuWaConfigApp
import com.wuwaconfig.app.adb.PortScanner
import com.wuwaconfig.app.backend.AccessMethod
import com.wuwaconfig.app.backend.AdbBackend
import com.wuwaconfig.app.backend.BackendStatus
import com.wuwaconfig.app.backend.SafBackend
import com.wuwaconfig.app.config.ConfigManager
import com.wuwaconfig.app.config.DeployHistoryStore
import com.wuwaconfig.app.config.HashSync
import com.wuwaconfig.app.config.RESOURCE_TIER_HD
import com.wuwaconfig.app.config.RESOURCE_TIER_SD
import com.wuwaconfig.app.model.DeployRecord
import com.wuwaconfig.app.model.GeneratorOptions
import com.wuwaconfig.app.model.LogAnalysisStore
import com.wuwaconfig.app.model.LogInfo
import com.wuwaconfig.app.model.LogLevel
import com.wuwaconfig.app.model.LogRepository
import com.wuwaconfig.app.model.VerificationReport
import com.wuwaconfig.app.service.AdbConnectionService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DeployHistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val app: WuWaConfigApp =
        application as? WuWaConfigApp
            ?: throw IllegalStateException("DeployHistoryViewModel requires WuWaConfigApp application")

    val configGenerator get() = app.configGenerator
    val cvarDatabase get() = app.cvarDatabase

    private val ops get() = app.deviceOps

    val configManager: ConfigManager by lazy {
        ConfigManager(getApplication(), { app.backend }, { backupStorageDir })
    }

    // Device session state lives in WuWaConfigApp so every ViewModel observes
    // the same truth; these are forwarding shims for existing call sites.
    val backendStatus: StateFlow<BackendStatus> = app.backendStatus
    val isApplying: StateFlow<Boolean> = ops.isApplying
    val operationCancelled: StateFlow<Boolean> = ops.operationCancelled

    /**
     * Outcome of the last deploy, as a typed value rather than a message string.
     *
     * It used to be `StateFlow<String?>`, with failures encoded as
     * `"Failed: …"`. ConfigGen showed a dialog for *any* non-null value using a
     * hardcoded green check and the title "✓ Config Deployed", so a failed
     * deploy rendered a success dialog whose body read "Failed: Permission
     * denied" — and, because the hash-sync message is only ever written on
     * success, it also asserted the hash had been refreshed. Success and failure
     * are now structurally distinct, so a new failure path cannot be added
     * without choosing how it renders.
     */
    sealed interface DeployResult {
        val message: String

        data class Success(override val message: String) : DeployResult

        data class Failure(override val message: String) : DeployResult
    }

    private val _deployResult = MutableStateFlow<DeployResult?>(null)
    val deployResult: StateFlow<DeployResult?> = _deployResult.asStateFlow()

    private val _deployHashSync = MutableStateFlow<String?>(null)
    val deployHashSync: StateFlow<String?> = _deployHashSync.asStateFlow()

    private val _customDeploySuccess = MutableStateFlow<String?>(null)
    val customDeploySuccess: StateFlow<String?> = _customDeploySuccess.asStateFlow()

    fun clearCustomDeploySuccess() {
        _customDeploySuccess.value = null
    }

    // --- Resource tier (SD/HD) toggle state ----------------------------------
    private val _deviceResourceTier = MutableStateFlow<Int?>(null)

    /** Current `DeviceStorage.db` tier read from the device: 1=SD, 2=HD, null=unknown/unread. */
    val deviceResourceTier: StateFlow<Int?> = _deviceResourceTier.asStateFlow()

    private val _resourceTierBusy = MutableStateFlow(false)
    val resourceTierBusy: StateFlow<Boolean> = _resourceTierBusy.asStateFlow()

    private val _resourceTierMessage = MutableStateFlow<String?>(null)
    val resourceTierMessage: StateFlow<String?> = _resourceTierMessage.asStateFlow()

    private val _resourceTierMessageIsError = MutableStateFlow(false)
    val resourceTierMessageIsError: StateFlow<Boolean> = _resourceTierMessageIsError.asStateFlow()

    fun clearResourceTierMessage() {
        _resourceTierMessage.value = null
    }

    fun resetDeviceResourceTier() {
        _deviceResourceTier.value = null
    }

    /** Reads the live tier from the device without writing anything. */
    fun refreshDeviceResourceTier() {
        if (!app.backendStatusValue.connected) return
        ops.launchBackendOp(managesBusyFlag = false) {
            configManager.readDeviceResourceQualityTier().onSuccess { tier ->
                _deviceResourceTier.value = tier
            }.onFailure { e ->
                addLog("Could not read current resource tier: ${e.message}", LogLevel.WARNING)
            }
        }
    }

    /** Immediately writes [targetTier] (1=SD, 2=HD) to the device after a backup. */
    fun applyDeviceResourceTier(targetTier: Int) {
        if (targetTier != RESOURCE_TIER_SD && targetTier != RESOURCE_TIER_HD) return
        if (ops.isApplying.value) {
            addLog("Resource tier change skipped: another operation is running", LogLevel.WARNING)
            _resourceTierMessageIsError.value = true
            _resourceTierMessage.value = "Another device operation is still running. Wait for it to finish, then tap again."
            return
        }
        if (!app.backendStatusValue.connected) {
            addLog("Resource tier change skipped: not connected", LogLevel.WARNING)
            _resourceTierMessageIsError.value = true
            _resourceTierMessage.value = "Connect to the device in Root mode first, then tap SD or HD again."
            return
        }
        if (_resourceTierBusy.value) {
            addLog("Resource tier change skipped: tier update already running", LogLevel.WARNING)
            return
        }
        _resourceTierBusy.value = true
        _resourceTierMessage.value = null
        val job =
            ops.launchBackendOp(managesBusyFlag = false) {
                try {
                    configManager.applyResourceQualityTier(targetTier) { msg -> addLog(msg) }
                        .onSuccess { msg ->
                            _deviceResourceTier.value = targetTier
                            _resourceTierMessageIsError.value = false
                            _resourceTierMessage.value = msg
                            addLog("SUCCESS: $msg")
                        }.onFailure { e ->
                            val err = e.message ?: "Unknown error"
                            _resourceTierMessageIsError.value = true
                            _resourceTierMessage.value = "Failed: $err"
                            addLog("FAILED: Resource tier: $err", LogLevel.ERROR)
                        }
                } finally {
                    _resourceTierBusy.value = false
                }
            }
        // If another op holds the device mutex, launchBackendOp skips the block.
        job.invokeOnCompletion { _resourceTierBusy.value = false }
    }

    private val _logsFeedback = MutableStateFlow<String?>(null)
    val logsFeedback: StateFlow<String?> = _logsFeedback.asStateFlow()

    fun clearLogsFeedback() {
        _logsFeedback.value = null
    }

    private val _verificationReport = MutableStateFlow<VerificationReport?>(null)
    val verificationReport: StateFlow<VerificationReport?> = _verificationReport.asStateFlow()

    /**
     * Drops a stale verification badge.
     *
     * The report was only ever cleared at the start of a deploy, so after leaving
     * ConfigGen the previous deploy's "N/M CVars accepted" (and its per-CVar
     * accepted/rejected breakdown) stayed on screen and was presented as the
     * verification of whatever config was in the editor — which may since have
     * been edited in Review & Tune. That is a claim about a file that no longer
     * exists in that form.
     */
    fun clearVerificationReport() {
        _verificationReport.value = null
    }

    /** Deploy-verify progress (log analysis has its own in LogInsightsViewModel). */
    private val _readingProgress = MutableStateFlow(0)
    val readingProgress: StateFlow<Int> = _readingProgress.asStateFlow()

    /** Composition-root hook: invoked after device mutations so backup lists refresh. */
    var onDeviceMutated: (() -> Unit)? = null

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val deployHistoryStore: DeployHistoryStore = app.deployHistoryStore
    private val _deployRecords = MutableStateFlow<List<DeployRecord>>(deployHistoryStore.getAllRecords())
    val deployRecords: StateFlow<List<DeployRecord>> = _deployRecords.asStateFlow()

    fun clearDeployResult() {
        _deployResult.value = null
        _deployHashSync.value = null
    }

    private val defaultBackupDir = application.filesDir.resolve("backups").absolutePath

    val backupStorageDir: String
        get() = prefs.getString("backup_dir", defaultBackupDir) ?: defaultBackupDir

    fun switchTo(method: AccessMethod) {
        if (ops.isApplying.value || ops.mutex.isLocked) {
            addLog("Cannot switch backend while an operation is running", LogLevel.WARNING)
            return
        }
        if (app.backendStatusValue.connected) disconnect()
        app.switchTo(method)
        app.setBackendStatus(BackendStatus(method = method))
        addLog("Switched to ${method.name} mode")
    }

    fun connect() {
        if (app.backendStatusValue.connected) {
            addLog("Already connected")
            return
        }
        val method = app.backendStatusValue.method
        app.setBackendStatus(BackendStatus(method = method))
        addLog("Connecting via ${method.name}...")
        ops.launchBackendOp(managesBusyFlag = false) {
            when (method) {
                AccessMethod.SHIZUKU -> {
                    try {
                        if (Shizuku.getVersion() < 0 || Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            app.setBackendStatus(BackendStatus(method = method, errorMessage = "Shizuku not running or permission not granted."))
                            addLog("ERROR: Shizuku not available")
                            return@launchBackendOp
                        }
                        addLog("Shizuku is ready!")
                    } catch (_: Exception) {
                        app.setBackendStatus(BackendStatus(method = method, errorMessage = "Shizuku not running. Start Shizuku first."))
                        addLog("ERROR: Shizuku not running")
                        return@launchBackendOp
                    }
                }
                AccessMethod.SAF -> {
                    val saf = app.backend as? SafBackend
                    if (saf == null || saf.treeUri == null) {
                        app.setBackendStatus(BackendStatus(method = method, errorMessage = "No SAF directory selected. Tap Pick Directory to choose the game config folder."))
                        addLog("ERROR: SAF directory not selected")
                        return@launchBackendOp
                    }
                }
                else -> {}
            }

            val backend = app.backend
            val result = backend.connect()
            val ip =
                when (method) {
                    // The LAN address is the address actually scanned, so reporting
                    // anything else here would make the log disagree with the socket.
                    AccessMethod.ADB -> withContext(Dispatchers.IO) { PortScanner.getDeviceIp() }
                    else -> ""
                }
            val port =
                com.wuwaconfig.app.adb.PortScanner.lastAdbPort?.let {
                        p ->
                    if (p > 0) p else app.backendStatusValue.port
                } ?: app.backendStatusValue.port

            if (result.isSuccess) {
                app.setBackendStatus(BackendStatus(method = method, connected = true, host = ip, port = port))
                addLog("Connected via ${method.name}!")
                if (method == AccessMethod.ADB) {
                    try {
                        getApplication<Application>().startForegroundService(Intent(getApplication(), AdbConnectionService::class.java))
                    } catch (e: Exception) {
                        addLog("WARN: failed to start ADB connection service: ${e.message}", LogLevel.WARNING)
                    }
                    val testAccess = backend.fileExists("${com.wuwaconfig.app.model.GamePaths.TARGET_DIR}/Engine.ini")
                    if (testAccess.isSuccess) {
                        addLog(if (testAccess.getOrThrow()) "Game config directory accessible." else "Config files not found (first run?).")
                    } else {
                        addLog("WARNING: ADB cannot access game data directory.")
                        addLog("On Android 13+ this is blocked. Use ROOT, Shizuku, or SAF instead.")
                    }
                }
                onDeviceMutated?.invoke()
                syncConfigHashes()
            } else {
                val message = friendlyBackendError(result.exceptionOrNull()?.message)
                app.setBackendStatus(
                    BackendStatus(
                        method = method,
                        connected = false,
                        host = ip,
                        errorMessage = message,
                    ),
                )
                addLog("ERROR: $message")
            }
        }
    }

    fun saveSafTreeUri(uri: Uri) {
        val backend = app.backend
        if (backend is SafBackend) {
            backend.saveTreeUri(uri)
            addLog("SAF directory set. Connecting...")
            connect()
        }
    }

    fun requestShizukuPermission() {
        try {
            Shizuku.requestPermission(1001)
        } catch (e: Exception) {
            addLog("WARN: Shizuku.requestPermission failed: ${e.message}", LogLevel.WARNING)
        }
    }

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == 1001) {
                if (grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    addLog("Shizuku permission granted!")
                    connect()
                } else {
                    app.setBackendStatus(app.backendStatusValue.copy(errorMessage = "Shizuku permission denied"))
                    addLog("ERROR: Shizuku permission denied")
                }
            }
        }

    init {
        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        } catch (e: Exception) {
            addLog("WARN: Shizuku listener register failed: ${e.message}", LogLevel.WARNING)
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
        } catch (e: Exception) {
            addLog("WARN: Shizuku listener unregister failed: ${e.message}", LogLevel.WARNING)
        }
        try {
            if (app.backend is AdbBackend) {
                getApplication<Application>().stopService(Intent(getApplication(), AdbConnectionService::class.java))
            }
        } catch (e: Exception) {
            addLog("WARN: failed to stop ADB connection service: ${e.message}", LogLevel.WARNING)
        }
        // onCleared() runs on the main thread and viewModelScope is already
        // cancelled by this point, so the backend teardown goes on its own IO
        // scope. For AdbBackend disconnect() performs a BLOCKING socket.close().
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.backend.disconnect()
            } catch (e: Exception) {
                addLog("WARN: backend disconnect failed: ${e.message}", LogLevel.WARNING)
            }
        }
    }

    fun connectAdbManual(
        host: String,
        portText: String,
        pairingCode: String = "",
    ) {
        val port = portText.toIntOrNull()
        if (port == null || port !in 1..65535) {
            app.setBackendStatus(
                BackendStatus(
                    method = AccessMethod.ADB,
                    errorMessage = "Invalid port. Enter a number between 1-65535.",
                ),
            )
            return
        }
        if (app.backendStatusValue.connected) {
            addLog("Already connected")
            return
        }
        ops.launchBackendOp(managesBusyFlag = false) {
            app.setBackendStatus(BackendStatus(method = AccessMethod.ADB))
            addLog("Connecting to $host:$port...")
            val backend = app.backend
            if (backend is AdbBackend) {
                val result = backend.connectTo(host, port, pairingCode)
                if (result.isSuccess) {
                    app.setBackendStatus(BackendStatus(method = AccessMethod.ADB, connected = true, host = host, port = port))
                    addLog("Connected to $host:$port!")
                    try {
                        getApplication<Application>().startForegroundService(Intent(getApplication(), AdbConnectionService::class.java))
                    } catch (e: Exception) {
                        addLog("WARN: failed to start ADB connection service: ${e.message}", LogLevel.WARNING)
                    }
                    onDeviceMutated?.invoke()
                } else {
                    val msg = friendlyBackendError(result.exceptionOrNull()?.message)
                    app.setBackendStatus(BackendStatus(method = AccessMethod.ADB, host = host, errorMessage = msg))
                    addLog("ERROR: $msg")
                }
            }
        }
    }

    private fun friendlyBackendError(message: String?): String {
        val raw = message.orEmpty()
        return when {
            raw.contains("No SAF directory selected", ignoreCase = true) ->
                "Pick a directory with the game config files."
            raw.contains("SAF directory no longer", ignoreCase = true) ->
                "SAF directory access lost. Pick again."
            raw.contains("Shell commands not available in SAF", ignoreCase = true) ->
                "Shell commands not supported on SAF. Use another method for this operation."
            raw.contains("Shizuku is not running", ignoreCase = true) ->
                "Shizuku not running. Start Shizuku app first."
            raw.contains("Shizuku permission", ignoreCase = true) ->
                "Shizuku permission not granted."
            raw.contains("Shizuku not available", ignoreCase = true) ->
                "Shizuku not installed. Install Shizuku from GitHub."
            raw.contains("ECONNREFUSED", ignoreCase = true) ->
                "ADB connection refused. Enable Wireless Debugging and retry."
            raw.contains("timed out", ignoreCase = true) || raw.contains("after 5000ms", ignoreCase = true) ->
                "ADB connection timed out. Check Wireless Debugging."
            raw.contains("ADB port not found", ignoreCase = true) ->
                "ADB not found. Enter IP:port from Developer Options > Wireless Debugging."
            raw.contains("ADB key not trusted", ignoreCase = true) ->
                "ADB key not trusted. First connect from a computer via USB, or use ROOT mode."
            raw.contains("Permission denied", ignoreCase = true) ->
                "Shell can't access game data. Use ROOT mode."
            raw.isBlank() -> "Connection failed"
            else -> raw.take(120)
        }
    }

    fun cancelOperation() {
        ops.requestCancel(
            disconnect = { app.backend.disconnect() },
            resetBackendStatus = { app.setBackendStatus(BackendStatus(method = app.backendStatusValue.method)) },
        )
    }

    fun disconnect() {
        if (ops.isApplying.value || ops.mutex.isLocked) {
            addLog("Cannot disconnect while an operation is running — use Cancel instead", LogLevel.WARNING)
            return
        }
        app.backend.disconnect()
        val method = app.backendStatusValue.method
        if (method == AccessMethod.SAF) {
            val saf = app.backend as? SafBackend
            saf?.clearTreeUri()
        }
        if (method == AccessMethod.ADB) {
            try {
                getApplication<Application>().stopService(Intent(getApplication(), AdbConnectionService::class.java))
            } catch (e: Exception) {
                addLog("WARN: failed to stop ADB connection service: ${e.message}", LogLevel.WARNING)
            }
        }
        app.setBackendStatus(BackendStatus(method = method))
        ops.setApplying(false)
        addLog("Disconnected.")
    }

    fun collectClientLog() {
        if (ops.isApplying.value || !app.backendStatusValue.connected) return
        ops.setApplying(true)
        ops.launchBackendOp(managesBusyFlag = true) {
            try {
                addLog("Collecting Client.log...")
                val result = configManager.collectClientLog { msg -> addLog(msg) }
                if (result.isSuccess) {
                    addLog("SUCCESS: ${result.getOrThrow()}")
                } else {
                    addLog("FAILED: ${result.exceptionOrNull()?.message}")
                }
            } catch (e: SecurityException) {
                Log.e("WuWaConfig", "collectClientLog permission denied", e)
                addLog("CRASH: permission denied: ${e.message}")
            } catch (e: java.io.IOException) {
                Log.e("WuWaConfig", "collectClientLog I/O error", e)
                addLog("CRASH: I/O error: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "collectClientLog crashed", e)
            } finally {
                ops.setApplying(false)
            }
        }
    }

    fun deleteDeployRecord(id: String) {
        deployHistoryStore.deleteRecord(id)
        _deployRecords.value = deployHistoryStore.getAllRecords()
        addLog("Deleted deploy record")
    }

    fun clearDeployHistory() {
        deployHistoryStore.clear()
        _deployRecords.value = deployHistoryStore.getAllRecords()
        addLog("Cleared all deploy history")
    }

    fun compareDeployOutcome(id: String) {
        ops.launchBackendOp(managesBusyFlag = false) {
            try {
                if (deployHistoryStore.getRecord(id) == null) return@launchBackendOp
                addLog("Pulling Client.log for deploy outcome comparison...")
                val result = configManager.readClientLogContent()
                if (result.isFailure) {
                    addLog("Failed to pull Client.log: ${result.exceptionOrNull()?.message}")
                    return@launchBackendOp
                }
                val logText = result.getOrThrow()
                val parsed = withContext(Dispatchers.Default) { com.wuwaconfig.app.config.LogParser.parseLog(logText) }
                deployHistoryStore.updateOutcome(id, parsed, logText.take(2048))
                _deployRecords.value = deployHistoryStore.getAllRecords()
                val comparison = deployHistoryStore.compare(id)
                if (comparison != null) {
                    val lines = mutableListOf<String>()
                    comparison.fpsDelta?.let { lines.add("FPS: ${if (it >= 0) "+" else ""}${"%.1f".format(it)}") }
                    comparison.thermalDelta?.let { lines.add("Thermal: ${if (it <= 0) "-" else "+"}$it") }
                    comparison.oomDelta?.let { lines.add("OOM: ${if (it <= 0) "-" else "+"}$it") }
                    comparison.dropFramesDelta?.let { lines.add("Drops: ${if (it <= 0) "-" else "+"}$it") }
                    addLog("Comparison: ${lines.joinToString(", ")}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "compareDeployOutcome crashed", e)
            }
        }
    }

    fun retuneAndDeploy(recordId: String) {
        ops.launchBackendOp(managesBusyFlag = false) {
            try {
                val record = deployHistoryStore.getRecord(recordId) ?: return@launchBackendOp
                val profile =
                    record.optimizedProfile ?: run {
                        addLog("No tuning profile found in record — can't retune")
                        return@launchBackendOp
                    }
                val comparison =
                    deployHistoryStore.compare(recordId) ?: run {
                        addLog("No comparison data — run Compare Now first")
                        return@launchBackendOp
                    }

                addLog(
                    "Retuning based on comparison Δ: FPS ${comparison.fpsDelta?.let { "%.1f".format(it) } ?: "?"}, " +
                        "Thermal ${comparison.thermalDelta ?: "?"}, OOM ${comparison.oomDelta ?: "?"}, " +
                        "Drops ${comparison.dropFramesDelta ?: "?"}",
                )

                val adjustedProfile = com.wuwaconfig.app.config.CvarOptimizer.adjustProfile(profile, comparison)

                // Start from the options the record was ACTUALLY deployed with.
                //
                // This used to build a fresh GeneratorOptions with fps=60 and every
                // other field defaulted, ignoring `record.options` — which has been
                // persisted on every deploy since it was added and read by nothing.
                // So retuning a 120 FPS config that included Scalability.ini and kept
                // restricted CVars silently redeployed it at 60 FPS with different
                // file selection, and History then showed the retuned record as
                // though it were the same configuration. Only the file selection is
                // re-derived, because it is the one thing that must reflect what is
                // actually on the device.
                val previous = record.options ?: com.wuwaconfig.app.model.GeneratorOptions()
                val opts =
                    previous.copy(
                        generateEngine = record.filesDeployed.contains("Engine.ini"),
                        generateDeviceProfiles = record.filesDeployed.contains("DeviceProfiles.ini"),
                        generateGameUserSettings = record.filesDeployed.contains("GameUserSettings.ini"),
                        generateScalability = record.filesDeployed.contains("Scalability.ini"),
                        generateHardware = record.filesDeployed.contains("Hardware.ini"),
                        // The retune result is supplied separately as a preset
                        // profile override, so the generator's own optimiser must
                        // not run a second time on top of it.
                        useAdvancedGen = false,
                    )
                val profileOverride = com.wuwaconfig.app.config.CvarOptimizer.toPresetProfile(adjustedProfile)
                val generated = configGenerator.generate(record.presetName, opts, profileOverride = profileOverride)
                ops.setApplying(true)
                performDeploy(generated, opts, adjustedProfile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "retuneAndDeploy crashed", e)
            }
        }
    }

    fun deployGeneratedConfigs(
        ini: com.wuwaconfig.app.model.GeneratedIni,
        opts: com.wuwaconfig.app.model.GeneratorOptions = com.wuwaconfig.app.model.GeneratorOptions(),
        retuneProfile: com.wuwaconfig.app.config.CvarOptimizer.OptimizedProfile? = null,
    ): Boolean {
        if (ops.isApplying.value || !app.backendStatusValue.connected) {
            val why = if (!app.backendStatusValue.connected) "not connected" else "another operation is running"
            addLog("Deploy skipped: $why", LogLevel.WARNING)
            return false
        }
        ops.setApplying(true)
        ops.launchBackendOp(managesBusyFlag = true) {
            performDeploy(ini, opts, retuneProfile)
        }
        return true
    }

    /**
     * Deploy pipeline shared by [deployGeneratedConfigs] and [retuneAndDeploy].
     * Callers must already hold [opMutex] (directly or via launchBackendOp).
     */
    private suspend fun performDeploy(
        ini: com.wuwaconfig.app.model.GeneratedIni,
        opts: com.wuwaconfig.app.model.GeneratorOptions,
        retuneProfile: com.wuwaconfig.app.config.CvarOptimizer.OptimizedProfile?,
    ) {
        try {
            _verificationReport.value = null
            val requestedTier = opts.resourceQualityTier
            if (requestedTier != null && requestedTier != RESOURCE_TIER_SD && requestedTier != RESOURCE_TIER_HD) {
                val msg = "Unsupported resource tier $requestedTier (expected 1=SD or 2=HD)."
                addLog("FAILED: $msg", LogLevel.ERROR)
                _deployResult.value = DeployResult.Failure(msg)
                return
            }
            if (requestedTier == RESOURCE_TIER_HD && !opts.generateDeviceProfiles) {
                val msg =
                    "Force HD requires DeviceProfiles.ini to be deployed (the Android_Mid support-gate " +
                        "override lives there). Re-enable DeviceProfiles.ini and deploy again."
                addLog("FAILED: $msg", LogLevel.ERROR)
                _deployResult.value = DeployResult.Failure(msg)
                return
            }
            addLog("Deploying generated configs...")
            val preSnapshot = configManager.snapshotHashFile().getOrNull()

            val existingResult = configManager.readCurrentConfig("Engine.ini")
            val corePaths =
                if (existingResult.isSuccess) {
                    val extracted = configGenerator.extractCoreSystemPaths(existingResult.getOrThrow())
                    addLog("Found ${extracted.size - 1} [Core.System] paths on device")
                    extracted
                } else {
                    val fromBackup =
                        configManager.getLocalBackups().firstOrNull { backup ->
                            backup.files.any { it.name == "Engine.ini" }
                        }?.files?.firstOrNull { it.name == "Engine.ini" }?.content
                    if (fromBackup != null) {
                        addLog("Device Engine.ini missing, using paths from backup")
                        configGenerator.extractCoreSystemPaths(fromBackup)
                    } else {
                        addLog("Using default [Core.System] paths")
                        configGenerator.DEFAULT_CORE_SYSTEM
                    }
                }

            var lastGeneratedCvars: Set<String> = emptySet()
            var lastActivePreset: String = "balanced"

            val engineWithPaths =
                if (opts.generateEngine) {
                    val sourceEngine =
                        ini.engine.ifBlank {
                            val result =
                                configGenerator.generateWithCorePaths(
                                    lastActivePreset,
                                    opts,
                                    corePaths,
                                )
                            lastGeneratedCvars = result.cvarNames
                            lastActivePreset = result.activePreset
                            result.ini.engine
                        }
                    val replaced = configGenerator.replaceCoreSystemPaths(sourceEngine, corePaths)
                    if (sourceEngine == ini.engine) {
                        lastGeneratedCvars = configGenerator.extractCvarNames(replaced)
                    }
                    replaced
                } else {
                    ini.engine
                }

            _readingProgress.value = 15
            val result =
                configManager.applyCustomConfigs(
                    engineIni = if (opts.generateEngine) engineWithPaths else null,
                    deviceProfilesIni = if (opts.generateDeviceProfiles) ini.deviceProfiles else null,
                    gameUserSettingsIni = if (opts.generateGameUserSettings) ini.gameUserSettings else null,
                    scalabilityIni = if (opts.generateScalability && ini.scalability.isNotBlank()) ini.scalability else null,
                    hardwareIni = if (opts.generateHardware && ini.hardware.isNotBlank()) ini.hardware else null,
                    // Forward the caller's own toggle. Without this the global pref
                    // decided instead, so the generator's strip decision and the
                    // setting on screen could disagree.
                    allowRestrictedCvars = opts.allowRestrictedCvars,
                ) { msg -> addLog(msg) }
            if (result.isSuccess) {
                addLog("SUCCESS: ${result.getOrThrow()}")
                _readingProgress.value = 40
                configManager.reconcileAfterModify(preSnapshot)
                    .onSuccess {
                        addLog(it)
                        _deployHashSync.value = it
                    }
                    .onFailure { e ->
                        addLog("Hash refresh failed: ${e.message}", LogLevel.ERROR)
                        _deployHashSync.value = "Hash refresh failed: ${e.message}"
                    }
                var resourceTierMessage: String? = null
                opts.resourceQualityTier?.let { targetTier ->
                    _readingProgress.value = 50
                    val label = if (targetTier == RESOURCE_TIER_HD) "HD" else "SD"
                    addLog("Applying $label resource tier...")
                    val tierResult = configManager.applyResourceQualityTier(targetTier) { msg -> addLog(msg) }
                    if (tierResult.isFailure) {
                        val err = tierResult.exceptionOrNull()?.message ?: "Unknown error"
                        addLog("FAILED: Resource tier: $err", LogLevel.ERROR)
                        _deployResult.value =
                            DeployResult.Failure("Config files deployed, but resource tier update failed: $err")
                        return
                    }
                    resourceTierMessage = tierResult.getOrThrow()
                    addLog("SUCCESS: $resourceTierMessage")
                }
                if (opts.generateEngine) {
                    addLog("Verifying deployed CVars against ConfigMonitor...")
                    _readingProgress.value = 60
                    configManager.verifyDeployedCvars(lastGeneratedCvars).onSuccess { report ->
                        val cvarValues = cvarDatabase.extractCvarValues(engineWithPaths)
                        val details =
                            cvarDatabase.buildCvarDetails(
                                lastGeneratedCvars,
                                cvarValues,
                            )
                        _verificationReport.value = report.copy(cvarDetails = details)
                        _readingProgress.value = 85
                        addLog("VERIFY: ${report.recognizedCount}/${report.totalCount} CVars accepted by engine")
                        if (details.values.count { it.matchesDefault } > 0) {
                            addLog("CVar DB: ${details.values.count { it.matchesDefault }} redundant CVars (match game defaults)")
                        }
                        if (report.rejected.isNotEmpty()) {
                            val sample = report.rejected.take(5).joinToString(", ")
                            addLog("Unrecognized (sample): $sample${if (report.rejected.size > 5) "..." else ""}")
                        }
                    }.onFailure { e ->
                        addLog("Verify skipped: ${e.message}")
                    }
                }
                _readingProgress.value = 90
                if (prefs.getBoolean("deploy_history", true)) {
                    saveDeployRecord(
                        opts = opts,
                        lastActivePreset = lastActivePreset,
                        retuneProfile = retuneProfile,
                        report = _verificationReport.value,
                    )
                }
                _deployResult.value =
                    DeployResult.Success(
                        buildString {
                            append(result.getOrThrow())
                            resourceTierMessage?.let {
                                append("\n")
                                append(it)
                            }
                        },
                    )
                _readingProgress.value = 0
            } else {
                val err = result.exceptionOrNull()?.message ?: "Unknown error"
                addLog("FAILED: $err")
                _deployResult.value = DeployResult.Failure(err)
            }
        } catch (e: SecurityException) {
            Log.e("WuWaConfig", "deployGeneratedConfigs permission denied", e)
            addLog("CRASH: permission denied: ${e.message}")
            _deployResult.value = DeployResult.Failure("Permission denied: ${e.message}")
        } catch (e: java.io.IOException) {
            Log.e("WuWaConfig", "deployGeneratedConfigs I/O error", e)
            addLog("CRASH: I/O error: ${e.message}")
            _deployResult.value = DeployResult.Failure("I/O error: ${e.message}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            addLog("CRASH: ${e.message}")
            Log.e("WuWaConfig", "deployGeneratedConfigs crashed", e)
            // These used to leave deployResult null, so the ConfigGen screen
            // produced NO dialog at all and the user only saw a progress bar
            // stuck mid-flight. A crash is the case that most needs saying.
            _deployResult.value = DeployResult.Failure(e.message ?: "Unexpected error")
        } finally {
            // Reset unconditionally: the panel renders a bare readingProgress
            // for the next device operation, so leaving it at 90% made the
            // following read announce "Reading log (90%)…" before it began.
            _readingProgress.value = 0
            ops.setApplying(false)
        }
    }

    private suspend fun saveDeployRecord(
        opts: com.wuwaconfig.app.model.GeneratorOptions,
        lastActivePreset: String,
        retuneProfile: com.wuwaconfig.app.config.CvarOptimizer.OptimizedProfile?,
        report: com.wuwaconfig.app.model.VerificationReport?,
    ) {
        val cachedLogInfo = LogAnalysisStore.load(getApplication())?.logInfo
        val baselinePair: Pair<LogInfo, String> =
            if (cachedLogInfo != null) {
                cachedLogInfo to ""
            } else {
                addLog("Reading device log for deploy history baseline...")
                val baselineResult = configManager.readClientLogContent()
                if (baselineResult.isSuccess) {
                    val text = baselineResult.getOrThrow()
                    withContext(Dispatchers.Default) { com.wuwaconfig.app.config.LogParser.parseLog(text) } to text.take(2048)
                } else {
                    LogInfo() to ""
                }
            }
        val baselineLog = baselinePair.first
        val baselineSnippet = baselinePair.second
        val fileList = mutableListOf<String>()
        if (opts.generateEngine) fileList.add("Engine.ini")
        if (opts.generateDeviceProfiles) fileList.add("DeviceProfiles.ini")
        if (opts.generateGameUserSettings) fileList.add("GameUserSettings.ini")
        if (opts.generateScalability) fileList.add("Scalability.ini")
        if (opts.generateHardware) fileList.add("Hardware.ini")
        val recordId = java.util.UUID.randomUUID().toString()
        val record =
            DeployRecord(
                id = recordId,
                timestamp = System.currentTimeMillis(),
                presetName = lastActivePreset,
                generationMethod = if (opts.useAdvancedGen) "advanced" else "classic",
                filesDeployed = fileList,
                acceptedCount = report?.recognizedCount ?: 0,
                totalCount = report?.totalCount ?: 0,
                redundantCount = report?.redundantCount ?: 0,
                unknownCount = report?.unknownCount ?: 0,
                monitoredCount = report?.monitoredCount ?: 0,
                baselineFps = baselineLog.fpsActual,
                baselineThermal = baselineLog.thermalEvents,
                baselineOom = baselineLog.gpuOom,
                baselineDrops = baselineLog.dropFrames,
                baselineClientLogSnippet = baselineSnippet,
                optimizedProfile = retuneProfile ?: if (opts.useAdvancedGen) com.wuwaconfig.app.config.CvarOptimizer.optimizeProfile(baselineLog) else null,
                options = opts,
            )
        deployHistoryStore.addRecord(record)
        _deployRecords.value = deployHistoryStore.getAllRecords()
        addLog("Deploy record saved (id: ${recordId.take(8)}...)")
    }

    /**
     * Returns whether the apply actually STARTED: the guards (busy or backend
     * disconnected) are silent. Callers that only clear their state after a
     * `true` avoid "the review card flipped back to IDLE and the user's picked
     * files vanished, with nothing written and no error".
     */
    fun applyCustomFiles(
        engineIni: String?,
        deviceProfilesIni: String?,
        gameUserSettingsIni: String?,
        scalabilityIni: String? = null,
        hardwareIni: String? = null,
        backupAllInis: Boolean = false,
        // HomeScreen's custom-file picker has no toggle of its own, so this follows
        // the app-wide preference. Hardcoding `true` here would have made the
        // picker's deploy path the one place restricted CVars always got through.
        allowRestrictedCvars: Boolean = app.allowRestrictedCvarsEnabled.value,
    ): Boolean {
        if (ops.isApplying.value || !app.backendStatusValue.connected) return false
        ops.setApplying(true)
        ops.launchBackendOp(managesBusyFlag = true) {
            try {
                val preSnapshot = configManager.snapshotHashFile().getOrNull()
                val fileNames =
                    mapOf(
                        "Engine.ini" to engineIni,
                        "DeviceProfiles.ini" to deviceProfilesIni,
                        "GameUserSettings.ini" to gameUserSettingsIni,
                        "Scalability.ini" to scalabilityIni,
                        "Hardware.ini" to hardwareIni,
                    )
                val selected = fileNames.filterValues { it != null && it.isNotBlank() }.keys
                val skipped = fileNames.filterValues { it == null || it.isBlank() }.keys

                addLog("Applying custom configs...")
                if (skipped.isNotEmpty()) addLog("Skipped (not provided): ${skipped.joinToString(", ")}")

                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                if (prefs.getBoolean("backup_before_apply", true)) {
                    addLog("Backing up current configs...")
                    val backupFiles = if (backupAllInis) null else selected
                    val backupResult = configManager.createBackup("Auto-backup $ts", type = "auto", selectedFiles = backupFiles)
                    if (backupResult.isSuccess) {
                        addLog("Backup saved: ${backupResult.getOrThrow().name}")
                    } else {
                        addLog("(no existing configs to back up)")
                    }
                }

                val result =
                    configManager.applyCustomConfigs(
                        engineIni = engineIni,
                        deviceProfilesIni = deviceProfilesIni,
                        gameUserSettingsIni = gameUserSettingsIni,
                        scalabilityIni = scalabilityIni,
                        hardwareIni = hardwareIni,
                        allowRestrictedCvars = allowRestrictedCvars,
                    ) { msg -> addLog(msg) }

                if (result.isSuccess) {
                    addLog("SUCCESS: ${selected.size} file(s) applied (${selected.joinToString(", ")})")
                    _customDeploySuccess.value = "${selected.size} file(s) deployed: ${selected.joinToString(", ")}"
                    onDeviceMutated?.invoke()
                    configManager.reconcileAfterModify(preSnapshot).onSuccess { addLog(it) }
                        .onFailure { e -> addLog("Hash refresh failed: ${e.message}", LogLevel.ERROR) }
                } else {
                    addLog("FAILED: ${result.exceptionOrNull()?.message}")
                }
            } catch (e: SecurityException) {
                Log.e("WuWaConfig", "applyCustomFiles permission denied", e)
                addLog("CRASH: permission denied: ${e.message}")
            } catch (e: java.io.IOException) {
                Log.e("WuWaConfig", "applyCustomFiles I/O error", e)
                addLog("CRASH: I/O error: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "applyCustomFiles crashed", e)
            } finally {
                ops.setApplying(false)
            }
        }
        return true
    }

    fun cleanConfigFiles(selectedFiles: Set<String>? = null) {
        if (ops.isApplying.value || !app.backendStatusValue.connected) return
        ops.setApplying(true)
        ops.launchBackendOp(managesBusyFlag = true) {
            try {
                addLog("Cleaning config files...")
                val preSnapshot = configManager.snapshotHashFile().getOrNull()
                val result = configManager.cleanConfigFiles(selectedFiles = selectedFiles) { msg -> addLog(msg) }
                if (result.isSuccess) {
                    addLog("SUCCESS: ${result.getOrThrow()}")
                    addLog("Config files cleaned", LogLevel.SUCCESS)
                    onDeviceMutated?.invoke()
                    configManager.reconcileAfterModify(preSnapshot).onSuccess { addLog(it) }
                        .onFailure { e -> addLog("Hash refresh failed: ${e.message}", LogLevel.ERROR) }
                } else {
                    addLog(result.exceptionOrNull()?.message ?: "Clean failed")
                }
            } catch (e: SecurityException) {
                Log.e("WuWaConfig", "cleanConfigFiles permission denied", e)
                addLog("CRASH: permission denied: ${e.message}")
            } catch (e: java.io.IOException) {
                Log.e("WuWaConfig", "cleanConfigFiles I/O error", e)
                addLog("CRASH: I/O error: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "cleanConfigFiles crashed", e)
            } finally {
                ops.setApplying(false)
            }
        }
    }

    fun deleteSelectedConfigFiles(selectedFiles: Set<String>) {
        if (ops.isApplying.value || !app.backendStatusValue.connected) return
        ops.setApplying(true)
        ops.launchBackendOp(managesBusyFlag = true) {
            try {
                addLog("Deleting ${selectedFiles.size} config file(s): ${selectedFiles.joinToString(", ")}")
                val preSnapshot = configManager.snapshotHashFile().getOrNull()
                val result = configManager.deleteConfigFiles(selectedFiles)
                if (result.isSuccess) {
                    addLog("SUCCESS: ${result.getOrThrow()}")
                    addLog("Deleted ${selectedFiles.size} config file(s)", LogLevel.SUCCESS)
                    onDeviceMutated?.invoke()
                    configManager.reconcileAfterModify(preSnapshot).onSuccess { addLog(it) }
                        .onFailure { e -> addLog("Hash refresh failed: ${e.message}", LogLevel.ERROR) }
                } else {
                    addLog(result.exceptionOrNull()?.message ?: "Delete failed")
                }
            } catch (e: SecurityException) {
                Log.e("WuWaConfig", "deleteSelectedConfigFiles permission denied", e)
                addLog("CRASH: permission denied: ${e.message}")
            } catch (e: java.io.IOException) {
                Log.e("WuWaConfig", "deleteSelectedConfigFiles I/O error", e)
                addLog("CRASH: I/O error: ${e.message}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addLog("CRASH: ${e.message}")
                Log.e("WuWaConfig", "deleteSelectedConfigFiles crashed", e)
            } finally {
                ops.setApplying(false)
            }
        }
    }

    private val hashSync: HashSync by lazy { HashSync({ app.backend }, configManager) }

    /**
     * Unified device-hash check. [onResult] receives `true` when the hashes were
     * out of sync and a refresh ran (shared contract with the INI editor).
     */
    fun syncConfigHashes(onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
                onResult(hashSync.syncIfNeeded())
            } catch (e: Exception) {
                addLog("Hash sync: error: ${e.message}", LogLevel.ERROR)
                onResult(false)
            }
        }
    }

    suspend fun executeShellCommand(cmd: String): Result<String> {
        return app.backend.executeShellCommand(cmd)
    }

    suspend fun readUriContent(uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                val stream =
                    ctx.contentResolver.openInputStream(uri)
                        ?: return@withContext Result.failure(Exception("Cannot open file"))
                val text = stream.use { java.io.BufferedReader(java.io.InputStreamReader(it)).readText() }
                Result.success(text)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun readUriBytes(uri: Uri): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                val stream =
                    ctx.contentResolver.openInputStream(uri)
                        ?: return@withContext Result.failure(Exception("Cannot open file"))
                val bytes = stream.use { it.readBytes() }
                Result.success(bytes)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun getFileName(uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                val cursor = ctx.contentResolver.query(uri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) it.getString(idx) else null
                    } else {
                        null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

    fun addLog(
        message: String,
        level: LogLevel = detectLevel(message),
    ) {
        LogRepository.add(message, level)
    }

    fun clearLogs() {
        LogRepository.clear()
        addLog("Log cleared.", level = LogLevel.INFO)
        _logsFeedback.value = "Logs cleared"
    }

    fun saveLogs() {
        viewModelScope.launch {
            val file = LogRepository.saveSnapshot()
            if (file != null) {
                addLog("Log saved: ${file.absolutePath}", level = LogLevel.SUCCESS)
                _logsFeedback.value = "Log saved"
            } else {
                addLog("No logs to save.", level = LogLevel.WARNING)
            }
        }
    }

    private fun detectLevel(message: String): LogLevel =
        when {
            message.startsWith("SUCCESS:") || message.startsWith("SUCCESS ") -> LogLevel.SUCCESS
            message.startsWith("WARNING:") -> LogLevel.WARNING
            message.startsWith("ERROR:") || message.startsWith("FAILED:") || message.startsWith("CRASH:") -> LogLevel.ERROR
            else -> LogLevel.INFO
        }
}
