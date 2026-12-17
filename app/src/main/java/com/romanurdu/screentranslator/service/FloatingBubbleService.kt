package com.romanurdu.screentranslator.service

import android.animation.ValueAnimator
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.romanurdu.screentranslator.MainActivity
import com.romanurdu.screentranslator.R
import com.romanurdu.screentranslator.RomanUrduApp
import com.romanurdu.screentranslator.capture.CaptureOutcome
import com.romanurdu.screentranslator.capture.ScreenCaptureConsentActivity
import com.romanurdu.screentranslator.capture.ScreenCaptureManager
import com.romanurdu.screentranslator.data.AppPreferences
import com.romanurdu.screentranslator.ocr.OcrHelper
import com.romanurdu.screentranslator.translation.GeminiTranslator
import com.romanurdu.screentranslator.translation.TranslatedBlock
import com.romanurdu.screentranslator.translation.TranslationOutcome
import com.romanurdu.screentranslator.ui.overlay.BoundingBoxTranslationOverlay
import com.romanurdu.screentranslator.ui.overlay.FloatingBubbleOverlay
import com.romanurdu.screentranslator.ui.overlay.OverlayUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var preferences: AppPreferences
    private lateinit var screenCaptureManager: ScreenCaptureManager
    private lateinit var ocrHelper: OcrHelper
    private lateinit var geminiTranslator: GeminiTranslator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeTranslationJob: Job? = null
    private var pendingCaptureAfterConsent = false

    private var bubbleView: ComposeView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleLifecycleOwner: OverlayLifecycleOwner? = null

    private var translationOverlayView: ComposeView? = null
    private var translationOverlayParams: WindowManager.LayoutParams? = null
    private var translationLifecycleOwner: OverlayLifecycleOwner? = null

    private var edgeSnapAnimator: ValueAnimator? = null
    private var uiState by mutableStateOf(OverlayUiState())

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        preferences = AppPreferences(this)
        screenCaptureManager = ScreenCaptureManager(this)
        ocrHelper = OcrHelper()
        geminiTranslator = GeminiTranslator(this, preferences)
        _isRunning.value = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()

        when (intent?.action) {
            ACTION_STOP_BUBBLE -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_MEDIA_PROJECTION_RESULT -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, android.app.Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }

                if (resultData != null && screenCaptureManager.setMediaProjectionResult(resultCode, resultData)) {
                    if (pendingCaptureAfterConsent) {
                        pendingCaptureAfterConsent = false
                        executeScreenCaptureAndTranslate()
                    }
                } else {
                    pendingCaptureAfterConsent = false
                    uiState = uiState.copy(
                        isTranslating = false,
                        statusMessage = "Screen capture permission is needed to translate the screen."
                    )
                }
            }

            else -> {
                if (Settings.canDrawOverlays(this)) {
                    ensureBubbleAttached()
                } else {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                RomanUrduApp.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(RomanUrduApp.NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingBubbleService::class.java).apply {
            action = ACTION_STOP_BUBBLE
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, RomanUrduApp.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_running_text))
            .setOngoing(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, getString(R.string.stop_bubble), stopPendingIntent)
            .build()
    }

    private fun ensureBubbleAttached() {
        if (bubbleView != null) return
        val (screenW, screenH) = getScreenSizePx()
        val bubbleMargin = dpToPx(8)
        val bubbleSizePx = dpToPx(64)

        val savedSnapRight = preferences.bubbleSnapRight
        val defaultX = if (savedSnapRight) screenW - bubbleSizePx - bubbleMargin else bubbleMargin
        val initialX = preferences.bubbleX.takeIf { it != AppPreferences.DEFAULT_UNSET }
            ?.coerceIn(bubbleMargin, (screenW - bubbleSizePx - bubbleMargin).coerceAtLeast(bubbleMargin))
            ?: defaultX
        val initialY = preferences.bubbleY.takeIf { it != AppPreferences.DEFAULT_UNSET }
            ?.coerceIn(dpToPx(48), (screenH - bubbleSizePx - dpToPx(48)).coerceAtLeast(dpToPx(48)))
            ?: (screenH / 3)

        uiState = uiState.copy(
            bubbleOnRightEdge = savedSnapRight,
            screenWidthPx = screenW,
            screenHeightPx = screenH
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX
            y = initialY
        }

        val lifecycleOwner = OverlayLifecycleOwner()
        val composeView = ComposeView(this).apply {
            setContent {
                FloatingBubbleOverlay(
                    state = uiState,
                    onTapBubble = { handleBubbleTap() },
                    onLongPressBubble = { handleBubbleLongPress() },
                    onDragDelta = { dx, dy -> handleBubbleDrag(dx, dy) },
                    onDragEnd = { snapBubbleToNearestEdge() },
                    onMenuTranslateClick = {
                        uiState = uiState.copy(showQuickMenu = false)
                        triggerTranslateFlow()
                    },
                    onMenuClearClick = { clearOverlay() },
                    onDismissStatus = { uiState = uiState.copy(statusMessage = null) }
                )
            }
        }

        try {
            lifecycleOwner.attachToView(composeView)
            windowManager.addView(composeView, params)
            bubbleView = composeView
            bubbleParams = params
            bubbleLifecycleOwner = lifecycleOwner
        } catch (_: Exception) {
            lifecycleOwner.detach()
        }
    }

    private fun handleBubbleTap() {
        if (uiState.showQuickMenu) {
            uiState = uiState.copy(showQuickMenu = false)
            return
        }
        if (uiState.isTranslating) {
            return
        }
        if (uiState.translatedBlocks.isNotEmpty() || uiState.statusMessage != null) {
            clearOverlay()
            return
        }
        triggerTranslateFlow()
    }

    private fun handleBubbleLongPress() {
        if (uiState.isTranslating) return
        uiState = uiState.copy(
            showQuickMenu = !uiState.showQuickMenu,
            statusMessage = null
        )
    }

    private fun handleBubbleDrag(dx: Float, dy: Float) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        edgeSnapAnimator?.cancel()

        val (screenW, screenH) = getScreenSizePx()
        val viewWidth = view.width.takeIf { it > 0 } ?: dpToPx(64)
        val viewHeight = view.height.takeIf { it > 0 } ?: dpToPx(64)

        params.x = (params.x + dx.roundToInt()).coerceIn(0, (screenW - viewWidth).coerceAtLeast(0))
        params.y = (params.y + dy.roundToInt()).coerceIn(dpToPx(24), (screenH - viewHeight - dpToPx(24)).coerceAtLeast(dpToPx(24)))

        val centerOnRight = params.x + (viewWidth / 2) >= screenW / 2
        if (uiState.bubbleOnRightEdge != centerOnRight) {
            uiState = uiState.copy(bubbleOnRightEdge = centerOnRight)
        }

        safeUpdateViewLayout(view, params)
    }

    private fun snapBubbleToNearestEdge() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val (screenW, _) = getScreenSizePx()
        val viewWidth = view.width.takeIf { it > 0 } ?: dpToPx(64)
        val margin = dpToPx(8)

        val snapRight = (params.x + viewWidth / 2) >= screenW / 2
        val targetX = if (snapRight) {
            (screenW - viewWidth - margin).coerceAtLeast(margin)
        } else {
            margin
        }

        uiState = uiState.copy(bubbleOnRightEdge = snapRight)
        preferences.saveBubblePosition(targetX, params.y, snapRight)

        edgeSnapAnimator?.cancel()
        edgeSnapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                params.x = animator.animatedValue as Int
                safeUpdateViewLayout(view, params)
            }
            start()
        }
    }

    private fun triggerTranslateFlow() {
        if (!geminiTranslator.isConfigured()) {
            uiState = uiState.copy(
                statusMessage = "Configure Firebase AI Logic or enter your Gemini API key in Settings."
            )
            return
        }

        clearOverlay(keepStatus = false)

        if (!screenCaptureManager.hasActiveConsent()) {
            pendingCaptureAfterConsent = true
            try {
                startActivity(ScreenCaptureConsentActivity.createLaunchIntent(this))
            } catch (_: Exception) {
                pendingCaptureAfterConsent = false
                uiState = uiState.copy(statusMessage = "Could not open screen capture prompt.")
            }
            return
        }

        executeScreenCaptureAndTranslate()
    }

    private fun executeScreenCaptureAndTranslate() {
        activeTranslationJob?.cancel()
        activeTranslationJob = serviceScope.launch {
            uiState = uiState.copy(isTranslating = true, showQuickMenu = false, statusMessage = null)

            // Temporarily hide bubble and any existing overlay so OCR only sees underlying screen content
            setOverlayViewsVisible(false)
            delay(140L)

            val captureOutcome = screenCaptureManager.captureCurrentScreen()

            setOverlayViewsVisible(true)

            when (captureOutcome) {
                is CaptureOutcome.NeedsConsent -> {
                    uiState = uiState.copy(isTranslating = false)
                    pendingCaptureAfterConsent = true
                    try {
                        startActivity(ScreenCaptureConsentActivity.createLaunchIntent(this@FloatingBubbleService))
                    } catch (_: Exception) {
                        pendingCaptureAfterConsent = false
                        uiState = uiState.copy(statusMessage = "Screen capture consent required.")
                    }
                }

                is CaptureOutcome.Error -> {
                    uiState = uiState.copy(
                        isTranslating = false,
                        statusMessage = captureOutcome.message
                    )
                }

                is CaptureOutcome.Success -> {
                    val bitmap = captureOutcome.bitmap
                    try {
                        val blocks = ocrHelper.detectTextBlocks(bitmap)
                        if (blocks.isEmpty()) {
                            uiState = uiState.copy(
                                isTranslating = false,
                                statusMessage = "No readable text found on screen."
                            )
                            return@launch
                        }

                        when (val translation = geminiTranslator.translateBlocks(blocks)) {
                            is TranslationOutcome.Success -> {
                                if (translation.blocks.isEmpty()) {
                                    uiState = uiState.copy(
                                        isTranslating = false,
                                        statusMessage = "Could not translate detected text."
                                    )
                                } else {
                                    showTranslationOverlay(
                                        blocks = translation.blocks,
                                        screenW = captureOutcome.screenWidth,
                                        screenH = captureOutcome.screenHeight
                                    )
                                }
                            }

                            is TranslationOutcome.MissingConfiguration -> {
                                uiState = uiState.copy(
                                    isTranslating = false,
                                    statusMessage = "Configure Firebase AI Logic or enter your Gemini API key in Settings."
                                )
                            }

                            is TranslationOutcome.Error -> {
                                uiState = uiState.copy(
                                    isTranslating = false,
                                    statusMessage = translation.message
                                )
                            }
                        }
                    } catch (e: Exception) {
                        uiState = uiState.copy(
                            isTranslating = false,
                            statusMessage = e.localizedMessage ?: "Translation error"
                        )
                    } finally {
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
            }
        }
    }

    private fun showTranslationOverlay(
        blocks: List<TranslatedBlock>,
        screenW: Int,
        screenH: Int
    ) {
        removeTranslationOverlayView()

        val canPlaceInPlace = blocks.any {
            it.boundingBox.width() > 0 && it.boundingBox.height() > 0
        }

        if (!canPlaceInPlace) {
            uiState = uiState.copy(
                isTranslating = false,
                translatedBlocks = blocks,
                useFallbackCard = true,
                screenWidthPx = screenW,
                screenHeightPx = screenH
            )
            return
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val lifecycleOwner = OverlayLifecycleOwner()
        val overlayComposeView = ComposeView(this).apply {
            setContent {
                BoundingBoxTranslationOverlay(
                    blocks = blocks,
                    screenWidthPx = screenW,
                    screenHeightPx = screenH,
                    onDismissOverlay = { clearOverlay() }
                )
            }
        }

        val added = try {
            lifecycleOwner.attachToView(overlayComposeView)
            windowManager.addView(overlayComposeView, params)
            translationOverlayView = overlayComposeView
            translationOverlayParams = params
            translationLifecycleOwner = lifecycleOwner
            true
        } catch (_: Exception) {
            lifecycleOwner.detach()
            false
        }

        // Bring floating bubble back on top of the translation overlay so user can tap bubble to clear
        rebringBubbleToFront()

        uiState = uiState.copy(
            isTranslating = false,
            translatedBlocks = blocks,
            useFallbackCard = !added,
            screenWidthPx = screenW,
            screenHeightPx = screenH
        )
    }

    private fun rebringBubbleToFront() {
        val currentBubble = bubbleView ?: return
        val currentParams = bubbleParams ?: return
        try {
            windowManager.removeView(currentBubble)
            windowManager.addView(currentBubble, currentParams)
        } catch (_: Exception) {
        }
    }

    private fun clearOverlay(keepStatus: Boolean = false) {
        removeTranslationOverlayView()
        uiState = uiState.copy(
            isTranslating = false,
            showQuickMenu = false,
            translatedBlocks = emptyList(),
            useFallbackCard = false,
            statusMessage = if (keepStatus) uiState.statusMessage else null
        )
    }

    private fun setOverlayViewsVisible(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.INVISIBLE
        bubbleView?.visibility = visibility
        translationOverlayView?.visibility = visibility
    }

    private fun removeTranslationOverlayView() {
        translationOverlayView?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        translationLifecycleOwner?.detach()
        translationOverlayView = null
        translationOverlayParams = null
        translationLifecycleOwner = null
    }

    private fun removeBubbleView() {
        edgeSnapAnimator?.cancel()
        bubbleView?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        bubbleLifecycleOwner?.detach()
        bubbleView = null
        bubbleParams = null
        bubbleLifecycleOwner = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        clearOverlay()
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val (screenW, screenH) = getScreenSizePx()
        val viewWidth = view.width.takeIf { it > 0 } ?: dpToPx(64)
        val viewHeight = view.height.takeIf { it > 0 } ?: dpToPx(64)
        val margin = dpToPx(8)

        params.x = if (preferences.bubbleSnapRight) {
            (screenW - viewWidth - margin).coerceAtLeast(margin)
        } else {
            margin
        }
        params.y = params.y.coerceIn(dpToPx(24), (screenH - viewHeight - dpToPx(24)).coerceAtLeast(dpToPx(24)))
        preferences.saveBubblePosition(params.x, params.y, preferences.bubbleSnapRight)

        uiState = uiState.copy(
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            bubbleOnRightEdge = preferences.bubbleSnapRight
        )
        safeUpdateViewLayout(view, params)
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            if (view.isAttachedToWindow) {
                windowManager.updateViewLayout(view, params)
            }
        } catch (_: Exception) {
        }
    }

    private fun getScreenSizePx(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt()
    }

    override fun onDestroy() {
        activeTranslationJob?.cancel()
        serviceScope.cancel()
        removeTranslationOverlayView()
        removeBubbleView()
        ocrHelper.close()
        screenCaptureManager.destroy()
        _isRunning.value = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_BUBBLE = "com.romanurdu.screentranslator.ACTION_START_BUBBLE"
        const val ACTION_STOP_BUBBLE = "com.romanurdu.screentranslator.ACTION_STOP_BUBBLE"
        const val ACTION_MEDIA_PROJECTION_RESULT = "com.romanurdu.screentranslator.ACTION_MEDIA_PROJECTION_RESULT"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }
}
