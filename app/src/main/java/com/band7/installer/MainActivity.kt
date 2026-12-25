package com.band7.installer

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.band7.installer.ble.BlePermissions
import com.band7.installer.ui.InstallerApp
import com.band7.installer.ui.InstallerViewModel
import com.band7.installer.ui.theme.Band7InstallerTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<InstallerViewModel>()
    private val openInstallTrigger = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingFileIntent(intent)

        setContent {
            Band7InstallerTheme {
                var appendPickedPackages by remember { mutableStateOf(false) }

                val packagePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    if (uris.isNotEmpty()) {
                        viewModel.onPackageFilesPicked(uris, append = appendPickedPackages)
                    }
                    appendPickedPackages = false
                }

                val logPicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) viewModel.onLogFilePicked(uri)
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.onPermissionsUpdated()
                }

                val xiaomiLoginLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        val code = result.data?.getStringExtra(XiaomiLoginActivity.EXTRA_OAUTH_CODE)
                        if (!code.isNullOrBlank()) {
                            viewModel.handleXiaomiOAuthCode(code)
                        }
                    }
                }

                InstallerApp(
                    viewModel = viewModel,
                    openInstallTrigger = openInstallTrigger,
                    onPickPackage = {
                        appendPickedPackages = false
                        packagePicker.launch(arrayOf("*/*"))
                    },
                    onAddPackages = {
                        appendPickedPackages = true
                        packagePicker.launch(arrayOf("*/*"))
                    },
                    onPickLogFile = { logPicker.launch(arrayOf("*/*")) },
                    onRequestPermissions = {
                        permissionLauncher.launch(BlePermissions.requiredPermissions())
                    },
                    onOpenXiaomiLogin = {
                        xiaomiLoginLauncher.launch(Intent(this, XiaomiLoginActivity::class.java))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingFileIntent(intent)
    }

    private fun handleIncomingFileIntent(intent: Intent?) {
        if (intent == null) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> {
                val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(single)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                list.orEmpty()
            }
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            viewModel.onPackageFilesPicked(uris, append = false)
            openInstallTrigger.value += 1
            // Clear action so configuration changes don't re-import the same intent
            intent.action = Intent.ACTION_MAIN
        }
    }
}
