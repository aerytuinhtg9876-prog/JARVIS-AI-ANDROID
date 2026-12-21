package com.ytdost.app.ai

import com.ytdost.app.data.Http
import com.ytdost.app.data.Prefs
import com.ytdost.app.yt.ChannelSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Calendar
import com.ytdost.app.util.daysAgo

data class Nudge(
    val key: String,
    val situation: String,
    val params: Map<String, String> = emptyMap(),
    val milestone: Int = 0,
    val videoId: String = ""
)

object NudgeEngine {
    private val MILESTONES = intArrayOf(10, 50, 100, 250, 500, 1000, 2500, 5000, 10000, 25000, 50000, 100000, 250000, 500000, 1000000)

    fun inQuiet(hour: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> hour in start until end
        else -> hour >= start || hour < end
    }

    fun evaluate(p: Prefs, snap: ChannelSnapshot, now: Long = System.currentTimeMillis()): Nudge? {
        if (!p.nudgeEnabled) return null
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (inQuiet(hour, p.quietStart, p.quietEnd)) return null
        if (!snap.channel.subsHidden) {
            val subs = snap.channel.subscribers
            val reached = MILESTONES.lastOrNull { subs >= it.toLong() } ?: 0
            if (p.lastMilestone < 0) p.lastMilestone = reached
            else if (reached > p.lastMilestone) return Nudge("milestone", "चैनल के $reached सब्सक्राइबर पूरे हो गए, ये बड़ी खुशी की बात है।", mapOf("subs" to reached.toString()), reached)
        }
        if (now - p.lastNudgeAt < p.gapHours * 3_600_000L) return null
        val videos = snap.videos
        val last = videos.firstOrNull()
        if (last != null) {
            val days = daysAgo(last.publishedAtMillis, now)
            if (days >= p.nudgeDays) return Nudge("no_upload", "आखिरी वीडियो '${last.title}' $days दिन पहले डाला था, उसके बाद कुछ नहीं डाला।", mapOf("days" to days.toString(), "title" to last.title))
            if (videos.size >= 3 && days >= 1 && p.lastLowViewsId != last.id) {
                val avg = videos.drop(1).take(5).map { it.views }.average()
                if (avg >= 50.0 && last.views < avg * 0.5) return Nudge("low_views", "आखिरी वीडियो '${last.title}' पर सिर्फ ${last.views} व्यूज़ आए, पिछले वीडियो का औसत करीब ${avg.toLong()} था।", mapOf("views" to last.views.toString(), "title" to last.title), videoId = last.id)
            }
        }
        if (p.dailyEnabled && hour >= p.dailyHour) {
            val today = LocalDate.now().toEpochDay()
            if (p.lastDailyDay != today) return Nudge("daily", "रोज़ की याद: पूछना है कि आज स्क्रिप्ट या वीडियो पर काम हुआ या नहीं।")
        }
        return null
    }

    fun markShown(p: Prefs, n: Nudge, now: Long = System.currentTimeMillis()) {
        p.lastNudgeAt = now
        when (n.key) {
            "milestone" -> p.lastMilestone = n.milestone
            "daily" -> p.lastDailyDay = LocalDate.now().toEpochDay()
            "low_views" -> p.lastLowViewsId = n.videoId
        }
    }

    fun sample(snap: ChannelSnapshot?): Nudge {
        val days = snap?.videos?.firstOrNull()?.let { daysAgo(it.publishedAtMillis) }?.coerceAtLeast(4) ?: 4
        return Nudge("no_upload", "आखिरी वीडियो को $days दिन हो गए, उसके बाद कुछ नहीं डाला।", mapOf("days" to days.toString(), "title" to ""))
    }
}

