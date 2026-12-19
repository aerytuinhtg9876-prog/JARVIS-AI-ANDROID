package com.hisaab.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.hisaab.app.data.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

private val Navy = Color(0xFF07090F)
private val Panel = Color(0xFF111725)
private val Teal = Color(0xFF00F5D4)
private val Violet = Color(0xFF7B5CFF)
private val Gold = Color(0xFFFFC857)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = HisaabDatabase.get(this).ledgerDao()
        setContent { MaterialTheme(colorScheme = darkColorScheme(background = Navy, surface = Panel, primary = Teal, secondary = Violet)) { HisaabHome(dao) } }
    }
}

@Composable
private fun HisaabHome(dao: LedgerDao) {
    val scope = rememberCoroutineScope()
    val balances by dao.balances().collectAsState(initial = emptyList())
    val total by dao.grandTotal().collectAsState(initial = 0.0)
    var tab by remember { mutableStateOf("Home") }
    var showAdd by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    val money = remember { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }
    Scaffold(containerColor = Navy, bottomBar = {
        NavigationBar(containerColor = Panel, contentColor = Teal) {
            listOf("Home" to Icons.Default.Home, "People" to Icons.Default.People, "Reminders" to Icons.Default.Notifications, "Settings" to Icons.Default.Settings).forEach { (label, icon) ->
                NavigationBarItem(selected = tab == label, onClick = { tab = label }, icon = { Icon(icon, null) }, label = { Text(label) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Teal, selectedTextColor = Teal, indicatorColor = Teal.copy(alpha = .12f)))
            }
        }
    }, floatingActionButton = {
        FloatingActionButton(onClick = { showAdd = true }, containerColor = Teal, contentColor = Navy, shape = CircleShape) { Icon(Icons.Default.Add, "Add entry") }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("HISAAB  •  SHOP LEDGER", color = Teal, style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
            Spacer(Modifier.height(18.dp))
            when (tab) {
                "Home" -> {
                    Text("Aaj ka total baaki", color = Color.LightGray, fontSize = 15.sp)
                    Text(money.format(total), color = Gold, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(24.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("TOP UDHAARI", color = Color.LightGray, letterSpacing = 1.5.sp)
                            Spacer(Modifier.height(12.dp))
                            balances.take(5).forEach { b -> Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(b.person.name, color = Color.White); Text(money.format(b.pending), color = Gold, fontWeight = FontWeight.SemiBold) } }
                            if (balances.isEmpty()) Text("Abhi koi udhaari nahi hai.", color = Color.Gray)
                        }
                    }
                    Spacer(Modifier.height(26.dp))
                    val infinite = rememberInfiniteTransition(label = "orb")
                    val pulse by infinite.animateFloat(initialValue = .92f, targetValue = 1.06f, animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
                    Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(174.dp).scale(pulse).background(Brush.linearGradient(listOf(Teal.copy(alpha=.22f), Violet.copy(alpha=.3f))), CircleShape).border(2.dp, Brush.linearGradient(listOf(Teal, Violet)), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Mic, "Voice assistant (coming soon)", tint = Teal, modifier = Modifier.size(62.dp))
                        }
                    }
                    Text("Voice assistant integration is not active in this starter build.", color = Color.Gray, fontSize = 12.sp)
                }
                "People" -> {
                    Text("Sabhi log", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Naam se search karein") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    balances.filter { it.person.name.contains(search, true) }.forEach { b ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(42.dp).background(Brush.linearGradient(listOf(Teal, Violet)), CircleShape), contentAlignment = Alignment.Center) { Text(b.person.name.take(1).uppercase(), color = Navy, fontWeight = FontWeight.Bold) }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(b.person.name, color = Color.White, fontWeight = FontWeight.SemiBold); Text(b.person.phone ?: "Phone not added", color = Color.Gray, fontSize = 12.sp) }
                                Text(money.format(b.pending), color = Gold, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                "Reminders" -> { Text("Reminders", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(10.dp)); Text("Reminder scheduling and WhatsApp automation are not implemented in this starter build.", color = Color.LightGray) }
                else -> { Text("Settings", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(10.dp)); Text("Gemini API key storage, shop profile, export and accessibility setup will be added in the next implementation phase.", color = Color.LightGray) }
            }
        }
    }
    if (showAdd) AlertDialog(onDismissRequest = { showAdd = false }, containerColor = Panel, title = { Text("Nayi entry", color = Color.White) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Naam") }, singleLine = true)
            OutlinedTextField(amount, { amount = it }, label = { Text("Rakam (₹)") }, singleLine = true)
            OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true)
        }
    }, confirmButton = { TextButton(onClick = {
        val value = amount.toDoubleOrNull()
        if (name.isNotBlank() && value != null && value > 0) scope.launch {
            val personId = balances.firstOrNull { it.person.name.equals(name.trim(), true) }?.person?.id ?: dao.insertPerson(Person(name = name.trim()))
            dao.insertEntry(LedgerEntry(personId = personId, type = EntryType.CREDIT, amount = value, note = note.ifBlank { null }))
            name = ""; amount = ""; note = ""; showAdd = false
        }
    }) { Text("Save", color = Teal) } }, dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } })
}
