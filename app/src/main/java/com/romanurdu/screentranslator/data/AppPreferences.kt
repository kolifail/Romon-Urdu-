package com.romanurdu.screentranslator.data

import android.content.Context
import android.content.SharedPreferences

class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var onboardingCompleted: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, value).apply()

    var bubbleX: Int
        get() = prefs.getInt(KEY_BUBBLE_X, DEFAULT_UNSET)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_X, value).apply()

    var bubbleY: Int
        get() = prefs.getInt(KEY_BUBBLE_Y, DEFAULT_UNSET)
        set(value) = prefs.edit().putInt(KEY_BUBBLE_Y, value).apply()

    var bubbleSnapRight: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE_SNAP_RIGHT, true)
        set(value) = prefs.edit().putBoolean(KEY_BUBBLE_SNAP_RIGHT, value).apply()

    var fallbackGeminiApiKey: String
        get() = prefs.getString(KEY_GEMINI_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_GEMINI_API_KEY, value.trim()).apply()

    fun saveBubblePosition(x: Int, y: Int, snappedRight: Boolean) {
        prefs.edit()
            .putInt(KEY_BUBBLE_X, x)
            .putInt(KEY_BUBBLE_Y, y)
            .putBoolean(KEY_BUBBLE_SNAP_RIGHT, snappedRight)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "roman_urdu_translator_prefs"
        private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_BUBBLE_SNAP_RIGHT = "bubble_snap_right"
        private const val KEY_GEMINI_API_KEY = "fallback_gemini_api_key"
        const val DEFAULT_UNSET = -1
    }
}
