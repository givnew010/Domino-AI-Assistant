package com.domino.aiassistant.capture

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.domino.aiassistant.engine.PermissionStatus
import com.domino.aiassistant.overlay.FloatingService

object CaptureManager {

    fun checkPermissions(context: Context): PermissionStatus {
        val overlayGranted = Settings.canDrawOverlays(context)
        val notificationsRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notificationsGranted = if (notificationsRequired) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val isCapturing = CaptureStateHolder.state.value.status == CaptureStatus.CAPTURING
        return PermissionStatus(
            canDrawOverlays = overlayGranted,
            notificationsGranted = notificationsGranted,
            notificationsRequired = notificationsRequired,
            mediaProjectionReady = isCapturing
        )
    }

    fun buildOverlayPermissionIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun buildScreenCaptureIntent(context: Context): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return manager.createScreenCaptureIntent()
    }

    fun startCaptureService(context: Context, resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_DATA, data)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopAllServices(context: Context) {
        val stopCaptureIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        context.startService(stopCaptureIntent)
        context.stopService(Intent(context, FloatingService::class.java))
    }

    fun startFloatingOverlayOnly(context: Context) {
        if (!Settings.canDrawOverlays(context)) return
        val intent = Intent(context, FloatingService::class.java).apply {
            action = FloatingService.ACTION_SHOW
        }
        context.startService(intent)
    }

    fun stopFloatingOverlay(context: Context) {
        context.stopService(Intent(context, FloatingService::class.java))
    }
}
