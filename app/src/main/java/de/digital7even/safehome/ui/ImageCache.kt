package de.digital7even.safehome.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import de.digital7even.safehome.data.Http
import de.digital7even.safehome.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * Profilbilder der Personen aus Home Assistant (Attribut entity_picture).
 * Geladen mit der Anmeldung der App, verkleinert und im Speicher zwischengespeichert.
 */
object ImageCache {
    private val cache = LruCache<String, Bitmap>(24)
    private val failed = mutableSetOf<String>()
    private val lock = Mutex()

    fun cached(path: String?): Bitmap? = path?.let { cache.get(it) }

    suspend fun load(ctx: Context, path: String?, sizePx: Int = 192): Bitmap? {
        if (path.isNullOrEmpty()) return null
        cache.get(path)?.let { return it }
        if (path in failed) return null
        return lock.withLock {
            cache.get(path) ?: withContext(Dispatchers.IO) {
                val g = ctx.graph
                val base = g.prefs.baseUrl ?: return@withContext null
                val url = if (path.startsWith("http")) path else base + (if (path.startsWith("/")) path else "/$path")
                try {
                    val req = Request.Builder().url(url)
                    // Nur an die eigene Instanz den Zugangsschlüssel mitsenden
                    if (url.startsWith(base)) g.auth.accessToken()?.let { req.header("Authorization", "Bearer $it") }
                    Http.client.newCall(req.build()).execute().use { r ->
                        if (!r.isSuccessful) {
                            failed += path
                            return@withContext null
                        }
                        val bytes = r.body?.bytes() ?: return@withContext null
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        var sample = 1
                        while (opts.outWidth / (sample * 2) >= sizePx && opts.outHeight / (sample * 2) >= sizePx) sample *= 2
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                        bmp?.also { cache.put(path, it) }
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }
}
