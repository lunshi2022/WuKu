package com.cleartune.music.data

import android.content.Context
import java.util.UUID

/**
 * Stable per-install identifier backed by `cleartune_prefs`.
 *
 * The 2.0 gateway UI preferences and legacy `cleartune_session` token helpers
 * were removed with the unreachable legacy screens; only the install id is
 * still consumed by the current data layer (virtual upstream device cookies).
 */
class PreferencesStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("cleartune_prefs", Context.MODE_PRIVATE)

    val installId: String
        get() {
            val existing = prefs.getString("install_id", null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString()
            prefs.edit().putString("install_id", created).apply()
            return created
        }
}
