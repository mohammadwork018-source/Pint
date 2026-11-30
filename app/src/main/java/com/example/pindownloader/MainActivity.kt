package com.example.pindownloader

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var tvCount: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val updateCounters = object : Runnable {
        override fun run() { refreshCounters(); handler.postDelayed(this, 1500) }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
            if (id > 0) DownloadQueue.onComplete(id)
        }
    }

    private val jsInject = """
        (function() {
            if (window.__pinHooked) return;
            window.__pinHooked = true;
            function push(type, url) {
                if (!url || url.indexOf('http') !== 0) return;
                try { PinBridge.onMedia(type, url); } catch(e) {}
            }
            function up(u) {
                if (!u || u.indexOf('pinimg.com') === -1) return null;
                return u.replace(/\/\d+x\d*\//, '/originals/');
            }
            function scan() {
                try {
                    document.querySelectorAll('video').forEach(function(v) {
                        var s = v.currentSrc || v.src; if (s) push('videos', s);
                        v.querySelectorAll('source').forEach(function(x) { if (x.src) push('videos', x.src); });
                    });
                    document.querySelectorAll('img').forEach(function(img) {
                        var best = null;
                        if (img.srcset) {
                            var p = img.srcset.split(',');
                            for (var i = 0; i < p.length; i++) {
                                var u = p[i].trim().split(' ')[0];
                                if (u && u.indexOf('pinimg.com') !== -1) best = u;
                            }
                        }
                        if (!best) best = img.currentSrc || img.src;
                        var upg = up(best);
                        if (upg) push('images', upg);
                    });
                } catch(e) {}
            }
            var mo = new MutationObserver(scan);
            mo.observe(document.documentElement, { childList: true, subtree: true });
            scan();
            setInterval(scan, 2000);
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Store.init(this)
        webView = findViewById(R.id.webView)
        tvCount = findViewById(R.id.tvCount)

        if (Build.VERSION.SDK_INT < 29 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            userAgentString = userAgentString?.replace("; wv", "")
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun onMedia(type: String, url: String) { Store.addMedia(type, url) }
        }, "PinBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(jsInject, null)
            }
        }
        webView.webChromeClient = WebChromeClient()
        webView.loadUrl("https://www.pinterest.com/")

        findViewById<Button>(R.id.btnImages).setOnClickListener { downloadType("images") }
        findViewById<Button>(R.id.btnVideos).setOnClickListener { downloadType("videos") }
        findViewById<Button>(R.id.btnAll).setOnClickListener { downloadType("all") }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            Store.clearMedia(null); refreshCounters()
            Toast.makeText(this, "تم مسح القائمة", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnDownloads).setOnClickListener {
            startActivity(Intent(this, DownloadsActivity::class.java))
        }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun downloadType(type: String) {
        Store.flush()
        val items = ArrayList<Pair<String, String>>()
        if (type == "images" || type == "all") {
            Store.getMedia("images").forEach { items.add(it to "image") }
        }
        if (type == "videos" || type == "all") {
            Store.getMedia("videos").forEach { items.add(it to "video") }
        }
        if (items.isEmpty()) {
            Toast.makeText(this, "لا توجد عناصر بعد — مرر أكثر", Toast.LENGTH_SHORT).show()
            return
        }
        DownloadQueue.attach()
        DownloadQueue.enqueue(items)
        Store.clearMedia(null)
        refreshCounters()
        Toast.makeText(this, "بدأ تحميل ${items.size} عنصر", Toast.LENGTH_LONG).show()
    }

    private fun refreshCounters() {
        tvCount.text = "الصور: ${Store.countMedia("images")} | الفيديوهات: ${Store.countMedia("videos")}"
    }

    override fun onResume() {
        super.onResume()
        refreshCounters()
        handler.post(updateCounters)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
        }
    }

    override fun onPause() {
        super.onPause()
        Store.flush()
        handler.removeCallbacks(updateCounters)
        try { unregisterReceiver(receiver) } catch (e: Exception) {}
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}
