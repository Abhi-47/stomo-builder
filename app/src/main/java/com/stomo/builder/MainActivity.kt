package com.stomo.builder

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.stomo.builder.core.AttachmentManager
import com.stomo.builder.core.TermuxRunner
import com.stomo.builder.ui.BuildScreen
import com.stomo.builder.ui.MainViewModel
import com.stomo.builder.ui.theme.StomoTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val notificationLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshEnvironment() }

    private val termuxPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { vm.refreshEnvironment() }

    private val pickSingle =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val slot = vm.pendingSlot ?: return@registerForActivityResult
            vm.pendingSlot = null
            if (uri != null) vm.importAttachment(slot, listOf(uri))
        }

    private val pickMultiple =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val slot = vm.pendingSlot ?: return@registerForActivityResult
            vm.pendingSlot = null
            if (uris.isNotEmpty()) vm.importAttachment(slot, uris)
        }

    private val pickFirmwareTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) vm.importFirmwareFolder(uri)
        }

    private val pickWorkspaceTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) vm.setWorkspaceFromTree(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(KEY_PENDING_SLOT)?.let { name ->
            vm.pendingSlot = AttachmentManager.Slot.entries.firstOrNull { it.name == name }
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            StomoTheme {
                BuildScreen(
                    vm = vm,
                    onRequestAllFiles = ::openAllFilesSettings,
                    onRequestNotifications = ::requestNotifications,
                    onRequestBatteryExemption = ::requestBatteryExemption,
                    onRequestTermuxPermission = ::requestTermuxPermission,
                    onOpenTermux = ::openTermux,
                    onPickSingle = { slot -> vm.pendingSlot = slot; pickSingle.launch(arrayOf("*/*")) },
                    onPickMultiple = { slot -> vm.pendingSlot = slot; pickMultiple.launch(arrayOf("*/*")) },
                    onPickFirmwareFolder = { pickFirmwareTree.launch(null) },
                    onPickWorkspaceFolder = { pickWorkspaceTree.launch(null) }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        vm.pendingSlot?.let { outState.putString(KEY_PENDING_SLOT, it.name) }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshEnvironment()
        vm.scanWorkspace()
    }

    private fun openAllFilesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
            runCatching { startActivity(i) }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun requestTermuxPermission() {
        termuxPermissionLauncher.launch(TermuxRunner.PERMISSION)
    }

    private fun openTermux() {
        val i = packageManager.getLaunchIntentForPackage(TermuxRunner.PACKAGE)
        if (i != null) startActivity(i)
    }

    private fun requestBatteryExemption() {
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }
    }

    private companion object {
        const val KEY_PENDING_SLOT = "pending_slot"
    }
}
