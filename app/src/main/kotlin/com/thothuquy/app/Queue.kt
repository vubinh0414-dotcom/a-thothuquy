package com.thothuquy.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Hàng chờ thông báo (file JSON) và danh sách app được phép đọc. */
object Queue {
    private val lock = Any()

    private fun file(c: Context) = File(c.filesDir, "pending.json")

    private fun read(c: Context): JSONArray =
        try { JSONArray(file(c).readText()) } catch (e: Exception) { JSONArray() }

    fun load(c: Context): JSONArray = synchronized(lock) { read(c) }

    fun add(c: Context, item: JSONObject) {
        synchronized(lock) {
            val arr = read(c)
            arr.put(item)
            file(c).writeText(arr.toString())
        }
    }

    fun remove(c: Context, ids: List<String>) {
        synchronized(lock) {
            val arr = read(c)
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optString("id") !in ids) out.put(o)
            }
            file(c).writeText(out.toString())
        }
    }

    fun setWatched(c: Context, json: String) {
        c.getSharedPreferences("watch", Context.MODE_PRIVATE).edit().putString("pkgs", json).apply()
    }

    fun watched(c: Context): Set<String> {
        val s = c.getSharedPreferences("watch", Context.MODE_PRIVATE).getString("pkgs", "[]") ?: "[]"
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { a.getString(it) }.toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }
}
