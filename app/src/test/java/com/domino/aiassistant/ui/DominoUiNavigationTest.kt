package com.domino.aiassistant.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.domino.aiassistant.data.database.DominoDatabase
import com.domino.aiassistant.data.preferences.AssistantPreferencesRepository
import com.domino.aiassistant.data.repository.DominoRepository
import com.domino.aiassistant.ui.navigation.DominoAssistantRoot
import com.domino.aiassistant.ui.viewmodel.MainViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DominoUiNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var database: DominoDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var viewModel: MainViewModel

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = DominoDatabase.createInMemory(context)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("ui_test_prefs.preferences_pb") }
        )
        val repository = DominoRepository(
            dao = database.dominoDao(),
            preferencesRepository = AssistantPreferencesRepository(dataStore)
        )
        viewModel = MainViewModel(repository)
    }

    @After
    fun tearDown() {
        database.close()
        scope.cancel()
    }

    @Test
    fun navigationAndLanguageSwitch_rendersAllScreens() {
        composeRule.setContent {
            DominoAssistantRoot(
                viewModel = viewModel,
                onStartAssistant = {},
                onStopAssistant = {},
                onToggleOverlayPreview = {},
                onRequestOverlayPermission = {},
                onRequestNotificationPermission = {}
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("start_assistant_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_analysis").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("analysis_open_settings_button").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("nav_history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("سجل المباريات فارغ").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("language_en_chip").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasText("Settings"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("Reset to Defaults").performScrollTo().assertIsDisplayed()
    }
}
