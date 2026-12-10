package com.thothuquy.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject

/** Chỉ lưu thông báo của các app đã được chọn trong rule (không đọc app khác). */
class NotifService : NotificationListenerService() {
    private val recent = HashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (pkg !in Queue.watched(this)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString("\n")
        if (text.isBlank()) return

        // bỏ thông báo trùng lặp (cùng app, cùng nội dung trong 10 giây)
        val key = "$pkg|$text"
        val now = System.currentTimeMillis()
        val last = recent[key]
        if (last != null && now - last < 10_000L) return
        recent[key] = now
        if (recent.size > 200) recent.entries.removeIf { now - it.value > 60_000L }

        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Exception) {
            pkg
        }
        val item = JSONObject()
            .put("id", "a" + sbn.key.hashCode().toString(16) + "_" + sbn.postTime + "_" + text.hashCode().toString(16))
            .put("text", text)
            .put("ts", sbn.postTime)
            .put("app", pkg)
            .put("appName", label)
        Queue.add(this, item)
        MainActivity.current?.get()?.flushSoon()
    }
}
