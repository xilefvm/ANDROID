package app.kylqex

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Pruebas de [Store] con un almacenamiento privado real (Robolectric). */
@RunWith(RobolectricTestRunner::class)
class StoreTest {
    private lateinit var ctx: Context
    private lateinit var store: Store

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        ctx.filesDir.deleteRecursively()
        store = Store(ctx)
    }

    @After fun tearDown() {
        ctx.filesDir.deleteRecursively()
    }

    private fun chat(id: String, updated: Long) =
        Chat(id, "general", "Chat $id", updated, listOf(Msg(true, "hola"), Msg(false, "buenas")))

    @Test fun savedChatsComeBackNewestFirst() {
        store.save(chat("a", 1))
        store.save(chat("b", 3))
        assertEquals(listOf("b", "a"), store.chats().map { it.id })
        assertEquals("buenas", store.chats().first().messages.last().text)
    }

    @Test fun deletingAChatRemovesItAndAMissingOneIsStillDeleted() {
        store.save(chat("a", 1))
        assertTrue(store.delete("a"))
        assertTrue(store.chats().isEmpty())
        assertTrue(store.delete("a"))
    }

    @Test fun damagedChatFilesAreMovedAsideAndCounted() {
        store.save(chat("ok", 1))
        File(ctx.filesDir, "chats/roto.json").writeText("{ esto no es json")

        val loaded = Store(ctx).also { it.chats() }

        assertEquals(1, loaded.quarantined)
        assertFalse(File(ctx.filesDir, "chats/roto.json").exists())
        assertTrue(File(ctx.filesDir, "chats-damaged/roto.json").isFile)
        assertEquals(listOf("ok"), store.chats().map { it.id })
    }

    @Test fun noDamageMeansNothingQuarantined() {
        store.save(chat("ok", 1))
        assertEquals(0, Store(ctx).also { it.chats() }.quarantined)
    }

    @Test fun assistantsProfilesWorkshopAndCatalogRoundTrip() {
        val assistant = Assistant("x", "✨", "Prueba", "prompt", custom = true)
        store.saveAssistants(listOf(assistant))
        assertEquals(listOf(assistant), store.customAssistants())

        assertNull(store.profiles())
        val profile = Profile("personal", "🙂", "Personal", about = "uso diario")
        store.saveProfiles(listOf(profile))
        assertEquals(listOf(profile), store.profiles())

        store.saveWorkshop(WorkshopState())
        assertEquals(WorkshopState(), store.workshop())

        assertNull(store.catalog())
        store.saveCatalog(MODELS)
        assertEquals(MODELS.map { it.id }, store.catalog()?.map { it.id })
        assertTrue(store.catalogAge() >= 0)
    }

    @Test fun corruptAssistantFileFallsBackToNoCustomAssistants() {
        File(ctx.filesDir, "assistants.json").writeText("no es json")
        assertEquals(emptyList<Assistant>(), store.customAssistants())
    }
}
