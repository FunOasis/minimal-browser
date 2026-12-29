package com.example.data

import android.content.Context
import com.example.core.PrefsState
import com.example.core.SavedSession
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BrowserPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("minimal_browser_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadPrefs(): PrefsState {
        val raw = prefs.getString(KEY_PREFS, null) ?: return PrefsState()
        return runCatching { json.decodeFromString<PrefsState>(raw) }.getOrDefault(PrefsState())
    }

    fun savePrefs(state: PrefsState) {
        prefs.edit().putString(KEY_PREFS, json.encodeToString(state)).apply()
    }

    fun loadSession(): SavedSession? {
        val raw = prefs.getString(KEY_SESSION, null) ?: return null
        return runCatching {
            val s = json.decodeFromString<SavedSession>(raw)
            if (s.urls.isEmpty()) null else s
        }.getOrNull()
    }

    fun saveSession(session: SavedSession) {
        prefs.edit().putString(KEY_SESSION, json.encodeToString(session)).apply()
    }

    fun clearSession() {
        prefs.edit().remove(KEY_SESSION).apply()
    }

    companion object {
        private const val KEY_PREFS = "prefs_v1"
        private const val KEY_SESSION = "session_v1"
    }
}
