package com.domino.aiassistant.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.domino.aiassistant.data.preferences.AssistantPreferencesRepository
import com.domino.aiassistant.engine.AppLanguage
import com.domino.aiassistant.engine.DrawRule
import com.domino.aiassistant.engine.OverlaySize
import com.domino.aiassistant.engine.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AssistantPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var repository: AssistantPreferencesRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("test_prefs.preferences_pb") }
        )
        repository = AssistantPreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun defaults_matchStageOneRequirements() = runTest {
        val defaults = repository.settingsFlow.first()
        assertEquals(2, defaults.playerCount)
        assertEquals(7, defaults.initialTilesPerPlayer)
        assertEquals(DrawRule.DRAW_UNTIL_PLAYABLE, defaults.drawRule)
        assertEquals(500, defaults.simulationCount)
        assertEquals(AppLanguage.AR, defaults.language)
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertEquals(OverlaySize.MEDIUM, defaults.overlaySize)
    }

    @Test
    fun updateSettingsAndReset_persistsChanges() = runTest {
        repository.updateSettings {
            it.copy(
                initialTilesPerPlayer = 6,
                drawRule = DrawRule.DRAW_ONE,
                simulationCount = 1200,
                overlaySize = OverlaySize.COMPACT,
                language = AppLanguage.EN,
                themeMode = ThemeMode.DARK
            )
        }

        val updated = repository.settingsFlow.first()
        assertEquals(6, updated.initialTilesPerPlayer)
        assertEquals(DrawRule.DRAW_ONE, updated.drawRule)
        assertEquals(1200, updated.simulationCount)
        assertEquals(OverlaySize.COMPACT, updated.overlaySize)
        assertEquals(AppLanguage.EN, updated.language)
        assertEquals(ThemeMode.DARK, updated.themeMode)

        repository.resetToDefaults()
        val reset = repository.settingsFlow.first()
        assertEquals(7, reset.initialTilesPerPlayer)
        assertEquals(AppLanguage.AR, reset.language)
    }
}
