package app.kylqex

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Pantallas de Compose con un [AppViewModel] real sobre Robolectric. */
@RunWith(RobolectricTestRunner::class)
class ComposeScreensTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var app: Application
    private lateinit var vm: AppViewModel

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.filesDir.deleteRecursively()
        app.getSharedPreferences("kylqex", Context.MODE_PRIVATE).edit().clear().commit()
        vm = AppViewModel(app)
    }

    private fun text(id: Int) = app.getString(id)

    // Los textos fuera de pantalla también cuentan: la lista de asistentes puede necesitar desplazarse.
    private fun assertInTree(text: String) = assertTrue("No aparece: $text", compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty())

    @Test fun assistantsScreenListsTheBuiltInAssistants() {
        compose.setContent { KylqexTheme(darkTheme = false) { AssistantsScreen(vm) } }
        compose.onNodeWithText(text(R.string.assistants)).assertIsDisplayed()
        assertInTree(vm.text(R.string.assistant_writer))
    }

    @Test fun modelsScreenShowsItsHeader() {
        compose.setContent { KylqexTheme(darkTheme = false) { ModelsScreen(vm) } }
        compose.onNodeWithText(text(R.string.models)).assertIsDisplayed()
    }

    @Test fun openChatRendersItsMessages() {
        vm.openChat(Chat("c1", "general", "Charla", 1, listOf(Msg(true, "pregunta de prueba"), Msg(false, "respuesta de prueba"))))
        compose.setContent { KylqexTheme(darkTheme = false) { ChatScreen(vm) } }
        assertInTree("pregunta de prueba")
        assertInTree("respuesta de prueba")
    }

    @Test fun newChatWithoutModelsShowsTheWelcome() {
        compose.setContent { KylqexTheme(darkTheme = false) { ChatScreen(vm) } }
        shadowOf(Looper.getMainLooper()).idle()
        assertInTree(text(R.string.app_name))
    }
}