object Templates {
    private val data: Map<String, List<List<String>>> = mapOf(
        "no_upload" to listOf(
            listOf("{days} दिन से कोई नया वीडियो नहीं आया। आज स्क्रिप्ट पर काम शुरू करो।", "आखिरी वीडियो को {days} दिन हो गए। नियमित अपलोड चैनल के लिए ज़रूरी है, आज एक वीडियो प्लान करो।"),
            listOf("भाई, {days} दिन हो गए, पर देर कभी नहीं होती। आज एक छोटा सा वीडियो डाल दे, फिर देख मोमेंटम कैसे बनता है!", "तू कर सकता है यार! {days} दिन का गैप है, आज स्क्रिप्ट लिख और शाम तक अपलोड कर दे।"),
            listOf("अरे भाई, {days} दिन हो गए, वीडियो कहाँ है? चैनल सूख रहा है, चल काम पर लग जा!", "यार {days} दिन से कुछ नहीं डाला। आज कुछ अच्छा सा बना डाल, सब इंतज़ार कर रहे हैं!"),
            listOf("अबे यार, {days} दिन हो गए, वीडियो कहाँ है? साले चैनल सूख रहा है, उठ और काम कर!", "साले, {days} दिन से कुछ नहीं डाला। आज कुछ बना, वरना चैनल पर जाले लग जाएँगे!"),
            listOf("साले, {days} दिन हो गए, वीडियो नहीं डाली। चूतिया बन रहा है क्या? चल अभी स्क्रिप्ट लिख!", "अबे कमीने, {days} दिन से चैनल सूना पड़ा है। रोता ही रहेगा या वीडियो भी डालेगा हरामी? चल उठ, काम कर!")
        ),
        "milestone" to listOf(
            listOf("चैनल {subs} सब्सक्राइबर पर पहुँच गया है। बधाई।"),
            listOf("वाह भाई, {subs} सब्सक्राइबर हो गए! ऐसे ही जोश बनाए रख, अगला लक्ष्य और बड़ा!"),
            listOf("वाह भाई, {subs} सब्सक्राइबर पूरे हो गए! मज़ा आ गया, अब अगली वीडियो की तैयारी कर!"),
            listOf("वाह साले, {subs} सब्सक्राइबर हो गए! अब ढीला मत पड़ जाना, अगली वीडियो डाल!"),
            listOf("अबे वाह कमीने, {subs} सब्सक्राइबर हो गए! अब सेलिब्रेशन में सोया मत रह जाना चूतिया, अगली वीडियो पर लग!")
        ),
        "low_views" to listOf(
            listOf("आखिरी वीडियो पर सिर्फ {views} व्यूज़ हैं, औसत से कम। अगली बार थंबनेल और टाइटल बदलकर देखो।"),
            listOf("आखिरी वीडियो पर व्यूज़ कम आए ({views}), पर चिंता मत कर। थंबनेल बदल, टाइटल सुधार, अगली वीडियो ज़बरदस्त होगी!"),
            listOf("भाई, आखिरी वीडियो पर {views} व्यूज़ ही आए। चल, थंबनेल बदलकर देख, फिर अगली में दम लगा!"),
            listOf("साले, आखिरी वीडियो पर सिर्फ {views} व्यूज़! थंबनेल बदल यार, कुछ तो गड़बड़ है।"),
            listOf("अबे चूतिया, आखिरी वीडियो पर सिर्फ {views} व्यूज़? थंबनेल में क्या बनाया था साले? चल बदल उसे और अगली में जान डाल!")
        ),
        "daily" to listOf(
            listOf("आज की स्क्रिप्ट लिखी या नहीं? कुछ समय चैनल को दो।"),
            listOf("रोज़ थोड़ा-थोड़ा काम, यही चैनल बड़ा करता है। आज की स्क्रिप्ट लिखी कि नहीं?"),
            listOf("अरे भाई, आज स्क्रिप्ट लिखी कि नहीं? थोड़ा टाइम चैनल को भी दे दे!"),
            listOf("साले, आज स्क्रिप्ट लिखी कि नहीं? रोज़ का काम रोज़ कर यार!"),
            listOf("अबे हरामी, आज स्क्रिप्ट लिखी कि नहीं? बैठा-बैठा रील देख रहा होगा चूतिया, चल उठ काम कर!")
        )
    )

    fun pick(n: Nudge, mode: Int, gaali: Int): String {
        val tone = when (mode) { 2 -> 0; 1 -> 1; else -> 2 + gaali.coerceIn(0, 2) }
        val list = data[n.key]?.getOrNull(tone) ?: return "चैनल पर काम कर ले भाई!"
        var s = list.random()
        for ((k, v) in n.params) s = s.replace("{" + k + "}", v)
        return s
    }
}

object GeminiText {
    private const val TEXT_MODEL = "gemini-flash-latest"
    suspend fun generate(apiKey: String, system: String, user: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", user)))))
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$TEXT_MODEL:generateContent")
                .header("x-goog-api-key", apiKey)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            Http.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else {
                    val j = JSONObject(resp.body?.string().orEmpty())
                    val parts = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                    val sb = StringBuilder()
                    for (i in 0 until parts.length()) {
                        val part = parts.getJSONObject(i)
                        if (!part.optBoolean("thought", false)) sb.append(part.optString("text"))
                    }
                    val out = sb.toString().trim().trim('"', '“', '”').trim()
                    if (out.isEmpty()) null else out
                }
            }
        } catch (e: Exception) { null }
    }
}

object NudgeText {
    suspend fun build(p: Prefs, snap: ChannelSnapshot?, n: Nudge): String {
        if (p.geminiKey.isNotBlank()) {
            val prompt = buildString {
                append("स्थिति: ").append(n.situation)
                if (snap != null) append("\n").append(Persona.statsBlock(snap))
                append("\nअब इस स्थिति पर मुझे टोकने वाला वो छोटा मैसेज लिखो।")
            }
            val ai = GeminiText.generate(p.geminiKey, Persona.nudgeSystem(p.mode, p.gaali), prompt)
            if (!ai.isNullOrBlank()) return ai
        }
        return Templates.pick(n, p.mode, p.gaali)
    }
}
