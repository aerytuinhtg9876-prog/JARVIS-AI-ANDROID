package com.ytdost.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ytdost.app.MainViewModel
import com.ytdost.app.Phase
import com.ytdost.app.util.daysAgo
import com.ytdost.app.util.formatCount

@Composable
fun MainScreen(vm: MainViewModel, onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val ui by vm.ui.collectAsState()
    val pending by vm.pendingNudge.collectAsState()
    val autoStart by vm.autoStart.collectAsState()

    var afterPerm by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = afterPerm
        afterPerm = null
        if (granted) action?.invoke()
        else vm.setError("माइक की परमिशन के बिना बात नहीं हो सकती। फोन की सेटिंग में माइक की इजाज़त दो।")
    }

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

    fun withMic(action: () -> Unit) {
        if (hasMic()) action()
        else {
            afterPerm = action
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(Unit) { vm.refreshStats() }
    LaunchedEffect(pending) {
        val t = pending
        if (t != null) {
            vm.consumePending()
            withMic { vm.startSession(t) }
        }
    }
    LaunchedEffect(autoStart) {
        if (autoStart) {
            vm.consumeAutoStart()
            if (!ui.keysMissing) withMic { vm.startSession(null) }
        }
    }
    LaunchedEffect(Unit) {
        if (pending == null && !autoStart) vm.maybeAutoNudge(hasMic())
    }

    val onOrb: () -> Unit = {
        when {
            ui.phase != Phase.IDLE -> vm.stop()
            ui.keysMissing -> onOpenSettings()
            else -> withMic { vm.startSession(null) }
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0A0B1E), Neon.Bg, Color(0xFF0B0620)))
        )
    ) {
        val orbSize = minOf(maxWidth * 0.84f, 340.dp)
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("YouTube दोस्त", color = Neon.Cyan, fontSize = 22.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.refreshStats(force = true) }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "आँकड़े ताज़ा करो", tint = Neon.Cyan)
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "सेटिंग", tint = Neon.Cyan)
                }
            }

            val snap = ui.snapshot
            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip("सब्सक्राइबर", when {
                    snap == null -> "—"
                    snap.channel.subsHidden -> "छुपे"
                    else -> formatCount(snap.channel.subscribers)
                }, Modifier.weight(1f))
                StatChip("कुल व्यूज़", snap?.let { formatCount(it.channel.views) } ?: "—", Modifier.weight(1f))
                StatChip("आखिरी वीडियो",
                    snap?.videos?.firstOrNull()?.let { "${daysAgo(it.publishedAtMillis)} दिन" } ?: "—",
                    Modifier.weight(1f))
            }
            if (ui.statsError != null && ui.snapshot == null) {
                Text(ui.statsError ?: "", color = Color(0xFFB9BDE8), fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
            ui.error?.let { Banner(it, Neon.Danger) { vm.clearMessages() } }
            ui.info?.let { Banner(it, Neon.Cyan) { vm.clearMessages() } }

            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    NeonOrb(phase = ui.phase, levelFlow = vm.level, orbSize = orbSize, onClick = onOrb)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            ui.phase == Phase.CONNECTING -> "जुड़ रहा हूँ…"
                            ui.phase == Phase.LISTENING -> "सुन रहा हूँ… बोल"
                            ui.phase == Phase.SPEAKING -> "दोस्त बोल रहा है…"
                            ui.keysMissing -> "पहले सेटिंग में Gemini Key डालो"
                            else -> "माइक दबा और बात शुरू कर"
                        },
                        color = Neon.Text, fontSize = 16.sp, textAlign = TextAlign.Center
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 160.dp)
                .background(Color(0x14FFFFFF), RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState()).padding(12.dp)) {
                if (ui.userText.isBlank() && ui.botText.isBlank()) {
                    Text("यहाँ बातचीत दिखेगी…", color = Color(0xFF8C90C0), fontSize = 14.sp)
                } else {
                    if (ui.userText.isNotBlank()) Text("तू: ${ui.userText}", color = Neon.Cyan, fontSize = 15.sp)
                    if (ui.botText.isNotBlank()) Text("दोस्त: ${ui.botText}", color = Neon.Magenta,
                        fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.background(Color(0x1A00E5FF), RoundedCornerShape(14.dp))
        .border(1.dp, Neon.Cyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
        .padding(horizontal = 8.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(label, color = Neon.Cyan.copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

@Composable
private fun Banner(text: String, color: Color, onDismiss: () -> Unit) {
    Text(text = text, color = color, fontSize = 13.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .clickable { onDismiss() }.padding(10.dp))
}
