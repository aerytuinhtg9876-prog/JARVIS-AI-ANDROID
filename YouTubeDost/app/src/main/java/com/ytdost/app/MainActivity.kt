package com.ytdost.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF080B18)
private val Cyan = Color(0xFF35E8FF)
private val Pink = Color(0xFFFF4CCB)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("youtube_dost", MODE_PRIVATE) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var settings by remember { mutableStateOf(false) }
            var geminiKey by remember { mutableStateOf(prefs.getString("gemini_key", "") ?: "") }
            var youtubeKey by remember { mutableStateOf(prefs.getString("youtube_key", "") ?: "") }
            var handle by remember { mutableStateOf(prefs.getString("handle", "") ?: "") }
            var status by remember { mutableStateOf("ऑर्ब दबाकर YouTube Dost से बात शुरू करें") }
            var listening by remember { mutableStateOf(false) }
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Navy, surface = Color(0xFF151B2C))) {
                if (settings) {
                    Column(Modifier.fillMaxSize().background(Navy).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("सेटिंग", color = Cyan, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(geminiKey, { geminiKey = it }, Modifier.fillMaxWidth(), label = { Text("Gemini API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        OutlinedTextField(youtubeKey, { youtubeKey = it }, Modifier.fillMaxWidth(), label = { Text("YouTube Data API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        OutlinedTextField(handle, { handle = it }, Modifier.fillMaxWidth(), label = { Text("YouTube Channel Handle (@name)") }, singleLine = true)
                        Button(onClick = {
                            prefs.edit().putString("gemini_key", geminiKey.trim()).putString("youtube_key", youtubeKey.trim()).putString("handle", handle.trim()).apply()
                            status = "सेटिंग सेव हो गई"
                            settings = false
                        }, modifier = Modifier.fillMaxWidth()) { Text("सेव करें") }
                        Text("‹ वापस", color = Cyan, modifier = Modifier.clickable { settings = false })
                    }
                } else {
                    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102A42), Navy))).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("YOUTUBE DOST", color = Cyan, fontSize = 20.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                                Text("आपका AI YouTube साथी", color = Color.LightGray, fontSize = 12.sp)
                            }
                            Text("⚙", color = Cyan, fontSize = 28.sp, modifier = Modifier.clickable { settings = true })
                        }
                        Spacer(Modifier.height(74.dp))
                        Box(Modifier.size(245.dp).background(Brush.radialGradient(listOf(Cyan.copy(.25f), Pink.copy(.12f), Color.Transparent)), CircleShape).border(2.dp, Brush.linearGradient(listOf(Cyan, Pink)), CircleShape).clickable {
                            listening = !listening
                            status = if (listening) "माइक चालू — बातचीत शुरू करने के लिए API Live कनेक्शन जोड़ना बाकी है" else "बातचीत बंद"
                        }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(190.dp).background(Color(0xFF111B30), CircleShape).border(1.dp, Cyan.copy(.6f), CircleShape), contentAlignment = Alignment.Center) {
                                Text(if (listening) "●" else "🎙", color = if (listening) Pink else Cyan, fontSize = 64.sp)
                            }
                        }
                        Spacer(Modifier.height(26.dp))
                        Text(status, color = Cyan, fontSize = 14.sp)
                        Spacer(Modifier.weight(1f))
                        Text("चैनल हैंडल और API Keys सेटिंग में जोड़ें", color = Color.LightGray, fontSize = 12.sp)
                        Text("YOUTUBE DOST • v1.0", color = Color.Gray, fontSize = 10.sp)
                    }
                }
            }
        }
    }
}
