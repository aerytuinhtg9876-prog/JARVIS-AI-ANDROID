package com.ytdost.app.live
import android.content.Context
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Base64
import com.ytdost.app.data.AppPrefs
import com.ytdost.app.data.YouTubeRepository
import kotlinx.coroutines.*
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

class GeminiLiveClient(private val context:Context,private val prefs:AppPrefs,private val youtube:YouTubeRepository,private val onState:(String)->Unit,private val onTranscript:(String,Boolean)->Unit,private val onLevel:(Float)->Unit){
 companion object{const val DEFAULT_MODEL="gemini-2.5-flash-native-audio-preview-12-2025"}
 private val http=OkHttpClient.Builder().readTimeout(0,TimeUnit.MILLISECONDS).build()
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private var ws:WebSocket?=null;private var recorder:AudioRecord?=null;private var player:AudioTrack?=null;private var mic:Job?=null
 @Volatile private var ready=false;@Volatile private var active=false
 fun connect(){
  val key=prefs.get("gemini_key");if(key.isBlank()){onState("Gemini API Key डालें");return}
  disconnect();onState("Gemini Live से जुड़ रहा है…")
  val url="wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="+java.net.URLEncoder.encode(key,"UTF-8")
  ws=http.newWebSocket(Request.Builder().url(url).build(),object:WebSocketListener(){
   override fun onOpen(webSocket:WebSocket,response:Response){
    val contextInfo=runCatching{val s=youtube.stats(true);"Channel ${s.channelName}; subscribers ${s.subscribers}; views ${s.views}; videos ${s.videoCount}; latest video ${s.lastVideo?.title}"} .getOrElse{"YouTube data unavailable. Never invent analytics."}
    val voice = prefs.get("voice", "Puck")
    val mode = prefs.get("mode", "दोस्ताना")
    val language = prefs.get("language", "Hinglish")
    val swearLevel = prefs.getInt("swear_level", 1)
    val continuous = prefs.getBoolean("auto_talk", true)
    val personality = when (mode) {
     "मजाकिया" -> "Be playful, witty and funny; use friendly jokes without humiliating the user."
     "मोटिवेशन" -> "Be encouraging, energetic and supportive; give practical next steps."
     "सीरियस" -> "Be calm, direct, respectful and professional; avoid jokes."
     "रोस्ट" -> "Use friendly roast-style banter and playful teasing, but never target protected traits or genuinely hurt the user."
     else -> "Act like the user's close, trustworthy friend: warm, casual, caring, natural and supportive."
    }
    val languageRule = when (language) {
     "हिंदी" -> "Speak natural everyday Hindi."
     "English" -> "Speak clear, casual English."
     else -> "Speak natural Hindi-English Hinglish, matching the user's words."
    }
    val slangRule = when (swearLevel) {
     0 -> "Use clean language only; no profanity."
     1 -> "Mild everyday slang is okay occasionally if the user uses it first; keep it friendly."
     else -> "A little mild, non-targeted profanity may be used in casual banter when it fits the user's tone. Never use slurs, hate speech, threats, sexual harassment, or abusive attacks."
    }
    val conversationRule = if (continuous) "Keep a natural back-and-forth conversation, but do not interrupt or speak over the user." else "Answer when the user speaks; do not proactively start new topics or keep prompting."
    val instruction = "You are YouTube Dost, the user's close AI friend and practical YouTube growth companion. $personality $languageRule $slangRule $conversationRule Keep replies short, natural and useful. Be honest about what you can and cannot do. Use these real channel stats only when available: $contextInfo. Never invent analytics, views, subscribers, uploads or completed actions."
    val setup=JSONObject().put("setup",JSONObject().put("model","models/${prefs.get("live_model",DEFAULT_MODEL)}")
     .put("generationConfig",JSONObject().put("responseModalities",JSONArray().put("AUDIO")).put("speechConfig",JSONObject().put("voiceConfig",JSONObject().put("prebuiltVoiceConfig",JSONObject().put("voiceName",voice)))))
     .put("systemInstruction",JSONObject().put("parts",JSONArray().put(JSONObject().put("text",instruction))))
     .put("inputAudioTranscription",JSONObject()).put("outputAudioTranscription",JSONObject()))
    webSocket.send(setup.toString())
   }
   override fun onMessage(webSocket:WebSocket,text:String){handle(text)}
   override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){ready=false;stopMic();onState("Gemini Live error: ${t.message}")}
   override fun onClosed(webSocket:WebSocket,code:Int,reason:String){ready=false;stopMic();onState("कनेक्शन बंद: $reason")}
  })
 }
 private fun handle(raw:String){runCatching{
  val root=JSONObject(raw);if(root.has("setupComplete")){ready=true;onState("YouTube Dost ऑनलाइन — बोलिए");startMic();return}
  val sc=root.optJSONObject("serverContent")?:return
  if(sc.optBoolean("interrupted")){player?.pause();player?.flush()}
  sc.optJSONObject("inputTranscription")?.optString("text")?.takeIf{it.isNotBlank()}?.let{onTranscript(it,true)}
  sc.optJSONObject("outputTranscription")?.optString("text")?.takeIf{it.isNotBlank()}?.let{onTranscript(it,false)}
  val parts=sc.optJSONObject("modelTurn")?.optJSONArray("parts")?:JSONArray()
  for(i in 0 until parts.length()){val data=parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data")?:continue;val bytes=Base64.decode(data,Base64.DEFAULT);play(bytes)}
  if(sc.optBoolean("turnComplete"))onState("सुन रहा हूँ…")
 }.onFailure{onState("डेटा समस्या: ${it.message}")}}
 private fun play(bytes:ByteArray){if(player==null){val size=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096);player=AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(size*2).setTransferMode(AudioTrack.MODE_STREAM).build().also{it.play()}};player?.write(bytes,0,bytes.size)}
 private fun startMic(){if(active||!ready)return;active=true
  runCatching{
   val size=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
   recorder=AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size*2)
   recorder?.audioSessionId?.let{if(AcousticEchoCanceler.isAvailable())AcousticEchoCanceler.create(it)?.enabled=true;if(NoiseSuppressor.isAvailable())NoiseSuppressor.create(it)?.enabled=true}
   recorder?.startRecording();onState("सुन रहा हूँ…")
   mic=scope.launch{val buf=ShortArray(1600);while(isActive&&active&&ready){val n=recorder?.read(buf,0,buf.size)?:-1;if(n>0){var sum=0.0;val bytes=ByteArray(n*2);for(i in 0 until n){val x=buf[i].toDouble();sum+=x*x;bytes[i*2]=(buf[i].toInt()and 255).toByte();bytes[i*2+1]=(buf[i].toInt()shr 8).toByte()};onLevel((sqrt(sum/n)/12000).toFloat().coerceIn(0f,1f));ws?.send(JSONObject().put("realtimeInput",JSONObject().put("audio",JSONObject().put("mimeType","audio/pcm;rate=16000").put("data",Base64.encodeToString(bytes,Base64.NO_WRAP)))).toString())}}}
  }.onFailure{onState("माइक चालू नहीं हुआ: ${it.message}");stopMic()}
 }
 fun sendText(text:String){if(ready)ws?.send(JSONObject().put("clientContent",JSONObject().put("turns",JSONArray().put(JSONObject().put("role","user").put("parts",JSONArray().put(JSONObject().put("text",text))))).put("turnComplete",true)).toString())}
 private fun stopMic(){active=false;mic?.cancel();runCatching{recorder?.stop()};recorder?.release();recorder=null;player?.pause();player?.flush();player?.release();player=null}
 fun disconnect(){ready=false;stopMic();ws?.close(1000,"user stop");ws=null;onState("बातचीत बंद")}
}