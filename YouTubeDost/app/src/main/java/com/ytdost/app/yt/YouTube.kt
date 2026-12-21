package com.ytdost.app.yt

import com.ytdost.app.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.time.Instant

data class ChannelStats(
    val title: String,
    val handle: String,
    val subscribers: Long,
    val subsHidden: Boolean,
    val views: Long,
    val videoCount: Long
)

data class VideoInfo(
    val id: String,
    val title: String,
    val publishedAtMillis: Long,
    val views: Long,
    val likes: Long,
    val comments: Long
)

data class ChannelSnapshot(
    val channel: ChannelStats,
    val videos: List<VideoInfo>,
    val fetchedAt: Long
)

class YouTubeException(message: String) : Exception(message)

class YouTubeRepository {

    companion object {
        @Volatile
        private var cache: ChannelSnapshot? = null

        @Volatile
        private var cacheKey: String = ""

        private const val TTL_MS = 5 * 60 * 1000L

        fun invalidate() {
            cache = null
            cacheKey = ""
        }
    }

    suspend fun snapshot(apiKey: String, handle: String, force: Boolean = false): ChannelSnapshot =
        withContext(Dispatchers.IO) {
            if (apiKey.isBlank() || handle.isBlank()) {
                throw YouTubeException("YouTube API Key और चैनल हैंडल सेटिंग में डालो")
            }
            val h = handle.trim().let { if (it.startsWith("@")) it else "@$it" }
            val key = "$apiKey|$h"
            val c = cache
            if (!force && c != null && key == cacheKey &&
                System.currentTimeMillis() - c.fetchedAt < TTL_MS
            ) {
                return@withContext c
            }

            val ch = get(
                "channels",
                mapOf("part" to "snippet,statistics,contentDetails", "forHandle" to h),
                apiKey
            )
            val items = ch.optJSONArray("items")
            if (items == null || items.length() == 0) {
                throw YouTubeException("चैनल नहीं मिला: $h — हैंडल चेक करो")
            }
            val c0 = items.getJSONObject(0)
            val st = c0.optJSONObject("statistics") ?: JSONObject()
            val title = c0.optJSONObject("snippet")?.optString("title").orEmpty()
            val uploads = c0.optJSONObject("contentDetails")
                ?.optJSONObject("relatedPlaylists")
                ?.optString("uploads").orEmpty()

            val stats = ChannelStats(
                title = title,
                handle = h,
                subscribers = st.optString("subscriberCount", "0").toLongOrNull() ?: 0L,
                subsHidden = st.optBoolean("hiddenSubscriberCount", false),
                views = st.optString("viewCount", "0").toLongOrNull() ?: 0L,
                videoCount = st.optString("videoCount", "0").toLongOrNull() ?: 0L
            )

            val videos = if (uploads.isEmpty()) {
                emptyList()
            } else {
                try {
                    loadVideos(apiKey, uploads)
                } catch (e: YouTubeException) {
                    emptyList()
                }
            }

            val snap = ChannelSnapshot(stats, videos, System.currentTimeMillis())
            cache = snap
            cacheKey = key
            snap
        }

    private fun loadVideos(apiKey: String, uploads: String): List<VideoInfo> {
        val pl = get(
            "playlistItems",
            mapOf("part" to "contentDetails", "playlistId" to uploads, "maxResults" to "10"),
            apiKey
        )
        val arr = pl.optJSONArray("items") ?: return emptyList()
        val ids = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val id = arr.getJSONObject(i).optJSONObject("contentDetails")
                ?.optString("videoId").orEmpty()
            if (id.isNotEmpty()) ids.add(id)
        }
        if (ids.isEmpty()) return emptyList()

        val vj = get(
            "videos",
            mapOf("part" to "snippet,statistics", "id" to ids.joinToString(",")),
            apiKey
        )
        val items = vj.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<VideoInfo>()
        for (i in 0 until items.length()) {
            val o = items.getJSONObject(i)
            val sn = o.optJSONObject("snippet")
            val st = o.optJSONObject("statistics")
            val published = try {
                Instant.parse(sn?.optString("publishedAt").orEmpty()).toEpochMilli()
            } catch (e: Exception) {
                0L
            }
            out.add(
                VideoInfo(
                    id = o.optString("id"),
                    title = sn?.optString("title").orEmpty(),
                    publishedAtMillis = published,
                    views = st?.optString("viewCount")?.toLongOrNull() ?: 0L,
                    likes = st?.optString("likeCount")?.toLongOrNull() ?: 0L,
                    comments = st?.optString("commentCount")?.toLongOrNull() ?: 0L
                )
            )
        }
        return out.sortedByDescending { it.publishedAtMillis }
    }

    private fun get(path: String, params: Map<String, String>, key: String): JSONObject {
        val b = HttpUrl.Builder()
            .scheme("https")
            .host("www.googleapis.com")
            .addPathSegments("youtube/v3/$path")
        for ((k, v) in params) b.addQueryParameter(k, v)
        b.addQueryParameter("key", key)
        val req = Request.Builder().url(b.build()).build()
        try {
            val result: JSONObject = Http.client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = try {
                        JSONObject(body).getJSONObject("error").getString("message")
                    } catch (e: Exception) {
                        "HTTP ${resp.code}"
                    }
                    throw YouTubeException(friendly(resp.code, msg))
                }
                JSONObject(body)
            }
            return result
        } catch (e: YouTubeException) {
            throw e
        } catch (e: java.io.IOException) {
            throw YouTubeException("इंटरनेट नहीं चल रहा या YouTube तक नहीं पहुँच पाए")
        }
    }

    private fun friendly(code: Int, msg: String): String = when {
        msg.contains("API key not valid", true) || msg.contains("keyInvalid", true) ->
            "YouTube API Key गलत है"
        code == 403 && msg.contains("quota", true) ->
            "YouTube API का आज का कोटा खत्म हो गया"
        code == 403 ->
            "YouTube API की इजाज़त नहीं मिली। Google Cloud में YouTube Data API v3 चालू करो।"
        else -> "YouTube से जवाब नहीं आया ($code): $msg"
    }
}
