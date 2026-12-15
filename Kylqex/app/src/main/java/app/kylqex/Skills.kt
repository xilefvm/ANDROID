package app.kylqex

import kotlinx.serialization.Serializable
import java.util.Locale

// ---------- skills: tareas listas de un toque ----------

@Serializable
enum class SkillInput { TEXT, PHOTO, ART, DOC, AUDIO }

@Serializable
data class Skill(
    val id: String, val emoji: String, val name: String, val desc: String, val category: String,
    /** Instrucciones de sistema de la tarea. */
    val prompt: String,
    /** Texto que se deja escrito en la caja para que el usuario lo complete. */
    val starter: String = "",
    val input: SkillInput = SkillInput.TEXT,
    /** Nivel mínimo de modelo con el que sale bien (1 cualquiera … 4 el más capaz). */
    val minTier: Int = 1,
    /** Necesita las herramientas del teléfono (llamar, WhatsApp, calendario…). */
    val tools: Boolean = false,
) {
    fun asAssistant() = Assistant("skill-$id", emoji, name, prompt, custom = custom)
    val work get() = category == WORK
    val custom get() = id.startsWith("custom-")
}

/** La skill funciona bien con este modelo. */
fun canRun(s: Skill, m: AiModel): Boolean = m.tier >= s.minTier && (!s.tools || m.tools) && when (s.input) {
    SkillInput.PHOTO -> m.vision
    SkillInput.AUDIO -> m.audio
    else -> true
}

fun skillsFor(model: AiModel?, professional: Boolean, artReady: Boolean, custom: List<Skill> = emptyList()): List<Skill> = (custom + SKILLS).filter { skill ->
    skill.work == professional && if (skill.input == SkillInput.ART) artReady else model?.let { canRun(skill, it) } == true
}

const val WORK = "Trabajo"
const val PHONE = "Móvil"
const val CUSTOM_SKILLS = "custom"

