package app.kylqex

import androidx.core.net.toUri
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.Locale

/** Una acción que el asistente deja preparada: solo se ejecuta cuando el usuario toca su tarjeta. */
@Serializable
data class PhoneAction(
    val kind: String, // call | whatsapp | event | alarm | timer
    val who: String = "",
    val text: String = "",
    val start: Long = 0,
    val minutes: Int = 0,
    val hour: Int = 0,
    val minute: Int = 0,
    val seconds: Int = 0,
) {
    val needsContacts get() = kind == "call" || kind == "whatsapp"

    val emoji get() = when (kind) { "call" -> "📞"; "whatsapp" -> "💬"; "event" -> "📅"; "alarm" -> "⏰"; else -> "⏱️" }

    val title get() = when (kind) {
        "call" -> "Llamar a $who"
        "whatsapp" -> "WhatsApp a $who"
        "event" -> text
        "alarm" -> "Alarma a las %02d:%02d".format(hour, minute)
        else -> "Temporizador de $duration"
    }

    val duration get() = listOfNotNull((seconds / 60).takeIf { it > 0 }?.let { "$it min" },
        (seconds % 60).takeIf { it > 0 }?.let { "$it s" }).joinToString(" ")
}

/** Herramientas del teléfono. Las acciones no se ejecutan: quedan como tarjetas para confirmar. */
class PhoneTools : ToolSet {
    private val pending = Collections.synchronizedList(mutableListOf<PhoneAction>())

    /** Las acciones preparadas en la última respuesta. */
    fun drain(): List<PhoneAction> = synchronized(pending) { pending.toList().also { pending.clear() } }

    private fun queue(a: PhoneAction): String {
        pending += a
        return "Tarjeta preparada: el usuario la verá en el chat y la tocará para confirmar. Dile en una frase qué has preparado; no digas que ya está hecho."
    }

    @Tool(description = "Devuelve la fecha, el día de la semana y la hora actuales del teléfono")
    fun currentDateTime(): String =
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'de' yyyy, HH:mm", Locale.getDefault()))

    @Tool(description = "Calcula exactamente una expresión matemática con + - * / ^ % y paréntesis, por ejemplo (12.5*3)+4^2")
    fun calculate(@ToolParam(description = "La expresión matemática") expression: String): String =
        runCatching { formatNumber(evalMath(expression)) }.getOrElse { "Error: ${it.message}" }

    @Tool(description = "Prepara una llamada de teléfono a un contacto de la agenda")
    fun callContact(@ToolParam(description = "Nombre del contacto tal como lo dice el usuario, por ejemplo Mamá o Juan Pérez") name: String): String =
        queue(PhoneAction("call", who = name.trim()))

    @Tool(description = "Prepara un mensaje de WhatsApp para un contacto con el texto ya escrito")
    fun sendWhatsApp(
        @ToolParam(description = "Nombre del contacto") name: String,
        @ToolParam(description = "Texto del mensaje, redactado listo para enviar") message: String,
    ): String = queue(PhoneAction("whatsapp", who = name.trim(), text = message.trim()))

    @Tool(description = "Prepara una alarma en la app de reloj")
    fun setAlarm(
        @ToolParam(description = "Hora de 0 a 23") hour: Int,
        @ToolParam(description = "Minutos de 0 a 59") minutes: Int,
        @ToolParam(description = "Nombre de la alarma") label: String,
    ): String = if (hour !in 0..23 || minutes !in 0..59) "Error: hora no válida" else queue(PhoneAction("alarm", text = label, hour = hour, minute = minutes))

    @Tool(description = "Prepara un temporizador en la app de reloj")
    fun setTimer(
        @ToolParam(description = "Duración total en segundos") seconds: Int,
        @ToolParam(description = "Nombre del temporizador") label: String,
    ): String = if (seconds <= 0) "Error: duración no válida" else queue(PhoneAction("timer", text = label, seconds = seconds))

    @Tool(description = "Prepara un evento o recordatorio en el calendario")
    fun createEvent(
        @ToolParam(description = "Título del evento o recordatorio") title: String,
        @ToolParam(description = "Fecha en formato AAAA-MM-DD") date: String,
        @ToolParam(description = "Hora de inicio en formato HH:MM (24 h)") time: String,
        @ToolParam(description = "Duración en minutos (15 para un recordatorio)") durationMinutes: Int,
    ): String {
        val start = runCatching { LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time)) }
            .getOrElse { return "Error: fecha u hora no válidas ($date $time)" }
        return queue(PhoneAction("event", text = title, start = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            minutes = durationMinutes.coerceIn(5, 24 * 60)))
    }
}

