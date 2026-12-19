package com.hisaab.app

import android.media.*
import android.util.Base64
import okhttp3.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class LiveVoiceManager(
    private val key: String,
    private val status: (String) -> Unit,
    private val transcript: (String, Boolean) -> Unit,
    private val action: (String, JSONObject) -> String
) {
    private val active = AtomicBoolean(false)
    private var socket: WebSocket? = null
    private var recorder: AudioRecord? = null
    private var track: AudioTrack? = null
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()

    fun start() {
        if (key.isBlank()) { status("Settings में Gemini API key डालें"); return }
        if (!active.compareAndSet(false, true)) return
        status("Gemini Live से कनेक्ट हो रहा है…")
        val req = Request.Builder().url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=$key").build()
        socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) { ws.send(setup().toString()) }
            override fun onMessage(ws: WebSocket, text: String) { receive(ws, JSONObject(text)) }
            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) { status("Gemini Live error: ${t.message}"); stop() }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) { status("Live बंद: $reason"); stop() }
        })
    }

    private fun setup(): JSONObject {
        val f = JSONArray()
        f.put(decl("record_credit", "व्यक्ति के खाते में उधार जोड़ें", "name" to "STRING", "amount" to "NUMBER", "phone" to "STRING", "note" to "STRING", required = listOf("name","amount")))
        f.put(decl("record_payment", "व्यक्ति से मिला भुगतान दर्ज करें", "name" to "STRING", "amount" to "NUMBER", "note" to "STRING", required = listOf("name","amount")))
        f.put(decl("get_balance", "नाम से व्यक्ति का बाकी हिसाब देखें", "name" to "STRING", required = listOf("name")))
        f.put(decl("list_dues", "सभी लोगों की बाकी रकम और कुल बाकी बताएं"))
        f.put(decl("draft_whatsapp_reminder", "नाम वाले व्यक्ति के लिए WhatsApp संदेश ड्राफ्ट बनाएं; भेजने से पहले पुष्टि जरूरी है", "name" to "STRING", required = listOf("name")))
        val prompt = "आप Hisaab दुकान के दोस्ताना हिंदी/हिंग्लिश वॉइस सहायक हैं। उधार जोड़ने पर record_credit तुरंत चलाएं; भुगतान पर record_payment; नाम का बाकी पूछने पर get_balance; कुल पूछने पर list_dues। नाम या रकम अस्पष्ट हो तो पूछें, अनुमान न लगाएं। हर सफल एंट्री के बाद नाम, रकम और नया बाकी दोहराएं। WhatsApp के लिए draft_whatsapp_reminder चलाएं, लेकिन कभी संदेश खुद न भेजें; पुष्टि के लिए ऐप ड्राफ्ट दिखाएगा।"
        return JSONObject().put("setup", JSONObject()
            .put("model","models/gemini-3.8-live")
            .put("generationConfig",JSONObject().put("responseModalities",JSONArray().put("AUDIO")))
            .put("systemInstruction",JSONObject().put("parts",JSONArray().put(JSONObject().put("text",prompt))))
            .put("inputAudioTranscription",JSONObject()).put("outputAudioTranscription",JSONObject())
            .put("tools",JSONArray().put(JSONObject().put("functionDeclarations",f))))
    }

    private fun decl(name: String, desc: String, vararg fields: Pair<String,String>, required: List<String> = emptyList()): JSONObject {
        val p = JSONObject()
        fields.forEach { p.put(it.first, JSONObject().put("type",it.second)) }
        val schema = JSONObject().put("type","OBJECT").put("properties",p)
        if (required.isNotEmpty()) schema.put("required",JSONArray(required))
        return JSONObject().put("name",name).put("description",desc).put("parameters",schema)
    }

    private fun receive(ws: WebSocket, msg: JSONObject) {
        if (msg.has("error")) { status("Gemini API error: " + (msg.optJSONObject("error")?.optString("message") ?: msg.optString("error"))); return }
        if (msg.has("setupComplete")) { status("कनेक्ट हो गया — बोलिए"); startMic(); return }
        if (msg.has("goAway")) { status("Gemini सत्र बंद होने वाला है; दोबारा कनेक्ट करें"); return }
        val server = msg.optJSONObject("serverContent")
        server?.optJSONObject("inputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let { transcript(it,true) }
        server?.optJSONObject("outputTranscription")?.optString("text")?.takeIf { it.isNotBlank() }?.let { transcript(it,false) }
        val parts = server?.optJSONObject("modelTurn")?.optJSONArray("parts")
        if (parts != null) for (i in 0 until parts.length()) {
            val data = parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data")
            if (!data.isNullOrBlank()) try { track?.write(Base64.decode(data,Base64.DEFAULT),0,Base64.decode(data,Base64.DEFAULT).size) } catch (_: Exception) {}
        }
        val calls = msg.optJSONObject("toolCall")?.optJSONArray("functionCalls")
        if (calls != null) {
            val responses = JSONArray()
            for (i in 0 until calls.length()) {
                val c = calls.getJSONObject(i); val n = c.optString("name")
                val result = action(n,c.optJSONObject("args") ?: JSONObject())
                responses.put(JSONObject().put("id",c.optString("id")).put("name",n).put("response",JSONObject().put("result",result)))
            }
            ws.send(JSONObject().put("toolResponse",JSONObject().put("functionResponses",responses)).toString())
        }
    }

    private fun startMic() {
        try {
            val inputMin = AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
            val outputMin = AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(8192)
            recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,inputMin*2)
            track = AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(outputMin*2).setTransferMode(AudioTrack.MODE_STREAM).build()
            recorder?.startRecording(); track?.play()
            thread(name="HisaabLiveMic") {
                val b=ByteArray(2048)
                while(active.get()) {
                    val n=recorder?.read(b,0,b.size) ?: -1
                    if(n>0) {
                        val audio = JSONObject()
                            .put("mimeType", "audio/pcm;rate=16000")
                            .put("data", Base64.encodeToString(b, 0, n, Base64.NO_WRAP))
                        val sent = socket?.send(JSONObject()
                            .put("realtimeInput", JSONObject().put("audio", audio)).toString()) ?: false
                        if (!sent) status("माइक ऑडियो भेजा नहीं जा सका — कनेक्शन जाँचें")
                    }
                }
            }
        } catch(e: Exception) { status("माइक शुरू नहीं हुआ: ${e.message}"); stop() }
    }

    fun stop() {
        active.set(false)
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        try { track?.stop(); track?.release() } catch (_: Exception) {}
        recorder=null; track=null
        socket?.close(1000,"User stopped"); socket=null
    }
}