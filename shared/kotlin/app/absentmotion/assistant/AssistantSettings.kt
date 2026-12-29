package app.absentmotion.assistant

import android.content.Context
import app.absentmotion.platform.assistantVaultClear
import app.absentmotion.platform.assistantVaultDecrypt
import app.absentmotion.platform.assistantVaultEncrypt
import org.json.JSONArray
import org.json.JSONObject

class AssistantSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("assistant", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) {
            prefs.edit().putBoolean("enabled", value).apply()
        }

    val hasKey: Boolean get() = prefs.contains("key")

    fun saveKey(key: String): Boolean {
        val sealed = assistantVaultEncrypt(key.trim()) ?: return false
        prefs.edit().putString("key", sealed).apply()
        return true
    }

    fun apiKey(): String? = prefs.getString("key", null)?.let(::assistantVaultDecrypt)?.takeIf { it.isNotBlank() }

    var styleId: String?
        get() = prefs.getString("style", null)
        set(value) {
            if (value == null) prefs.edit().remove("style").apply()
            else prefs.edit().putString("style", value).apply()
        }

    fun history(): List<AssistantHistoryEntry> {
        val raw = prefs.getString("history", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val request = item.optString("request").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                AssistantHistoryEntry(request, item.optString("style").takeIf { it.isNotBlank() })
            }
        }.getOrDefault(emptyList())
    }

    fun addHistory(request: String, styleId: String?): List<AssistantHistoryEntry> {
        val next = AssistantHistory.add(history(), request, styleId)
        val array = JSONArray()
        for (entry in next) {
            array.put(JSONObject().put("request", entry.request).put("style", entry.styleId ?: ""))
        }
        prefs.edit().putString("history", array.toString()).apply()
        return next
    }

    fun clearHistory() {
        prefs.edit().remove("history").apply()
    }

    fun clearKey() {
        prefs.edit().remove("key").apply()
        assistantVaultClear()
    }
}