// ---------- ejecutar una tarjeta (tras el toque del usuario) ----------

/** Prefijo telefónico por país de la SIM (los más habituales para hispanohablantes y Europa). */
private val COUNTRY_CODES = mapOf(
    "es" to "34", "mx" to "52", "ar" to "54", "co" to "57", "cl" to "56", "pe" to "51", "ve" to "58", "ec" to "593",
    "gt" to "502", "cu" to "53", "bo" to "591", "do" to "1", "hn" to "504", "py" to "595", "sv" to "503", "ni" to "505",
    "cr" to "506", "pa" to "507", "uy" to "598", "pr" to "1", "us" to "1", "ca" to "1", "gb" to "44", "fr" to "33",
    "de" to "49", "it" to "39", "pt" to "351", "br" to "55", "ad" to "376", "ch" to "41", "be" to "32", "nl" to "31",
    "ie" to "353", "ma" to "212", "ro" to "40",
)

/** Número en formato internacional sin "+" para wa.me, o null si no se puede saber el país. */
fun waNumber(raw: String, countryIso: String): String? {
    val t = raw.trim()
    val digits = t.filter(Char::isDigit)
    if (digits.isEmpty()) return null
    return when {
        t.startsWith("+") -> digits
        digits.startsWith("00") -> digits.drop(2)
        else -> COUNTRY_CODES[countryIso.lowercase()]?.let { it + digits.trimStart('0') }
    }
}

/** Busca un contacto por nombre: número de teléfono y, si existe, su número de WhatsApp. */
private data class Contact(val name: String, val phone: String?, val whatsapp: String?)

private fun findContact(ctx: Context, name: String): Contact? {
    val cr = ctx.contentResolver
    val phones = mutableListOf<Pair<String, String>>()
    cr.query(Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name)),
        arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
        ?.use { c -> while (c.moveToNext()) phones += c.getString(0) to c.getString(1) }
    // Mejor coincidencia: nombre exacto, luego el que empieza igual, luego el primero.
    val best = phones.minByOrNull { (n, _) ->
        when { n.equals(name, true) -> 0; n.startsWith(name, true) -> 1; else -> 2 }
    } ?: return null
    var wa: String? = null
    cr.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data.DATA1),
        "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.DISPLAY_NAME} = ?",
        arrayOf("vnd.android.cursor.item/vnd.com.whatsapp.profile", best.first), null)
        ?.use { c -> if (c.moveToFirst()) wa = c.getString(0)?.substringBefore('@')?.takeIf { it.all(Char::isDigit) } }
    return Contact(best.first, best.second, wa)
}

/** Ejecuta la tarjeta. Devuelve un mensaje de error para el usuario, o null si se abrió bien. */
fun runAction(ctx: Context, a: PhoneAction): String? = runCatching {
    val intent = when (a.kind) {
        "call" -> {
            val c = findContact(ctx, a.who) ?: return ctx.getString(R.string.no_contact, a.who)
            Intent(Intent.ACTION_DIAL, ("tel:" + Uri.encode(c.phone.orEmpty())).toUri())
        }
        "whatsapp" -> {
            val c = findContact(ctx, a.who) ?: return ctx.getString(R.string.no_contact, a.who)
            val iso = ctx.getSystemService(TelephonyManager::class.java)?.let { it.simCountryIso.ifBlank { it.networkCountryIso } }.orEmpty()
            val number = c.whatsapp ?: c.phone?.let { waNumber(it, iso.ifBlank { Locale.getDefault().country }) }
            if (number != null) Intent(Intent.ACTION_VIEW, ("https://wa.me/$number?text=" + Uri.encode(a.text)).toUri())
            // Sin país conocido: WhatsApp con el texto, y el usuario elige el chat.
            else Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.text).setPackage("com.whatsapp")
        }
        "event" -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, a.text)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, a.start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, a.start + a.minutes * 60_000L)
        "alarm" -> Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, a.minute).putExtra(AlarmClock.EXTRA_MESSAGE, a.text)
        else -> Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, a.text).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
    }
    ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); null
}.getOrElse { ctx.getString(if (a.kind == "whatsapp") R.string.whatsapp_unavailable else R.string.action_unavailable) }
