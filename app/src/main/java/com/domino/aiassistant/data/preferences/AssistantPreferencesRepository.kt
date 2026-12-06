package com.domino.aiassistant.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.AssistantSettings
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.engine.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

val Context.assistantDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "domino_assistant_settings"
)

class AssistantPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val PLAYER_COUNT = intPreferencesKey("player_count")
        val INITIAL_TILES = intPreferencesKey("initial_tiles_per_player")
        val DRAW_RULE = stringPreferencesKey("draw_rule")
        val SIMULATION_COUNT = intPreferencesKey("simulation_count")
        val FRAME_INTERVAL_MS = longPreferencesKey("frame_refresh_interval_ms")
        val RECOGNITION_THRESHOLD = floatPreferencesKey("recognition_confidence_threshold")
        val OVERLAY_SIZE = stringPreferencesKey("overlay_size")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    val settingsFlow: Flow<AssistantSettings> = dataStore.data.map { prefs ->
        AssistantSettings(
            playerCount = (prefs[Keys.PLAYER_COUNT] ?: 2).coerceIn(2, 4),
            initialTilesPerPlayer = (prefs[Keys.INITIAL_TILES] ?: 7).coerceIn(5, 9),
            drawRule = prefs[Keys.DRAW_RULE]?.let { name ->
                runCatching { DrawRule.valueOf(name) }.getOrNull()
            } ?: DrawRule.DRAW_UNTIL_PLAYABLE,
            simulationCount = (prefs[Keys.SIMULATION_COUNT] ?: 500).coerceIn(100, 2000),
            frameRefreshIntervalMs = (prefs[Keys.FRAME_INTERVAL_MS] ?: 600L).coerceIn(250L, 2000L),
            recognitionConfidenceThreshold = (prefs[Keys.RECOGNITION_THRESHOLD] ?: 0.75f).coerceIn(0.5f, 0.95f),
            overlaySize = prefs[Keys.OVERLAY_SIZE]?.let { name ->
                runCatching { OverlaySize.valueOf(name) }.getOrNull()
            } ?: OverlaySize.MEDIUM,
            language = prefs[Keys.LANGUAGE]?.let { name ->
                runCatching { AppLanguage.valueOf(name) }.getOrNull()
            } ?: AppLanguage.AR,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                runCatching { ThemeMode.valueOf(name) }.getOrNull()
            } ?: ThemeMode.SYSTEM
        )
    }

    suspend fun updateSettings(transform: (AssistantSettings) -> AssistantSettings) {
        dataStore.edit { prefs ->
            val current = AssistantSettings(
                playerCount = (prefs[Keys.PLAYER_COUNT] ?: 2).coerceIn(2, 4),
                initialTilesPerPlayer = (prefs[Keys.INITIAL_TILES] ?: 7).coerceIn(5, 9),
                drawRule = prefs[Keys.DRAW_RULE]?.let { name ->
                    runCatching { DrawRule.valueOf(name) }.getOrNull()
                } ?: DrawRule.DRAW_UNTIL_PLAYABLE,
                simulationCount = (prefs[Keys.SIMULATION_COUNT] ?: 500).coerceIn(100, 2000),
                frameRefreshIntervalMs = (prefs[Keys.FRAME_INTERVAL_MS] ?: 600L).coerceIn(250L, 2000L),
                recognitionConfidenceThreshold = (prefs[Keys.RECOGNITION_THRESHOLD] ?: 0.75f).coerceIn(0.5f, 0.95f),
                overlaySize = prefs[Keys.OVERLAY_SIZE]?.let { name ->
                    runCatching { OverlaySize.valueOf(name) }.getOrNull()
                } ?: OverlaySize.MEDIUM,
                language = prefs[Keys.LANGUAGE]?.let { name ->
                    runCatching { AppLanguage.valueOf(name) }.getOrNull()
                } ?: AppLanguage.AR,
                themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                    runCatching { ThemeMode.valueOf(name) }.getOrNull()
                } ?: ThemeMode.SYSTEM
            )
            val updated = transform(current)
            prefs[Keys.PLAYER_COUNT] = updated.playerCount.coerceIn(2, 4)
            prefs[Keys.INITIAL_TILES] = updated.initialTilesPerPlayer.coerceIn(5, 9)
            prefs[Keys.DRAW_RULE] = updated.drawRule.name
            prefs[Keys.SIMULATION_COUNT] = updated.simulationCount.coerceIn(100, 2000)
            prefs[Keys.FRAME_INTERVAL_MS] = updated.frameRefreshIntervalMs.coerceIn(250L, 2000L)
            prefs[Keys.RECOGNITION_THRESHOLD] = updated.recognitionConfidenceThreshold.coerceIn(0.5f, 0.95f)
            prefs[Keys.OVERLAY_SIZE] = updated.overlaySize.name
            prefs[Keys.LANGUAGE] = updated.language.name
            prefs[Keys.THEME_MODE] = updated.themeMode.name
        }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { it.clear() }
    }
}
