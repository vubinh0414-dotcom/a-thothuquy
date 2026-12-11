package com.thothuquy.app

import android.app.Notification
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Đọc thông báo của các app được chọn trong Rule.
 * Thông báo từ hồ sơ khác (hồ sơ công việc / Thư mục bảo mật) được đánh dấu "gói#work".
 */
class NotifService : NotificationListenerService() {

    companion object {
        private val recent = LinkedHashSet<String>()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            val pkg = sbn.packageName ?: return
            if (pkg == packageName) return
            val appId = if (sbn.user != Process.myUserHandle()) "$pkg#work" else pkg
            if (!Prefs.watched(this).contains(appId)) return

            val n = sbn.notification ?: return
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
            val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
            val small = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
            val body = if (big.isNotEmpty()) big else small
            val text = listOf(title, body).filter { it.isNotEmpty() }.joinToString("\n")
            if (text.isEmpty()) return

            // Cùng một thông báo bị cập nhật nhiều lần thì chỉ lấy một lần.
            val key = appId + "|" + sbn.key + "|" + text
            synchronized(recent) {
                if (!recent.add(key)) return
                if (recent.size > 300) recent.remove(recent.first())
            }

            var label = pkg
            try {
                label = packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
            }

            PendingStore.appendNotification(this, text, appId, label)

            val act = MainActivity.current
            if (act != null) act.runOnUiThread { act.flush() }
        } catch (e: Exception) {
        }
    }
}
