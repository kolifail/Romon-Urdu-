package com.romanurdu.screentranslator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.romanurdu.screentranslator.data.AppPreferences
import com.romanurdu.screentranslator.service.FloatingBubbleService
import com.romanurdu.screentranslator.translation.GeminiTranslator
import com.romanurdu.screentranslator.ui.screens.MainScreen
import com.romanurdu.screentranslator.ui.screens.OnboardingScreen
import com.romanurdu.screentranslator.ui.screens.SettingsScreen
import com.romanurdu.screentranslator.ui.theme.RomanUrduTranslatorTheme

private enum class AppRoute {
    ONBOARDING,
    MAIN,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private lateinit var preferences: AppPreferences
    private lateinit var translator: GeminiTranslator

    private var notificationPermissionState by mutableStateOf(true)
    private var overlayPermissionState by mutableStateOf(false)

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationPermissionState = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        overlayPermissionState = Settings.canDrawOverlays(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        preferences = AppPreferences(this)
        translator = GeminiTranslator(this, preferences)
        refreshPermissions()

        setContent {
            RomanUrduTranslatorTheme {
                val lifecycleOwner = LocalLifecycleOwner.current
                val isBubbleRunning by FloatingBubbleService.isRunning.collectAsState()

                var currentRoute by remember {
                    mutableStateOf(
                        if (preferences.onboardingCompleted) AppRoute.MAIN else AppRoute.ONBOARDING
                    )
                }
                var fallbackKey by remember { mutableStateOf(preferences.fallbackGeminiApiKey) }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            refreshPermissions()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                when (currentRoute) {
                    AppRoute.ONBOARDING -> {
                        OnboardingScreen(
                            onStartClick = {
                                preferences.onboardingCompleted = true
                                currentRoute = AppRoute.MAIN
                            }
                        )
                    }

                    AppRoute.MAIN -> {
                        MainScreen(
                            hasOverlayPermission = overlayPermissionState,
                            hasNotificationPermission = notificationPermissionState,
                            isFirebaseConfigured = translator.isFirebaseConfigured(),
                            hasFallbackApiKey = fallbackKey.isNotBlank(),
                            isBubbleRunning = isBubbleRunning,
                            onRequestOverlayPermission = { openOverlayPermissionSettings() },
                            onRequestNotificationPermission = { requestNotificationPermission() },
                            onStartBubble = { startFloatingBubbleService() },
                            onStopBubble = { stopFloatingBubbleService() },
                            onOpenSettings = { currentRoute = AppRoute.SETTINGS }
                        )
                    }

                    AppRoute.SETTINGS -> {
                        SettingsScreen(
                            isFirebaseConfigured = translator.isFirebaseConfigured(),
                            initialApiKey = fallbackKey,
                            onSaveApiKey = { key ->
                                preferences.fallbackGeminiApiKey = key
                                fallbackKey = key
                            },
                            onClearApiKey = {
                                preferences.fallbackGeminiApiKey = ""
                                fallbackKey = ""
                            },
                            onBack = { currentRoute = AppRoute.MAIN }
                        )
                    }
                }
            }
        }
    }

    private fun refreshPermissions() {
        overlayPermissionState = Settings.canDrawOverlays(this)
        notificationPermissionState = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlaySettingsLauncher.launch(intent)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun startFloatingBubbleService() {
        if (!Settings.canDrawOverlays(this)) {
            openOverlayPermissionSettings()
            return
        }
        val intent = Intent(this, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_START_BUBBLE
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopFloatingBubbleService() {
        val intent = Intent(this, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_STOP_BUBBLE
        }
        startService(intent)
    }
}
