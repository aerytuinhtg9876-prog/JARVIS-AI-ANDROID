package com.ytdost.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.ytdost.app.data.AppPrefs
import com.ytdost.app.data.YouTubeRepository
import com.ytdost.app.live.GeminiLiveClient
import com.ytdost.app.worker.ReminderWorker
import java.util.concurrent.TimeUnit

private val Bg=Color(0xFF080910)
private val Cyan=Color(0xFF36E8FF)
private val Magenta=Color(0xFFFF45C8)

class MainActivity:ComponentActivity(){
 private lateinit var prefs:AppPrefs
 private lateinit var youtube:YouTubeRepository
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);prefs=AppPrefs(this);youtube=YouTubeRepository(prefs);scheduleChecks();setContent{MaterialTheme(colorScheme=darkColorScheme(background=Bg,surface=Color(0xFF151725),primary=Cyan,secondary=Magenta)){DostApp()}}}
 private fun scheduleChecks(){val req=PeriodicWorkRequestBuilder<ReminderWorker>(30,TimeUnit.MINUTES).build();WorkManager.getInstance(this).enqueueUniquePeriodicWork("youtube_dost_checks",ExistingPeriodicWorkPolicy.UPDATE,req)}
 @Composable private fun DostApp(){
  var page by remember{mutableStateOf(false)};var connected by remember{mutableStateOf(false)}
  var status by remember{mutableStateOf("ऑर्ब दबाकर बात शुरू करो")}
  var userText by remember{mutableStateOf("")};var friendText by remember{mutableStateOf("")}
  var level by remember{mutableFloatStateOf(0f)};var client by remember{mutableStateOf<GeminiLiveClient?>(null)}
  val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)startSession()else status="माइक की अनुमति जरूरी है"}
  fun makeClient()=GeminiLiveClient(this,prefs,youtube,{status=it},{t,u->if(u)userText=t else friendText=t},{level=it})
  fun startSession(){client=makeClient();client?.connect();connected=true}
  if(page)SettingsScreen(onBack={page=false},onSaved={client?.disconnect();status="सेटिंग सेव हो गई"}) else HomeScreen(onSettings={page=true},status=status,userText=userText,friendText=friendText,level=level,onOrb={
   if(prefs.get("gemini_key").isBlank())page=true
   else if(connected){client?.disconnect();connected=false}
   else if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.RECORD_AUDIO)
   else startSession()
  },connected=connected,stats=rememberStats())
 }
 @Composable private fun rememberStats():String{var line by remember{mutableStateOf("चैनल डेटा लोड हो रहा है…")};LaunchedEffect(Unit){line=runCatching{val s=youtube.stats();"${s.subscribers} सब्स · ${s.views} views · ${s.videoCount} वीडियो"}.getOrElse{"सेटिंग में चैनल हैंडल और YouTube Key डालें"}};return line}
 @Composable private fun HomeScreen(onSettings:()->Unit,status:String,userText:String,friendText:String,level:Float,onOrb:()->Unit,connected:Boolean,stats:String){
  val transition=rememberInfiniteTransition(label="orb");val pulse by transition.animateFloat(1f,1.08f,infiniteRepeatable(tween(1600),RepeatMode.Reverse),label="pulse")
  Column(Modifier.fillMaxSize().background(Bg).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally){
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("YOUTUBE DOST",color=Cyan,fontWeight=FontWeight.Black,letterSpacing=3.sp);Text(stats,color=Color.LightGray,fontSize=11.sp)};Text("⚙",color=Cyan,fontSize=28.sp,modifier=Modifier.clickable{onSettings()}.padding(8.dp))}
   Spacer(Modifier.height(64.dp))
   Box(Modifier.size(250.dp).scale(if(connected)1f+level*.12f else pulse).background(Brush.radialGradient(listOf(if(connected)Magenta.copy(.4f)else Cyan.copy(.3f),Color.Transparent)),CircleShape).border(2.dp,Brush.linearGradient(listOf(Cyan,Magenta)),CircleShape).clickable{onOrb()},contentAlignment=Alignment.Center){
    Box(Modifier.size(210.dp).background(Brush.radialGradient(listOf(Color(0xFF27334F),Color(0xFF111525),Bg)),CircleShape).border(1.dp,Cyan.copy(.65f),CircleShape),contentAlignment=Alignment.Center){Text(if(connected)"●"else"🎙",fontSize=64.sp,color=if(connected)Magenta else Cyan)}
   }
   Spacer(Modifier.height(24.dp));Text(status,color=Cyan,fontSize=15.sp,fontWeight=FontWeight.SemiBold);Spacer(Modifier.height(14.dp))
   if(prefs.get("gemini_key").isBlank())Text("पहले सेटिंग में Gemini API Key डालो",color=Magenta,modifier=Modifier.clickable{onSettings()})else Text(if(connected)"बातचीत बंद करने के लिए ऑर्ब दबाएँ"else"बात शुरू करने के लिए ऑर्ब दबाएँ",color=Color.Gray)
   Spacer(Modifier.height(28.dp));TranscriptCard("आपने कहा",userText,Cyan);TranscriptCard("दोस्त ने कहा",friendText,Magenta);Spacer(Modifier.weight(1f));Text("आपका चैनल, आपका दोस्त — रोज़ थोड़ा आगे!",color=Color.Gray,fontSize=12.sp)
  }
 }
 @Composable private fun TranscriptCard(title:String,value:String,color:Color){Column(Modifier.fillMaxWidth().padding(vertical=5.dp).background(Color(0xFF141827),RoundedCornerShape(14.dp)).padding(12.dp)){Text(title,color=color,fontSize=12.sp,fontWeight=FontWeight.Bold);Text(value.ifBlank{"यहाँ लाइव ट्रांसक्रिप्शन दिखेगा…"},color=Color.White,fontSize=14.sp)}}
 @Composable private fun SettingsScreen(onBack:()->Unit,onSaved:()->Unit){
  var gemini by remember{mutableStateOf(prefs.get("gemini_key"))};var youtubeKey by remember{mutableStateOf(prefs.get("youtube_key"))}
  var handle by remember{mutableStateOf(prefs.get("channel_handle"))};var model by remember{mutableStateOf(prefs.get("live_model",GeminiLiveClient.DEFAULT_MODEL))}
  var voice by remember{mutableStateOf(prefs.get("voice","Puck"))};var mode by remember{mutableStateOf(prefs.get("mode","दोस्ताना"))}
  var swear by remember{mutableFloatStateOf(prefs.getInt("swear_level",0).toFloat())};var gap by remember{mutableStateOf(prefs.getInt("gap_hours",6).toString())}
  var days by remember{mutableStateOf(prefs.getInt("days_no_upload",3).toString())};var status by remember{mutableStateOf("")}
  var showGemini by remember{mutableStateOf(false)};var showYoutube by remember{mutableStateOf(false)};var auto by remember{mutableStateOf(prefs.getBoolean("auto_talk",true))}
  Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(18.dp)){
   Row(verticalAlignment=Alignment.CenterVertically){Text("‹",color=Cyan,fontSize=32.sp,modifier=Modifier.clickable{onBack()});Text("  सेटिंग",color=Color.White,fontSize=24.sp,fontWeight=FontWeight.Bold)}
   Spacer(Modifier.height(16.dp));SecretField("Gemini API Key",gemini,{gemini=it},showGemini){showGemini=!showGemini};SecretField("YouTube Data API Key",youtubeKey,{youtubeKey=it},showYoutube){showYoutube=!showYoutube}
   Field("चैनल हैंडल",handle,{handle=it},"@mychannel");Field("Live मॉडल ID",model,{model=it},GeminiLiveClient.DEFAULT_MODEL)
   Text("आवाज़ चुनो",color=Cyan,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp))
   listOf("Puck","Charon","Fenrir","Orus","Iapetus","Algieba").forEach{name->Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){RadioButton(voice==name,{voice=name});Text(name,color=Color.White);Spacer(Modifier.weight(1f));Text("▶ सुनो",color=Cyan,modifier=Modifier.clickable{status="नमूना सुनने के लिए मुख्य स्क्रीन से बातचीत शुरू करें।"})}}
   Text("मोड",color=Cyan,fontWeight=FontWeight.Bold);Row{listOf("दोस्ताना","मोटिवेशन","सीरियस").forEach{FilterChip(selected=mode==it,onClick={mode=it},label={Text(it)},modifier=Modifier.padding(end=4.dp))}}
   Text("गाली का लेवल: ${swear.toInt()}",color=Color.White);Slider(value=swear,onValueChange={swear=it},valueRange=0f..2f,steps=1)
   Field("कितने दिन वीडियो न डालूँ तो टोके",days,{days=it.filter(Char::isDigit)},"3");Field("टोकने के बीच न्यूनतम गैप (घंटे)",gap,{gap=it.filter(Char::isDigit)},"6")
   Row(verticalAlignment=Alignment.CenterVertically){Text("खुद बोलना चालू रखें",color=Color.White,modifier=Modifier.weight(1f));Switch(auto,{auto=it})}
   Button(onClick={runCatching{
    prefs.put("gemini_key",gemini.trim());prefs.put("youtube_key",youtubeKey.trim());prefs.put("channel_handle",handle.trim());prefs.put("live_model",model.trim());prefs.put("voice",voice);prefs.put("mode",mode);prefs.putInt("swear_level",swear.toInt());prefs.putInt("days_no_upload",days.toIntOrNull()?.coerceAtLeast(1)?:3);prefs.putInt("gap_hours",gap.toIntOrNull()?.coerceAtLeast(1)?:6);prefs.putBoolean("auto_talk",auto)
    check(prefs.get("gemini_key")==gemini.trim()){"सेव की पुष्टि नहीं हुई"};status=runCatching{"सेव हो गया · चैनल मिल गया: ${youtube.stats(true).channelName}"}.getOrElse{"सेव हो गया · चैनल डेटा नहीं मिला: ${it.message}"};onSaved()
   }.onFailure{status="सेव नहीं हुआ: ${it.message}"}},modifier=Modifier.fillMaxWidth()){Text("Save")}
   Button(onClick={status="टेस्ट रिमाइंडर: आज स्क्रिप्ट लिखी कि नहीं?"},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF33304B))){Text("अभी टेस्ट करो")}
   Text(status,color=Magenta,modifier=Modifier.padding(vertical=12.dp));Text("नोट: माइक्रोफोन अनुमति बातचीत शुरू करते समय माँगी जाएगी। बैटरी सेटिंग में YouTube Dost को Unrestricted करें।",color=Color.Gray,fontSize=12.sp)
   Button(onClick={startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))},modifier=Modifier.fillMaxWidth()){Text("ऐप / बैटरी सेटिंग खोलें")}
  }
 }
 @Composable private fun Field(label:String,value:String,onChange:(String)->Unit,hint:String){OutlinedTextField(value,onChange,Modifier.fillMaxWidth().padding(vertical=5.dp),label={Text(label)},placeholder={Text(hint)},singleLine=true)}
 @Composable private fun SecretField(label:String,value:String,onChange:(String)->Unit,visible:Boolean,toggle:()->Unit){OutlinedTextField(value,onChange,Modifier.fillMaxWidth().padding(vertical=5.dp),label={Text(label)},singleLine=true,visualTransformation=if(visible)VisualTransformation.None else PasswordVisualTransformation(),trailingIcon={Text(if(visible)"छुपाएँ"else"दिखाएँ",color=Cyan,modifier=Modifier.clickable{toggle()}.padding(8.dp))})}
}