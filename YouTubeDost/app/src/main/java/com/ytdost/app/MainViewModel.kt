package com.ytdost.app

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytdost.app.ai.NudgeEngine
import com.ytdost.app.ai.NudgeText
import com.ytdost.app.ai.Persona
import com.ytdost.app.audio.MicRecorder
import com.ytdost.app.audio.SpeakerPlayer
import com.ytdost.app.data.Prefs
import com.ytdost.app.data.SettingsForm
import com.ytdost.app.live.GeminiLiveClient
import com.ytdost.app.live.LiveListener
import com.ytdost.app.work.Notifier
import com.ytdost.app.work.NudgeScheduler
import com.ytdost.app.yt.ChannelSnapshot
import com.ytdost.app.yt.YouTubeRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class Phase { IDLE, CONNECTING, LISTENING, SPEAKING }

data class UiState(
    val phase: Phase = Phase.IDLE,
    val userText: String = "",
    val botText: String = "",
    val error: String? = null,
    val info: String? = null,
    val snapshot: ChannelSnapshot? = null,
    val statsLoading: Boolean = false,
    val statsError: String? = null,
    val keysMissing: Boolean = true,
    val previewing: String? = null
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context = app.applicationContext
    private val prefs = Prefs.get(ctx)
    private val yt = YouTubeRepository()
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _ui = MutableStateFlow(UiState(keysMissing = prefs.geminiKey.isBlank()))
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private val _pendingNudge = MutableStateFlow<String?>(null)
    val pendingNudge: StateFlow<String?> = _pendingNudge.asStateFlow()

    private val _autoStart = MutableStateFlow(false)
    val autoStart: StateFlow<Boolean> = _autoStart.asStateFlow()

    private var client: GeminiLiveClient? = null
    private var mic: MicRecorder? = null
    private var player: SpeakerPlayer? = null

    @Volatile
    private var sessionId = 0

    @Volatile
    private var newTurn = true
    private var firstMessage: String? = null
    private var autoChecked = false

    private var previewClient: GeminiLiveClient? = null
    private var previewPlayer: SpeakerPlayer? = null

    @Volatile
    private var previewId = 0

    fun setError(msg: String) = _ui.update { it.copy(error = msg) }
    fun clearMessages() = _ui.update { it.copy(error = null, info = null) }
    fun setPendingNudge(t: String) { _pendingNudge.value = t }
    fun consumePending() { autoChecked = true; _pendingNudge.value = null }
    fun requestAutoStart() { _autoStart.value = true }
    fun consumeAutoStart() { _autoStart.value = false }
    fun currentForm(): SettingsForm = prefs.toForm()

    @Suppress("DEPRECATION")
    private fun routeAudio(on: Boolean) {
        try {
            if (on) {
                audio.mode = AudioManager.MODE_IN_COMMUNICATION
                audio.isSpeakerphoneOn = true
            } else {
                audio.isSpeakerphoneOn = false
                audio.mode = AudioManager.MODE_NORMAL
            }
        } catch (e: Exception) { }
    }

    fun startSession(nudge: String?) {
        if (_ui.value.phase != Phase.IDLE) return
        if (prefs.geminiKey.isBlank()) {
            _ui.update { it.copy(error = "पहले सेटिंग में Gemini API Key डालो", keysMissing = true) }
            return
        }
        stopPreview()
        val myId = ++sessionId
        newTurn = true
        _ui.update { it.copy(phase = Phase.CONNECTING, error = null, userText = "", botText = "") }

        viewModelScope.launch {
            val snap: ChannelSnapshot? = try {
                if (prefs.ytKey.isNotBlank() && prefs.handle.isNotBlank()) yt.snapshot(prefs.ytKey, prefs.handle) else null
            } catch (e: Exception) { _ui.value.snapshot }
            if (myId != sessionId) return@launch
            if (snap != null) _ui.update { it.copy(snapshot = snap) }

            val system = Persona.systemPrompt(prefs.mode, prefs.gaali, prefs.handle, snap)
            firstMessage = nudge?.let { Persona.nudgeOpening(it) }
            val p = SpeakerPlayer { lv ->
                if (myId == sessionId && _ui.value.phase == Phase.SPEAKING) _level.value = lv
            }
            if (!p.start()) {
                stopInternal()
                _ui.update { it.copy(error = "आवाज़ बजाने वाला चालू नहीं हो पाया") }
                return@launch
            }
            player = p
            routeAudio(true)
            val c = GeminiLiveClient(listenerFor(myId))
            client = c
            c.connect(prefs.geminiKey, prefs.model, prefs.voice, system, Persona.toolsJson())
        }
    }

    fun stop() { stopInternal(); stopPreview() }

    private fun stopInternal() {
        sessionId++
        try { mic?.stop() } catch (e: Exception) { }
        mic = null
        try { player?.stop() } catch (e: Exception) { }
        player = null
        client?.close()
        client = null
        routeAudio(false)
        _level.value = 0f
        _ui.update { it.copy(phase = Phase.IDLE) }
    }

    private fun startMic() {
        val m = MicRecorder(
            onChunk = { buf, n ->
                val c = client
                val pl = player
                val allowed = (mic?.hasAec == true) || pl == null || !pl.isBusy()
                if (c != null && allowed) c.sendAudio(buf, n)
            },
            onLevel = { lv -> if (_ui.value.phase == Phase.LISTENING) _level.value = lv }
        )
        mic = m
        if (!m.start()) {
            stopInternal()
            _ui.update { it.copy(error = "माइक चालू नहीं हो पाया। माइक की परमिशन देखो।") }
        }
    }

    private fun listenerFor(id: Int): LiveListener = object : LiveListener {
        override fun onReady() {
            if (id != sessionId) return
            _ui.update { it.copy(phase = Phase.LISTENING) }
            startMic()
            val fm = firstMessage
            firstMessage = null
            if (fm != null) client?.sendText(fm)
        }
        override fun onAudio(pcm: ByteArray) {
            if (id != sessionId) return
            player?.enqueue(pcm)
            if (_ui.value.phase != Phase.SPEAKING) _ui.update { it.copy(phase = Phase.SPEAKING) }
        }
        override fun onInputText(text: String) {
            if (id != sessionId) return
            val fresh = newTurn
            newTurn = false
            _ui.update { s -> if (fresh) s.copy(userText = text, botText = "") else s.copy(userText = s.userText + text) }
        }
        override fun onOutputText(text: String) {
            if (id != sessionId) return
            val fresh = newTurn
            newTurn = false
            _ui.update { s -> if (fresh) s.copy(userText = "", botText = text) else s.copy(botText = s.botText + text) }
        }
        override fun onInterrupted() {
            if (id != sessionId) return
            player?.flush()
            _level.value = 0f
            _ui.update { it.copy(phase = Phase.LISTENING) }
        }
        override fun onTurnComplete() {
            if (id != sessionId) return
            newTurn = true
            _level.value = 0f
            _ui.update { if (it.phase == Phase.SPEAKING) it.copy(phase = Phase.LISTENING) else it }
        }
        override fun onToolCall(callId: String, name: String, args: JSONObject) {
            if (id != sessionId) return
            viewModelScope.launch {
                val resp = runTool(name, args)
                if (id == sessionId) client?.sendToolResponse(callId, name, resp)
            }
        }
        override fun onError(message: String) {
            if (id != sessionId) return
            stopInternal()
            _ui.update { it.copy(error = message) }
        }
        override fun onClosed() { if (id == sessionId) stopInternal() }
    }

    private suspend fun runTool(name: String, args: JSONObject): JSONObject {
        return try {
            val snap = yt.snapshot(prefs.ytKey, prefs.handle)
            when (name) {
                "get_channel_stats" -> Persona.channelJson(snap)
                "get_last_video" -> {
                    val v = snap.videos.firstOrNull()
                    if (v != null) Persona.videoJson(v) else JSONObject().put("note", "कोई वीडियो नहीं मिला")
                }
                "get_recent_videos" -> {
                    val n = args.optInt("n", 5).coerceIn(1, 10)
                    val arr = JSONArray()
                    for (v in snap.videos.take(n)) arr.put(Persona.videoJson(v))
                    JSONObject().put("videos", arr)
                }
                else -> JSONObject().put("error", "ये tool मौजूद नहीं है")
            }
        } catch (e: Exception) { JSONObject().put("error", e.message ?: "आँकड़े नहीं मिले") }
    }

    fun refreshStats(force: Boolean = false, announce: Boolean = false) {
        if (prefs.ytKey.isBlank() || prefs.handle.isBlank()) {
            _ui.update { it.copy(snapshot = null, statsError = "सेटिंग में YouTube Key और चैनल हैंडल डालो") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(statsLoading = true, statsError = null) }
            try {
                val s = yt.snapshot(prefs.ytKey, prefs.handle, force)
                _ui.update {
                    it.copy(snapshot = s, statsLoading = false, statsError = null,
                        info = if (announce) "सेव हो गया ✅ चैनल मिल गया: ${s.channel.title}" else it.info)
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(statsLoading = false, statsError = e.message ?: "आँकड़े नहीं आए",
                        info = if (announce) "सेव हो गया ✅" else it.info)
                }
            }
        }
    }

    fun saveSettings(f: SettingsForm, onDone: (Boolean) -> Unit) {
        val ok = prefs.save(f)
        val verified = ok && prefs.geminiKey == f.geminiKey.trim() && prefs.ytKey == f.ytKey.trim()
        if (!verified) {
            _ui.update { it.copy(error = "सेव नहीं हो पाया, फिर से कोशिश करो") }
            onDone(false)
            return
        }
        stop()
        YouTubeRepository.invalidate()
        NudgeScheduler.update(ctx, f.nudgeEnabled && prefs.ytKey.isNotBlank() && prefs.handle.isNotBlank())
        _ui.update { it.copy(keysMissing = prefs.geminiKey.isBlank(), error = null, info = "सेव हो गया ✅", snapshot = null) }
        refreshStats(force = true, announce = true)
        onDone(true)
    }

    fun previewVoice(voice: String, key: String, model: String) {
        if (key.isBlank()) {
            _ui.update { it.copy(error = "आवाज़ सुनने के लिए पहले Gemini API Key डालो") }
            return
        }
        stop()
        val pid = ++previewId
        _ui.update { it.copy(previewing = voice, error = null) }
        val pl = SpeakerPlayer { }
        if (!pl.start()) {
            _ui.update { it.copy(previewing = null, error = "आवाज़ बजाने वाला चालू नहीं हो पाया") }
            return
        }
        previewPlayer = pl
        routeAudio(true)
        val listener = object : LiveListener {
            override fun onReady() {
                if (pid != previewId) return
                previewClient?.sendText("अबे यार, ये मेरी आवाज़ है। बोल, पसंद आई? चल अब चैनल पर वीडियो डाल दे!")
            }
            override fun onAudio(pcm: ByteArray) { if (pid == previewId) previewPlayer?.enqueue(pcm) }
            override fun onTurnComplete() {
                if (pid != previewId) return
                viewModelScope.launch { delay(1800); if (pid == previewId) stopPreview() }
            }
            override fun onError(message: String) {
                if (pid != previewId) return
                stopPreview()
                _ui.update { it.copy(error = message) }
            }
            override fun onClosed() { if (pid == previewId) stopPreview() }
        }
        val pc = GeminiLiveClient(listener)
        previewClient = pc
        pc.connect(key.trim(), model.trim().ifBlank { Prefs.DEFAULT_MODEL }, voice,
            "तुम एक दोस्ताना लड़के की आवाज़ हो। बस वही बोलो जो कहा जाए, छोटे और हँसमुख अंदाज़ में।", null)
    }

    private fun stopPreview() {
        previewId++
        previewClient?.close()
        previewClient = null
        previewPlayer?.stop()
        previewPlayer = null
        if (_ui.value.previewing != null) {
            routeAudio(false)
            _ui.update { it.copy(previewing = null) }
        }
    }

    fun maybeAutoNudge(hasMicPermission: Boolean) {
        if (autoChecked) return
        autoChecked = true
        if (!hasMicPermission || !prefs.nudgeEnabled || prefs.geminiKey.isBlank() ||
            prefs.ytKey.isBlank() || prefs.handle.isBlank()) return
        viewModelScope.launch {
            try {
                val snap = yt.snapshot(prefs.ytKey, prefs.handle)
                val n = NudgeEngine.evaluate(prefs, snap) ?: return@launch
                val text = NudgeText.build(prefs, snap, n)
                NudgeEngine.markShown(prefs, n)
                startSession(text)
            } catch (e: Exception) { }
        }
    }

    fun testNudge() {
        viewModelScope.launch {
            val snap = _ui.value.snapshot
            val n = NudgeEngine.sample(snap)
            _pendingNudge.value = NudgeText.build(prefs, snap, n)
        }
    }

    fun testNotification() {
        viewModelScope.launch {
            val snap = _ui.value.snapshot
            val n = NudgeEngine.sample(snap)
            Notifier.show(ctx, NudgeText.build(prefs, snap, n))
        }
    }

    override fun onCleared() {
        stopInternal()
        stopPreview()
        super.onCleared()
    }
}
