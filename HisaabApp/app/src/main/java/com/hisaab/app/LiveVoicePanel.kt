package com.hisaab.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.room.Room
import com.hisaab.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.net.URLEncoder

@Composable
fun LiveVoiceSettings() {
    val context = LocalContext.current
    var key by remember { mutableStateOf(ApiKeyStore.read(context)) }
    var saved by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Gemini Live API key", color = Color(0xFF00F5D4))
        OutlinedTextField(value = key, onValueChange = { key = it; saved = false }, modifier = Modifier.fillMaxWidth(), label = { Text("AIza… API key") }, singleLine = true)
        Button(onClick = { ApiKeyStore.save(context, key); saved = true }, modifier = Modifier.fillMaxWidth()) { Text("API key सेव करें") }
        if (saved) Text("API key इस फोन में encrypted storage में सेव हो गई।", color = Color(0xFF00F5D4))
        Text("Gemini Live चलाने के लिए Google AI Studio की API key चाहिए। इस्तेमाल पर Google की quota और billing लागू हो सकती है।", color = Color.Gray)
    }
}

@Composable
fun LiveVoiceCard(dao: LedgerDao) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var apiKey by remember { mutableStateOf(ApiKeyStore.read(context)) }
    var status by remember { mutableStateOf("Settings में Gemini API key डालें") }
    var listening by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    var manager by remember { mutableStateOf<LiveVoiceManager?>(null) }
    var draft by remember { mutableStateOf<Pair<Person, Double>?>(null) }

    val begin: () -> Unit = {
        apiKey = ApiKeyStore.read(context)
        if (apiKey.isBlank()) status = "पहले Settings में Gemini API key सेव करें"
        else {
            val live = LiveVoiceManager(apiKey, { status = it }, { text, incoming -> if (incoming) heard = text else reply = text }) { action, args ->
                runBlocking(Dispatchers.IO) {
                    val personName = args.optString("name").trim()
                    val amount = args.optDouble("amount", 0.0)
                    when (action) {
                        "record_credit", "record_payment" -> {
                            if (personName.isBlank() || amount <= 0.0) "नाम और सही रकम पूछें।"
                            else {
                                val old = dao.findPersonByName(personName)
                                val phone = args.optString("phone").filter { it.isDigit() }.ifBlank { null }
                                val id = if (old == null) dao.insertPerson(Person(name = personName, phone = phone)) else {
                                    if (phone != null) dao.updatePerson(old.copy(phone = phone))
                                    old.id
                                }
                                val type = if (action == "record_credit") EntryType.CREDIT else EntryType.PAYMENT
                                dao.insertEntry(LedgerEntry(personId = id, type = type, amount = amount, note = args.optString("note").ifBlank { null }))
                                "ठीक है। $personName का ${if (type == EntryType.CREDIT) "उधार" else "भुगतान"} ₹${"%.2f".format(amount)} दर्ज किया। अब कुल बाकी ₹${"%.2f".format(dao.balanceNow(id))} है।"
                            }
                        }
                        "get_balance" -> {
                            val p = dao.findPersonByName(personName)
                            if (p == null) "इस नाम का खाता नहीं मिला। सही नाम पूछें।"
                            else "$personName के खाते में ₹${"%.2f".format(dao.balanceNow(p.id))} बाकी हैं।"
                        }
                        "list_dues" -> {
                            val all = dao.allBalancesNow().filter { it.pending > 0.0 }
                            "कुल बाकी ₹${"%.2f".format(all.sumOf { it.pending })} है। " + all.joinToString("। ") { "${it.person.name}: ₹${"%.2f".format(it.pending)}" }
                        }
                        "draft_whatsapp_reminder" -> {
                            val p = dao.findPersonByName(personName)
                            if (p == null) "इस नाम का खाता नहीं मिला।"
                            else {
                                val due = dao.balanceNow(p.id)
                                if (due <= 0.0) "$personName के खाते में कोई बाकी नहीं है।"
                                else { scope.launch(Dispatchers.Main) { draft = p to due }; "$personName के लिए WhatsApp संदेश का ड्राफ्ट तैयार है। भेजने से पहले स्क्रीन पर पुष्टि करें।" }
                            }
                        }
                        else -> "यह हिसाब कार्रवाई उपलब्ध नहीं है।"
                    }
                }
            }
            manager = live
            live.start()
            listening = true
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else status = "माइक permission जरूरी है"
    }

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF111725)), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("GEMINI LIVE • VOICE HISAAB", color = Color(0xFF00F5D4))
            Text(status, color = Color.LightGray)
            if (heard.isNotBlank()) Text("आप: $heard", color = Color.White)
            if (reply.isNotBlank()) Text("Hisaab: $reply", color = Color(0xFF00F5D4))
            Button(onClick = {
                if (listening) { manager?.stop(); manager = null; listening = false; status = "माइक बंद है" }
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
                else permission.launch(Manifest.permission.RECORD_AUDIO)
            }, modifier = Modifier.fillMaxWidth()) {
                Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, null)
                Spacer(Modifier.width(8.dp))
                Text(if (listening) "बातचीत बंद करें" else "बातचीत शुरू करें")
            }
        }
    }
    DisposableEffect(manager) { onDispose { manager?.stop() } }

    draft?.let { (person, due) ->
        val message = "Namaste ${person.name}, aapke khate mein ₹${"%.2f".format(due)} baaki hain. Kripya suvidha anusar payment kar dein. Dhanyavaad."
        AlertDialog(onDismissRequest = { draft = null }, title = { Text("WhatsApp संदेश जाँचें") },
            text = { Column { Text("${person.name} • ₹${"%.2f".format(due)}"); Spacer(Modifier.height(8.dp)); Text(message); if (person.phone.isNullOrBlank()) Text("फोन नंबर सेव नहीं है।") } },
            confirmButton = { TextButton(enabled = !person.phone.isNullOrBlank(), onClick = {
                val url = "https://wa.me/${person.phone!!.filter { it.isDigit() }}?text=${URLEncoder.encode(message, "UTF-8")}"
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); draft = null
            }) { Text("WhatsApp खोलें") } },
            dismissButton = { TextButton(onClick = { draft = null }) { Text("रद्द करें") } })
    }
}