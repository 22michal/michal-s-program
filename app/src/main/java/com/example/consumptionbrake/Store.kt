package com.example.consumptionbrake

import android.content.Context
import org.json.JSONObject

/** HTML 화면이 저장한 설정(JSON)을 보관하고, 감시 서비스가 읽어 간다. */
object Store {
    private fun p(c: Context) = c.getSharedPreferences("brake", Context.MODE_PRIVATE)
    fun raw(c: Context): String = p(c).getString("state", "") ?: ""
    fun save(c: Context, json: String) = p(c).edit().putString("state", json).apply()
    fun state(c: Context): JSONObject = try { JSONObject(raw(c)) } catch (e: Exception) { JSONObject() }
}
