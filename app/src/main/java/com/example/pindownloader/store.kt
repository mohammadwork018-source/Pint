package com.example.pindownloader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject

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

    fun addMedia(type: String, url: String) {
        val key = if (type == "videos") K_VIDEOS else K_IMAGES
        val set = cache.getOrPut(key) { mutableSetOf() }
        if (set.add(url)) {
            if (!pendingSave) {
                pendingSave = true
                mainHandler.postDelayed(saveRunnable, 2000)
            }
        }
    }

    fun countMedia(type: String): Int =
        cache[if (type == "videos") K_VIDEOS else K_IMAGES]?.size ?: 0

    fun getMedia(type: String): List<String> =
        cache[if (type == "videos") K_VIDEOS else K_IMAGES]?.toList() ?: emptyList()

    fun clearMedia(type: String?) {
        val c = ctx ?: return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (type == null || type == "images") {
            cache[K_IMAGES]?.clear(); prefs.remove(K_IMAGES)
        }
        if (type == null || type == "videos") {
            cache[K_VIDEOS]?.clear(); prefs.remove(K_VIDEOS)
        }
        prefs.apply()
    }

    private fun loadMedia(key: String): List<String> {
        val c = ctx ?: return emptyList()
        val arr = try {
            JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, "[]"))
        } catch (e: Exception) { JSONArray() }
        val l = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) l.add(arr.getString(i))
        return l
    }

    private fun persistMedia() {
        pendingSave = false
        val c = ctx ?: return
        val editor = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        for ((k, set) in cache) {
            val arr = JSONArray()
            for (u in set) arr.put(u)
            editor.putString(k, arr.toString())
        }
        editor.apply()
    }

    fun flush() {
        mainHandler.removeCallbacks(saveRunnable)
        persistMedia()
    }

    fun getFolder(): String =
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(K_FOLDER, DEFAULT_FOLDER) ?: DEFAULT_FOLDER

    fun setFolder(f: String) {
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(K_FOLDER, f)?.apply()
    }

    fun getConcurrency(): Int =
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getInt(K_CONC, DEFAULT_CONC) ?: DEFAULT_CONC

    fun setConcurrency(n: Int) {
        ctx?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putInt(K_CONC, n)?.apply()
    }

    fun enqueueDownload(url: String, type: String): Long? {
        val c = ctx ?: return null
        return try {
            val dm = c.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val filename = buildFilename(url, type)
            val folder = getFolder()
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(filename)
                .setDescription("Pinterest $type")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "$folder/$filename")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
            val cookies = CookieManager.getInstance().getCookie(url)
            if (!cookies.isNullOrEmpty()) req.addRequestHeader("Cookie", cookies)
            req.addRequestHeader("Referer", "https://www.pinterest.com/")
            req.addRequestHeader("User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36")
            val id = dm.enqueue(req)
            saveDownload(id, url, type)
            id
        } catch (e: Exception) { null }
    }

    private fun buildFilename(url: String, type: String): String {
        val base = url.substringAfterLast('/').substringBefore('?')
        return if (base.contains('.')) "${System.currentTimeMillis()}_$base"
        else "$type-${System.currentTimeMillis()}.${if (type == "video") "mp4" else "jpg"}"
    }

    private fun saveDownload(id: Long, url: String, type: String) {
        val c = ctx ?: return
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString(K_DOWNLOADS, "[]")) } catch (e: Exception) { JSONArray() }
        val o = JSONObject(); o.put("id", id); o.put("url", url); o.put("type", type)
        arr.put(o)
        prefs.edit().putString(K_DOWNLOADS, arr.toString()).apply()
    }

    fun getDownloads(): List<Pair<Long, String>> {
        val c = ctx ?: return emptyList()
        val arr = try {
            JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(K_DOWNLOADS, "[]"))
        } catch (e: Exception) { JSONArray() }
        val list = ArrayList<Pair<Long, String>>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(o.getLong("id") to o.getString("type"))
        }
        return list.reversed()
    }
}
