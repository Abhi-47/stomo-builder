package com.stomo.builder.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.stomo.builder.core.ArgBuilder
import com.stomo.builder.core.AttachmentManager
import com.stomo.builder.core.BuildController
import com.stomo.builder.core.BuildState
import com.stomo.builder.core.EnvStatus
import com.stomo.builder.core.EnvironmentProbe
import com.stomo.builder.core.LogLine
import com.stomo.builder.core.OutputManager
import com.stomo.builder.core.RootShell
import com.stomo.builder.core.ScriptInspector
import com.stomo.builder.core.ScriptInstaller
import com.stomo.builder.core.WorkspaceScanner
import com.stomo.builder.data.SettingsStore
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.DynamicFeature
import com.stomo.builder.model.ScriptCapabilities
import com.stomo.builder.model.UtilityMode
import com.stomo.builder.model.Workspace
import com.stomo.builder.service.BuildService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)
    private val probeShell = RootShell()
    private var autoSetupAttempted = false

    var pendingSlot: AttachmentManager.Slot? = null

    private val _options = MutableStateFlow(store.load())
    val options: StateFlow<BuildOptions> = _options.asStateFlow()

    private val _env = MutableStateFlow(EnvStatus())
    val env: StateFlow<EnvStatus> = _env.asStateFlow()

    private val _workspace = MutableStateFlow(Workspace())
    val workspace: StateFlow<Workspace> = _workspace.asStateFlow()

    private val _capabilities = MutableStateFlow(ScriptCapabilities())
    val capabilities: StateFlow<ScriptCapabilities> = _capabilities.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _importing = MutableStateFlow<String?>(null)
    val importing: StateFlow<String?> = _importing.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    val buildState: StateFlow<BuildState> = BuildController.state
    val logLines: StateFlow<List<LogLine>> = BuildController.log.lines
    val termuxConnected: StateFlow<Boolean> = BuildController.termux.connected
    val termuxBusy: StateFlow<Boolean> = BuildController.termux.busy

    val bundledScript: Boolean = ScriptInstaller.bundledAvailable(app)
    val bundledScriptHash: String = ScriptInstaller.bundledSha256(app)

    init {
        scanWorkspace()
        refreshEnvironment()
        viewModelScope.launch {
            var wasRunning = false
            BuildController.state.collect { st ->
                if (wasRunning && !st.isRunning && st.outcome != null) {
                    scanWorkspace()
                    refreshEnvironment()
                }
                wasRunning = st.isRunning
            }
        }
    }

    val commandPreview: String
        get() = ArgBuilder.previewCommand("${_options.value.workDir}/build_stomo.sh", _options.value)

    fun update(transform: (BuildOptions) -> BuildOptions) {
        val before = _options.value
        _options.update(transform)
        val after = _options.value
        store.save(after)
        if (before.androidVersion != after.androidVersion ||
            before.deviceCodename != after.deviceCodename ||
            before.useBundledScript != after.useBundledScript ||
            before.selectedScriptPath != after.selectedScriptPath ||
            before.selectedBaseZip != after.selectedBaseZip ||
            before.selectedDevicesZip != after.selectedDevicesZip
        ) {
            refreshCapabilities()
        }
    }

    fun setWorkDir(dir: String) {
        val clean = dir.trim().trimEnd('/').ifBlank { BuildOptions.DEFAULT_WORK_DIR }
        update { it.copy(workDir = clean) }
        scanWorkspace()
        refreshEnvironment()
    }

    fun toggleDynamicFeature(f: DynamicFeature, enabled: Boolean) =
        update { it.toggleDynamicFeature(f, enabled) }

    fun setFlag(flag: String, enabled: Boolean) =
        update { it.setFlag(flag, enabled) }

    fun enableAllFeatures() =
        update { it.copy(disabledFeatures = emptySet(), disabledFeatureTokens = emptySet()) }

    fun cycleThemeMode() {
        val next = when (_options.value.themeMode) {
            "system" -> "dark"
            "dark" -> "light"
            else -> "system"
        }
        update { it.copy(themeMode = next) }
        val label = when (next) {
            "dark" -> "Dark"
            "light" -> "Light"
            else -> "System Auto"
        }
        viewModelScope.launch { _toast.emit("Theme: $label") }
    }

    fun scanWorkspace() {
        viewModelScope.launch {
            _workspace.value = WorkspaceScanner.buildFromSelections(_options.value)
            refreshCapabilities()
        }
    }

    fun refreshCapabilities() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val o = _options.value
            val app = getApplication<Application>()
            val scriptText = runCatching {
                if (!o.useBundledScript && o.selectedScriptPath.isNotBlank() && File(o.selectedScriptPath).isFile) {
                    File(o.selectedScriptPath).readText()
                } else {
                    app.assets.open("build_stomo.sh").bufferedReader().use { it.readText() }
                }
            }.getOrDefault("")
            _capabilities.value = ScriptInspector.inspect(
                scriptText = scriptText,
                baseZipPath = o.selectedBaseZip.ifBlank { null },
                devicesZipPath = o.selectedDevicesZip.ifBlank { null },
                androidVersion = o.androidVersion,
                codename = o.deviceCodename
            )
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            _busy.value = true
            val probed = EnvironmentProbe.probe(getApplication(), _options.value.workDir, probeShell)
            _env.value = probed
            _busy.value = false
            if (probed.rooted) {
                if (!probed.runtimeReady && !autoSetupAttempted) {
                    autoSetupAttempted = true
                    setupTermuxRuntime()
                } else if (probed.termuxBash) {
                    BuildController.termux.ensureStarted(_options.value.workDir)
                }
            }
        }
    }

    fun setupTermuxRuntime() {
        BuildController.termux.setupStandaloneAndDeps(
            context = getApplication(),
            shell = probeShell,
            workDir = _options.value.workDir
        ) { res ->
            viewModelScope.launch {
                _toast.emit(res.fold(
                    { "Termux runtime & packages ready!" },
                    { "Setup failed: ${it.message}" }
                ))
            }
            refreshEnvironment()
        }
    }

    fun buildBlockerReason(env: EnvStatus, ws: Workspace, st: BuildState): String? {
        if (st.isRunning) return "Build already running"
        env.blockers.firstOrNull()?.let { return it }
        if (ws.baseZip == null) return "Select STOMO Base ZIP"
        if (ws.devicesZip == null) return "Select STOMO Devices ZIP"
        if (!ws.hasFirmware) return "Select Stock Firmware files or folder"
        if (!bundledScript && ws.scriptPath == null) return "Select build_stomo.sh"
        return null
    }

    fun startBuild() {
        val reason = buildBlockerReason(_env.value, _workspace.value, buildState.value)
        if (reason != null) {
            viewModelScope.launch { _toast.emit(reason) }
            return
        }
        store.save(_options.value)
        BuildService.start(getApplication())
    }

    fun startUtility(mode: UtilityMode, dir: String) {
        if (buildState.value.isRunning) return
        store.save(_options.value)
        BuildService.startUtility(getApplication(), mode, dir)
    }

    fun cancelBuild() = BuildService.cancel(getApplication())

    fun dismissResult() {
        BuildController.reset()
        scanWorkspace()
    }

    fun sendTerminalCommand(cmd: String) {
        BuildController.termux.runCommand(cmd, _options.value.workDir)
    }

    fun restartTerminal() {
        BuildController.termux.restart(_options.value.workDir)
    }

    fun clearTerminal() {
        BuildController.log.clear()
    }

    fun clearSelection(slot: AttachmentManager.Slot) {
        update {
            when (slot) {
                AttachmentManager.Slot.BASE -> it.copy(selectedBaseZip = "")
                AttachmentManager.Slot.DEVICES -> it.copy(selectedDevicesZip = "")
                AttachmentManager.Slot.PTOOLS -> it.copy(selectedPtoolsZip = "")
                AttachmentManager.Slot.FIRMWARE -> it.copy(selectedFirmwarePath = "")
                AttachmentManager.Slot.SCRIPT -> it.copy(selectedScriptPath = "", useBundledScript = true)
            }
        }
        scanWorkspace()
    }

    fun importAttachment(slot: AttachmentManager.Slot, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = slot.display
            val o = _options.value
            val result = if (slot == AttachmentManager.Slot.FIRMWARE) {
                AttachmentManager.selectFirmwareFiles(getApplication(), uris, o.workDir, o.deviceCodename) {
                    _importing.value = it
                }
            } else {
                AttachmentManager.selectSingleFile(getApplication(), slot, uris.first(), o.workDir) {
                    _importing.value = it
                }
            }
            _importing.value = null
            result.fold(
                { path ->
                    update {
                        when (slot) {
                            AttachmentManager.Slot.BASE -> it.copy(selectedBaseZip = path)
                            AttachmentManager.Slot.DEVICES -> it.copy(selectedDevicesZip = path)
                            AttachmentManager.Slot.PTOOLS -> it.copy(selectedPtoolsZip = path)
                            AttachmentManager.Slot.FIRMWARE -> it.copy(selectedFirmwarePath = path)
                            AttachmentManager.Slot.SCRIPT -> it.copy(selectedScriptPath = path, useBundledScript = false)
                        }
                    }
                    _toast.emit("Selected: ${File(path).name}")
                },
                { _toast.emit("Selection failed: ${it.message}") }
            )
            scanWorkspace()
        }
    }

    fun importFirmwareFolder(treeUri: Uri) {
        viewModelScope.launch {
            _importing.value = "Firmware folder"
            val o = _options.value
            val result = AttachmentManager.selectFirmwareFolder(
                getApplication(), treeUri, o.workDir, o.deviceCodename
            ) { _importing.value = it }
            _importing.value = null
            result.fold(
                { path ->
                    val folderName = File(path).name
                    update {
                        it.copy(
                            selectedFirmwarePath = path,
                            deviceCodename = if (it.deviceCodename.isBlank() && folderName != "stock") folderName else it.deviceCodename
                        )
                    }
                    _toast.emit("Firmware folder: $folderName/")
                },
                { _toast.emit("Folder failed: ${it.message}") }
            )
            scanWorkspace()
        }
    }

    fun setWorkspaceFromTree(treeUri: Uri) {
        val path = AttachmentManager.resolveTreePath(treeUri)
        if (path != null) {
            setWorkDir(path)
            viewModelScope.launch { _toast.emit("Output folder: $path") }
        } else {
            viewModelScope.launch { _toast.emit("Could not resolve folder path; enter path manually.") }
        }
    }

    fun shareZip(path: String) {
        OutputManager.share(getApplication(), path).onFailure { err ->
            viewModelScope.launch { _toast.emit("Share failed: ${err.message}") }
        }
    }

    fun shareLog() {
        val path = buildState.value.logFilePath
        val res = if (path != null && File(path).isFile) OutputManager.share(getApplication(), path, "text/plain")
        else OutputManager.shareText(getApplication(), BuildController.log.snapshotText(), "STOMO build log")
        res.onFailure { err ->
            viewModelScope.launch { _toast.emit("Share failed: ${err.message}") }
        }
    }

    fun copyToDownloads(path: String) {
        viewModelScope.launch {
            _busy.value = true
            val r = OutputManager.copyToDownloads(path, probeShell)
            _busy.value = false
            _toast.emit(r.fold({ "Copied to $it" }, { "Copy failed: ${it.message}" }))
        }
    }

    fun deleteOutput(dir: String) {
        viewModelScope.launch {
            _busy.value = true
            val ok = OutputManager.deleteOutput(dir, probeShell)
            _busy.value = false
            _toast.emit(if (ok) "Deleted $dir" else "Could not delete $dir")
            scanWorkspace()
        }
    }

    fun cleanWorkTree() {
        viewModelScope.launch {
            _busy.value = true
            val status = OutputManager.cleanWorkTree(probeShell)
            _busy.value = false
            _toast.emit("Cleaned /data/DNA & temp trees ($status)")
            refreshEnvironment()
        }
    }
}
