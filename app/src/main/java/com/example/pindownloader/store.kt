package com.example.pindownloader

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

object Store {
    private const val PREFS = "pin_dl"
    private const val K_IMAGES = "images"
    private const val K_VIDEOS = "videos"
    private const val K_DOWNLOADS = "downloads"
    private const val K_FOLDER = "folder"
    private const val K_CONC = "concurrency"
    private const val DEFAULT_FOLDER = "PinDownloader"
    private const val DEFAULT_CONC = 3

    private var ctx: Context? = null
    private val cache = mutableMapOf<String, MutableSet<String>>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingSave = false
    private val saveRunnable = Runnable { persistMedia() }

    fun init(c: Context) {
        if (ctx == null) {
            ctx = c.applicationContext
            cache[K_IMAGES] = loadMedia(K_IMAGES).toMutableSet()
            cache[K_VIDEOS] = loadMedia(K_VIDEOS).toMutableSet()
        }
    }

    @Synchronized
    fun addMedia(type: String, url: String) {
        if (!isHttpUrl(url)) return
        val key = if (type == "videos") K_VIDEOS else K_IMAGES
        val set = cache.getOrPut(key) { mutableSetOf() }
        if (set.add(url)) scheduleSave()
    }

    fun countMedia(type: String): Int =
        cache[if (type == "videos") K_VIDEOS else K_IMAGES]?.size ?: 0

    @Synchronized
    fun getMedia(type: String): List<String> =
        cache[if (type == "videos") K_VIDEOS else K_IMAGES]?.toList() ?: emptyList()

    @Synchronized
    fun removeMediaItems(items: List<Pair<String, String>>) {
        items.forEach { (url, type) ->
            val key = if (type == "video") K_VIDEOS else K_IMAGES
            cache[key]?.remove(url)
        }
        scheduleSave()
    }

    fun clearMedia(type: String?) {
        val c = ctx ?: return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (type == null || type == "images") {
            cache[K_IMAGES]?.clear()
            prefs.remove(K_IMAGES)
        }
        if (type == null || type == "videos") {
            cache[K_VIDEOS]?.clear()
            prefs.remove(K_VIDEOS)
        }
        prefs.apply()
    }

    private fun loadMedia(key: String): List<String> {
        val c = ctx ?: return emptyList()
        val arr = try {
            JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, "[]"))
        } catch (_: Exception) { JSONArray() }
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val value = arr.optString(i)
            if (isHttpUrl(value)) list.add(value)
        }
        return list
    }

    private fun scheduleSave() {
        if (!pendingSave) {
            pendingSave = true
            mainHandler.postDelayed(saveRunnable, 700)
        }
    }

    @Synchronized
    private fun persistMedia() {
        pendingSave = false
        val c = ctx ?: return
        val editor = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        for ((key, set) in cache) {
            val arr = JSONArray()
            set.forEach { arr.put(it) }
            editor.putString(key, arr.toString())
        }
        editor.apply()
    }

    fun flush() {
        mainHandler.removeCallbacks(saveRunnable)
        persistMedia()
    }

    fun getFolder(): String =
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(K_FOLDER, DEFAULT_FOLDER) ?: DEFAULT_FOLDER

    fun setFolder(folder: String) {
        val safe = folder.replace(Regex("[^a-zA-Z0-9 _-]"), "_").trim().take(50)
            .ifEmpty { DEFAULT_FOLDER }
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putString(K_FOLDER, safe)?.apply()
    }

    fun getConcurrency(): Int =
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getInt(K_CONC, DEFAULT_CONC) ?: DEFAULT_CONC

    fun setConcurrency(n: Int) {
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()
            ?.putInt(K_CONC, n.coerceIn(1, 10))?.apply()
    }

    private fun isHttpUrl(value: String): Boolean {
        return try {
            val uri = Uri.parse(value)
            (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Exception) { false }
    }

    fun enqueueDownload(url: String, type: String): Long? {
        val c = ctx ?: return null
        if (!isHttpUrl(url)) return null

        return try {
            val dm = c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val filename = buildFilename(url, type)
            val folder = getFolder()
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle(filename)
                .setDescription("Pinterest ${if (type == "video") "video" else "image"}")
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS, "$folder/$filename"
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val cookies = try { CookieManager.getInstance().getCookie(url) } catch (_: Exception) { null }
            if (!cookies.isNullOrEmpty()) request.addRequestHeader("Cookie", cookies)
            request.addRequestHeader("Referer", "https://www.pinterest.com/")
            request.addRequestHeader(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
            )
            request.addRequestHeader("Accept", "*/*")

            val id = dm.enqueue(request)
            saveDownload(id, url, type)
            id
        } catch (_: Exception) {
            null
        }
    }

    private fun buildFilename(url: String, type: String): String {
        val rawPath = Uri.parse(url).lastPathSegment.orEmpty()
        val decoded = try { URLDecoder.decode(rawPath, "UTF-8") } catch (_: Exception) { rawPath }
        val cleaned = decoded.replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(100)
        val hasExtension = cleaned.contains('.') && cleaned.substringAfterLast('.').length in 2..5
        val extension = if (type == "video") "mp4" else "jpg"
        val base = if (hasExtension) cleaned else "${cleaned.ifBlank { type }}.$extension"
        return "${System.currentTimeMillis()}_$base"
    }

    private fun saveDownload(id: Long, url: String, type: String) {
        val c = ctx ?: return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString(K_DOWNLOADS, "[]")) } catch (_: Exception) { JSONArray() }
        val obj = JSONObject().apply {
            put("id", id)
            put("url", url)
            put("type", type)
            put("createdAt", System.currentTimeMillis())
        }
        arr.put(obj)
        prefs.edit().putString(K_DOWNLOADS, arr.toString()).apply()
    }

    fun getDownloads(): List<Pair<Long, String>> {
        val c = ctx ?: return emptyList()
        val arr = try {
            JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_DOWNLOADS, "[]"))
        } catch (_: Exception) { JSONArray() }
        val list = ArrayList<Pair<Long, String>>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", -1L)
            if (id > 0) list.add(id to obj.optString("type", "image"))
        }
        return list.reversed()
    }

    fun retryDownload(id: Long): Long? {
        val c = ctx ?: return null
        val arr = try {
            JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_DOWNLOADS, "[]"))
        } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optLong("id") == id) {
                val url = obj.optString("url")
                val type = obj.optString("type", "image")
                return enqueueDownload(url, type)
            }
        }
        return null
    }

    fun openDownload(id: Long, type: String) {
        val c = ctx ?: return
        try {
            val dm = c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val uri = dm.getUriForDownloadedFile(id)
            if (uri == null) {
                Toast.makeText(c, "الملف غير متاح للفتح", Toast.LENGTH_SHORT).show()
                return
            }
            val mime = c.contentResolver.getType(uri)
                ?: if (type == "video") "video/*" else "image/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(c, "لا يوجد تطبيق مناسب لفتح هذا الملف", Toast.LENGTH_SHORT).show()
        }
    }
}
