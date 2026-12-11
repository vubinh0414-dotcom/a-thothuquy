package com.thothuquy.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Hàng chờ các tin nhận từ thông báo / ảnh chia sẻ (file JSON trong máy). Khi app mở sẽ chuyển vào giao diện rồi xóa. */
object PendingStore {
    private val lock = Any()

    private fun file(ctx: Context) = File(ctx.filesDir, "pending.json")

    private fun read(ctx: Context): JSONArray {
        return try {
            val f = file(ctx)
            if (f.exists()) JSONArray(f.readText()) else JSONArray()
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun write(ctx: Context, a: JSONArray) {
        val tmp = File(ctx.filesDir, "pending.json.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(file(ctx))
    }

    private fun sha1(s: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    private fun add(ctx: Context, id: String, text: String, app: String, appName: String) {
        synchronized(lock) {
            val a = read(ctx)
            for (i in 0 until a.length()) {
                if (a.getJSONObject(i).optString("id") == id) return
            }
            val o = JSONObject()
            o.put("id", id)
            o.put("text", text)
            o.put("ts", System.currentTimeMillis())
            o.put("app", app)
            o.put("appName", appName)
            a.put(o)
            write(ctx, a)
        }
    }

    /** Tin từ thông báo của một app. */
    fun appendNotification(ctx: Context, text: String, app: String, appName: String) {
        add(ctx, "n" + UUID.randomUUID().toString(), text, app, appName)
    }

    /**
     * Chữ đọc từ ảnh chia sẻ. Cùng một nội dung gửi lại trong vòng 10 phút thì coi là gửi nhầm 2 lần và bỏ qua;
     * sau đó (vd vài tháng sau mua lại món giống cũ) vẫn tính là giao dịch mới.
     * Trả về true nếu đã thêm, false nếu bị bỏ qua vì vừa gửi.
     */
    fun appendImage(ctx: Context, text: String): Boolean {
        val h = sha1(text)
        val now = System.currentTimeMillis()
        val sp = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
        val last = sp.getLong("img_$h", 0L)
        if (now - last < 10 * 60 * 1000L) return false
        val ed = sp.edit()
        // dọn các mốc cũ hơn 1 ngày cho gọn
        for ((k, v) in sp.all) {
            if (k.startsWith("img_") && v is Long && now - v > 24 * 60 * 60 * 1000L) ed.remove(k)
        }
        ed.putLong("img_$h", now).apply()
        add(ctx, "i" + h + "-" + UUID.randomUUID().toString(), text, "image", "Ảnh chia sẻ")
        return true
    }

    fun load(ctx: Context): JSONArray {
        return synchronized(lock) { read(ctx) }
    }

    fun remove(ctx: Context, ids: Set<String>) {
        synchronized(lock) {
            val a = read(ctx)
            val out = JSONArray()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                if (!ids.contains(o.optString("id"))) out.put(o)
            }
            write(ctx, out)
        }
    }
}

/** Danh sách app được chọn trong Rule: chỉ thông báo của các app này mới được lưu. */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    fun setWatched(ctx: Context, json: String) {
        val set = HashSet<String>()
        try {
            val a = JSONArray(json)
            for (i in 0 until a.length()) set.add(a.getString(i))
        } catch (e: Exception) {
        }
        sp(ctx).edit().putStringSet("watched", set).apply()
    }

    fun watched(ctx: Context): Set<String> {
        return sp(ctx).getStringSet("watched", null) ?: emptySet()
    }
}
