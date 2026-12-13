package com.studylock.app.data.repo

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    /** Run the AI vision check on photo/PDF proofs (only possible when an API endpoint is configured). */
    val aiCheckEnabled: Boolean = true,
    /**
     * When the AI check can't run (offline, server error): true = keep the task pending,
     * false = accept on the strength of the on-device checks alone.
     */
    val requireAiWhenUnavailable: Boolean = false,
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putBoolean(KEY_AI, next.aiCheckEnabled)
            .putBoolean(KEY_STRICT, next.requireAiWhenUnavailable)
            .apply()
        _settings.value = next
    }

    private fun read() = Settings(
        aiCheckEnabled = prefs.getBoolean(KEY_AI, true),
        requireAiWhenUnavailable = prefs.getBoolean(KEY_STRICT, false),
    )

    private companion object {
        const val KEY_AI = "ai_check_enabled"
        const val KEY_STRICT = "require_ai"
    }
}
