package app.kylqex

import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.content.edit
import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.TimeUnit

/** Programa las tareas de fondo (idempotente: se puede llamar en cada arranque). */
fun scheduleMaintenance(ctx: Context) {
    val wm = WorkManager.getInstance(ctx)
    wm.enqueueUniquePeriodicWork("cleanup", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresDeviceIdle(true).build()).build())
    wm.enqueueUniquePeriodicWork("updates", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresBatteryNotLow(true).build()).build())
}

// ---------- limpieza nocturna ----------

/** Archivos de [files] que no usa nadie y tienen más de un día (lo reciente puede ser un adjunto sin enviar). */
fun orphanFiles(files: List<File>, referenced: Set<String>, now: Long = System.currentTimeMillis()): List<File> =
    files.filter { it.isFile && it.path !in referenced && now - it.lastModified() > 86_400_000L }

/** Una caché de modelo compilado se conserva si se usó en estos días. */
private const val CACHE_KEEP_MS = 3 * 86_400_000L

/** Borra todo lo que se puede regenerar. Nunca toca modelos completos ni descargas en curso. */
fun cleanup(ctx: Context): Long {
    val store = Store(ctx)
    var freed = 0L
    fun del(f: File) { val n = if (f.isDirectory) f.walk().sumOf { it.length() } else f.length(); if (f.deleteRecursively()) freed += n }

    // 1. Cachés de modelos compilados sin tocar desde hace varios días. Las recientes se conservan para no
    // recompilar el modelo que el usuario está usando (es un criterio de antigüedad, no lo sabe exactamente).
    val now = System.currentTimeMillis()
    ctx.cacheDir.listFiles()?.filter { now - it.lastModified() > CACHE_KEEP_MS }?.forEach(::del)
    // 2. Imágenes, documentos y audios que ya no usa ningún chat.
    val used = store.chats().flatMap { c -> c.messages.flatMap { listOfNotNull(it.image, it.doc, it.audio) } }.toSet()
    listOf("images", "docs", "audio").forEach { d -> orphanFiles(File(ctx.filesDir, d).listFiles().orEmpty().toList(), used).forEach(::del) }
    orphanFiles(ctx.filesDir.walk().filter { it.isFile && it.name.endsWith(".tmp") }.toList(), emptySet()).forEach(::del)
    // 3. Descargas a medias: archivos de modelos sin terminar y sin descarga activa.
    val prefs = store.prefs
    val catalog = ((store.catalog() ?: MODELS) + IMAGE_MODEL).groupBy { it.file }
    ctx.getExternalFilesDir("models")?.let { dir ->
        val stale = orphanFiles(dir.walk().filter(File::isFile).toList(), emptySet())
        stale.forEach { file ->
            val name = file.relativeTo(dir).invariantSeparatorsPath
            val update = name.endsWith(".update")
            val models = catalog[name.removeSuffix(".update")] ?: return@forEach
            val inUse = models.any { m ->
                if (update) prefs.contains("upd_${m.id}")
                else prefs.getBoolean("ok_${m.id}", false) || prefs.contains("dl_${m.id}")
            }
            if (!inUse) del(file)
        }
    }
    prefs.edit { putLong("cleaned_at", System.currentTimeMillis()); putLong("cleaned_bytes", freed) }
    return freed
}

class CleanupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { cleanup(applicationContext); return Result.success() }
}

// ---------- actualizaciones: modelos y la propia app ----------

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val store = Store(ctx)
        val dl = Downloads(ctx, store.prefs)
        // Catálogo (una vez por semana) y versiones nuevas de los modelos descargados.
        if (store.catalog()?.any { it.downloads != null } != true || store.catalogAge() > 7 * 86_400_000L) refreshModelCatalog()?.let { found ->
            val kept = (store.catalog() ?: MODELS).filter { m ->
                (dl.downloaded(m) || dl.activeId(m) != null) && found.none { it.id == m.id }
            }
            store.saveCatalog(found + kept.map { it.copy(downloads = 0) })
        }
        (store.catalog() ?: MODELS).filter { it.id != IMAGE_MODEL.id && dl.hasUpdate(it) && !dl.updating(it) }.forEach { dl.startUpdate(it) }
        AppUpdater(ctx).check()
        return Result.success()
    }
}

