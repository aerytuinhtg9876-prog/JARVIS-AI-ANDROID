package com.ytdost.app.live

import android.util.Base64
import com.ytdost.app.data.Http
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

interface LiveListener {
    fun onReady() {}
    fun onAudio(pcm: ByteArray) {}
    fun onInputText(text: String) {}
    fun onOutputText(text: String) {}
    fun onInterrupted() {}
    fun onTurnComplete() {}
    fun onToolCall(callId: String, name: String, args: JSONObject) {}
    fun onError(message: String) {}
    fun onClosed() {}
}

/** Gemini Live API (WebSocket) का सीधा क्लाइंट। */
class GeminiLiveClient(private val listener: LiveListener) {
    private var ws: WebSocket? = null
    @Volatile private var ready = false
    @Volatile private var closedByUs = false
    private val finished = AtomicBoolean(false)

    fun connect(apiKey: String, model: String, voice: String, systemPrompt: String, tools: JSONArray?) {
        val url = "wss://generativelanguage.googleapis.com/ws/" +
                "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent" +
                "?key=" + apiKey
        val req = Request.Builder().url(url).build()
        ws = Http.wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setup = JSONObject()
                setup.put("model", if (model.startsWith("models/")) model else "models/$model")
                setup.put("generationConfig", JSONObject()
                    .put("responseModalities", JSONArray().put("AUDIO"))
                    .put("speechConfig", JSONObject().put("voiceConfig", JSONObject()
                        .put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
                setup.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                if (tools != null) setup.put("tools", tools)
                setup.put("inputAudioTranscription", JSONObject())
                setup.put("outputAudioTranscription", JSONObject())
                webSocket.send(JSONObject().put("setup", setup).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) { handle(text) }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) { handle(bytes.utf8()) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                if (code == 1000 || code == 1005) finish(null) else {
                    val r = reason.trim().take(160)
                    finish(if (code == 1007 || code == 1008)
                        "Gemini ने सेटअप मना कर दिया ($code): $r\nसेटिंग में मॉडल का नाम या Key देखो।"
                    else "कनेक्शन बंद हो गया ($code) $r")
                }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { finish(null) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val code = response?.code
                val msg = when (code) {
                    400, 401, 403 -> "Gemini API Key गलत है या इस मॉडल की इजाज़त नहीं ($code)"
                    404 -> "मॉडल नहीं मिला। सेटिंग में मॉडल का नाम बदलकर देखो।"
                    429 -> "Gemini की लिमिट पूरी हो गई (429)। थोड़ी देर बाद कोशिश करो।"
                    else -> "कनेक्शन नहीं बन पाया: ${t.message ?: "इंटरनेट देखो"}"
                }
                finish(msg)
            }
        })
    }

    private fun finish(error: String?) {
        if (closedByUs || !finished.compareAndSet(false, true)) return
        if (error != null) listener.onError(error) else listener.onClosed()
    }

    private fun handle(s: String) {
        val o = try { JSONObject(s) } catch (e: Exception) { return }
        if (o.has("setupComplete")) { ready = true; listener.onReady(); return }
        val sc = o.optJSONObject("serverContent")
        if (sc != null) {
            val parts = sc.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) for (i in 0 until parts.length()) {
                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                val data = inline.optString("data")
                if (data.isNotEmpty()) listener.onAudio(Base64.decode(data, Base64.DEFAULT))
            }
            val inT = sc.optJSONObject("inputTranscription")?.optString("text").orEmpty()
            if (inT.isNotEmpty()) listener.onInputText(inT)
            val outT = sc.optJSONObject("outputTranscription")?.optString("text").orEmpty()
            if (outT.isNotEmpty()) listener.onOutputText(outT)
            if (sc.optBoolean("interrupted")) listener.onInterrupted()
            if (sc.optBoolean("turnComplete")) listener.onTurnComplete()
        }
        val tc = o.optJSONObject("toolCall")?.optJSONArray("functionCalls")
        if (tc != null) for (i in 0 until tc.length()) {
            val fc = tc.optJSONObject(i) ?: continue
            listener.onToolCall(fc.optString("id"), fc.optString("name"), fc.optJSONObject("args") ?: JSONObject())
        }
    }

    fun sendAudio(buf: ByteArray, len: Int) {
        if (!ready) return
        val b64 = Base64.encodeToString(buf, 0, len, Base64.NO_WRAP)
        ws?.send("{\"realtimeInput\":{\"audio\":{\"data\":\"$b64\",\"mimeType\":\"audio/pcm;rate=16000\"}}}")
    }

    fun sendText(text: String) {
        ws?.send(JSONObject().put("realtimeInput", JSONObject().put("text", text)).toString())
    }

    fun sendToolResponse(callId: String, name: String, response: JSONObject) {
        val fr = JSONObject().put("id", callId).put("name", name).put("response", response)
        ws?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", JSONArray().put(fr))).toString())
    }

    fun close() {
        closedByUs = true
        ready = false
        try { ws?.close(1000, "bye") } catch (e: Exception) { }
        ws = null
    }
}
