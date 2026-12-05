package com.stomo.builder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stomo.builder.core.AttachmentManager
import com.stomo.builder.core.EnvStatus
import java.io.File

/**
 * Attach source files with the system file picker. Each slot copies the chosen
 * file(s) into the workspace (or the <codename>/ firmware folder) so the script
 * finds them with its own auto-detection.
 */
@Composable
fun AttachTab(
    vm: MainViewModel,
    onPickSingle: (AttachmentManager.Slot) -> Unit,
    onPickMultiple: (AttachmentManager.Slot) -> Unit
) {
    val options by vm.options.collectAsStateWithLifecycle()
    val workspace by vm.workspace.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard("Destination") {
                Text("Files are copied into ${options.workDir}", style = MaterialTheme.typography.bodySmall)
                Text("Firmware goes into ${options.workDir}/${options.deviceCodename.ifBlank { "stock" }}/",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (importing != null) {
                    Text("Importing: $importing", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item {
            SectionCard("Stomo packages") {
                AttachRow(
                    label = AttachmentManager.Slot.BASE.display,
                    current = workspace.baseZip?.let { File(it).name },
                    hint = "Any name containing STOMO and BASE, e.g. #STOMO_BASE_v3.zip",
                    enabled = importing == null
                ) { onPickSingle(AttachmentManager.Slot.BASE) }
                AttachRow(
                    label = AttachmentManager.Slot.DEVICES.display,
                    current = workspace.devicesZip?.let { File(it).name },
                    hint = "Any name containing STOMO and DEVICE",
                    enabled = importing == null
                ) { onPickSingle(AttachmentManager.Slot.DEVICES) }
                AttachRow(
                    label = AttachmentManager.Slot.PTOOLS.display,
                    current = workspace.platformToolsZip?.let { File(it).name },
                    hint = "Optional: platform-tools-latest-windows.zip",
                    enabled = importing == null
                ) { onPickSingle(AttachmentManager.Slot.PTOOLS) }
            }
        }
        item {
            SectionCard("Device firmware (multi-select)") {
                OutlinedTextField(
                    value = options.deviceCodename,
                    onValueChange = { v ->
                        vm.update { it.copy(deviceCodename = v.lowercase().filter { c -> c.isLetterOrDigit() || c in "._-" }) }
                    },
                    label = { Text("Codename folder (eqe, ctwo, fogos…) blank = stock/") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Select vbmeta.img, vbmeta_system.img, super.img_sparsechunk.*, boot.img, init_boot.img, " +
                        "vendor_boot.img, dtbo.img, flashfile.xml (or one stock firmware .zip).",
                    style = MaterialTheme.typography.bodySmall
                )
                val folder = workspace.deviceFolders.firstOrNull {
                    it.name.equals(options.deviceCodename.ifBlank { "stock" }, true)
                }
                if (folder != null) {
                    Text("Current: ${folder.summary} · ${EnvStatus.human(folder.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { onPickMultiple(AttachmentManager.Slot.FIRMWARE) }, enabled = importing == null) {
                    Icon(Icons.Default.AttachFile, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Attach firmware files")
                }
            }
        }
        item {
            SectionCard("Script") {
                Text(
                    if (vm.bundledScript) "build_stomo.sh is bundled in the app (sha256 ${vm.bundledScriptHash})."
                    else "No bundled script. Attach build_stomo.sh to use it from the workspace.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(onClick = { onPickSingle(AttachmentManager.Slot.SCRIPT) }, enabled = importing == null) {
                    Text("Attach build_stomo.sh")
                }
            }
        }
    }
}

@Composable
private fun AttachRow(label: String, current: String?, hint: String, enabled: Boolean, onPick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                Text(current ?: "not found", style = MaterialTheme.typography.bodySmall,
                    color = if (current != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                Text(hint, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onPick, enabled = enabled) {
                Icon(Icons.Default.AttachFile, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Attach")
            }
        }
    }
}