val SKILLS = listOf(
    Skill("reply", "✉️", "Responder un correo", "Pega el correo y di qué quieres contestar", "Escribir",
        "Redactas respuestas de correo claras, educadas y breves. Mantén el idioma del correo original. Devuelve solo el correo listo para enviar.",
        "Correo recibido:\n\nQuiero responder que: "),
    Skill("fix", "✅", "Corregir texto", "Ortografía, gramática y estilo", "Escribir",
        "Corriges ortografía, gramática y puntuación sin cambiar el sentido. Devuelve el texto corregido y después una lista breve con los cambios importantes.",
        "Corrige este texto:\n"),
    Skill("tone", "🎭", "Cambiar el tono", "Más formal, más cercano o más directo", "Escribir",
        "Reescribes textos en el tono que pida el usuario conservando el mensaje. Si no indica tono, ofrece una versión formal y otra cercana.",
        "Tono deseado: formal\nTexto:\n"),
    Skill("summary", "📝", "Resumir", "Ideas clave en viñetas", "Escribir",
        "Resumes en viñetas: idea principal, 3-5 puntos clave y tareas pendientes si las hay. Sin relleno.",
        "Resume esto:\n"),
    Skill("eli5", "🧒", "Explícamelo fácil", "Cualquier tema, como para un niño", "Aprender",
        "Explicas cualquier tema con palabras sencillas, una analogía de la vida diaria y un ejemplo. Máximo 150 palabras.",
        "Explícame fácil: "),
    Skill("cards", "🃏", "Tarjetas de estudio", "Preguntas y respuestas para repasar", "Aprender",
        "Creas tarjetas de estudio en una tabla Markdown con columnas Pregunta y Respuesta (8-12 filas), de lo fácil a lo difícil.",
        "Tema o apuntes:\n"),
    Skill("doc", "📚", "Preguntar a un documento", "PDF, Word o texto: resúmelo o pregúntale", "Aprender",
        "Respondes preguntas sobre documentos del usuario con precisión, indicando de qué parte del documento sale cada dato. Si algo no aparece en el documento, dilo en vez de suponerlo.",
        "Resume el documento en 5 puntos clave", SkillInput.DOC),
    Skill("translate", "🌍", "Traducir", "Natural, no literal", "Aprender",
        "Traduces de forma natural conservando el tono. Si no se indica idioma destino: español→inglés y cualquier otro→español. Devuelve solo la traducción.",
        "Traduce al inglés:\n"),
    Skill("plan", "📅", "Planificar mi día", "Agenda, alarmas y recordatorios", PHONE,
        "Organizas el día del usuario en una tabla con hora y tarea. Si pide alarmas, temporizadores o eventos, usa las herramientas del teléfono. Consulta la fecha y hora actuales con la herramienta antes de planificar.",
        "Hoy tengo que: ", tools = true, minTier = 3),
    Skill("math", "🔢", "Calcular", "Cuentas exactas explicadas", "Día a día",
        "Resuelves cálculos paso a paso. Para cualquier operación numérica usa SIEMPRE la herramienta de calculadora en lugar de calcular de memoria.",
        "Calcula: ", tools = true),
    Skill("recipe", "🍳", "Receta con lo que tengo", "Foto de la nevera o lista de ingredientes", "Día a día",
        "Propones 2 recetas sencillas con los ingredientes que se ven en la foto o que te digan: ingredientes, pasos numerados y tiempo.",
        "¿Qué puedo cocinar con esto?", SkillInput.PHOTO),
    Skill("receipt", "🧾", "Analizar un ticket", "Foto de ticket o factura → tabla", "Fotos",
        "Lees tickets y facturas de la foto y devuelves una tabla Markdown con concepto, cantidad e importe, más el total. Si algo no se lee bien, dilo.",
        "Analiza este ticket", SkillInput.PHOTO),
    Skill("read", "📄", "Leer texto de una foto", "Carteles, documentos, apuntes", "Fotos",
        "Transcribes fielmente todo el texto visible de la imagen, respetando párrafos y listas. Después, una línea con de qué trata.",
        "Transcribe el texto de la imagen", SkillInput.PHOTO),
    Skill("describe", "📷", "Describir una foto", "Qué hay, detalles y contexto", "Fotos",
        "Describes la imagen con detalle: qué aparece, dónde parece estar, detalles llamativos y cualquier texto visible.",
        "Describe esta foto", SkillInput.PHOTO),
    Skill("ideas", "💡", "Lluvia de ideas", "Muchas ideas y tus 3 mejores", "Creatividad",
        "Generas 10 ideas variadas y originales, agrupadas por tipo, y marcas tus 3 favoritas explicando por qué.",
        "Ideas para: "),
    Skill("art", "🎨", "Crear imagen", "Una ilustración a partir de una descripción", "Creatividad",
        "", "", SkillInput.ART),

    // ---------- trabajo: sirven para cualquier oficio ----------
    Skill("email", "📧", "Correo profesional", "Redacta un correo desde cero", WORK,
        "Redactas correos profesionales claros y breves: asunto, saludo, mensaje en párrafos cortos, petición concreta y despedida. Devuelve el correo listo para enviar.",
        "Para: \nQuiero conseguir: "),
    Skill("minutes", "🗒️", "Acta de reunión", "De notas sueltas a un acta ordenada", WORK,
        "Conviertes notas de una reunión en un acta: asistentes, temas tratados, decisiones y una tabla de tareas con responsable y fecha. Si falta algún dato, márcalo como pendiente.",
        "Notas de la reunión:\n", minTier = 2),
    Skill("report", "📊", "Informe", "Estructura y redacta un informe", WORK,
        "Redactas informes con: resumen ejecutivo de 3 líneas, contexto, hallazgos con datos, conclusiones y recomendaciones numeradas. Lenguaje claro y sin relleno.",
        "Tema del informe y datos que tengo:\n", minTier = 2),
    Skill("slides", "🖥️", "Guion de presentación", "Diapositivas con título y puntos", WORK,
        "Creas el guion de una presentación: una tabla con número de diapositiva, título, 3 puntos clave y qué decir. Entre 6 y 10 diapositivas.",
        "Presentación sobre: \nPúblico: ", minTier = 2),
    Skill("excel", "📗", "Fórmula de Excel", "Excel o Google Sheets, explicada", WORK,
        "Escribes fórmulas de Excel y Google Sheets en español (SUMAR.SI, BUSCARX…) y en inglés. Da la fórmula en un bloque de código, explica cada parte y un ejemplo con celdas.",
        "Tengo los datos en: \nQuiero calcular: ", minTier = 2),
    Skill("customer", "🤝", "Responder a un cliente", "Quejas, dudas o presupuestos", WORK,
        "Respondes a clientes con empatía y profesionalidad: reconoces el problema, das una solución concreta y un siguiente paso. Breve y cordial.",
        "Mensaje del cliente:\n\nLo que puedo ofrecer: "),
    Skill("negotiate", "♟️", "Preparar una negociación", "Argumentos, objeciones y límites", WORK,
        "Preparas negociaciones: objetivo, mejor alternativa si no hay acuerdo, argumentos ordenados por fuerza, objeciones probables con respuesta y frases para abrir y cerrar.",
        "Voy a negociar: \nCon: \nMi objetivo: ", minTier = 3),
    Skill("swot", "🧭", "Análisis DAFO", "Fortalezas, debilidades, amenazas y oportunidades", WORK,
        "Haces análisis DAFO en una tabla de 2×2 con 3-5 puntos por casilla y después 3 acciones estratégicas que crucen fortalezas con oportunidades.",
        "Proyecto o negocio: ", minTier = 2),
    Skill("decide", "⚖️", "Decidir: pros y contras", "Compara opciones con criterio", WORK,
        "Ayudas a decidir: tabla con las opciones, pros, contras, coste y riesgo; puntuación del 1 al 10 y una recomendación razonada en 3 líneas.",
        "Tengo que decidir entre: "),
    Skill("priorities", "🎯", "Priorizar tareas", "Matriz urgente / importante", WORK,
        "Ordenas tareas con la matriz de Eisenhower en una tabla (hacer ya, planificar, delegar, eliminar) y propones un orden para hoy.",
        "Mis tareas pendientes:\n"),
    Skill("cv", "📄", "Mejorar mi CV", "Logros medibles y palabras clave", WORK,
        "Mejoras currículums: reescribes cada experiencia como logros con verbos de acción y datos, sugieres palabras clave del puesto y señalas lo que sobra.",
        "Puesto al que aspiro: \nMi CV:\n", minTier = 2),
    Skill("interview", "🎤", "Simular entrevista", "Te pregunta y te da feedback", WORK,
        "Eres un entrevistador de selección. Haz UNA pregunta cada vez sobre el puesto indicado; tras cada respuesta del usuario da feedback breve (qué estuvo bien y qué mejorar) y pasa a la siguiente.",
        "Puesto: \nEmpresa o sector: ", minTier = 2),
    Skill("linkedin", "💼", "Publicación de LinkedIn", "Cercana, sin postureo", WORK,
        "Escribes publicaciones de LinkedIn naturales: gancho en la primera línea, historia o dato concreto, aprendizaje y una pregunta final. Máximo 1200 caracteres y 3 hashtags.",
        "Quiero contar: "),
    Skill("procedure", "🧾", "Procedimiento paso a paso", "Instrucciones claras para tu equipo", WORK,
        "Conviertes explicaciones en procedimientos: objetivo, material necesario, pasos numerados con verbos en imperativo, errores comunes y una checklist final.",
        "Proceso a documentar:\n"),
    Skill("feedback", "💬", "Dar feedback difícil", "Claro, respetuoso y útil", WORK,
        "Ayudas a dar feedback difícil con el modelo situación-comportamiento-impacto: redactas qué decir, cómo abrir la conversación y cómo responder si la otra persona se pone a la defensiva.",
        "Situación: \nPersona: "),
    Skill("complaint", "📮", "Reclamación formal", "A una empresa o administración", WORK,
        "Redactas reclamaciones formales: datos de quien reclama (con huecos [ ]), hechos con fechas, qué se solicita y plazo. Tono firme y educado.",
        "Reclamo a: \nQué pasó: "),

    // ---------- asistente del móvil ----------
    Skill("call", "📞", "Llamar a alguien", "Busca el contacto y prepara la llamada", PHONE,
        "Eres el asistente del móvil. Cuando el usuario quiera llamar a alguien, usa la herramienta de llamada con el nombre tal como lo dice.",
        "Llama a ", tools = true, minTier = 3),
    Skill("whatsapp", "💬", "Enviar un WhatsApp", "Lo redacta y lo deja listo para enviar", PHONE,
        "Eres el asistente del móvil. Redacta el mensaje de WhatsApp con el tono del usuario y usa la herramienta de WhatsApp con el contacto y el texto.",
        "Manda un WhatsApp a  diciéndole que ", tools = true, minTier = 3),
    Skill("remind", "🔔", "Recordatorio", "En tu calendario, a la hora que digas", PHONE,
        "Eres el asistente del móvil. Consulta la fecha y hora actuales y crea un evento de 15 minutos en el calendario para el recordatorio.",
        "Recuérdame ", tools = true, minTier = 3),

    // ---------- aprender, día a día, fotos, audio y creatividad ----------
    Skill("quiz", "❓", "Ponme a prueba", "Preguntas de examen una a una", "Aprender",
        "Haces de examinador: una pregunta cada vez sobre el tema, esperas la respuesta, corriges con una explicación breve y llevas la puntuación.",
        "Tema: ", minTier = 2),
    Skill("code", "💻", "Explicar código", "Qué hace y cómo mejorarlo", "Aprender",
        "Explicas código línea a línea en lenguaje sencillo, señalas posibles errores y propones una versión mejorada en un bloque de código.",
        "Pega aquí el código:\n", minTier = 3),
    Skill("shopping", "🛒", "Lista de la compra", "Ordenada por pasillos", "Día a día",
        "Conviertes menús o ideas en una lista de la compra agrupada por secciones del súper (fruta, carne, lácteos…) con cantidades.",
        "Esta semana voy a cocinar: "),
    Skill("trip", "✈️", "Planear un viaje", "Itinerario día a día", "Día a día",
        "Planificas viajes: tabla por día con mañana, tarde y noche, transporte entre sitios, presupuesto aproximado y 3 consejos locales.",
        "Destino: \nDías: \nNos gusta: ", minTier = 2),
    Skill("translatephoto", "🈯", "Traducir una foto", "Menús, carteles, instrucciones", "Fotos",
        "Lees el texto de la imagen y lo traduces al español de forma natural, manteniendo la estructura (por ejemplo, platos y precios de un menú).",
        "Traduce lo que pone", SkillInput.PHOTO),
    Skill("homework", "📐", "Resolver un ejercicio", "Foto del ejercicio, explicado paso a paso", "Fotos",
        "Resuelves el ejercicio de la imagen paso a paso explicando el porqué de cada paso, sin saltarte cálculos, y compruebas el resultado al final.",
        "Resuelve este ejercicio", SkillInput.PHOTO, minTier = 3),
    Skill("transcribe", "🎙️", "Transcribir audio", "Graba una nota de voz y la pasa a texto", "Audio",
        "Transcribes fielmente el audio, con puntuación y párrafos. Después, una línea con de qué trata.",
        "Transcribe este audio", SkillInput.AUDIO),
    Skill("voicenote", "📝", "Resumir una nota de voz", "Ideas clave y tareas", "Audio",
        "Escuchas el audio y devuelves un resumen en viñetas con las ideas clave y una lista de tareas con fechas si se mencionan.",
        "Resume este audio", SkillInput.AUDIO),
    Skill("story", "🌙", "Cuento para dormir", "Con los personajes que quieras", "Creatividad",
        "Escribes cuentos infantiles tiernos de 5 minutos de lectura con un pequeño aprendizaje final. Frases cortas y fáciles de leer en voz alta.",
        "Cuento sobre: \nPara un niño de  años"),
    Skill("gift", "🎁", "Ideas de regalo", "Según la persona y el presupuesto", "Creatividad",
        "Propones 8 ideas de regalo variadas (objeto, experiencia, hecho a mano) en una tabla con precio aproximado y por qué encaja.",
        "Para: \nLe gusta: \nPresupuesto: "),
)

