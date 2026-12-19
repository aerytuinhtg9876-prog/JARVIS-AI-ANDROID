package com.hisaab.app

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object ApiKeyStore {
    private const val FILE = "hisaab_secure_settings"
    private const val KEY = "gemini_live_api_key"
    private fun prefs(context: Context) = EncryptedSharedPreferences.create(
        context, FILE,
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun read(context: Context): String = prefs(context).getString(KEY, "") ?: ""
    fun save(context: Context, value: String) { prefs(context).edit().putString(KEY, value.trim()).apply() }
}