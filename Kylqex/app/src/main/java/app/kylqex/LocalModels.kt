package app.kylqex

import android.content.ContentResolver
import android.net.Uri
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.file.Files

internal data class LocalModelFile(val uri: Uri, val name: String, val size: Long?)

@RequiresApi(30)
internal suspend fun StorageManager.findSharedLocalModels(): List<LocalModelFile> {
    val context = currentCoroutineContext()
    val roots = storageVolumes.mapNotNull { volume ->
        volume.directory?.takeIf {
            volume.state == Environment.MEDIA_MOUNTED || volume.state == Environment.MEDIA_MOUNTED_READ_ONLY
        }
    }.distinct()
    return roots.flatMap { root ->
        val protected = setOf(File(root, "Android/data"), File(root, "Android/obb"))
        root.walkTopDown().onEnter { directory ->
            context.ensureActive()
            directory !in protected && !Files.isSymbolicLink(directory.toPath())
        }.mapNotNull { file ->
            context.ensureActive()
            if (file.extension.equals("litertlm", ignoreCase = true) && file.isFile &&
                !Files.isSymbolicLink(file.toPath()) && file.canRead() && file.length() > 0) {
                LocalModelFile(Uri.fromFile(file), file.name, file.length())
            } else null
        }.toList()
    }.sortedBy { it.name.lowercase() }
}

internal fun ContentResolver.localModelFile(uri: Uri): LocalModelFile? =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
        if (!it.moveToFirst()) return@use null
        val name = it.getString(0) ?: return@use null
        if (!name.endsWith(".litertlm", ignoreCase = true)) return@use null
        LocalModelFile(uri, name, if (it.isNull(1)) null else it.getLong(1))
    }

internal suspend fun ContentResolver.findLocalModels(tree: Uri): List<LocalModelFile> {
    val pending = ArrayDeque<String>()
    pending.add(DocumentsContract.getTreeDocumentId(tree))
    val visited = mutableSetOf<String>()
    val found = mutableListOf<LocalModelFile>()
    val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val parent = pending.removeFirst()
        if (!visited.add(parent)) continue
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        checkNotNull(query(children, columns, null, null, null)).use { cursor ->
            while (cursor.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val id = cursor.getString(0)
                val name = cursor.getString(1).orEmpty()
                if (cursor.getString(2) == Document.MIME_TYPE_DIR) {
                    pending.add(id)
                } else if (name.endsWith(".litertlm", ignoreCase = true)) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    found.add(LocalModelFile(uri, name, if (cursor.isNull(3)) null else cursor.getLong(3)))
                }
            }
        }
    }
    return found.distinctBy { it.uri }.sortedBy { it.name.lowercase() }
}
