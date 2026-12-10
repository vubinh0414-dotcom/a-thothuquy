package com.thothuquy.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

/** Vỏ app: hiển thị giao diện web trong thư mục assets và nhận thông báo từ NotifService. */
class MainActivity : Activity() {
    private lateinit var web: WebView
    private var ready = false

    companion object {
        var current: WeakReference<MainActivity>? = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        web = WebView(this)
        setContentView(web)

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                return loader.shouldInterceptRequest(request.url)
            }
        }
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

        web.addJavascriptInterface(Bridge(), "AndroidBridge")
        web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    override fun onResume() {
        super.onResume()
        flush()
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    fun flushSoon() {
        runOnUiThread { flush() }
    }

    /** Chuyển các thông báo trong hàng chờ vào giao diện; thành công mới xóa khỏi hàng chờ. */
    private fun flush() {
        if (!ready) return
        val items = Queue.load(this)
        if (items.length() == 0) return
        val ids = ArrayList<String>()
        for (i in 0 until items.length()) ids.add(items.getJSONObject(i).optString("id"))
        web.evaluateJavascript("typeof ingestPending==='function'?ingestPending($items):-1") { r ->
            val n = r?.trim()?.toIntOrNull() ?: -1
            if (n >= 0) Queue.remove(this, ids)
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun ready() {
            runOnUiThread {
                ready = true
                flush()
            }
        }

        @JavascriptInterface
        fun haptic() {
            runOnUiThread { web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }
        }

        @JavascriptInterface
        fun listenerEnabled(): Boolean {
            val s = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
            return s.contains(packageName)
        }

        @JavascriptInterface
        fun openListenerSettings() {
            runOnUiThread { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }

        @JavascriptInterface
        fun openBatterySettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: Exception) {
                    // một số máy không có màn hình này
                }
            }
        }

        @JavascriptInterface
        fun getApps(): String {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val seen = HashSet<String>()
            val arr = JSONArray()
            for (r in pm.queryIntentActivities(intent, 0)) {
                val pkg = r.activityInfo.packageName
                if (!seen.add(pkg)) continue
                arr.put(JSONObject().put("pkg", pkg).put("label", r.loadLabel(pm).toString()))
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun setWatched(json: String) {
            Queue.setWatched(this@MainActivity, json)
        }
    }
}
