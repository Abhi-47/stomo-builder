package com.stomo.builder.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stomo.builder.core.AttachmentManager
import com.stomo.builder.core.EnvStatus
import com.stomo.builder.model.BuildOptions

enum class BuildPhase { IDLE, RUNNING, FINISHED }

@Composable
fun BuildScreen(
    vm: MainViewModel,
    onRequestAllFiles: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestTermuxPermission: () -> Unit,
    onOpenTermux: () -> Unit,
    onPickSingle: (AttachmentManager.Slot) -> Unit,
    onPickMultiple: (AttachmentManager.Slot) -> Unit
) {
    val options by vm.options.collectAsStateWithLifecycle()
    val env by vm.env.collectAsStateWithLifecycle()
    val workspace by vm.workspace.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val buildState by vm.buildState.collectAsStateWithLifecycle()
    val phase = if (buildState.isRunning) BuildPhase.RUNNING else BuildPhase.IDLE

    Column {
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Setup") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Attach") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Checklist") })
            Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Features") })
            Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Build") })
            Tab(selected = tab == 5, onClick = { tab = 5 }, text = { Text("Output") })
        }
        when (tab) {
            0 -> SetupTab(vm, options, env, workspace, onRequestAllFiles, onRequestNotifications,
                          onRequestBatteryExemption, onRequestTermuxPermission, onOpenTermux)
            1 -> AttachTab(vm, onPickSingle, onPickMultiple)
            2 -> ChecklistTab(vm)
            3 -> FeaturesTab(vm, options)
            4 -> BuildTab(vm)
            5 -> OutputTab(vm, options)
        }
    }
}

@Composable
fun SetupTab(
    vm: MainViewModel, options: BuildOptions, env: EnvStatus, workspace: com.stomo.builder.model.Workspace,
    onRequestAllFiles: () -> Unit, onRequestNotifications: () -> Unit,
    onRequestBatteryExemption: () -> Unit, onRequestTermuxPermission: () -> Unit, onOpenTermux: () -> Unit
) {
    Column {
        SectionCard("Permissions & environment") {
            CheckRow("All files access", if (env.allFilesAccess) CheckLevel.OK else CheckLevel.FAIL, null)
            CheckRow("Termux installed", if (env.termuxInstalled) CheckLevel.OK else CheckLevel.FAIL,
                if (env.termuxInstalled) "com.termux (F-Droid or GitHub build)" else "Install Termux from F-Droid")
            CheckRow("Termux RUN_COMMAND permission", if (env.termuxRunPermission) CheckLevel.OK else CheckLevel.FAIL,
                if (env.termuxRunPermission) null else "Lets this app launch build_stomo.sh inside Termux")
            if (env.termuxInstalled && !env.termuxRunPermission) {
                androidx.compose.material3.OutlinedButton(onClick = onRequestTermuxPermission) { Text("Grant Termux permission") }
            }
            CheckRow("Root (su)", if (env.rooted) CheckLevel.OK else CheckLevel.FAIL, env.suImpl)
        }
        SectionCard("Run mode") {
            ToggleRow("Show build inside Termux terminal",
                "ON = opens a Termux session so you see the colour UI. OFF = headless background run.",
                !options.termuxBackground) { v -> vm.update { it.copy(termuxBackground = !v) } }
        }
        SectionCard("Target") {
            Text("Android ${options.androidVersion}")
            Text("Device: ${options.deviceCodename.ifBlank { "auto" }}")
        }
    }
}

@Composable
fun FeaturesTab(vm: MainViewModel, options: BuildOptions) {
    Column {
        com.stomo.builder.model.Feature.entries.forEach { f ->
            ToggleRow(f.label, f.description, options.isEnabled(f)) { v -> vm.toggleFeature(f, v) }
        }
    }
}

@Composable
fun BuildTab(vm: MainViewModel) {
    Column {
        androidx.compose.material3.Button(onClick = { vm.startBuild() }) { Text("Build STOMO OS ZIP") }
    }
}

@Composable
fun OutputTab(vm: MainViewModel, options: BuildOptions) {
    Column { Text("Output: ${options.workDir}") }
}
