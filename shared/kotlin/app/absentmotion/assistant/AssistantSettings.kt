package app.absentmotion.assistant

import android.content.Context
import app.absentmotion.platform.assistantVaultClear
import app.absentmotion.platform.assistantVaultDecrypt
import app.absentmotion.platform.assistantVaultEncrypt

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

    fun clearKey() {
        prefs.edit().remove("key").apply()
        assistantVaultClear()
    }
}