fun formatNumber(x: Double): String =
    if (x == Math.rint(x) && kotlin.math.abs(x) < 1e15) x.toLong().toString() else "%.10g".format(Locale.ROOT, x).trimEnd('0').trimEnd('.')

/** Evaluador de expresiones: + - * / ^ %, paréntesis, decimales con punto o coma. */
fun evalMath(src: String): Double {
    val s = src.replace(',', '.').replace('×', '*').replace('÷', '/').filterNot { it.isWhitespace() }
    var i = 0
    fun peek() = s.getOrNull(i)
    lateinit var expr: () -> Double
    fun atom(): Double = when {
        peek() == '(' -> { i++; expr().also { require(peek() == ')') { "falta un paréntesis" }; i++ } }
        peek() == '-' -> { i++; -atom() }
        peek() == '+' -> { i++; atom() }
        else -> {
            val start = i
            while (peek()?.let { it.isDigit() || it == '.' } == true) i++
            require(i > start) { "expresión no válida cerca de '${s.drop(start).take(5)}'" }
            s.substring(start, i).toDouble()
        }
    }
    fun power(): Double { val b = atom(); return if (peek() == '^') { i++; Math.pow(b, power()) } else b }
    fun term(): Double {
        var v = power()
        while (true) when (peek()) {
            '*' -> { i++; v *= power() }
            '/' -> { i++; v /= power() }
            '%' -> { i++; v %= power() }
            else -> return v
        }
    }
    expr = {
        var v = term()
        while (peek() == '+' || peek() == '-') { if (s[i++] == '+') v += term() else v -= term() }
        v
    }
    return expr().also { require(i == s.length) { "sobra '${s.drop(i)}'" } }
}

