package com.wuwaconfig.app.ui.screens

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wuwaconfig.app.adb.PortScanner
import com.wuwaconfig.app.backend.AccessMethod
import com.wuwaconfig.app.model.GamePaths
import com.wuwaconfig.app.model.LogRepository
import com.wuwaconfig.app.ui.BackupViewModel
import com.wuwaconfig.app.ui.DeployHistoryViewModel
import com.wuwaconfig.app.ui.MainViewModel
import com.wuwaconfig.app.ui.SettingsViewModel
import com.wuwaconfig.app.ui.anim.DeployBeaconLoading
import com.wuwaconfig.app.ui.components.*
import com.wuwaconfig.app.ui.components.CancelledBanner
import com.wuwaconfig.app.ui.theme.*
import com.wuwaconfig.app.ui.theme.WuWaConfigTheme
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class PickedFile(
    val displayName: String,
    val targetName: String,
    val content: String,
)

private enum class CustomConfigState {
    IDLE,
    REVIEW,
}

private val TARGET_NAMES = GamePaths.MONITORED_FILES

/** Shared formatter for deploy-stamp rows; see the `remember` note at the use site. */
private val DEPLOY_STAMP_FMT = java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.US)

private fun matchTarget(displayName: String): String? {
    val name = displayName.lowercase().replace(" ", "")
    return when {
        "engine" in name -> "Engine.ini"
        "deviceprofile" in name -> "DeviceProfiles.ini"
        "gameusersetting" in name -> "GameUserSettings.ini"
        "scalability" in name -> "Scalability.ini"
        "hardware" in name -> "Hardware.ini"
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    deployHistoryViewModel: DeployHistoryViewModel,
    backupViewModel: BackupViewModel,
    settingsViewModel: SettingsViewModel,
    onNavigateToBackups: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToConfigGen: () -> Unit,
    onNavigateToPity: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToBattleStats: () -> Unit,
    onNavigateToLogs: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToIniEditor: () -> Unit = {},
    onNavigateToMyCharacter: () -> Unit = {},
    onNavigateToCalculator: () -> Unit = {},
) {
    val backendStatus by deployHistoryViewModel.backendStatus.collectAsStateWithLifecycle()
    // Shizuku's UserService is a background process this app spawns, so the
    // second button below is a Fix action whenever the permission is already
    // granted: the remaining failure mode on Chinese ROMs is the ROM killing that
    // process, and the fix lives in a system screen, not in this app.
    val context = androidx.compose.ui.platform.LocalContext.current
    // Re-derived on each backendStatus change, NOT `remember {}` once: the old
    // one-shot computation froze `false` forever when Shizuku's binder was not
    // ready during first composition, leaving the button stuck re-requesting
    // and the documented "Fix" affordance unreachable until the screen was
    // recreated. The deploy VM registers Shizuku's request-result listener and
    // calls connect() on grant, which changes backendStatus — so a grant (or a
    // connect/disconnect cycle) refreshes this without any extra plumbing.
    val shizukuGranted =
        remember(backendStatus) {
            runCatching {
                rikka.shizuku.Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
        }
    val backups by backupViewModel.backups.collectAsStateWithLifecycle()
    val isApplying by deployHistoryViewModel.isApplying.collectAsStateWithLifecycle()
    val operationCancelled by deployHistoryViewModel.operationCancelled.collectAsStateWithLifecycle()
    val deployRecords by deployHistoryViewModel.deployRecords.collectAsStateWithLifecycle()
    val deployHistoryEnabled by viewModel.deployHistoryEnabled.collectAsStateWithLifecycle()
    val customDeploySuccess by deployHistoryViewModel.customDeploySuccess.collectAsStateWithLifecycle()
    val backupFeedback by backupViewModel.backupFeedback.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Clear the feedback BEFORE showing: showSnackbar suspends for the full
    // duration, so a second message arriving during that window cancelled this
    // effect, leaving the first message un-cleared and re-displayed later.
    LaunchedEffect(backupFeedback) {
        val message = backupFeedback ?: return@LaunchedEffect
        backupViewModel.clearBackupFeedback()
        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
    }

    var customConfigState by rememberSaveable { mutableStateOf(CustomConfigState.IDLE) }
    // pickedFiles / pendingApply stay `remember` (not rememberSaveable): PickedFile
    // carries full INI file text, and versus the ~500KB Binder transaction limit
    // noted for the INI editor (see IniEditorScreen), saving five files through
    // the SavedStateRegistry risks TransactionTooLargeException. Rotation costs
    // a re-pick; process death was never survivable here either.
    var pickedFiles by remember { mutableStateOf<List<PickedFile>>(emptyList()) }
    var showCleanDialog by rememberSaveable { mutableStateOf(false) }
    var showAdbDialog by rememberSaveable { mutableStateOf(false) }
    var adbPairCode by rememberSaveable { mutableStateOf("") }
    var showBackupScopeDialog by rememberSaveable { mutableStateOf(false) }
    var showCsharpDetails by rememberSaveable { mutableStateOf(false) }
    var pendingApply by remember { mutableStateOf<List<PickedFile>>(emptyList()) }
    var adbHost by rememberSaveable { mutableStateOf("127.0.0.1") }
    var adbPort by rememberSaveable { mutableStateOf("") }

    val pickerScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        adbHost = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PortScanner.getDeviceIp() }
    }

    val filePickerLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenMultipleDocuments(),
        ) { uris: List<Uri> ->
            if (uris.isNotEmpty()) {
                // ContentResolver reads are blocking IO — keep them off the main thread.
                pickerScope.launch {
                    val matched =
                        uris
                            .mapNotNull { uri ->
                                val name = deployHistoryViewModel.getFileName(uri) ?: return@mapNotNull null
                                val target = matchTarget(name) ?: return@mapNotNull null
                                val content = deployHistoryViewModel.readUriContent(uri).getOrNull() ?: return@mapNotNull null
                                PickedFile(displayName = name, targetName = target, content = content)
                            }
                            // De-duplicate by target, keeping the LAST pick:
                            // applyCustomFiles only ever takes firstOrNull() per
                            // target, so leaving duplicates in silently dropped
                            // the second file's content — and the REVIEW list
                            // showed two rows both claiming the same target.
                            // Last-wins matches how a user re-picking treats it.
                            .associateBy { it.targetName }
                            .values
                            .toList()
                    if (matched.isNotEmpty()) {
                        pickedFiles = matched
                        customConfigState = CustomConfigState.REVIEW
                    }
                }
            }
        }

    val safTreeLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocumentTree(),
        ) { uri: Uri? ->
            if (uri != null) deployHistoryViewModel.saveSafTreeUri(uri)
        }

    // The Actions grid has nine live buttons but only eight palette accents, so
    // Collect Client.log gets a blend that still follows the active theme.
    val collectLogAccent = lerp(NeonCyan, NeonGreen, 0.5f)

    GradientBackground {
        Scaffold(
            topBar = {
                GlassTopBar(
                    title = {
                        Column {
                            GlitchText(fontWeight = FontWeight.Bold)
                            Text(
                                "Config Toolkit",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    accentColor = NeonPurple,
                    actions = {
                        // Reduced-motion users get a static gear — the rotation
                        // exists only as polish, see rememberReducedMotion().
                        val reduceMotion = rememberReducedMotion()
                        val rotation =
                            if (reduceMotion) {
                                0f
                            } else {
                                val infiniteTransition = rememberInfiniteTransition()
                                val r by infiniteTransition.animateFloat(
                                    initialValue = 0f,
                                    targetValue = 360f,
                                    animationSpec =
                                        infiniteRepeatable(
                                            animation = tween(2000, easing = LinearEasing),
                                            repeatMode = RepeatMode.Restart,
                                        ),
                                )
                                r
                            }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = NeonPurple,
                                modifier = Modifier.rotate(rotation),
                            )
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
        ) { padding ->
            val spacing = LocalSpacing.current
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
                contentPadding =
                    PaddingValues(
                        top = padding.calculateTopPadding(),
                        bottom = 80.dp + padding.calculateBottomPadding(),
                    ),
            ) {
                item { Spacer(Modifier.height(LocalSpacing.current.sm)) }

                // --- Hero: identity + one-line value, then the live status card.
                item { HomeHeroCard() }
                item {
                    val cycleAccessMethod = {
                        val next =
                            when (backendStatus.method) {
                                AccessMethod.ADB -> AccessMethod.SHIZUKU
                                AccessMethod.SHIZUKU -> AccessMethod.ROOT
                                AccessMethod.ROOT -> AccessMethod.SAF
                                AccessMethod.SAF -> AccessMethod.ADB
                            }
                        deployHistoryViewModel.switchTo(next)
                    }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .pointerInput(backendStatus.method) {
                                    var dragTotal = 0f
                                    detectHorizontalDragGestures(
                                        onDragStart = { dragTotal = 0f },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragTotal += dragAmount
                                        },
                                        onDragEnd = {
                                            if (abs(dragTotal) >= 72.dp.toPx()) cycleAccessMethod()
                                        },
                                    )
                                },
                    ) {
                        BackendStatusCard(
                            status = backendStatus,
                            onToggle = cycleAccessMethod,
                        )
                    }
                }
                item {
                    if (!backendStatus.connected) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LocalSpacing.current.sm)) {
                            GlassButton(
                                onClick = { deployHistoryViewModel.connect() },
                                modifier = Modifier.weight(1f),
                                // Same convention as every other device action in
                                // this file. Note: NOT `connected &&` — this
                                // button only renders while disconnected, so that
                                // would disable the only way to connect.
                                enabled = !isApplying,
                                accentColor = NeonCyan,
                                contentColor = Color.White,
                            ) { Text("Connect", fontWeight = FontWeight.Bold) }
                            when (backendStatus.method) {
                                AccessMethod.ADB ->
                                    GlassOutlinedButton(
                                        onClick = { showAdbDialog = true },
                                        modifier = Modifier.weight(1f),
                                        enabled = !isApplying,
                                        accentColor = NeonAmber,
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Manual", modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Manual")
                                    }
                                AccessMethod.SHIZUKU ->
                                    GlassOutlinedButton(
                                        onClick = {
                                            if (shizukuGranted) {
                                                com.wuwaconfig.app.util.RomBackgroundSettings.open(context)
                                            } else {
                                                deployHistoryViewModel.requestShizukuPermission()
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled = !isApplying,
                                        accentColor = NeonAmber,
                                    ) {
                                        Icon(
                                            if (shizukuGranted) Icons.Default.Settings else Icons.Default.Security,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (shizukuGranted) "Fix" else "Permit")
                                    }
                                AccessMethod.SAF ->
                                    GlassOutlinedButton(
                                        onClick = {
                                            val initialUri =
                                                DocumentsContract.buildTreeDocumentUri(
                                                    "com.android.externalstorage.documents",
                                                    "primary:" + GamePaths.TARGET_DIR.removePrefix("/storage/emulated/0/"),
                                                )
                                            safTreeLauncher.launch(initialUri)
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled = !isApplying,
                                        accentColor = NeonAmber,
                                    ) {
                                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pick Dir")
                                    }
                                AccessMethod.ROOT ->
                                    GlassOutlinedButton(
                                        onClick = { deployHistoryViewModel.connect() },
                                        modifier = Modifier.weight(1f),
                                        enabled = !isApplying,
                                        accentColor = NeonAmber,
                                    ) {
                                        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Test Root")
                                    }
                            }
                        }
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(LocalSpacing.current.sm)) {
                            GlassButton(
                                onClick = { deployHistoryViewModel.connect() },
                                modifier = Modifier.weight(1f),
                                enabled = !isApplying,
                                accentColor = NeonCyan,
                                contentColor = Color.White,
                            ) { Text("Reconnect", fontWeight = FontWeight.Bold) }
                            GlassOutlinedButton(
                                onClick = { deployHistoryViewModel.disconnect() },
                                modifier = Modifier.weight(1f),
                                enabled = !isApplying,
                                accentColor = NeonRed,
                            ) { Text("Disconnect", fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                // --- F2P Tips / Sponsor ---
                item {
                    val f2pTips =
                        remember {
                            listOf(
                                "Save your Astrites! Do your dailies & events.",
                                "Weapon banner pity carries over — plan your pulls.",
                                "Use your Waveplates daily — don't cap at 240.",
                                "Check the Tower of Adversity reset every 2 weeks.",
                                "Level one main DPS first before splitting resources.",
                                "Echo main stats matter more than set bonuses early on.",
                                "Don't skip exploration — those chests add up.",
                                "Join a union for extra rewards and support echoes.",
                                "Save your premium currency for limited banners only.",
                                "Talent materials have specific farm days — plan ahead.",
                                "Use the data bank to track which echoes you own.",
                                "Forgery challenges rotate daily — check what you need.",
                                "Your rover is actually viable — invest in it.",
                                "Don't pull on standard banner with Astrites.",
                                "Co-op lets you farm materials without spending waveplates.",
                                "Pincer Maneuver events give free 4-star weapons.",
                                "Level your weapon to max before switching characters.",
                                "The Crucible gives free battle pass exp every week.",
                                "Save your crystal solvents for double-drop events.",
                                "You can preview all echo skills in the data bank.",
                            )
                        }
                    GlassCard(accentColor = NeonAmber) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = NeonAmber, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("F2P Tips", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                GlitchText(
                                    names = f2pTips,
                                    intervalMs = 15000L,
                                    fontWeight = FontWeight.Normal,
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                                )
                            }
                        }
                    }
                }

                // --- Custom Config ---
                item {
                    GlassCard(accentColor = NeonCyan) {
                        GlassCardHeader("Custom Config", NeonCyan)
                        Spacer(Modifier.height(8.dp))
                        when (customConfigState) {
                            CustomConfigState.IDLE -> {
                                Text(
                                    "Select .ini files to replace. Files matching Engine, DeviceProfiles, GameUserSettings, Scalability, or Hardware will be backed up and applied.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(8.dp))
                                GlassButton(
                                    onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = backendStatus.connected,
                                    accentColor = NeonCyan,
                                    contentColor = Color.White,
                                ) { Text("Select Custom Configs", fontWeight = FontWeight.Bold) }
                                Spacer(Modifier.height(8.dp))
                                GlassOutlinedButton(
                                    onClick = { showCleanDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = backendStatus.connected,
                                    accentColor = NeonRed,
                                ) {
                                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Clean Config Files", fontWeight = FontWeight.Bold)
                                }
                                if (!backendStatus.connected) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Connect to device first",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = NeonRed.copy(alpha = 0.7f),
                                    )
                                }
                            }
                            CustomConfigState.REVIEW -> {
                                Text("Matched files:", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                pickedFiles.forEach { f ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = NeonGreen,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                "→ ${f.targetName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = NeonCyan,
                                            )
                                            Text(
                                                "from ${f.displayName}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                            )
                                        }
                                    }
                                }
                                val missing = TARGET_NAMES.filter { t -> pickedFiles.none { it.targetName == t } }
                                if (missing.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Will skip: ${missing.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassButton(
                                        onClick = {
                                            val selectedTargets = pickedFiles.map { it.targetName }.toSet()
                                            if (selectedTargets.size < 5) {
                                                pendingApply = pickedFiles
                                                showBackupScopeDialog = true
                                            } else {
                                                val engine = pickedFiles.firstOrNull { it.targetName == "Engine.ini" }?.content
                                                val device = pickedFiles.firstOrNull { it.targetName == "DeviceProfiles.ini" }?.content
                                                val gus = pickedFiles.firstOrNull { it.targetName == "GameUserSettings.ini" }?.content
                                                val scalability = pickedFiles.firstOrNull { it.targetName == "Scalability.ini" }?.content
                                                val hardware = pickedFiles.firstOrNull { it.targetName == "Hardware.ini" }?.content
                                                val started =
                                                    deployHistoryViewModel.applyCustomFiles(engine, device, gus, scalability, hardware)
                                                // Only reset REVIEW state if the op actually
                                                // started: the VM's guards (busy/disconnected)
                                                // are silent, and clearing picked files after a
                                                // rejected call erased the user's work with no
                                                // feedback, looking like a successful apply.
                                                if (started) {
                                                    customConfigState = CustomConfigState.IDLE
                                                    pickedFiles = emptyList()
                                                } else {
                                                    customConfigState = CustomConfigState.REVIEW
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        enabled = !isApplying && backendStatus.connected,
                                        accentColor = NeonPurple,
                                        contentColor = Color.White,
                                    ) { Text("Apply", fontWeight = FontWeight.Bold) }
                                    GlassOutlinedButton(
                                        onClick = {
                                            customConfigState = CustomConfigState.IDLE
                                            pickedFiles = emptyList()
                                        },
                                        modifier = Modifier.weight(1f),
                                        accentColor = NeonPink,
                                    ) { Text("Cancel") }
                                }
                            }
                        }
                    }
                }

                // --- Actions ---
                item {
                    GlassCard(accentColor = NeonPink) {
                        GlassCardHeader("Actions", NeonPink)
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ElevatedButton(
                                onClick = onNavigateToProfile,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonGreen.copy(alpha = 0.08f),
                                        contentColor = NeonGreen,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "View",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToBattleStats,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonRed.copy(alpha = 0.08f),
                                        contentColor = NeonRed,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.SportsEsports, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Battle Stats", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Stats",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToPity,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonPurple.copy(alpha = 0.08f),
                                        contentColor = NeonPurple,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Pity Tracker", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Import",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToBackups,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonPink.copy(alpha = 0.08f),
                                        contentColor = NeonPink,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.RestorePage, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Backups", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "${backups.size} saved",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = { deployHistoryViewModel.collectClientLog() },
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = backendStatus.connected && !isApplying,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = collectLogAccent.copy(alpha = 0.08f),
                                        contentColor = collectLogAccent,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Collect Client.log", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Device log",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToConfigGen,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonAmber.copy(alpha = 0.08f),
                                        contentColor = NeonAmber,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.Construction, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Config Generator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Generate",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToIniEditor,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = backendStatus.connected && !isApplying,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonBlue.copy(alpha = 0.08f),
                                        contentColor = NeonBlue,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("INI Editor", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Edit",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToMyCharacter,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonGold.copy(alpha = 0.08f),
                                        contentColor = NeonGold,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("My Characters", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Your build",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            ElevatedButton(
                                onClick = onNavigateToCalculator,
                                modifier = Modifier.fillMaxWidth().height(84.dp),
                                enabled = true,
                                shape = RoundedCornerShape(8.dp),
                                colors =
                                    ButtonDefaults.elevatedButtonColors(
                                        containerColor = NeonCyan.copy(alpha = 0.08f),
                                        contentColor = NeonCyan,
                                    ),
                                elevation = ButtonDefaults.elevatedButtonElevation(defaultElevation = 0.dp),
                            ) {
                                Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text("Calculator", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Materials",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                )
                            }
                            // --- C# Optimization (legacy, disabled) ---
                            // WuWa 4.0+ loads the Sharphereal C# runtime automatically,
                            // so the old UE4CommandLine.txt flag is unnecessary. Keep the
                            // card visible but inert so users see it is no longer needed;
                            // long-press opens the same enabled/disabled explanation dialog
                            // used by the Config Generator switches.
                            Surface(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(84.dp)
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = { showCsharpDetails = true },
                                            onLongClickLabel = "Show details for C# Optimization",
                                            role = Role.Switch,
                                        ),
                                shape = RoundedCornerShape(8.dp),
                                color = NeonPurple.copy(alpha = 0.05f),
                                tonalElevation = 0.dp,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Default.Memory,
                                        contentDescription = null,
                                        tint = NeonPurple.copy(alpha = 0.65f),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "C# Optimization",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                "Legacy",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = NeonAmber,
                                            )
                                        }
                                        Text(
                                            "Not needed in WuWa 4.0+ — Sharphereal C# runtime loads automatically.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                        )
                                        Text(
                                            "Long-press for details",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(
                                        checked = false,
                                        onCheckedChange = null,
                                        enabled = false,
                                    )
                                }
                            }
                            if (showCsharpDetails) {
                                ToggleDetailsDialog(
                                    label = "C# Optimization (Legacy)",
                                    checked = false,
                                    details =
                                        ToggleDetails(
                                            enabled =
                                                "Legacy behavior: wrote -ForceEnableCSharpEnvironment into " +
                                                    "UE4CommandLine.txt during deploy to force the C# runtime on.",
                                            disabled =
                                                "No action: WuWa 4.0+ loads the Sharphereal C# runtime " +
                                                    "automatically, and WuWaConfig never creates, edits or deletes " +
                                                    "UE4CommandLine.txt.",
                                        ),
                                    accentColor = NeonPurple,
                                    onDismiss = { showCsharpDetails = false },
                                )
                            }
                            if (isApplying) {
                                // Deploy-in-flight beat: the beacon motif without a
                                // nested card (this list already lives in a card).
                                DeployBeaconLoading(accent = NeonCyan)
                                Text(
                                    "Deploying configuration to device…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(6.dp))
                                GlassOutlinedButton(
                                    onClick = { deployHistoryViewModel.cancelOperation() },
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = true,
                                    accentColor = NeonRed,
                                ) { Text("Cancel", fontWeight = FontWeight.Bold) }
                            } else if (operationCancelled) {
                                CancelledBanner()
                            }
                        }
                    }
                }

                // --- Deploy History ---
                if (deployHistoryEnabled && deployRecords.isNotEmpty()) {
                    val latest = deployRecords.first()
                    item {
                        GlassCard(
                            modifier = Modifier.clickable { onNavigateToHistory() },
                            accentColor = NeonBlue.copy(alpha = 0.7f),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier =
                                        Modifier
                                            .size(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(NeonBlue.copy(alpha = 0.8f)),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Deploy History",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = NeonBlue,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (latest.hasOutcome) "Compared" else "Tap to compare",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "View",
                                    tint = NeonBlue.copy(alpha = 0.6f),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            // remember() so the formatter is not constructed (pattern
                            // parse + Locale/Calendar lookup) on every recomposition of
                            // this item. The shared instance is safe because Compose
                            // composes and draws on a single thread.
                            val latestStamp =
                                remember(latest.timestamp) {
                                    DEPLOY_STAMP_FMT.format(java.util.Date(latest.timestamp))
                                }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(
                                        "${latest.presetName.uppercase()} — $latestStamp",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        "${latest.totalCount} CVars · ${latest.acceptedCount}/${latest.totalCount} accepted",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    )
                                }
                                if (latest.hasOutcome) {
                                    val c = latest.comparison()
                                    val fpsText = c.fpsDelta?.let { f -> "${if (f >= 0) "+" else ""}${"%.1f".format(f)} FPS" } ?: ""
                                    Text(
                                        fpsText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if ((c.fpsDelta ?: 0f) >= 0) NeonGreen else NeonRed,
                                    )
                                } else {
                                    Text(
                                        "?",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    )
                                }
                            }
                        }
                    }
                }

                item { RecentLogCard(onNavigateToLogs = onNavigateToLogs) }
            }
        }
    }

    LaunchedEffect(backendStatus.errorMessage) {
        if (backendStatus.method == AccessMethod.ADB &&
            !backendStatus.connected &&
            backendStatus.errorMessage.contains("ADB port not found", ignoreCase = true)
        ) {
            showAdbDialog = true
        }
    }

    if (showAdbDialog) {
        GlassDialog(
            onDismissRequest = { showAdbDialog = false },
            accentColor = NeonCyan,
            icon = { Icon(Icons.Default.Adb, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(32.dp)) },
            title = { Text("Wireless Debugging", color = NeonCyan, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Enter the IP:port from Developer Options > Wireless Debugging. " +
                            "If you have not paired this app yet, also paste the code from " +
                            "\"Pair device with pairing code\" — that port is different, and " +
                            "pairing is what authorises the connection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = adbHost,
                        onValueChange = { adbHost = it },
                        label = { Text("IP Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonCyan,
                                focusedLabelColor = NeonCyan,
                            ),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adbPort,
                        onValueChange = { adbPort = it },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonCyan,
                                focusedLabelColor = NeonCyan,
                            ),
                    )
                    Spacer(Modifier.height(8.dp))
                    // Optional, and deliberately in the same dialog rather than a
                    // second one: pairing is just the first half of connecting, and
                    // splitting it taught users that they needed a separate feature.
                    OutlinedTextField(
                        value = adbPairCode,
                        onValueChange = { adbPairCode = it.filter(Char::isDigit).take(6) },
                        label = { Text("Pairing code (only if pairing)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NeonCyan,
                                focusedLabelColor = NeonCyan,
                            ),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAdbDialog = false
                        deployHistoryViewModel.connectAdbManual(adbHost, adbPort, adbPairCode)
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = NeonCyan.copy(alpha = 0.15f),
                            contentColor = NeonCyan,
                        ),
                    shape = RoundedCornerShape(10.dp),
                ) { Text("Connect", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showAdbDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCleanDialog) {
        val iniFiles = remember { listOf("Engine.ini", "DeviceProfiles.ini", "GameUserSettings.ini", "Scalability.ini", "Hardware.ini") }
        val cleanSelection = remember { mutableStateMapOf(*iniFiles.map { it to true }.toTypedArray()) }
        GlassDialog(
            onDismissRequest = { showCleanDialog = false },
            accentColor = NeonRed,
            icon = { Icon(Icons.Default.CleaningServices, contentDescription = null, tint = NeonRed, modifier = Modifier.size(32.dp)) },
            title = { Text("Config Files", color = NeonRed, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Select files to process. Clean strips CVars (preserves [Core.System] paths). Delete removes files entirely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    iniFiles.forEach { name ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { cleanSelection[name] = !(cleanSelection[name] ?: true) }.padding(vertical = 4.dp)) {
                            Checkbox(
                                checked = cleanSelection[name] ?: true,
                                onCheckedChange = { cleanSelection[name] = it },
                                colors = CheckboxDefaults.colors(checkedColor = NeonRed, uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(name, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            showCleanDialog = false
                            val selected = cleanSelection.filterValues { it }.keys
                            if (selected.isNotEmpty()) deployHistoryViewModel.cleanConfigFiles(selected)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonRed.copy(alpha = 0.15f), contentColor = NeonRed),
                        shape = RoundedCornerShape(10.dp),
                        enabled = cleanSelection.any { it.value },
                    ) { Text("Clean", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = {
                            showCleanDialog = false
                            val selected = cleanSelection.filterValues { it }.keys
                            if (selected.isNotEmpty()) deployHistoryViewModel.deleteSelectedConfigFiles(selected)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonRed.copy(alpha = 0.25f), contentColor = NeonRed),
                        shape = RoundedCornerShape(10.dp),
                        enabled = cleanSelection.any { it.value },
                    ) { Text("Delete", fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showBackupScopeDialog) {
        val selectedNames = pendingApply.map { it.targetName }
        GlassDialog(
            onDismissRequest = {
                showBackupScopeDialog = false
                pendingApply = emptyList()
            },
            accentColor = NeonAmber,
            title = { Text("Backup Scope", color = NeonAmber, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(
                        "Overwriting: ${selectedNames.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Choose what to back up before applying.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(18.dp))

                    fun apply(backupAll: Boolean) {
                        val engine = pendingApply.firstOrNull { it.targetName == "Engine.ini" }?.content
                        val device = pendingApply.firstOrNull { it.targetName == "DeviceProfiles.ini" }?.content
                        val gus = pendingApply.firstOrNull { it.targetName == "GameUserSettings.ini" }?.content
                        val scalability = pendingApply.firstOrNull { it.targetName == "Scalability.ini" }?.content
                        val hardware = pendingApply.firstOrNull { it.targetName == "Hardware.ini" }?.content
                        val started =
                            deployHistoryViewModel.applyCustomFiles(engine, device, gus, scalability, hardware, backupAllInis = backupAll)
                        if (started) {
                            showBackupScopeDialog = false
                            pendingApply = emptyList()
                            customConfigState = CustomConfigState.IDLE
                            pickedFiles = emptyList()
                        }
                        // else: keep the dialog open and the picks intact — the guard
                        // rules (busy/disconnected) are silent, and closing into IDLE
                        // would present the rejection as if it had been applied.
                    }

                    Button(
                        onClick = { apply(true) },
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = NeonAmber.copy(alpha = 0.15f),
                                contentColor = NeonAmber,
                            ),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Back Up All 5 INIs", fontWeight = FontWeight.SemiBold) }

                    Spacer(Modifier.height(10.dp))

                    Button(
                        onClick = { apply(false) },
                        modifier = Modifier.fillMaxWidth(),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = NeonPurple.copy(alpha = 0.15f),
                                contentColor = NeonPurple,
                            ),
                        shape = RoundedCornerShape(12.dp),
                    ) { Text("Back Up Overwritten Only", fontWeight = FontWeight.SemiBold) }

                    Spacer(Modifier.height(10.dp))

                    TextButton(
                        onClick = {
                            showBackupScopeDialog = false
                            pendingApply = emptyList()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
            confirmButton = {},
        )
    }

    customDeploySuccess?.let { msg ->
        AlertDialog(
            onDismissRequest = { deployHistoryViewModel.clearCustomDeploySuccess() },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            icon = {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = NeonGreen,
                    modifier = Modifier.size(48.dp),
                )
            },
            title = {
                Text(
                    "✓ Files Deployed",
                    color = NeonGreen,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.headlineSmall,
                )
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NeonGreen.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Config files written to device and KuroConfigMonitor hash refreshed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = NeonGreen.copy(alpha = 0.8f),
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { deployHistoryViewModel.clearCustomDeploySuccess() },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = NeonGreen.copy(alpha = 0.15f),
                            contentColor = NeonGreen,
                        ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                ) { Text("OK", fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp)) }
            },
        )
    }
}

@Composable
private fun HomeHeroCard() {
    GlassCard(accentColor = NeonCyan) {
        Column {
            Text(
                "Wuthering Waves",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Tune, deploy and track — one panel.",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun RecentLogCard(onNavigateToLogs: () -> Unit) {
    // This collects LogRepository.entries AND TerminalLogCard collects the same
    // flow again — accepted here because the trailing "${logs.size} entries"
    // label needs the count. The same pattern was removed from MiniLogViewer,
    // which had no such need.
    val logs by LogRepository.entries.collectAsStateWithLifecycle()
    TerminalLogCard(
        title = "recent.log",
        accentColor = NeonCyan,
        onClick = onNavigateToLogs,
        trailing = {
            Text(
                "${logs.size} entries",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.5f),
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View all",
                tint = NeonCyan.copy(alpha = 0.6f),
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

@Preview(name = "Home Light", showBackground = true)
@Composable
private fun HomeScreenLightPreview() {
    WuWaConfigTheme(themeMode = "light") {
        GradientBackground {
            Text("Home Preview")
        }
    }
}

@Preview(name = "Home Dark", showBackground = true)
@Composable
private fun HomeScreenDarkPreview() {
    WuWaConfigTheme(themeMode = "dark") {
        GradientBackground {
            Text("Home Preview")
        }
    }
}
