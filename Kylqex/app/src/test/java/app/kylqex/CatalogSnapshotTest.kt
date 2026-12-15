package app.kylqex

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CatalogSnapshotTest {
    @Test
    fun exportCatalog() = runBlocking {
        val output = System.getenv("KYLQEX_CATALOG_OUTPUT").orEmpty()
        assumeTrue(output.isNotBlank())
        val models = requireNotNull(discoverModels()) { "No se pudo consultar Hugging Face" }
        val json = Json { prettyPrint = true }
        val serialized = json.encodeToString(models.sortedBy { it.id })
        val checked = requireNotNull(parsePublishedCatalog(serialized)) { "El catálogo no contiene modelos de chat válidos" }
        val file = File(output)
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(checked) + "\n")
    }
}