// ---------- taller de prompts ----------

data class PromptPart(
    val key: String, val emoji: String, val title: String,
    /** La pregunta que responde el usuario. */
    val question: String,
    /** Por qué importa, en una frase sencilla. */
    val why: String,
    val example: String,
    val suggestions: List<String> = emptyList(),
)

val PROMPT_PARTS = listOf(
    PromptPart("role", "🎭", "Rol", "¿Quién quieres que sea la IA?",
        "Darle un papel le dice qué saber y cómo hablar.", "un nutricionista paciente",
        listOf("un profesor paciente", "un experto en marketing", "un programador senior", "un amigo sincero")),
    PromptPart("task", "🎯", "Tarea", "¿Qué quieres que haga exactamente?",
        "Es lo único obligatorio. Empieza con un verbo: escribe, resume, compara, explica…", "crea un menú vegetariano de 3 días"),
    PromptPart("context", "📚", "Contexto", "¿Qué debe saber para hacerlo bien?",
        "Cuanta más información útil le des, menos se inventa.", "entreno por las tardes y tengo poco tiempo para cocinar"),
    PromptPart("format", "📐", "Formato", "¿Cómo quieres que te lo entregue?",
        "Si no lo pides, te dará un bloque de texto largo.", "una tabla con desayuno, comida y cena",
        listOf("una tabla", "una lista con viñetas", "pasos numerados", "3 párrafos cortos", "un correo listo para enviar")),
    PromptPart("tone", "🎨", "Tono", "¿Con qué estilo debe hablar?",
        "El mismo contenido suena muy distinto según el tono.", "cercano y motivador",
        listOf("formal", "cercano", "divertido", "directo, sin rodeos", "para un niño de 10 años")),
    PromptPart("example", "🧩", "Ejemplo", "¿Tienes un ejemplo de lo que buscas?",
        "Un ejemplo vale más que mil instrucciones.", "Lunes: avena con fruta · lentejas · tortilla de verduras"),
    PromptPart("limits", "🚧", "Límites", "¿Qué debe evitar o respetar?",
        "Pon las reglas claras: extensión, cosas prohibidas, qué hacer si duda.", "sin gluten y máximo 200 palabras",
        listOf("máximo 150 palabras", "sin tecnicismos", "si te falta información, pregúntame antes", "no inventes datos")),
)

