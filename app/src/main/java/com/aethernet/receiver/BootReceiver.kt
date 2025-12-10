package com.aethernet.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aethernet.service.MeshNetworkForegroundService
import timber.log.Timber

/**
 * BootReceiver - Starts mesh service on device boot
 *
 * Restarts the mesh network service after device reboot
 * if the user has enabled auto-start in settings.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == "android.intent.action.QUICKBOOT_POWERON") {

            Timber.d("Boot completed, checking if mesh service should start")

            // Check if auto-start is enabled (you can check SharedPreferences here)
            if (shouldAutoStartMeshService(context)) {
                Timber.i("Starting mesh service after boot")
                MeshNetworkForegroundService.start(java.lang.ref.WeakReference(context))
            }
        }
    }

    private fun shouldAutoStartMeshService(context: Context): Boolean {
        // Check user preferences for auto-start setting
        // Default to FALSE to avoid ForegroundServiceStartNotAllowedException on Android 12+
        // Users can enable this in settings after granting necessary permissions
        val prefs = context.getSharedPreferences("aethernet_prefs", Context.MODE_PRIVATE)
        return prefs.getBoolean("auto_start_mesh_service", false)
    }
}