package com.example.pindownloader

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class DownloadsActivity : AppCompatActivity() {
    private lateinit var adapter: DownloadAdapter
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() { load(); handler.postDelayed(this, 800) }
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            if (id > 0) DownloadQueue.onComplete(id)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_downloads)
        Store.init(this)
        val rv = findViewById<RecyclerView>(R.id.recycler)
        adapter = DownloadAdapter()
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = adapter
    }

    private fun load() {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val list = ArrayList<DownloadItem>()
        for ((id, type) in Store.getDownloads()) {
            val c = dm.query(DownloadManager.Query().setFilterById(id)) ?: continue
            if (c.moveToFirst()) {
                val title = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) ?: ""
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                list.add(DownloadItem(id, title, type, status, total, done))
            }
            c.close()
        }
        adapter.submit(list)
    }

    override fun onResume() {
        super.onResume()
        handler.post(refresh)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refresh)
        try { unregisterReceiver(receiver) } catch (e: Exception) {}
    }
}
