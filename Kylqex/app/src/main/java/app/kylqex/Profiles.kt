package app.kylqex

import kotlinx.serialization.Serializable

/** Instrucciones que se aplican a todos los chats: quién es el usuario y cómo quiere las respuestas. */
@Serializable
data class Profile(val id: String, val emoji: String, val name: String, val about: String = "", val style: String = "")

val DEFAULT_PROFILES = listOf(
    Profile("personal", "🏠", "Personal"),
    Profile("work", "💼", "Trabajo", style = "Tono profesional y directo. Ve al grano, estructura con títulos o viñetas cuando ayude " +
        "y termina con los siguientes pasos si los hay. No inventes datos: si falta información, pídela."),
)

/** Prompt de sistema completo: asistente o skill + perfil + pistas de formato y herramientas. */
fun systemPrompt(base: String, p: Profile, tools: Boolean): String = buildString {
    append(base)
    if (p.about.isNotBlank()) append("\n\nSobre el usuario (perfil ${p.name}): ").append(p.about.trim())
    if (p.style.isNotBlank()) append("\n\nCómo quiere que respondas: ").append(p.style.trim())
    append(STYLE_HINT)
    append("\nRespeta el idioma y el formato que pida el usuario. Al corregir o reescribir, conserva el idioma del texto salvo que se pida una traducción.")
    if (tools) append(TOOLS_HINT)
}
