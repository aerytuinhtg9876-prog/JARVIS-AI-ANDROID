package com.ytdost.app.data
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
class AppPrefs(context: Context) {
 private val prefs = EncryptedSharedPreferences.create(context,"youtube_dost_secure",MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
 fun get(key:String,fallback:String="")=prefs.getString(key,fallback)?:fallback
 fun put(key:String,value:String){check(prefs.edit().putString(key,value).commit())}
 fun getInt(key:String,fallback:Int)=prefs.getInt(key,fallback)
 fun putInt(key:String,value:Int){check(prefs.edit().putInt(key,value).commit())}
 fun getBoolean(key:String,fallback:Boolean)=prefs.getBoolean(key,fallback)
 fun putBoolean(key:String,value:Boolean){check(prefs.edit().putBoolean(key,value).commit())}
}
