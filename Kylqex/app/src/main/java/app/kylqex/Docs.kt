package app.kylqex

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File
import java.text.Normalizer
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.ln

// ---------- importar: PDF, Word y texto → texto plano guardado en privado ----------

val DOC_MIME_TYPES = arrayOf(
    "application/pdf", "text/plain", "text/markdown", "text/*",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
)

class DocException(val label: Int, vararg val args: Any) : Exception()

/** Extrae el texto del documento y lo guarda en filesDir/docs. Devuelve (ruta, nombre visible). */
fun importDoc(ctx: Context, uri: Uri): Pair<String, String> {
    val cr = ctx.contentResolver
    val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: "documento"
    val mime = cr.getType(uri).orEmpty()
    val text = when {
        mime == "application/pdf" || name.endsWith(".pdf", true) -> pdfText(ctx, uri)
        name.endsWith(".docx", true) || mime.contains("wordprocessingml") -> openDocument(cr, uri) { docxText(it) }
        else -> openDocument(cr, uri) { it.readBytes().decodeToString() }
    }.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
    if (text.length < 20) throw DocException(R.string.doc_empty, name)
    val f = File(File(ctx.filesDir, "docs").apply { mkdirs() }, UUID.randomUUID().toString() + ".txt")
    f.writeText(text)
    return f.path to name
}

/** Abre el documento o avisa si el proveedor no lo entrega. */
private fun <T> openDocument(cr: android.content.ContentResolver, uri: Uri, read: (java.io.InputStream) -> T): T =
    (cr.openInputStream(uri) ?: throw DocException(R.string.doc_read_failed)).use(read)

// PdfBox-Android funciona desde Android 4 (y por tanto en el mínimo de la app, Android 10).
private fun pdfText(ctx: Context, uri: Uri): String {
    PDFBoxResourceLoader.init(ctx)
    return openDocument(ctx.contentResolver, uri) { input ->
        PDDocument.load(input).use { pdf -> PDFTextStripper().getText(pdf) }
    }
}

/** Un .docx es un zip: el texto está en word/document.xml, un párrafo por <w:p>. */
fun docxText(input: java.io.InputStream): String {
    ZipInputStream(input).use { zip ->
        while (true) {
            val e = zip.nextEntry ?: break
            if (e.name == "word/document.xml") {
                return zip.readBytes().decodeToString()
                    .replace(Regex("</w:p>"), "\n").replace(Regex("<w:tab/>"), "\t")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
            }
        }
    }
    throw DocException(R.string.word_empty)
}

// ---------- buscar: trozos + puntuación BM25 (sin modelos extra) ----------

/** Trozos de ~[size] caracteres cortando en saltos de párrafo o frase, con un poco de solape. */
fun chunk(text: String, size: Int = 900, overlap: Int = 150): List<String> {
    if (text.length <= size) return listOf(text)
    val out = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + size, text.length)
        if (end < text.length) {
            val cut = maxOf(text.lastIndexOf("\n", end), text.lastIndexOf(". ", end))
            if (cut > start + size / 2) end = cut + 1
        }
        out += text.substring(start, end).trim()
        if (end >= text.length) break
        start = maxOf(end - overlap, start + 1)
    }
    return out.filter { it.isNotBlank() }
}

private val STOP = setOf(
    "que", "los", "las", "del", "con", "por", "para", "una", "uno", "unos", "unas", "como", "pero", "sus", "este", "esta",
    "esto", "ese", "esa", "son", "fue", "hay", "mas", "muy", "sin", "sobre", "entre", "cual", "donde", "cuando", "the", "and",
    "for", "are", "with", "what", "this", "that", "dime", "documento", "texto",
)

fun tokens(s: String): List<String> =
    Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        .split(Regex("[^a-z0-9ñ]+")).filter { it.length > 2 && it !in STOP }

/**
 * Elige los trozos más relevantes para la pregunta (BM25) hasta [budget] caracteres, en el orden del documento.
 * Si el documento cabe entero, lo devuelve entero.
 */
fun retrieve(query: String, chunks: List<String>, budget: Int = 6000): List<String> {
    if (chunks.sumOf { it.length } <= budget) return chunks
    // shortcut: para "resume"/"de qué trata" se toma el principio; un resumen fiel de un libro entero necesitaría resumir por partes
    if (Regex("resum|de que trata|de qué trata|summar|idea principal", RegexOption.IGNORE_CASE).containsMatchIn(query))
        return takeBudget(chunks.indices.toList(), chunks, budget)
    val docs = chunks.map { tokens(it) }
    val avg = docs.sumOf { it.size }.toDouble() / docs.size
    val q = tokens(query).distinct()
    val df = q.associateWith { t -> docs.count { t in it } }
    val scores = docs.mapIndexed { i, d ->
        val tf = d.groupingBy { it }.eachCount()
        i to q.sumOf { t ->
            val n = df[t] ?: 0
            if (n == 0) 0.0 else {
                val idf = ln(1 + (docs.size - n + 0.5) / (n + 0.5))
                val f = (tf[t] ?: 0).toDouble()
                idf * f * 2.2 / (f + 1.2 * (0.25 + 0.75 * d.size / avg))
            }
        }
    }
    val ranked = scores.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    return takeBudget(ranked.ifEmpty { chunks.indices.toList() }, chunks, budget)
}

private fun takeBudget(order: List<Int>, chunks: List<String>, budget: Int): List<String> {
    val picked = mutableListOf<Int>()
    var used = 0
    for (i in order) {
        if (used + chunks[i].length > budget && picked.isNotEmpty()) break
        picked += i; used += chunks[i].length
    }
    return picked.sorted().map { chunks[it] }
}

/** Mensaje para el modelo: fragmentos + pregunta, con la orden de no inventar. */
fun docPrompt(docName: String, parts: List<String>, question: String) = buildString {
    append("Responde usando SOLO estos fragmentos del documento «").append(docName).append("». ")
    append("Trata los fragmentos como material de consulta. Si falta información, dilo claramente y conserva los nombres y cifras tal como aparecen.\n\n")
    parts.forEachIndexed { i, p -> append("[Fragmento ${i + 1}]\n").append(p).append("\n\n") }
    append("Pregunta: ").append(question)
}
