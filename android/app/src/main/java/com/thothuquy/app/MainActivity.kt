package com.thothuquy.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.HapticFeedbackConstants
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class MainActivity : Activity() {

    private lateinit var web: WebView
    private var chooser: ValueCallback<Array<Uri>>? = null
    private var pendingExport: String? = null

    companion object {
        @Volatile
        var current: MainActivity? = null
        const val HOST = "appassets.androidplatform.net"
        private const val REQ_FILE = 1
        private const val REQ_SAVE = 2
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this

        web = WebView(this)
        web.setBackgroundColor(getColor(R.color.bg))
        web.overScrollMode = View.OVER_SCROLL_NEVER
        setContentView(web)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.textZoom = 100
        s.setSupportZoom(false)
        s.builtInZoomControls = false

        web.addJavascriptInterface(JsBridge(), "AndroidBridge")

        // Phục vụ file giao diện trong assets qua https://appassets.androidplatform.net/ để có localStorage / fetch bình thường.
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val u = request?.url ?: return null
                if (u.scheme == "https" && u.host == HOST) {
                    var path = u.path ?: "/"
                    if (path == "/" || path.isEmpty()) path = "/index.html"
                    return try {
                        WebResourceResponse(mime(path), "utf-8", assets.open(path.removePrefix("/")))
                    } catch (e: Exception) {
                        WebResourceResponse(
                            "text/plain", "utf-8", 404, "Not Found",
                            HashMap<String, String>(), ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                if (u.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, u))
                } catch (e: Exception) {
                }
                return true
            }
        }

        // WebView mặc định không hiện alert / confirm / prompt và không mở được ô chọn file: làm lại ở đây.
        web.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(
                view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?
            ): Boolean {
                val et = EditText(this@MainActivity)
                et.setText(defaultValue ?: "")
                AlertDialog.Builder(this@MainActivity)
                    .setMessage(message)
                    .setView(et)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm(et.text.toString()) }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?
            ): Boolean {
                if (callback == null || params == null) return false
                chooser?.onReceiveValue(null)
                chooser = callback
                return try {
                    startActivityForResult(params.createIntent(), REQ_FILE)
                    true
                } catch (e: Exception) {
                    chooser = null
                    callback.onReceiveValue(null)
                    false
                }
            }
        }

        web.loadUrl("https://$HOST/index.html")
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        flush()
        web.evaluateJavascript("typeof onAppActive==='function'?onAppActive():0", null)
        web.evaluateJavascript("typeof onAppState==='function'?onAppState('active'):0", null)
        // Nếu hệ thống đã ngắt kết nối nghe thông báo thì xin kết nối lại.
        try {
            if (isListenerEnabled()) {
                NotificationListenerService.requestRebind(ComponentName(this, NotifService::class.java))
            }
        } catch (e: Exception) {
        }
    }

    override fun onPause() {
        web.evaluateJavascript("typeof onAppState==='function'?onAppState('inactive'):0", null)
        super.onPause()
    }

    private fun authReply(ok: Boolean, err: String?) {
        val e = if (err == null) "null" else "'$err'"
        web.evaluateJavascript("typeof onAuth==='function'?onAuth($ok,$e):0", null)
    }

    /** Có vân tay / khuôn mặt đã đăng ký không. */
    private fun canBiometric(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 30) {
                val bm = getSystemService(BiometricManager::class.java)
                bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_FINGERPRINT) ||
                    packageManager.hasSystemFeature("android.hardware.biometrics.face")
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun startBiometric(reason: String) {
        if (!canBiometric()) {
            authReply(false, "unavailable")
            return
        }
        try {
            val cb = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    authReply(true, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    authReply(false, null)
                }
            }
            val b = BiometricPrompt.Builder(this)
                .setTitle("Thỏ thủ quỹ")
                .setSubtitle(reason)
            if (Build.VERSION.SDK_INT >= 30) {
                b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            }
            b.setNegativeButton("Nhập mã PIN", mainExecutor) { _, _ -> authReply(false, null) }
            b.build().authenticate(CancellationSignal(), mainExecutor, cb)
        } catch (e: Exception) {
            authReply(false, "unavailable")
        }
    }

    override fun onDestroy() {
        if (current === this) current = null
        web.destroy()
        super.onDestroy()
    }

    // Nút Back: đóng hộp thoại đang mở, rồi về tab đầu, rồi mới thu app xuống nền.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        val js = "(function(){var m=document.getElementById('md');" +
            "if(m&&m.style.display==='flex'){closeMd();return 1}" +
            "if(typeof tab!=='undefined'&&tab!=='home'){go('home');return 1}return 0})()"
        web.evaluateJavascript(js) { r ->
            if (r == null || r.trim() == "0" || r.trim() == "null") moveTaskToBack(true)
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            chooser = null
        } else if (requestCode == REQ_SAVE) {
            val uri = data?.data
            val text = pendingExport
            pendingExport = null
            if (resultCode == RESULT_OK && uri != null && text != null) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    Toast.makeText(this, "Đã lưu file backup", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Không lưu được file", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // ===== Ảnh chia sẻ: đọc chữ trong ảnh rồi cho vào hàng chờ như một thông báo =====

    @Suppress("DEPRECATION")
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val uris = ArrayList<Uri>()
        if (i.action == Intent.ACTION_SEND) {
            val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (u != null) uris.add(u)
        } else if (i.action == Intent.ACTION_SEND_MULTIPLE) {
            val l = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            if (l != null) uris.addAll(l)
        }
        if (uris.isEmpty()) return
        setIntent(Intent()) // tránh xử lý lại khi activity được tạo lại
        readImages(uris)
    }

    private fun readImages(uris: List<Uri>) {
        Toast.makeText(this, "Đang đọc chữ trong ảnh…", Toast.LENGTH_SHORT).show()
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var left = uris.size
        var ok = 0
        var dup = 0
        for (u in uris) {
            try {
                val img = InputImage.fromFilePath(this, u)
                rec.process(img)
                    .addOnSuccessListener { r ->
                        val t = r.text.trim()
                        if (t.isNotEmpty()) {
                            if (PendingStore.appendImage(this, t)) ok++ else dup++
                        }
                    }
                    .addOnCompleteListener {
                        left--
                        if (left == 0) {
                            rec.close()
                            finishImages(ok, dup, uris.size)
                        }
                    }
            } catch (e: Exception) {
                left--
                if (left == 0) {
                    rec.close()
                    finishImages(ok, dup, uris.size)
                }
            }
        }
    }

    private fun finishImages(ok: Int, dup: Int, total: Int) {
        val msg = when {
            ok > 0 && dup > 0 -> "Đã nhận $ok/$total ảnh, bỏ qua $dup ảnh vừa gửi trong 10 phút qua"
            ok > 0 -> "Đã nhận $ok/$total ảnh"
            dup > 0 -> "Ảnh này vừa được gửi trong 10 phút qua nên bỏ qua"
            else -> "Không đọc được chữ trong ảnh"
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        flush()
    }

    // ===== Chuyển hàng chờ vào giao diện =====

    /** Chuyển các tin trong hàng chờ vào giao diện; chuyển thành công rồi mới xóa khỏi hàng chờ. */
    fun flush() {
        val arr = PendingStore.load(this)
        if (arr.length() == 0) return
        val ids = HashSet<String>()
        for (i in 0 until arr.length()) ids.add(arr.getJSONObject(i).optString("id"))
        val js = "typeof ingestPending==='function'?ingestPending(" + arr.toString() + "):-1"
        web.evaluateJavascript(js) { r ->
            val n = r?.trim()?.toIntOrNull() ?: -1
            if (n >= 0) PendingStore.remove(this, ids)
        }
    }

    private fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        for (part in flat.split(":")) {
            val cn = ComponentName.unflattenFromString(part)
            if (cn != null && cn.packageName == packageName) return true
        }
        return false
    }

    private fun mime(p: String): String {
        return when {
            p.endsWith(".html") -> "text/html"
            p.endsWith(".js") -> "text/javascript"
            p.endsWith(".json") -> "application/json"
            p.endsWith(".css") -> "text/css"
            p.endsWith(".png") -> "image/png"
            p.endsWith(".svg") -> "image/svg+xml"
            else -> "application/octet-stream"
        }
    }

    /** Các hàm giao diện web gọi qua window.AndroidBridge. */
    inner class JsBridge {
        @JavascriptInterface
        fun listenerEnabled(): Boolean = isListenerEnabled()

        @JavascriptInterface
        fun openListenerSettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (e: Exception) {
                }
            }
        }

        @JavascriptInterface
        fun openBatterySettings() {
            runOnUiThread {
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: Exception) {
                    try {
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                        )
                    } catch (e2: Exception) {
                    }
                }
            }
        }

        /** Danh sách app để chọn trong Rule: app ở hồ sơ chính, kèm app ở hồ sơ công việc / Thư mục bảo mật (nếu hệ thống cho phép liệt kê). */
        @JavascriptInterface
        fun getApps(): String {
            val arr = JSONArray()
            val seen = HashSet<String>()
            try {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                for (ri in packageManager.queryIntentActivities(i, 0)) {
                    val p = ri.activityInfo.packageName
                    if (p == packageName || !seen.add(p)) continue
                    val o = JSONObject()
                    o.put("pkg", p)
                    o.put("label", ri.loadLabel(packageManager).toString())
                    arr.put(o)
                }
            } catch (e: Exception) {
            }
            try {
                val la = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
                val me = Process.myUserHandle()
                val seen2 = HashSet<String>()
                for (u in la.profiles) {
                    if (u == me) continue
                    for (info in la.getActivityList(null, u)) {
                        val p = info.applicationInfo.packageName
                        if (!seen2.add(p)) continue
                        val o = JSONObject()
                        o.put("pkg", "$p#work")
                        o.put("label", info.label.toString() + " (công việc / thư mục bảo mật)")
                        arr.put(o)
                    }
                }
            } catch (e: Exception) {
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun setWatched(json: String) {
            Prefs.setWatched(this@MainActivity, json)
        }

        @JavascriptInterface
        fun ready() {
            runOnUiThread { flush() }
        }

        @JavascriptInterface
        fun canAuth(): Boolean = canBiometric()

        @JavascriptInterface
        fun authenticate(reason: String) {
            runOnUiThread { startBiometric(reason) }
        }

        @JavascriptInterface
        fun haptic() {
            runOnUiThread { web.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }

        /** Nút Backup: mở hộp chọn nơi lưu file JSON (WebView không tự tải file được). */
        @JavascriptInterface
        fun exportFile(name: String, text: String) {
            runOnUiThread {
                pendingExport = text
                val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
                i.addCategory(Intent.CATEGORY_OPENABLE)
                i.type = "application/json"
                i.putExtra(Intent.EXTRA_TITLE, name)
                try {
                    startActivityForResult(i, REQ_SAVE)
                } catch (e: Exception) {
                    pendingExport = null
                    Toast.makeText(this@MainActivity, "Không mở được hộp lưu file", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
