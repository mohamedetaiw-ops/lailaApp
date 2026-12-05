package com.pathpulse.app

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {

    private val vm: AssistantViewModel by viewModels()
    private var permissionCallback: ((Boolean) -> Unit)? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val callback = permissionCallback
            permissionCallback = null
            callback?.invoke(result.values.all { it })
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        vm.permissionRequester = { permissions, callback ->
            permissionCallback = callback
            permissionLauncher.launch(permissions)
        }
        vm.systemSettingsOpener = { action ->
            try {
                val intent = Intent(action)
                if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
                    intent.data = Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
        setContent { PathPulseApp(vm) }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshConnectivity()
    }

    override fun onDestroy() {
        vm.permissionRequester = null
        vm.systemSettingsOpener = null
        super.onDestroy()
    }
}
