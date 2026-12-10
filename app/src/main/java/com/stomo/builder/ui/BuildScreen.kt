package com.stomo.builder.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stomo.builder.core.AnsiParser
import com.stomo.builder.core.AttachmentManager
import com.stomo.builder.core.BuildOutcome
import com.stomo.builder.core.BuildState
import com.stomo.builder.core.EnvStatus
import com.stomo.builder.core.LogLine
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.COMPRESS_LEVEL_PRESETS
import com.stomo.builder.model.CompressType
import com.stomo.builder.model.DeviceEntry
import com.stomo.builder.model.OutputArtifact
import com.stomo.builder.model.UtilityMode
import com.stomo.builder.model.Workspace
import com.stomo.builder.ui.theme.LocalStomoColors
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BuildScreen(
    vm: MainViewModel,
    onRequestAllFiles: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenTermux: () -> Unit,
    onPickSingle: (AttachmentManager.Slot) -> Unit,
    onPickMultiple: (AttachmentManager.Slot) -> Unit,
    onPickFirmwareFolder: () -> Unit,
    onPickWorkspaceFolder: () -> Unit
) {
    val options by vm.options.collectAsStateWithLifecycle()
    val env by vm.env.collectAsStateWithLifecycle()
    val workspace by vm.workspace.collectAsStateWithLifecycle()
    val capabilities by vm.capabilities.collectAsStateWithLifecycle()
    val buildState by vm.buildState.collectAsStateWithLifecycle()
    val logLines by vm.logLines.collectAsStateWithLifecycle()
    val termuxConnected by vm.termuxConnected.collectAsStateWithLifecycle()
    val termuxBusy by vm.termuxBusy.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.toast.collect { msg -> snackbarHostState.showSnackbar(msg) }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(buildState.isRunning) {
        while (buildState.isRunning) {
            nowMs = System.currentTimeMillis()
            delay(1000)
        }
    }

    var terminalExpanded by remember { mutableStateOf(false) }
    var terminalFullscreen by remember { mutableStateOf(false) }
    var optionsExpanded by remember { mutableStateOf(false) }
    var featuresExpanded by remember { mutableStateOf(false) }
    var utilsExpanded by remember { mutableStateOf(false) }
    var customPathOpen by remember { mutableStateOf(false) }
    var envDetailsOpen by remember { mutableStateOf(false) }

    val blocker = vm.buildBlockerReason(env, workspace, buildState)

    if (terminalFullscreen) {
        FullscreenTerminalDialog(
            logLines = logLines,
            buildState = buildState,
            busy = termuxBusy,
            elapsedMs = if (buildState.isRunning && buildState.startedAtMs > 0) nowMs - buildState.startedAtMs else 0L,
            onDismiss = { terminalFullscreen = false },
            onSendCommand = { vm.sendTerminalCommand(it) },
            onClear = { vm.clearTerminal() },
            onShareLog = { vm.shareLog() },
            onCancelBuild = { vm.cancelBuild() }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopHeaderBar(
                options = options,
                env = env,
                buildState = buildState,
                blocker = blocker,
                busy = busy || termuxBusy,
                onCycleTheme = { vm.cycleThemeMode() },
                onRefresh = { vm.scanWorkspace(); vm.refreshEnvironment() }
            )
        },
        bottomBar = {
            StickyBuildBar(
                buildState = buildState,
                blocker = blocker,
                importing = importing,
                termuxBusy = termuxBusy,
                elapsedMs = if (buildState.isRunning && buildState.startedAtMs > 0) nowMs - buildState.startedAtMs else 0L,
                onStartBuild = { vm.startBuild() },
                onCancelBuild = { vm.cancelBuild() }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                EnvironmentCard(
                    env = env,
                    termuxBusy = termuxBusy,
                    expanded = !env.ready || envDetailsOpen,
                    onToggleExpand = { envDetailsOpen = !envDetailsOpen },
                    onRequestAllFiles = onRequestAllFiles,
                    onRequestNotifications = onRequestNotifications,
                    onRequestBatteryExemption = onRequestBatteryExemption,
                    onSetupRuntime = { vm.setupTermuxRuntime() },
                    onCleanTree = { vm.cleanWorkTree() }
                )
            }

            item {
                IntegratedTermuxCard(
                    logLines = logLines,
                    buildState = buildState,
                    connected = termuxConnected,
                    busy = termuxBusy,
                    expanded = terminalExpanded,
                    elapsedMs = if (buildState.isRunning && buildState.startedAtMs > 0) nowMs - buildState.startedAtMs else 0L,
                    onToggleExpand = { terminalExpanded = !terminalExpanded },
                    onOpenFullscreen = { terminalFullscreen = true },
                    onSendCommand = { vm.sendTerminalCommand(it) },
                    onRestart = { vm.restartTerminal() },
                    onClear = { vm.clearTerminal() },
                    onShareLog = { vm.shareLog() },
                    onSetupRuntime = { vm.setupTermuxRuntime() }
                )
            }

            item {
                WorkspaceAndFilesCard(
                    options = options,
                    workspace = workspace,
                    devices = capabilities.devices,
                    importing = importing,
                    bundledScript = vm.bundledScript,
                    bundledHash = vm.bundledScriptHash,
                    customPathOpen = customPathOpen,
                    onToggleCustomPath = { customPathOpen = !customPathOpen },
                    onSetWorkDir = { vm.setWorkDir(it) },
                    onPickWorkspaceFolder = onPickWorkspaceFolder,
                    onChangeCodename = { v ->
                        val cleaned = v.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" }
                        vm.update { it.copy(deviceCodename = cleaned) }
                    },
                    onToggleBundledScript = { v -> vm.update { it.copy(useBundledScript = v) } },
                    onPickSingle = onPickSingle,
                    onPickMultiple = onPickMultiple,
                    onPickFirmwareFolder = onPickFirmwareFolder,
                    onClearSlot = { vm.clearSelection(it) }
                )
            }

            item {
                val targetLbl = if (options.androidVersion > 0) "Android ${options.androidVersion}" else "Android Auto"
                val compSummary = if (options.skipZip) "No Archive"
                else "${options.effectiveCompressType.label} · L${options.effectiveCompressLevel}"
                CollapsibleSectionCard(
                    title = "Target & Build Flags",
                    summary = "$targetLbl · ${options.locale} · $compSummary",
                    expanded = optionsExpanded,
                    onToggle = { optionsExpanded = !optionsExpanded }
                ) {
                    Text("Android Target", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BuildOptions.ANDROID_TARGETS.forEach { ver ->
                            FilterChip(
                                selected = options.androidVersion == ver,
                                onClick = { vm.update { it.copy(androidVersion = ver) } },
                                label = { Text(if (ver == 0) "Auto" else "A$ver") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Text("Locale", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BuildOptions.LOCALES.forEach { loc ->
                            FilterChip(
                                selected = options.locale == loc,
                                onClick = { vm.update { it.copy(locale = loc) } },
                                label = { Text(loc) }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    val curType = options.effectiveCompressType
                    val skipZipOn = options.skipZip || "--skip-zip" in options.enabledFlags
                    Text(
                        "Output Archive & Compression",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        if (skipZipOn) "Disabled because --skip-zip is enabled (still used by Repack Archive utility)."
                        else "${curType.ext} · ${curType.hint} (CRC-verified for flashing)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CompressType.entries.forEach { ct ->
                            FilterChip(
                                selected = curType == ct,
                                enabled = !skipZipOn,
                                onClick = {
                                    vm.update {
                                        val nextLvl = if (ct == CompressType.ZIP_STORE) 0
                                        else if (it.compressLevel == 0) 6 else it.compressLevel
                                        it.copy(compressType = ct.id, compressLevel = nextLvl)
                                    }
                                },
                                label = { Text(ct.label) }
                            )
                        }
                    }

                    if (!skipZipOn && curType != CompressType.ZIP_STORE) {
                        Text("Compression Level", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            COMPRESS_LEVEL_PRESETS.forEach { spec ->
                                FilterChip(
                                    selected = options.effectiveCompressLevel == spec.level,
                                    onClick = { vm.update { it.copy(compressLevel = spec.level) } },
                                    label = { Text(spec.label) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    capabilities.flags.forEach { spec ->
                        ToggleRow(
                            label = spec.label,
                            subtitle = spec.flag,
                            value = options.isFlagEnabled(spec.flag),
                            onChange = { v -> vm.setFlag(spec.flag, v) }
                        )
                    }

                    if (env.termuxAppInstalled) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        ToggleRow(
                            label = "Use external Termux app",
                            subtitle = if (env.termuxRunPermission) "Optional: launch in com.termux"
                            else "Requires RUN_COMMAND permission & allow-external-apps=true",
                            value = options.externalTermux,
                            onChange = { v -> vm.update { it.copy(externalTermux = v) } }
                        )
                        if (options.externalTermux && !env.termuxRunPermission) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onRequestTermuxPermission) {
                                    Text("Grant RUN_COMMAND")
                                }
                                OutlinedButton(onClick = onOpenTermux) { Text("Open Termux") }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = options.extraArgs,
                        onValueChange = { v -> vm.update { it.copy(extraArgs = v) } },
                        label = { Text("Extra CLI args (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Command Preview", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = vm.commandPreview,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFF22D3EE),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(LocalStomoColors.current.terminalBg, RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    )
                }
            }

            item {
                val feats = capabilities.features
                val enabledCount = feats.count { options.isDynamicFeatureEnabled(it) }
                CollapsibleSectionCard(
                    title = "STOMO Features",
                    summary = "$enabledCount / ${feats.size} enabled (dynamic)",
                    expanded = featuresExpanded,
                    onToggle = { featuresExpanded = !featuresExpanded }
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { vm.enableAllFeatures() }) { Text("Enable All") }
                    }
                    feats.forEach { f ->
                        val enabled = options.isDynamicFeatureEnabled(f)
                        val flagHint = if (f.isExtra) "--disable ${f.disableFlag}" else f.disableFlag
                        ToggleRow(
                            label = "[${f.number}] ${f.label}",
                            subtitle = if (enabled) f.description else "Disabled ($flagHint)",
                            value = enabled,
                            onChange = { v -> vm.toggleDynamicFeature(f, v) }
                        )
                    }
                }
            }

            item {
                CollapsibleSectionCard(
                    title = "Utilities & Flash Tools",
                    summary = "Convert XML · Gen #FLASH_STOMO_EN.bat · Repack ${options.effectiveCompressType.ext}",
                    expanded = utilsExpanded,
                    onToggle = { utilsExpanded = !utilsExpanded }
                ) {
                    val targetDir = workspace.outputs.firstOrNull()?.dirPath ?: options.workDir
                    Text("Target: $targetDir", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        UtilityMode.entries.forEach { mode ->
                            OutlinedButton(
                                onClick = { vm.startUtility(mode, targetDir) },
                                enabled = !buildState.isRunning && env.rooted
                            ) {
                                Text(
                                    if (mode == UtilityMode.ZIP_ONLY)
                                        "Repack ${options.effectiveCompressType.ext} (L${options.effectiveCompressLevel})"
                                    else mode.label
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutputsCard(
                    buildState = buildState,
                    outputs = workspace.outputs,
                    busy = busy,
                    onDismissOutcome = { vm.dismissResult() },
                    onShare = { vm.shareZip(it) },
                    onCopyToDownloads = { vm.copyToDownloads(it) },
                    onDelete = { vm.deleteOutput(it) }
                )
            }
        }
    }
}

@Composable
private fun TopHeaderBar(
    options: BuildOptions,
    env: EnvStatus,
    buildState: BuildState,
    blocker: String?,
    busy: Boolean,
    onCycleTheme: () -> Unit,
    onRefresh: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.06f),
                            Color.Transparent
                        )
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "STOMO OS Builder",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "by Ak-47 (Abhi-47)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    val verTag = if (options.androidVersion > 0) "A${options.androidVersion}" else "Auto"
                    Text(
                        "$verTag · ${options.deviceCodename.ifBlank { "auto" }} · /data ${EnvStatus.human(env.dataFreeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val (badgeLabel, level) = when {
                    buildState.isRunning -> "BUILDING" to CheckLevel.WARN
                    blocker == null -> "READY" to CheckLevel.OK
                    else -> "SETUP" to CheckLevel.FAIL
                }
                StatusPill(badgeLabel, level)
                IconButton(onClick = onCycleTheme) {
                    val themeIcon = when (options.themeMode) {
                        "dark" -> Icons.Default.DarkMode
                        "light" -> Icons.Default.LightMode
                        else -> Icons.Default.BrightnessAuto
                    }
                    Icon(themeIcon, contentDescription = "Switch theme", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onRefresh, enabled = !busy) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnvironmentCard(
    env: EnvStatus,
    termuxBusy: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onSetupRuntime: () -> Unit,
    onCleanTree: () -> Unit
) {
    val extra = LocalStomoColors.current
    val summary = if (env.ready) {
        val py = if (env.pythonVersion.isNotEmpty()) "Python ${env.pythonVersion}" else "Python3"
        "Ready · ${env.suImpl} · Built-in Termux · $py"
    } else if (termuxBusy) {
        "Downloading & installing built-in Termux + python/unzip…"
    } else {
        env.blockers.firstOrNull() ?: "Checking environment…"
    }

    SectionCard(
        title = "Built-in Termux & Root",
        subtitle = summary,
        trailing = {
            TextButton(onClick = onToggleExpand, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (expanded) "Hide" else "Details", fontSize = 12.sp)
            }
        }
    ) {
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill("Root", if (env.rooted) CheckLevel.OK else CheckLevel.FAIL)
                    StatusPill("Storage", if (env.allFilesAccess) CheckLevel.OK else CheckLevel.FAIL)
                    StatusPill("Bash", if (env.termuxBash) CheckLevel.OK else CheckLevel.FAIL)
                    StatusPill(
                        if (env.pythonVersion.isNotEmpty()) "Py ${env.pythonVersion}" else "Python3",
                        if (env.python3) CheckLevel.OK else CheckLevel.FAIL
                    )
                    StatusPill("Unzip", if (env.unzip) CheckLevel.OK else CheckLevel.WARN)
                    StatusPill("7zz", if (env.sevenZip) CheckLevel.OK else CheckLevel.WARN)
                    StatusPill("Notifs", if (env.notificationsAllowed) CheckLevel.OK else CheckLevel.WARN)
                }

                if (termuxBusy) {
                    StatusBanner("Auto-setting up built-in Termux & packages… see terminal below.", MaterialTheme.colorScheme.primary)
                } else {
                    env.blockers.forEach { b -> StatusBanner(b, MaterialTheme.colorScheme.error) }
                }
                env.warnings.forEach { w -> StatusBanner(w, extra.warning) }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!env.allFilesAccess) {
                        Button(onClick = onRequestAllFiles) { Text("Grant Storage") }
                    }
                    if (!env.notificationsAllowed) {
                        OutlinedButton(onClick = onRequestNotifications) { Text("Allow Notifs") }
                    }
                    if (env.rooted && !env.runtimeReady) {
                        Button(onClick = onSetupRuntime, enabled = !termuxBusy) {
                            Text(if (termuxBusy) "Installing Runtime…" else "Auto-Setup Termux & Deps")
                        }
                    }
                    OutlinedButton(onClick = onRequestBatteryExemption) { Text("Battery Unrestricted") }
                    if (env.rooted) {
                        OutlinedButton(onClick = onCleanTree) { Text("Clean /data/DNA") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntegratedTermuxCard(
    logLines: List<LogLine>,
    buildState: BuildState,
    connected: Boolean,
    busy: Boolean,
    expanded: Boolean,
    elapsedMs: Long,
    onToggleExpand: () -> Unit,
    onOpenFullscreen: () -> Unit,
    onSendCommand: (String) -> Unit,
    onRestart: () -> Unit,
    onClear: () -> Unit,
    onShareLog: () -> Unit,
    onSetupRuntime: () -> Unit
) {
    val extra = LocalStomoColors.current
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(logLines.size, logLines.lastOrNull()) {
        if (logLines.isNotEmpty()) {
            listState.scrollToItem(logLines.lastIndex)
        }
    }

    SectionCard(
        title = "Integrated Terminal",
        subtitle = if (buildState.isRunning) {
            val p = buildState.progress
            val stepStr = if (p != null && p.step > 0) "Step ${p.step}/${p.totalSteps}" else "Starting"
            "$stepStr · ${formatDuration(elapsedMs)} · ${p?.phase?.ifBlank { "Building ROM" } ?: "Building"}"
        } else if (busy) {
            "Downloading & configuring Termux runtime…"
        } else if (connected) {
            "Standalone Termux root shell active"
        } else {
            "Waiting for shell"
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (connected || buildState.isRunning) extra.success else extra.warning)
                )
                IconButton(onClick = onOpenFullscreen, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Fullscreen, contentDescription = "Fullscreen terminal")
                }
                IconButton(onClick = onToggleExpand, modifier = Modifier.size(32.dp)) {
                    Icon(
                        if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Resize terminal"
                    )
                }
                IconButton(onClick = onRestart, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Restart shell")
                }
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ClearAll, contentDescription = "Clear terminal")
                }
                IconButton(onClick = onShareLog, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Share, contentDescription = "Share log")
                }
            }
        }
    ) {
        if (buildState.isRunning || busy) {
            val frac = buildState.progress?.fraction
            if (frac == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
            } else {
                LinearProgressIndicator(
                    progress = { frac.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(extra.terminalBg)
                .padding(bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(extra.terminalHeaderBg)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFF87171).copy(alpha = 0.85f)))
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFBBF24).copy(alpha = 0.85f)))
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF34D399).copy(alpha = 0.85f)))
                Spacer(Modifier.width(4.dp))
                Text(
                    "root@stomo — termux/bash",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(0xFF94A3B8)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (expanded) 360.dp else 210.dp)
                    .padding(10.dp)
            ) {
                if (logLines.isEmpty()) {
                    Text(
                        "Built-in Termux shell ready.\nType commands below or tap BUILD STOMO OS ROM.",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = Color(0xFF94A3B8)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(logLines) { line ->
                            val rendered = remember(line.raw) { AnsiParser.toAnnotatedString(line.raw) }
                            Text(
                                text = rendered,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                placeholder = { Text("$ enter shell command…", fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (cmdInput.isNotBlank()) {
                        onSendCommand(cmdInput)
                        cmdInput = ""
                    }
                }),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (cmdInput.isNotBlank()) {
                        onSendCommand(cmdInput)
                        cmdInput = ""
                    }
                },
                enabled = cmdInput.isNotBlank() && !busy,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Default.Send, contentDescription = "Run", modifier = Modifier.size(18.dp))
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ls -la", "df -h /data /sdcard", "python3 --version").forEach { quick ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    onClick = { onSendCommand(quick) }
                ) {
                    Text(
                        quick,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                onClick = onSetupRuntime
            ) {
                Text(
                    "Re-install Termux Deps",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 11.sp,
                    color = extra.success
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkspaceAndFilesCard(
    options: BuildOptions,
    workspace: Workspace,
    devices: List<DeviceEntry>,
    importing: String?,
    bundledScript: Boolean,
    bundledHash: String,
    customPathOpen: Boolean,
    onToggleCustomPath: () -> Unit,
    onSetWorkDir: (String) -> Unit,
    onPickWorkspaceFolder: () -> Unit,
    onChangeCodename: (String) -> Unit,
    onToggleBundledScript: (Boolean) -> Unit,
    onPickSingle: (AttachmentManager.Slot) -> Unit,
    onPickMultiple: (AttachmentManager.Slot) -> Unit,
    onPickFirmwareFolder: () -> Unit,
    onClearSlot: (AttachmentManager.Slot) -> Unit
) {
    val extra = LocalStomoColors.current
    var extrasOpen by remember { mutableStateOf(false) }
    var devicePickerOpen by remember { mutableStateOf(false) }
    val pickedCount = listOf(workspace.baseZip, workspace.devicesZip, workspace.firmwarePath).count { it != null }

    if (devicePickerOpen) {
        DevicePickerDialog(
            devices = devices,
            selectedCodename = options.deviceCodename,
            onSelect = { code ->
                onChangeCodename(code)
                devicePickerOpen = false
            },
            onDismiss = { devicePickerOpen = false }
        )
    }

    SectionCard(
        title = "ROM Files",
        subtitle = if (pickedCount == 3) "All 3 inputs selected" else "$pickedCount / 3 selected",
        trailing = {
            StatusPill(
                label = if (pickedCount == 3) "3/3 Ready" else "$pickedCount/3",
                level = if (pickedCount == 3) CheckLevel.OK else CheckLevel.WARN
            )
        }
    ) {
        if (importing != null) {
            StatusBanner("Loading $importing…", MaterialTheme.colorScheme.primary)
        }

        FileSlotRow(
            label = "1. STOMO Base ZIP",
            value = workspace.baseZip?.let { File(it).name },
            hint = "Tap to select STOMO_BASE.zip",
            enabled = importing == null,
            onClear = workspace.baseZip?.let { { onClearSlot(AttachmentManager.Slot.BASE) } }
        ) { onPickSingle(AttachmentManager.Slot.BASE) }

        FileSlotRow(
            label = "2. STOMO Devices ZIP",
            value = workspace.devicesZip?.let { File(it).name },
            hint = "Tap to select STOMO_DEVICES.zip",
            enabled = importing == null,
            onClear = workspace.devicesZip?.let { { onClearSlot(AttachmentManager.Slot.DEVICES) } }
        ) { onPickSingle(AttachmentManager.Slot.DEVICES) }

        if (workspace.devicesZip != null) {
            val matchedDev = devices.firstOrNull {
                it.codename.equals(options.deviceCodename, true) ||
                    it.folderName.equals(options.deviceCodename, true)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (options.deviceCodename.isBlank()) "Target Device: Auto-detect"
                        else "Target Device: ${matchedDev?.displayName ?: options.deviceCodename}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (devices.isNotEmpty()) {
                        Text(
                            "${devices.size} in ZIP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = options.deviceCodename.isBlank(),
                        onClick = { onChangeCodename("") },
                        label = { Text("Auto-detect") }
                    )
                    if (devices.size <= 6) {
                        devices.forEach { dev ->
                            FilterChip(
                                selected = options.deviceCodename.equals(dev.codename, true),
                                onClick = { onChangeCodename(dev.codename) },
                                label = { Text(dev.displayName) }
                            )
                        }
                    } else {
                        if (options.deviceCodename.isNotBlank()) {
                            FilterChip(
                                selected = true,
                                onClick = { devicePickerOpen = true },
                                label = { Text(matchedDev?.displayName ?: options.deviceCodename) }
                            )
                        }
                        OutlinedButton(
                            onClick = { devicePickerOpen = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Select from devices.zip (${devices.size})", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text("3. Stock Firmware", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    text = workspace.firmwareSummary ?: "Select firmware folder or .zip/.img",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (workspace.firmwareSummary != null) extra.success else MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (workspace.firmwarePath != null) {
                    IconButton(onClick = { onClearSlot(AttachmentManager.Slot.FIRMWARE) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    onClick = { if (importing == null) onPickFirmwareFolder() }
                ) {
                    Text("Folder", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    onClick = { if (importing == null) onPickMultiple(AttachmentManager.Slot.FIRMWARE) }
                ) {
                    Text("Files", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { extrasOpen = !extrasOpen }
                .padding(vertical = 4.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Optional: Output (${options.workDir.removePrefix("/sdcard/")}) · Codename · Tools",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                if (extrasOpen) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = extrasOpen) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = options.deviceCodename,
                    onValueChange = onChangeCodename,
                    label = { Text("Device codename (blank = auto-detect)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Output: ${options.workDir}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    IconButton(onClick = onPickWorkspaceFolder, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Browse output", tint = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = onToggleCustomPath) { Text(if (customPathOpen) "Done" else "Edit") }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BuildOptions.WORK_DIR_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = options.workDir == preset,
                            onClick = { onSetWorkDir(preset) },
                            label = { Text(preset.removePrefix("/sdcard/")) }
                        )
                    }
                }

                if (customPathOpen) {
                    var draft by remember(options.workDir) { mutableStateOf(options.workDir) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            label = { Text("Output directory") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onSetWorkDir(draft) }) { Text("Set") }
                    }
                }

                FileSlotRow(
                    label = "Windows Platform Tools (optional)",
                    value = workspace.platformToolsZip?.let { File(it).name },
                    hint = "platform-tools-latest-windows.zip",
                    enabled = importing == null,
                    optional = true,
                    onClear = workspace.platformToolsZip?.let { { onClearSlot(AttachmentManager.Slot.PTOOLS) } }
                ) { onPickSingle(AttachmentManager.Slot.PTOOLS) }

                ToggleRow(
                    label = "Use bundled build_stomo.sh ($bundledHash)",
                    subtitle = if (options.useBundledScript) "Bundled inside APK" else "Using custom build_stomo.sh",
                    value = options.useBundledScript && bundledScript,
                    onChange = onToggleBundledScript
                )
                if (!options.useBundledScript || !bundledScript) {
                    FileSlotRow(
                        label = "Custom build_stomo.sh",
                        value = workspace.scriptPath?.let { File(it).name },
                        hint = "Tap to select build_stomo.sh",
                        enabled = importing == null,
                        onClear = workspace.scriptPath?.let { { onClearSlot(AttachmentManager.Slot.SCRIPT) } }
                    ) { onPickSingle(AttachmentManager.Slot.SCRIPT) }
                }
            }
        }
    }
}

@Composable
private fun FileSlotRow(
    label: String,
    value: String?,
    hint: String,
    enabled: Boolean,
    optional: Boolean = false,
    onClear: (() -> Unit)? = null,
    onPick: () -> Unit
) {
    val extra = LocalStomoColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = value ?: hint,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    value != null -> extra.success
                    optional -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> MaterialTheme.colorScheme.error
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onClear != null) {
                IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                    Text(if (value != null) "Change" else "Select", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun DevicePickerDialog(
    devices: List<DeviceEntry>,
    selectedCodename: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(devices, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) devices
        else devices.filter {
            it.codename.contains(q, true) ||
                it.displayName.contains(q, true) ||
                it.folderName.contains(q, true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Select Device from ZIP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search codename or model…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect("") },
                    color = if (selectedCodename.isBlank()) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (selectedCodename.isBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text("Auto-detect from firmware", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Reads codename from flashfile.xml or firmware folder", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            Text(
                                "No matching device in devices.zip.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    } else {
                        items(filtered, key = { it.folderName }) { dev ->
                            val isSel = selectedCodename.equals(dev.codename, true)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelect(dev.codename) },
                                color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                    Text(dev.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(dev.folderName, style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputsCard(
    buildState: BuildState,
    outputs: List<OutputArtifact>,
    busy: Boolean,
    onDismissOutcome: () -> Unit,
    onShare: (String) -> Unit,
    onCopyToDownloads: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val extra = LocalStomoColors.current
    SectionCard(
        title = "Built ROMs & Output",
        subtitle = if (busy) "Working on output…" else if (outputs.isEmpty()) "No STOMO_OUTPUT_* folders yet" else "${outputs.size} output(s) found"
    ) {
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary)
        }
        when (val outcome = buildState.outcome) {
            is BuildOutcome.Success -> {
                StatusBanner(
                    "Build finished in ${formatDuration(outcome.elapsedMs)}! " +
                        (outcome.zipPath?.let { File(it).name } ?: outcome.outputDir ?: ""),
                    extra.success
                )
                TextButton(onClick = onDismissOutcome) { Text("Dismiss status") }
            }
            is BuildOutcome.Failed -> {
                StatusBanner("Build failed (exit ${outcome.exitCode}): ${outcome.reason}", MaterialTheme.colorScheme.error)
                TextButton(onClick = onDismissOutcome) { Text("Dismiss") }
            }
            is BuildOutcome.Cancelled -> {
                StatusBanner("Build cancelled after ${formatDuration(outcome.elapsedMs)}.", extra.warning)
                TextButton(onClick = onDismissOutcome) { Text("Dismiss") }
            }
            null -> {}
        }

        outputs.forEach { out ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(out.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${out.zipPath ?: out.dirPath} · ${EnvStatus.human(out.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (out.zipPath != null) {
                            Button(
                                onClick = { onCopyToDownloads(out.zipPath) },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) { Text("Save to Downloads", fontSize = 12.sp) }
                            OutlinedButton(
                                onClick = { onShare(out.zipPath) },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share", fontSize = 12.sp)
                            }
                        }
                        OutlinedButton(
                            onClick = { onDelete(out.dirPath) },
                            enabled = !busy,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickyBuildBar(
    buildState: BuildState,
    blocker: String?,
    importing: String?,
    termuxBusy: Boolean,
    elapsedMs: Long,
    onStartBuild: () -> Unit,
    onCancelBuild: () -> Unit
) {
    val extra = LocalStomoColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!buildState.isRunning && blocker != null) {
                Text(
                    if (termuxBusy) "Setting up built-in Termux & packages…" else "Next: $blocker",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (buildState.isRunning) {
                Button(
                    onClick = onCancelBuild,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("CANCEL BUILD (${formatDuration(elapsedMs)})", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onStartBuild,
                    enabled = blocker == null && importing == null && !termuxBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("BUILD STOMO OS ROM", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

@Composable
private fun FullscreenTerminalDialog(
    logLines: List<LogLine>,
    buildState: BuildState,
    busy: Boolean,
    elapsedMs: Long,
    onDismiss: () -> Unit,
    onSendCommand: (String) -> Unit,
    onClear: () -> Unit,
    onShareLog: () -> Unit,
    onCancelBuild: () -> Unit
) {
    val extra = LocalStomoColors.current
    var cmdInput by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(logLines.size, logLines.lastOrNull()) {
        if (logLines.isNotEmpty()) listState.scrollToItem(logLines.lastIndex)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = extra.terminalBg
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(extra.terminalHeaderBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "root@stomo — termux/bash",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFE2E8F0)
                        )
                        if (buildState.isRunning) {
                            val p = buildState.progress
                            val stepStr = if (p != null && p.step > 0) "Step ${p.step}/${p.totalSteps}" else "Running"
                            Text(
                                "$stepStr · ${formatDuration(elapsedMs)} · ${p?.phase.orEmpty()}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color(0xFF22D3EE),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (buildState.isRunning) {
                            TextButton(onClick = onCancelBuild) {
                                Text("CANCEL", color = Color(0xFFF87171), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        IconButton(onClick = onClear) {
                            Icon(Icons.Default.ClearAll, contentDescription = "Clear", tint = Color(0xFF94A3B8))
                        }
                        IconButton(onClick = onShareLog) {
                            Icon(Icons.Default.Share, contentDescription = "Share log", tint = Color(0xFF94A3B8))
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.FullscreenExit, contentDescription = "Exit fullscreen", tint = Color(0xFF22D3EE))
                        }
                    }
                }

                if (buildState.isRunning || busy) {
                    val frac = buildState.progress?.fraction
                    if (frac == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF22D3EE))
                    } else {
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF22D3EE)
                        )
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth().padding(12.dp)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(logLines) { line ->
                            val rendered = remember(line.raw) { AnsiParser.toAnnotatedString(line.raw) }
                            Text(
                                text = rendered,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(extra.terminalHeaderBg)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        placeholder = { Text("$ enter shell command…", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color(0xFF64748B)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, color = Color(0xFFE2E8F0)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (cmdInput.isNotBlank()) {
                                onSendCommand(cmdInput)
                                cmdInput = ""
                            }
                        }),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (cmdInput.isNotBlank()) {
                                onSendCommand(cmdInput)
                                cmdInput = ""
                            }
                        },
                        enabled = cmdInput.isNotBlank() && !busy
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "Run", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
