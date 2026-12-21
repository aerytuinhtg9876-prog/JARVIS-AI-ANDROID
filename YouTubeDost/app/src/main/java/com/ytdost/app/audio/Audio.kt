package com.ytdost.app.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/** 16-bit little-endian PCM का volume (0..1) */
fun pcmLevel(buf: ByteArray, n: Int): Float {
    var sum = 0.0
    var i = 0
    var count = 0
    while (i + 1 < n) {
        val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
        sum += (s * s).toDouble()
        count++
        i += 2
    }
    if (count == 0) return 0f
    val r = sqrt(sum / count) / 32768.0
    return (r * 6.0).coerceIn(0.0, 1.0).toFloat()
}

/** माइक से 16 kHz mono PCM लगातार निकालता है */
class MicRecorder(
    private val onChunk: (ByteArray, Int) -> Unit,
    private val onLevel: (Float) -> Unit
) {
    private var record: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    var hasAec: Boolean = false
        private set

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        return try {
            val sampleRate = 16000
            val chunk = 1280 // 40 ms
            val min = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (min <= 0) return false
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, chunk * 4)
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            if (AcousticEchoCanceler.isAvailable()) {
                val e = AcousticEchoCanceler.create(rec.audioSessionId)
                if (e != null) {
                    e.setEnabled(true)
                    aec = e
                    hasAec = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                val n = NoiseSuppressor.create(rec.audioSessionId)
                if (n != null) {
                    n.setEnabled(true)
                    ns = n
                }
            }
            record = rec
            rec.startRecording()
            running = true
            val t = Thread({ loop(rec, chunk) }, "yt-mic")
            thread = t
            t.start()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun loop(rec: AudioRecord, chunk: Int) {
        val buf = ByteArray(chunk)
        while (running) {
            val n = rec.read(buf, 0, chunk)
            if (n > 0) {
                onLevel(pcmLevel(buf, n))
                onChunk(buf, n)
            } else if (n < 0) {
                break
            }
        }
    }

    fun stop() {
        running = false
        try { thread?.join(300) } catch (e: Exception) { }
        thread = null
        try { record?.stop() } catch (e: Exception) { }
        try { record?.release() } catch (e: Exception) { }
        record = null
        try { aec?.release() } catch (e: Exception) { }
        try { ns?.release() } catch (e: Exception) { }
        aec = null
        ns = null
    }
}

/** Gemini से आ रहा 24 kHz mono PCM तुरंत बजाता है */
class SpeakerPlayer(private val onLevel: (Float) -> Unit) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private var track: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile private var running = false
    @Volatile private var lastActive = 0L

    fun start(): Boolean {
        return try {
            val sr = 24000
            val min = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min * 2, 24000))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            t.play()
            track = t
            running = true
            val th = Thread({ loop(t) }, "yt-speaker")
            thread = th
            th.start()
            true
        } catch (e: Exception) { false }
    }

    private fun loop(t: AudioTrack) {
        while (running) {
            val chunk = try { queue.poll(80, TimeUnit.MILLISECONDS) } catch (e: InterruptedException) { null }
            if (chunk == null) { onLevel(0f); continue }
            onLevel(pcmLevel(chunk, chunk.size))
            try { t.write(chunk, 0, chunk.size) } catch (e: Exception) { break }
            lastActive = System.currentTimeMillis()
        }
    }

    fun enqueue(pcm: ByteArray) { queue.offer(pcm) }

    /** बीच में टोकने (barge-in) पर बजना तुरंत रोको */
    fun flush() {
        queue.clear()
        try { track?.pause(); track?.flush(); track?.play() } catch (e: Exception) { }
        lastActive = 0L
    }

    fun isBusy(): Boolean = queue.isNotEmpty() || System.currentTimeMillis() - lastActive < 500

    fun stop() {
        running = false
        queue.clear()
        try { thread?.interrupt() } catch (e: Exception) { }
        thread = null
        try { track?.stop() } catch (e: Exception) { }
        try { track?.release() } catch (e: Exception) { }
        track = null
    }
}
