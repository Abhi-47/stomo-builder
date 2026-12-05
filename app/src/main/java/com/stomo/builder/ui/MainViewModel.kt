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
import com.stomo.builder.core.ScriptInstaller
import com.stomo.builder.core.WorkspaceScanner
import com.stomo.builder.data.SettingsStore
import com.stomo.builder.model.BuildOptions
import com.stomo.builder.model.Feature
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

    private val _options = MutableStateFlow(store.load())
    val options: StateFlow<BuildOptions> = _options.asStateFlow()

    private val _env = MutableStateFlow(EnvStatus())
    val env: StateFlow<EnvStatus> = _env.asStateFlow()

    private val _workspace = MutableStateFlow(Workspace())
    val workspace: StateFlow<Workspace> = _workspace.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _importing = MutableStateFlow<String?>(null)
    val importing: StateFlow<String?> = _importing.asStateFlow()

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    val buildState: StateFlow<BuildState> = BuildController.state
    val logLines: StateFlow<List<LogLine>> = BuildController.log.lines

    val bundledScript: Boolean = ScriptInstaller.bundledAvailable(app)
    val bundledScriptHash: String = ScriptInstaller.bundledSha256(app)

    init { scanWorkspace() }

    val commandPreview: String
        get() = ArgBuilder.previewCommand("${_options.value.workDir}/build_stomo.sh", _options.value)

    fun update(transform: (BuildOptions) -> BuildOptions) {
        _options.update(transform); store.save(_options.value)
    }

    fun setWorkDir(dir: String) {
        update { it.copy(workDir = dir.trim().trimEnd('/').ifBlank { BuildOptions.DEFAULT_WORK_DIR }) }
        scanWorkspace(); refreshEnvironment()
    }

    fun toggleFeature(f: Feature, enabled: Boolean) = update { it.toggle(f, enabled) }

    fun scanWorkspace() {
        viewModelScope.launch {
            _workspace.value = WorkspaceScanner.scan(_options.value.workDir)
            val buildable = _workspace.value.deviceFolders.filter { it.isBuildable }
            if (_options.value.deviceCodename.isBlank() && buildable.size == 1 && buildable[0].name != "stock") {
                update { it.copy(deviceCodename = buildable[0].name) }
            }
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            _busy.value = true
            _env.value = EnvironmentProbe.probe(getApplication(), _options.value.workDir, probeShell)
            _busy.value = false
        }
    }

    val canBuild: Boolean
        get() = _env.value.ready && _workspace.value.isReady && !buildState.value.isRunning &&
            (bundledScript || _workspace.value.scriptInFolder)

    fun startBuild() {
        if (!canBuild) { viewModelScope.launch { _toast.emit("Fix the blocking issues first.") }; return }
        store.save(_options.value)
        BuildService.start(getApplication())
    }

    fun startUtility(mode: UtilityMode, dir: String) {
        if (buildState.value.isRunning) return
        store.save(_options.value)
        BuildService.startUtility(getApplication(), mode, dir)
    }

    fun cancelBuild() = BuildService.cancel(getApplication())

    fun dismissResult() { BuildController.reset(); scanWorkspace() }

    /** Called by MainActivity after the file picker returns. */
    fun importAttachment(slot: AttachmentManager.Slot, uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _importing.value = slot.display
            val o = _options.value
            val result = if (slot == AttachmentManager.Slot.FIRMWARE)
                AttachmentManager.importFirmware(getApplication(), uris, o.workDir, o.deviceCodename)
            else
                AttachmentManager.importToWorkDir(getApplication(), slot, uris, o.workDir)
            _importing.value = null
            _toast.emit(result.fold(
                { "Imported ${it.size} file(s) to ${File(it.first()).parent}" },
                { "Import failed: ${it.message}" }
            ))
            if (slot == AttachmentManager.Slot.SCRIPT) update { it.copy(useBundledScript = false) }
            scanWorkspace()
        }
    }

    fun shareZip(path: String) = OutputManager.share(getApplication(), path)

    fun shareLog() {
        val path = buildState.value.logFilePath
        if (path != null && File(path).isFile) OutputManager.share(getApplication(), path, "text/plain")
        else OutputManager.shareText(getApplication(), BuildController.log.snapshotText(), "STOMO build log")
    }

    fun openFolder(dir: String) {
        if (!OutputManager.openFolder(getApplication(), dir))
            viewModelScope.launch { _toast.emit("No file manager can open folders. Path: $dir") }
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
            val freed = OutputManager.cleanWorkTree(probeShell)
            _busy.value = false
            _toast.emit("Removed /data/DNA ($freed)")
            refreshEnvironment()
        }
    }
}
