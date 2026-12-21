package com.ytdost.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

data class SettingsForm(
    val geminiKey: String,
    val ytKey: String,
    val handle: String,
    val model: String,
    val voice: String,
    val mode: Int,
    val gaali: Int,
    val nudgeEnabled: Boolean,
    val nudgeDays: Int,
    val gapHours: Int,
    val quietStart: Int,
    val quietEnd: Int,
    val dailyEnabled: Boolean,
    val dailyHour: Int
)

class Prefs private constructor(private val sp: SharedPreferences) {

    val geminiKey: String get() = sp.getString("gemini_key", "") ?: ""
    val ytKey: String get() = sp.getString("yt_key", "") ?: ""
    val handle: String get() = sp.getString("handle", "") ?: ""
    val model: String
        get() = (sp.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL).ifBlank { DEFAULT_MODEL }
    val voice: String get() = sp.getString("voice", "Puck") ?: "Puck"
    val mode: Int get() = sp.getInt("mode", 0)
    val gaali: Int get() = sp.getInt("gaali", 1)
    val nudgeEnabled: Boolean get() = sp.getBoolean("nudge_enabled", true)
    val nudgeDays: Int get() = sp.getInt("nudge_days", 3)
    val gapHours: Int get() = sp.getInt("gap_hours", 6)
    val quietStart: Int get() = sp.getInt("quiet_start", 23)
    val quietEnd: Int get() = sp.getInt("quiet_end", 8)
    val dailyEnabled: Boolean get() = sp.getBoolean("daily_enabled", true)
    val dailyHour: Int get() = sp.getInt("daily_hour", 20)

    var lastNudgeAt: Long
        get() = sp.getLong("last_nudge_at", 0L)
        set(v) { sp.edit().putLong("last_nudge_at", v).apply() }
    var lastDailyDay: Long
        get() = sp.getLong("last_daily_day", -1L)
        set(v) { sp.edit().putLong("last_daily_day", v).apply() }
    var lastMilestone: Int
        get() = sp.getInt("last_milestone", -1)
        set(v) { sp.edit().putInt("last_milestone", v).apply() }
    var lastLowViewsId: String
        get() = sp.getString("last_low_views_id", "") ?: ""
        set(v) { sp.edit().putString("last_low_views_id", v).apply() }

    fun save(f: SettingsForm): Boolean {
        return sp.edit()
            .putString("gemini_key", f.geminiKey.trim())
            .putString("yt_key", f.ytKey.trim())
            .putString("handle", f.handle.trim())
            .putString("model", f.model.trim())
            .putString("voice", f.voice)
            .putInt("mode", f.mode)
            .putInt("gaali", f.gaali)
            .putBoolean("nudge_enabled", f.nudgeEnabled)
            .putInt("nudge_days", f.nudgeDays)
            .putInt("gap_hours", f.gapHours)
            .putInt("quiet_start", f.quietStart)
            .putInt("quiet_end", f.quietEnd)
            .putBoolean("daily_enabled", f.dailyEnabled)
            .putInt("daily_hour", f.dailyHour)
            .commit()
    }

    fun toForm(): SettingsForm = SettingsForm(
        geminiKey = geminiKey, ytKey = ytKey, handle = handle, model = model,
        voice = voice, mode = mode, gaali = gaali, nudgeEnabled = nudgeEnabled,
        nudgeDays = nudgeDays, gapHours = gapHours, quietStart = quietStart,
        quietEnd = quietEnd, dailyEnabled = dailyEnabled, dailyHour = dailyHour
    )

    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-live-preview"
        @Volatile private var instance: Prefs? = null
        fun get(context: Context): Prefs {
            val existing = instance
            if (existing != null) return existing
            return synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }
        }
        private fun build(ctx: Context): Prefs {
            val sp: SharedPreferences = try {
                val key = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                EncryptedSharedPreferences.create(
                    ctx, "ytdost_secure", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (e: Exception) {
                ctx.getSharedPreferences("ytdost_plain", Context.MODE_PRIVATE)
            }
            return Prefs(sp)
        }
    }
}
