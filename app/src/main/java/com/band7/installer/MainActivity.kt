package com.band7.installer

import android.app.Activity
import android.content.Intent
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

class MainActivity : ComponentActivity() {
    private val viewModel by viewModels<InstallerViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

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
}
