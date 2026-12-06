package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.domino.aiassistant.DominoAssistantApplication
import com.domino.aiassistant.capture.CaptureManager
import com.domino.aiassistant.overlay.FloatingController
import com.domino.aiassistant.ui.navigation.DominoAssistantRoot
import com.domino.aiassistant.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val incomingRouteFlow = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNavigationIntent(intent)

        val appContainer = (application as DominoAssistantApplication).container

        setContent {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.provideFactory(appContainer.dominoRepository)
            )
            val lifecycleOwner = LocalLifecycleOwner.current

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {
                viewModel.refreshPermissions(this)
            }

            val mediaProjectionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK && result.data != null) {
                    viewModel.onMediaProjectionGranted(
                        context = this,
                        resultCode = result.resultCode,
                        data = result.data!!
                    )
                } else {
                    viewModel.onMediaProjectionDenied()
                }
            }

            LaunchedEffect(Unit) {
                incomingRouteFlow.collect { route ->
                    if (route != null) {
                        viewModel.requestNavigateTo(route)
                        incomingRouteFlow.value = null
                    }
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.refreshPermissions(this@MainActivity)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            DominoAssistantRoot(
                viewModel = viewModel,
                onStartAssistant = {
                    if (!Settings.canDrawOverlays(this)) {
                        viewModel.requestMissingPermissionsMessage()
                        startActivity(CaptureManager.buildOverlayPermissionIntent(this))
                    } else {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !CaptureManager.checkPermissions(this).notificationsGranted
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        mediaProjectionLauncher.launch(CaptureManager.buildScreenCaptureIntent(this))
                    }
                },
                onStopAssistant = {
                    viewModel.stopAssistant(this)
                },
                onToggleOverlayPreview = {
                    viewModel.toggleFloatingOverlayPreview(this)
                },
                onRequestOverlayPermission = {
                    startActivity(CaptureManager.buildOverlayPermissionIntent(this))
                },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        val route = intent?.getStringExtra(FloatingController.EXTRA_NAVIGATE_ROUTE)
        if (!route.isNullOrBlank()) {
            incomingRouteFlow.value = route
        }
    }
}
