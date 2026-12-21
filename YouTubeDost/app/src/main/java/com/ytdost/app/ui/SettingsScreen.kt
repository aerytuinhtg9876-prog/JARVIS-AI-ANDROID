@file:OptIn(ExperimentalMaterial3Api::class)

package com.ytdost.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ytdost.app.MainViewModel
import com.ytdost.app.data.Prefs
import com.ytdost.app.data.SettingsForm
import com.ytdost.app.data.VOICES
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val ui by vm.ui.collectAsState()
    val initial = remember { vm.currentForm() }

    var gemini by remember { mutableStateOf(initial.geminiKey) }
    var ytKey by remember { mutableStateOf(initial.ytKey) }
    var handle by remember { mutableStateOf(initial.handle) }
    var model by remember { mutableStateOf(initial.model) }
    var voice by remember { mutableStateOf(initial.voice) }
    var mode by remember { mutableStateOf(initial.mode) }
    var gaali by remember { mutableStateOf(initial.gaali) }
    var nudge by remember { mutableStateOf(initial.nudgeEnabled) }
    var days by remember { mutableStateOf(initial.nudgeDays) }
    var gap by remember { mutableStateOf(initial.gapHours) }
    var quietStart by remember { mutableStateOf(initial.quietStart) }
    var quietEnd by remember { mutableStateOf(initial.quietEnd) }
    var dailyOn by remember { mutableStateOf(initial.dailyEnabled) }
    var dailyHour by remember { mutableStateOf(initial.dailyHour) }
    var showKeys by remember { mutableStateOf(false) }

    fun form() = SettingsForm(
        geminiKey = gemini, ytKey = ytKey, handle = handle, model = model, voice = voice,
        mode = mode, gaali = gaali, nudgeEnabled = nudge, nudgeDays = days, gapHours = gap,
        quietStart = quietStart, quietEnd = quietEnd, dailyEnabled = dailyOn, dailyHour = dailyHour
    )

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.saveSettings(form()) { ok -> if (ok) onSaved() }
    }

    fun doSave() {
        val needNotif = Build.VERSION.SDK_INT >= 33 && nudge &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needNotif) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else vm.saveSettings(form()) { ok -> if (ok) onSaved() }
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0A0B1E), Neon.Bg)))
            .statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "वापस", tint = Neon.Cyan)
            }
            Text("सेटिंग", color = Neon.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }

        Section("चाबियाँ और चैनल")
        KeyField("Gemini API Key", gemini, showKeys) { gemini = it }
        KeyField("YouTube Data API Key", ytKey, showKeys) { ytKey = it }
        TextButton(onClick = { showKeys = !showKeys }) {
            Text(if (showKeys) "चाबियाँ छुपाओ" else "चाबियाँ दिखाओ", color = Neon.Cyan)
        }
        OutlinedTextField(value = handle, onValueChange = { handle = it },
            label = { Text("चैनल हैंडल (जैसे @mychannel)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = model, onValueChange = { model = it },
            label = { Text("Gemini Live मॉडल का नाम") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = model == Prefs.DEFAULT_MODEL, onClick = { model = Prefs.DEFAULT_MODEL },
                label = { Text("3.1 flash live", fontSize = 12.sp) })
            FilterChip(selected = model == "gemini-2.5-flash-native-audio-preview-12-2025",
                onClick = { model = "gemini-2.5-flash-native-audio-preview-12-2025" },
                label = { Text("2.5 native audio", fontSize = 12.sp) })
        }

        Section("आवाज़ (▶ दबाकर सुनो, फिर चुनो)")
        for (v in VOICES) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = voice == v.id, onClick = { voice = v.id })
                Text(v.label, color = Neon.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (ui.previewing == v.id) Text("बज रही है…", color = Neon.Magenta, fontSize = 12.sp)
                else IconButton(onClick = { vm.previewVoice(v.id, gemini, model) }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "सुनो", tint = Neon.Cyan)
                }
            }
        }

        Section("दोस्ताना मोड")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("दोस्ताना") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("मोटिवेशन") })
            FilterChip(selected = mode == 2, onClick = { mode = 2 }, label = { Text("सीरियस") })
        }
        IntSlider("गाली का लेवल", gaali, 0..2, when (gaali) {
            0 -> "  (बिल्कुल साफ़)"
            1 -> "  (हल्का: साले/यार)"
            else -> "  (देसी रोस्ट)"
        }) { gaali = it }
        Text("सीरियस मोड में गाली हमेशा बंद रहती है।", color = Color(0xFF8C90C0), fontSize = 12.sp)

        Section("खुद बोलना")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("दोस्त खुद टोके", color = Neon.Text, modifier = Modifier.weight(1f))
            Switch(checked = nudge, onCheckedChange = { nudge = it })
        }
        IntSlider("कितने दिन वीडियो न डालूँ तो टोके", days, 1..14, " दिन") { days = it }
        IntSlider("दो बार टोकने के बीच कम से कम", gap, 1..24, " घंटे") { gap = it }
        IntSlider("रात की शांति शुरू", quietStart, 0..23, ":00 बजे") { quietStart = it }
        IntSlider("रात की शांति खत्म", quietEnd, 0..23, ":00 बजे") { quietEnd = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("रोज़ की याद (\"आज स्क्रिप्ट लिखी?\")", color = Neon.Text, modifier = Modifier.weight(1f))
            Switch(checked = dailyOn, onCheckedChange = { dailyOn = it })
        }
        IntSlider("रोज़ की याद का समय", dailyHour, 0..23, ":00 बजे") { dailyHour = it }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.testNudge(); onBack() }, modifier = Modifier.weight(1f)) {
                Text("अभी बुलवाओ", fontSize = 13.sp)
            }
            OutlinedButton(onClick = { vm.testNotification() }, modifier = Modifier.weight(1f)) {
                Text("नोटिफिकेशन टेस्ट", fontSize = 13.sp)
            }
        }
        Text("टेस्ट पहले से सेव की हुई सेटिंग से चलता है, इसलिए पहले सेव करो।",
            color = Color(0xFF8C90C0), fontSize = 12.sp)
        TextButton(onClick = {
            ctx.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) { Text("बैटरी सेटिंग खोलो (इस ऐप को Unrestricted करो)", color = Neon.Cyan, fontSize = 13.sp) }

        Button(onClick = { doSave() }, modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Neon.Cyan, contentColor = Color.Black)) {
            Text("सेव करो और चालू करो", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        ui.error?.let { Text(it, color = Neon.Danger, fontSize = 13.sp) }
        ui.info?.let { Text(it, color = Neon.Cyan, fontSize = 13.sp) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Neon.Magenta, fontWeight = FontWeight.Bold, fontSize = 15.sp,
        modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun KeyField(label: String, value: String, show: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth())
}

@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, suffix: String, onChange: (Int) -> Unit) {
    Column {
        Text("$label: $value$suffix", color = Neon.Text, fontSize = 14.sp)
        Slider(value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0))
    }
}