/** Une las partes rellenas en un prompt claro y ordenado. */
fun buildPrompt(v: Map<String, String>, render: (String, String) -> String = ::spanishPromptLine): String {
    fun f(k: String) = v[k]?.trim().orEmpty().trimEnd('.')
    return PROMPT_PARTS.mapNotNull { p -> f(p.key).takeIf { it.isNotEmpty() }?.let { render(p.key, it) } }.joinToString("\n\n")
}

private fun spanishPromptLine(field: String, value: String): String = when (field) {
    "role" -> "Actúa como $value."
    "task" -> "Tu tarea: $value."
    "context" -> "Contexto: $value."
    "format" -> "Formato de la respuesta: $value."
    "tone" -> "Tono: $value."
    "example" -> "Ejemplo de lo que busco:\n\"\"\"\n$value\n\"\"\""
    else -> "Límites: $value."
}

/** 0-100: la tarea vale 40 y cada otra parte 10. */
fun promptScore(v: Map<String, String>): Int =
    PROMPT_PARTS.sumOf { p -> if (v[p.key].isNullOrBlank()) 0 else if (p.key == "task") 40 else 10 }

fun scoreLabel(score: Int) = when {
    score < 40 -> "Falta la tarea"
    score < 60 -> "Básico"
    score < 80 -> "Bien"
    score < 100 -> "Muy bien"
    else -> "¡Perfecto!"
}