/** Repositorio donde se publican las versiones de Kylqex (etiqueta v<versionCode>, con el .apk adjunto). */
const val RELEASES_URL = "https://api.github.com/repos/xilefvm/ANDROID/releases/latest"
private const val RELEASE_ASSET = "Kylqex.apk"

/** (versionCode, url del APK) si la última versión publicada es más nueva que [current]. */
fun newerRelease(json: String, current: Int): Pair<Int, String>? = runCatching {
    val o = Json.parseToJsonElement(json).jsonObject
    val tag = o["tag_name"]!!.jsonPrimitive.content
    val code = tag.takeIf { it.startsWith("v") }?.drop(1)?.toIntOrNull() ?: return null
    val expected = "https://github.com/xilefvm/ANDROID/releases/download/v$code/$RELEASE_ASSET"
    val apk = o["assets"]!!.jsonArray.map { it.jsonObject }.firstOrNull { it["name"]?.jsonPrimitive?.content == RELEASE_ASSET }
        ?.get("browser_download_url")?.jsonPrimitive?.content ?: return null
    (code to apk).takeIf { code > current && apk == expected }
}.getOrNull()

/**
 * Descarga la versión nueva con DownloadManager y la instala con PackageInstaller: Android pide confirmación
 * y solo acepta un APK firmado con la misma clave que la app instalada.
 */
class AppUpdater(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("kylqex", Context.MODE_PRIVATE)
    private val dm = ctx.getSystemService(DownloadManager::class.java)
    private val apk get() = File(ctx.getExternalFilesDir("updates"), RELEASE_ASSET)
    private val current get() = ctx.packageManager.getPackageInfo(ctx.packageName, 0).longVersionCode.toInt()

    suspend fun check() {
        val (code, url) = httpText(RELEASES_URL)?.let { newerRelease(it, current) } ?: return
        val previousId = prefs.getLong("app_update_dl", -1)
        val previousStatus = downloadStatus(previousId)
        if (prefs.getInt("app_update_code", 0) == code && previousStatus != null &&
            previousStatus != DownloadManager.STATUS_FAILED &&
            (previousStatus != DownloadManager.STATUS_SUCCESSFUL || apk.isFile)) return
        if (previousId >= 0) dm.remove(previousId)
        apk.delete()
        val id = dm.enqueue(DownloadManager.Request(url.toUri())
            .setTitle(AppLanguage.localizedContext(ctx).getString(R.string.update_ready))
            .setDestinationInExternalFilesDir(ctx, "updates", RELEASE_ASSET))
        prefs.edit { putInt("app_update_code", code); putLong("app_update_dl", id) }
    }

    /** Hay un APK nuevo descargado y listo para instalar. */
    val ready: Boolean get() {
        val id = prefs.getLong("app_update_dl", -1)
        if (id < 0 || prefs.getInt("app_update_code", 0) <= current) return false
        return downloadStatus(id) == DownloadManager.STATUS_SUCCESSFUL && apk.isFile
    }

    private fun downloadStatus(id: Long): Int? {
        if (id < 0) return null
        return dm.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
        }
    }

    fun install() {
        check(ready)
        val archive = requireNotNull(ctx.packageManager.getPackageArchiveInfo(apk.path, 0))
        require(archive.packageName == ctx.packageName &&
            archive.longVersionCode == prefs.getInt("app_update_code", 0).toLong())
        val installer = ctx.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        installer.openSession(id).use { s ->
            s.openWrite(RELEASE_ASSET, 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
            val done = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallResult::class.java),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(done.intentSender)
        }
    }
}

/** Android pide al usuario que confirme la instalación. */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                ?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}
