package com.domino.aiassistant.overlay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.domino.aiassistant.capture.CaptureRuntimeState
import com.domino.aiassistant.capture.CaptureStateHolder
import com.domino.aiassistant.capture.CaptureStatus
import com.domino.aiassistant.capture.FrameTelemetry
import com.domino.aiassistant.capture.ScreenCaptureService
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.OverlaySize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CaptureAndOverlayTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CaptureStateHolder.reset()
        ShadowSettings.setCanDrawOverlays(false)
    }

    @After
    fun tearDown() {
        CaptureStateHolder.reset()
        ShadowSettings.setCanDrawOverlays(false)
    }

    @Test
    fun floatingController_requiresOverlayPermission_andAttachesWhenGranted() {
        var cycledSize: OverlaySize? = null
        val controller = FloatingController(context) { cycledSize = it }

        assertFalse(controller.show())
        assertFalse(controller.isAttached)

        ShadowSettings.setCanDrawOverlays(true)
        assertTrue(controller.show())
        assertTrue(controller.isAttached)
        assertTrue(CaptureStateHolder.state.value.isOverlayVisible)

        controller.update(
            captureState = CaptureRuntimeState(
                status = CaptureStatus.CAPTURING,
                isOverlayVisible = true,
                telemetry = FrameTelemetry(
                    frameCount = 5L,
                    frameWidth = 1080,
                    frameHeight = 2400,
                    lastProcessingDurationMs = 12L
                )
            ),
            size = OverlaySize.EXPANDED,
            language = AppLanguage.EN
        )

        controller.hide()
        assertFalse(controller.isAttached)
        assertFalse(CaptureStateHolder.state.value.isOverlayVisible)
        assertEquals(null, cycledSize)
    }

    @Test
    fun floatingOverlayView_rendersCaptureTelemetryAndMinimizes() {
        var minimizedClicks = 0
        val view = FloatingOverlayView(
            context = context,
            onDragDelta = { _, _ -> },
            onToggleMinimize = { minimizedClicks++ },
            onCycleSize = {},
            onOpenAnalysis = {},
            onCloseAssistant = {}
        )

        view.render(
            captureState = CaptureRuntimeState(
                status = CaptureStatus.CAPTURING,
                telemetry = FrameTelemetry(
                    frameCount = 12L,
                    frameWidth = 720,
                    frameHeight = 1600,
                    lastProcessingDurationMs = 8L
                )
            ),
            size = OverlaySize.MEDIUM,
            language = AppLanguage.AR,
            isMinimized = false
        )
        assertEquals(View.VISIBLE, view.getChildAt(1).visibility)

        view.render(
            captureState = CaptureRuntimeState(status = CaptureStatus.IDLE),
            size = OverlaySize.COMPACT,
            language = AppLanguage.AR,
            isMinimized = true
        )
        assertEquals(View.GONE, view.getChildAt(1).visibility)
        assertEquals(0, minimizedClicks)
    }

    @Test
    fun screenCaptureService_handlesMissingProjectionDataGracefully() {
        val serviceController = Robolectric.buildService(ScreenCaptureService::class.java)
        val service = serviceController.create().get()
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        }
        service.onStartCommand(intent, 0, 1)

        assertEquals(CaptureStatus.STOPPED, CaptureStateHolder.state.value.status)
        serviceController.destroy()
    }
}
