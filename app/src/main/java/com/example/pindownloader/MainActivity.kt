package com.example.pindownloader

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import java.util.concurrent.Executors
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var tvCount: TextView
    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val updateCounters = object : Runnable {
        override fun run() { refreshCounters(); handler.postDelayed(this, 1500) }
    }



    private val jsInject = """
        (function() {
            if (window.__pinHooked) return;
            window.__pinHooked = true;

            function push(type, url) {
                if (!url || !/^https?:\/\//i.test(url)) return;
                try { PinBridge.onMedia(type, url); } catch(e) {}
            }

            function bestImageUrl(img) {
                var candidates = [];
                if (img.srcset) {
                    img.srcset.split(',').forEach(function(part) {
                        var bits = part.trim().split(/\s+/);
                        if (bits[0]) {
                            var width = parseInt((bits[1] || '').replace('w',''), 10) || 0;
                            candidates.push({url: bits[0], width: width});
                        }
                    });
                }
                ['currentSrc', 'src', 'data-src', 'data-original', 'data-lazy-src'].forEach(function(key) {
                    var value = img[key] || (img.getAttribute && img.getAttribute(key));
                    if (value) candidates.push({url: value, width: 0});
                });
                candidates = candidates.filter(function(c) {
                    return c.url && c.url.indexOf('pinimg.com') !== -1;
                });
                candidates.sort(function(a,b) { return b.width - a.width; });
                return candidates.length ? candidates[0].url : null;
            }

            function originalImage(url) {
                if (!url || url.indexOf('pinimg.com') === -1) return url;
                return url.replace(/\/\d+x\d*\//, '/originals/');
            }

            function scan() {
                try {
                    document.querySelectorAll('video').forEach(function(video) {
                        [video.currentSrc, video.src, video.getAttribute('data-src')].forEach(function(u) {
                            if (u) push('videos', u);
                        });
                        video.querySelectorAll('source').forEach(function(source) {
                            var u = source.src || source.getAttribute('data-src');
                            if (u) push('videos', u);
                        });
                        if (video.poster) push('images', originalImage(video.poster));
                    });

                    document.querySelectorAll('img').forEach(function(img) {
                        var u = bestImageUrl(img);
                        if (u) push('images', originalImage(u));
                    });
                } catch(e) {}
            }

            var scanTimer = null;
            function scheduleScan() {
                if (scanTimer) return;
                scanTimer = setTimeout(function() {
                    scanTimer = null;
                    scan();
                }, 250);
            }

            try {
                var observer = new MutationObserver(scheduleScan);
                observer.observe(document.documentElement, {
                    childList: true, subtree: true, attributes: true,
                    attributeFilter: ['src', 'srcset', 'data-src', 'poster']
                });
            } catch(e) {}

            window.addEventListener('scroll', scheduleScan, {passive:true});
            window.addEventListener('load', scheduleScan);
            scan();
            setInterval(scan, 2500);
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
            Toast.makeText(this, "لا توجد عناصر مكتشفة — مرر الصفحة أكثر", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "جارٍ إرسال ${items.size} عنصر إلى مدير تنزيلات Android…", Toast.LENGTH_SHORT).show()
        downloadExecutor.execute {
            val result = DownloadQueue.enqueue(items)
            runOnUiThread {
                Store.removeMediaItems(result.acceptedItems)
                Store.flush()
                refreshCounters()
                val message = if (result.failedCount == 0) {
                    "تمت إضافة ${result.acceptedCount} عنصر إلى التنزيلات"
                } else {
                    "أُضيف ${result.acceptedCount} عنصر، وتعذر بدء ${result.failedCount} — بقيت في القائمة"
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshCounters() {
        tvCount.text = "الصور: ${Store.countMedia("images")} | الفيديوهات: ${Store.countMedia("videos")}"
    }

    override fun onResume() {
        super.onResume()
        refreshCounters()
        handler.post(updateCounters)
    }

    override fun onPause() {
        super.onPause()
        Store.flush()
        handler.removeCallbacks(updateCounters)
    }

    override fun onDestroy() {
        downloadExecutor.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}
