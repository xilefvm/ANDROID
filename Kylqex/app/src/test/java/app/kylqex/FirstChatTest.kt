package app.kylqex

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirstChatTest {
    @Test fun anUninstalledOrIncompatibleModelCannotAnswerTheQuestion() {
        val question = Msg(true, "Què es veu?", image = "photo.jpg")
        val textModel = MODELS.first { !it.vision }
        val photoModel = MODELS.first { it.vision }
        assertNull(selectReadyChatModel(question, null, 12.0) { emptyList() })
        assertNull(selectReadyChatModel(question, textModel, 12.0) { listOf(textModel) })
        assertEquals(photoModel, selectReadyChatModel(question, textModel, 12.0) { listOf(textModel, photoModel) })
        assertEquals(textModel, selectReadyChatModel(Msg(true, "Hola"), textModel, 12.0) { error("No cal buscar un altre model") })
    }

    @Test fun queuedQuestionSurvivesReopeningWithItsAttachments() {
        val question = Msg(true, "¿Qué se ve aquí?", image = "photo.jpg", audio = "voice.wav",
            request = ReplyRequest(ReplyStage.INSTALLING, "gemma4-e2b"))
        val chat = Chat("chat", "general", "Foto", 1, listOf(Msg(true, "apuntes.pdf", doc = "notes"), question))
        val restored = Json.decodeFromString<Chat>(Json.encodeToString(chat))
        assertEquals(question, restored.messages[restored.messages.lastQuestionIndex()])
    }

    @Test fun oldMessagesHaveNoPendingRequest() {
        val message = Json.decodeFromString<Msg>("""{"user":true,"text":"Hola"}""")
        assertNull(message.request)
    }

    @Test fun downloadedModelMustBeUsableBeforeAnswering() {
        val request = ReplyRequest(ReplyStage.INSTALLING, "gemma4-e2b")
        assertEquals(ReplyStage.INSTALLING, request.afterModelCheck(present = true, usable = false, compatible = true, busy = true))
        assertEquals(ReplyStage.ANSWERING, request.afterModelCheck(present = true, usable = true, compatible = true, busy = false))
        assertEquals(ReplyStage.MODEL_FAILED, request.afterModelCheck(present = true, usable = true, compatible = false, busy = false))
        assertEquals(ReplyStage.DOWNLOAD_FAILED, request.afterModelCheck(present = true, usable = false, compatible = true, busy = false))
    }

    @Test fun stoppedPreparationDoesNotSendWhenDownloadFinishes() {
        val request = ReplyRequest(ReplyStage.INTERRUPTED, "gemma4-e2b")
        assertEquals(ReplyStage.INTERRUPTED, request.afterModelCheck(present = true, usable = true, compatible = true, busy = false))
    }

    @Test fun partialReplyStillBelongsToTheOriginalQuestion() {
        val question = Msg(true, "Hola", request = ReplyRequest(ReplyStage.INTERRUPTED))
        val messages = listOf(question, Msg(false, "Hola, ¿en qué…"), Msg(true, "guía.pdf", doc = "guide"))
        assertEquals(question, messages[messages.lastQuestionIndex()])
    }
}
