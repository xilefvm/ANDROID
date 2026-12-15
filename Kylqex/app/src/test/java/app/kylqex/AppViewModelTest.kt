package app.kylqex

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File

/** Estado y persistencia de [AppViewModel] sobre un almacenamiento real de Robolectric. */
@RunWith(RobolectricTestRunner::class)
class AppViewModelTest {
    private lateinit var app: Application
    private lateinit var store: Store

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        app.filesDir.deleteRecursively()
        app.getSharedPreferences("kylqex", Context.MODE_PRIVATE).edit().clear().commit()
        store = Store(app)
    }

    @After fun tearDown() {
        app.filesDir.deleteRecursively()
    }

    private fun viewModel() = AppViewModel(app)

    private fun chat(id: String, assistant: String = "general") =
        Chat(id, assistant, "Chat $id", 1, listOf(Msg(true, "hola"), Msg(false, "buenas")))

    /** Espera a que las corrutinas del ViewModel (Dispatchers.Main e IO) terminen. */
    private fun waitUntil(condition: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25)
        }
        assertTrue("La condición no se cumplió a tiempo", condition())
    }

    @Test fun themeChoiceIsRemembered() {
        viewModel().selectTheme(AppThemeMode.DARK)
        assertEquals(AppThemeMode.DARK, viewModel().themeMode)
    }

    @Test fun textUsesTheAppResources() {
        assertEquals(app.getString(R.string.theme_dark), viewModel().text(R.string.theme_dark))
    }

    @Test fun newChatStartsEmptyOnTheChatScreen() {
        val vm = viewModel()
        vm.screen = Screen.SETTINGS
        vm.messages += Msg(true, "hola")
        vm.newChat()
        assertTrue(vm.messages.isEmpty())
        assertNull(vm.chat)
        assertEquals(Screen.CHAT, vm.screen)
    }

    @Test fun openingAChatShowsItsMessagesAndAssistant() {
        val vm = viewModel()
        vm.openChat(chat("c1", assistant = "translator"))
        assertEquals(listOf("hola", "buenas"), vm.messages.map { it.text })
        assertEquals("translator", vm.currentAssistant.id)
        assertEquals("c1", vm.chat?.id)
    }

    @Test fun deletingTheOpenChatResetsToANewChatAndRemovesItFromStorage() {
        store.save(chat("c1"))
        val vm = viewModel()
        vm.openChat(chat("c1"))
        vm.deleteChat(chat("c1"))
        assertNull(vm.chat)
        assertTrue(vm.messages.isEmpty())
        assertTrue(store.chats().isEmpty())
        assertTrue(vm.chats.none { it.id == "c1" })
    }

    @Test fun unfinishedChatIsResumedWhenTheViewModelStarts() {
        store.save(chat("c2"))
        store.prefs.edit().putString("pending_chat", "c2").commit()
        assertEquals("c2", viewModel().chat?.id)
    }

    @Test fun customAssistantsArePersistedAndRemovable() {
        val vm = viewModel()
        vm.addAssistant("🧪", "Pruebas", "Eres un revisor de pruebas.")
        val created = vm.assistants.last()
        assertEquals("Pruebas", created.name)
        assertEquals(listOf("Pruebas"), store.customAssistants().map { it.name })

        vm.deleteAssistant(created)
        assertTrue(store.customAssistants().isEmpty())
        assertTrue(vm.assistants.none { it.id == created.id })
    }

    @Test fun profileChoiceIsSaved() {
        viewModel().switchProfile(Profile("work", "💼", "Trabajo"))
        assertEquals("work", app.getSharedPreferences("kylqex", Context.MODE_PRIVATE).getString("profile", null))
        assertEquals("work", viewModel().profile.id)
    }

    @Test fun translationTargetDropsControlCharactersAndIsSaved() {
        val vm = viewModel()
        vm.changeTranslationTarget("italiano\u0007")
        assertEquals("italiano", vm.translationTarget)
        assertEquals("italiano", app.getSharedPreferences("kylqex", Context.MODE_PRIVATE).getString("translation_target", null))
    }

    @Test fun sendingWithoutAnInstalledModelDoesNothing() {
        val vm = viewModel()
        vm.send("hola")
        assertTrue(vm.messages.isEmpty())
    }

    @Test fun skillEditorOpensWithItsSeedAndCloses() {
        val vm = viewModel()
        vm.openSkillEditor(seed = "resumir")
        assertEquals("resumir", vm.skillEditorSeed)
        vm.closeSkillEditor()
        assertEquals("", vm.skillEditorSeed)
        assertNull(vm.skillEditorId)
    }

    @Test fun attachedTextDocumentIsAddedToTheChat() {
        val source = File(app.cacheDir, "apuntes.txt").apply {
            writeText("Las reuniones del lunes empiezan a las nueve y media de la mañana.")
        }
        val vm = viewModel()
        vm.attachDoc(Uri.fromFile(source))
        waitUntil { vm.messages.any { it.doc != null } }

        val doc = vm.messages.first { it.doc != null }
        assertEquals("documento", doc.text)
        assertTrue(File(doc.doc!!).readText().startsWith("Las reuniones"))
        source.delete()
    }
}