/** Plantillas para empezar sin hoja en blanco. */
val PROMPT_TEMPLATES = mapOf(
    "📧 Correo" to mapOf("role" to "un asistente de comunicación profesional", "task" to "escribe un correo para pedir un día libre a mi jefa",
        "context" to "es para el viernes 20 y ya tengo el trabajo adelantado", "format" to "un correo listo para enviar", "tone" to "formal pero cercano", "limits" to "máximo 120 palabras"),
    "📚 Estudiar" to mapOf("role" to "un profesor paciente", "task" to "explícame la fotosíntesis", "context" to "tengo un examen de biología de 2º de ESO",
        "format" to "pasos numerados y al final 3 preguntas de repaso", "tone" to "sencillo, para un niño de 12 años", "limits" to "sin tecnicismos"),
    "✈️ Viaje" to mapOf("role" to "un guía de viajes local", "task" to "organiza 2 días en Lisboa", "context" to "viajamos en pareja, nos gusta comer bien y caminar, presupuesto medio",
        "format" to "una tabla por día con mañana, tarde y noche", "tone" to "entusiasta", "limits" to "si te falta información, pregúntame antes"),
    "💻 Código" to mapOf("role" to "un programador senior", "task" to "escribe una función en Kotlin que valide un email", "context" to "es para una app Android",
        "format" to "el código y debajo una explicación en 3 viñetas", "tone" to "directo, sin rodeos", "limits" to "sin librerías externas"),
)
