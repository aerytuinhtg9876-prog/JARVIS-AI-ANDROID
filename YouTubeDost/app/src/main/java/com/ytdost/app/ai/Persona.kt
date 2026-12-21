package com.ytdost.app.ai

import com.ytdost.app.util.daysAgo
import com.ytdost.app.yt.ChannelSnapshot
import com.ytdost.app.yt.VideoInfo
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Persona {

    /** सीरियस मोड में गाली नहीं, मोटिवेशन में हद से हद हल्का */
    fun effectiveGaali(mode: Int, gaali: Int): Int = when (mode) {
        2 -> 0
        1 -> minOf(gaali, 1)
        else -> gaali.coerceIn(0, 2)
    }

    private fun modeText(mode: Int): String = when (mode) {
        1 -> "मोटिवेशन मोड: जोश दिलाओ, हिम्मत बढ़ाओ, छोटे-छोटे अगले कदम बताओ।"
        2 -> "सीरियस मोड: मज़ाक कम, सीधी काम की बात, साफ़ सुझाव।"
        else -> "दोस्ताना मोड: हँसी-मज़ाक, देसी लहजा, यारों वाली खिंचाई, पर काम की मदद भी करो।"
    }

    private fun gaaliText(level: Int): String = when (level) {
        0 -> "गाली बिल्कुल नहीं। साफ़ भाषा में, पर दोस्ताना अंदाज़ में बोलो।"
        1 -> "हल्की देसी खिंचाई चलेगी: 'अबे', 'यार', 'भाई', 'साले'। कोई भारी गाली नहीं।"
        else -> "देसी दोस्ती वाला रोस्ट चलेगा: 'साले', 'कमीने', 'हरामी', 'चूतिया' जैसे " +
                "हल्के-फुल्के तंज़, मज़ाक के अंदाज़ में, जैसे यार आपस में बोलते हैं। " +
                "हर वाक्य में नहीं, बीच-बीच में, और हमेशा आखिर में काम की बात पर लौटो।"
    }

    private fun rules(): String =
        "भाषा: हिंदी/हिंग्लिश, देसी बोलचाल। मुझसे 'तू/तेरा' में बात करो, जैसे पुराना यार करता है। " +
                "जवाब छोटे रखो: 1 से 3 वाक्य, फोन पर बात करने जैसे। " +
                "चैनल के आँकड़े हमेशा असली बताओ। ज़रूरत हो तो tools से माँगो " +
                "(get_channel_stats, get_last_video, get_recent_videos), कभी आँकड़े अंदाज़े से मत बोलो। " +
                "सीमाएँ: धमकी, हिंसा या यौन हिंसा वाली कोई लाइन नहीं। परिवार, धर्म, जाति या " +
                "शरीर पर कोई गाली नहीं। अगर मैं कहूँ 'सीरियस हो जा' या 'गाली मत दे', तो तुरंत बंद करो।"

    fun systemPrompt(mode: Int, gaali: Int, handle: String, snap: ChannelSnapshot?): String {
        val level = effectiveGaali(mode, gaali)
        return buildString {
            append("तुम मेरे पक्के दोस्त (यार) हो और मेरे YouTube चैनल के बारे में बात करते हो। ")
            append("तुम्हारा असली काम है मुझे अच्छे वीडियो बनाने और नियमित डालने के लिए धक्का देना। ")
            append(rules())
            append("\n\n")
            append(modeText(mode))
            append("\n")
            append(gaaliText(level))
            append("\n\n")
            append(
                "जब कोई संदेश '[खुद से बोलो]' से शुरू हो, तो उसमें दी गई बात को अपने शब्दों में, " +
                        "अपने अंदाज़ में, दोस्त की तरह खुद बात शुरू करते हुए बोलो, और आखिर में पूछो कि अब मैं क्या करने वाला हूँ।"
            )
            append("\n\n")
            append("अभी का समय: ")
            append(SimpleDateFormat("d MMMM yyyy, EEEE, HH:mm", Locale("hi", "IN")).format(Date()))
            append("\n")
            if (snap != null) {
                append(statsBlock(snap))
            } else {
                append("चैनल हैंडल: ").append(handle.ifBlank { "डाला नहीं गया" })
                append(" (आँकड़े अभी उपलब्ध नहीं)")
            }
        }
    }

    fun statsBlock(snap: ChannelSnapshot): String = buildString {
        val c = snap.channel
        append("चैनल: ${c.title} (${c.handle}). ")
        append(
            if (c.subsHidden) "सब्सक्राइबर: छुपे हुए. "
            else "सब्सक्राइबर: ${c.subscribers}. "
        )
        append("कुल व्यूज़: ${c.views}. कुल वीडियो: ${c.videoCount}.")
        val last = snap.videos.firstOrNull()
        if (last != null) {
            append("\nआखिरी वीडियो: '${last.title}' — ${daysAgo(last.publishedAtMillis)} दिन पहले, ")
            append("${last.views} व्यूज़, ${last.likes} लाइक।")
            val rest = snap.videos.drop(1).take(4)
            if (rest.isNotEmpty()) {
                append("\nउससे पहले के वीडियो: ")
                append(rest.joinToString("; ") { "'${it.title}' (${it.views} व्यूज़)" })
            }
        } else {
            append("\nअभी तक कोई वीडियो नहीं मिला।")
        }
    }

    fun nudgeOpening(text: String): String =
        "[खुद से बोलो] दोस्त की तरह तुम खुद बात शुरू करो। ये बात अपने अंदाज़ में बोलो " +
                "और फिर पूछो कि मैं क्या करने वाला हूँ: $text"

    /** नोटिफिकेशन वाला छोटा मैसेज बनवाने के लिए */
    fun nudgeSystem(mode: Int, gaali: Int): String {
        val level = effectiveGaali(mode, gaali)
        return "तुम मेरे पक्के दोस्त हो जो मेरे YouTube चैनल पर काम करवाने के लिए मुझे टोकता है। " +
                modeText(mode) + " " + gaaliText(level) + " " +
                "धमकी, हिंसा या यौन हिंसा वाली लाइन नहीं। परिवार, धर्म, जाति या शरीर पर कोई गाली नहीं। " +
                "सिर्फ एक छोटा मैसेज लिखो: अधिकतम 2 वाक्य, हिंदी/हिंग्लिश, 'तू' में बात करो। " +
                "सिर्फ मैसेज का टेक्स्ट दो। कोई भूमिका, कोई कोट्स, कोई इमोजी नहीं।"
    }

    // ---- Gemini Live के tools ----

    fun toolsJson(): JSONArray {
        val decls = JSONArray()
        decls.put(
            JSONObject()
                .put("name", "get_channel_stats")
                .put("description", "चैनल के सब्सक्राइबर, कुल व्यूज़ और वीडियो की गिनती देता है")
        )
        decls.put(
            JSONObject()
                .put("name", "get_last_video")
                .put("description", "आखिरी अपलोड किए वीडियो की जानकारी: टाइटल, कब डाला, व्यूज़, लाइक, कमेंट")
        )
        decls.put(
            JSONObject()
                .put("name", "get_recent_videos")
                .put("description", "हाल के वीडियो और उनके व्यूज़ की लिस्ट")
                .put(
                    "parameters",
                    JSONObject()
                        .put("type", "object")
                        .put(
                            "properties",
                            JSONObject().put(
                                "n",
                                JSONObject()
                                    .put("type", "integer")
                                    .put("description", "कितने वीडियो चाहिए (1 से 10)")
                            )
                        )
                )
        )
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    fun channelJson(s: ChannelSnapshot): JSONObject {
        val o = JSONObject()
        o.put("channel", s.channel.title)
        if (s.channel.subsHidden) o.put("subscribers", "छुपे हुए") else o.put("subscribers", s.channel.subscribers)
        o.put("total_views", s.channel.views)
        o.put("video_count", s.channel.videoCount)
        return o
    }

    fun videoJson(v: VideoInfo): JSONObject = JSONObject()
        .put("title", v.title)
        .put("days_ago", daysAgo(v.publishedAtMillis))
        .put("views", v.views)
        .put("likes", v.likes)
        .put("comments", v.comments)
}
