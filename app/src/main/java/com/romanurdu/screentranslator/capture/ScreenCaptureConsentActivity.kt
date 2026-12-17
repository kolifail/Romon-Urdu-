package com.romanurdu.screentranslator.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.romanurdu.screentranslator.service.FloatingBubbleService

class ScreenCaptureConsentActivity : ComponentActivity() {

    private val consentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val serviceIntent = Intent(this, FloatingBubbleService::class.java).apply {
            action = FloatingBubbleService.ACTION_MEDIA_PROJECTION_RESULT
            putExtra(FloatingBubbleService.EXTRA_RESULT_CODE, result.resultCode)
            if (result.data != null) {
                putExtra(FloatingBubbleService.EXTRA_RESULT_DATA, result.data)
            }
        }
        startService(serviceIntent)
        finishWithoutAnimation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val projectionManager =
            getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        try {
            consentLauncher.launch(projectionManager.createScreenCaptureIntent())
        } catch (_: Exception) {
            val serviceIntent = Intent(this, FloatingBubbleService::class.java).apply {
                action = FloatingBubbleService.ACTION_MEDIA_PROJECTION_RESULT
                putExtra(FloatingBubbleService.EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            }
            startService(serviceIntent)
            finishWithoutAnimation()
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        fun createLaunchIntent(context: Context): Intent {
            return Intent(context, ScreenCaptureConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        }
    }
}
