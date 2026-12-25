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
                val packagePicker = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) viewModel.onPackageFilePicked(uri)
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
                    onPickPackage = { packagePicker.launch(arrayOf("*/*")) },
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
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
        if (uri != null) {
            viewModel.onPackageFilePicked(uri)
            openInstallTrigger.value += 1
            // Clear action so configuration changes don't re-import the same intent
            intent.action = Intent.ACTION_MAIN
        }
    }
}
