package com.fishintuition.app.ui.components

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState

/**
 * Returns an action that asks for location (precise or approximate, the
 * angler chooses) if needed, then runs [onReady] either way. [onReady] is
 * expected to report a plain message if permission was refused.
 */
@Composable
fun rememberLocationAction(hasPermission: () -> Boolean, onReady: () -> Unit): () -> Unit {
    val ready = rememberUpdatedState(onReady)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ready.value()
    }
    return {
        if (hasPermission()) ready.value()
        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
}
