package com.ytdost.app.data
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
class YouTubeRepository(private val prefs:AppPrefs) {
 data class Stats(val channelName:String,val subscribers:String,val views:Long,val videoCount:Long,val uploadsId:String,val lastVideo:Video?)
 data class Video(val id:String,val title:String,val publishedAt:String,val views:Long,val likes:Long,val comments:Long)
 private val client=OkHttpClient.Builder().callTimeout(20,TimeUnit.SECONDS).build()
 private var cacheAt=0L; private var cached:Stats?=null
 @Synchronized fun stats(force:Boolean=false):Stats {
  if(!force&&cached!=null&&System.currentTimeMillis()-cacheAt<300000)return cached!!
  val key=prefs.get("youtube_key");val handle=prefs.get("channel_handle").removePrefix("@").trim()
  require(key.isNotBlank()){"YouTube API Key सेटिंग में डालें"};require(handle.isNotBlank()){"चैनल हैंडल डालें"}
  val channel=get("https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics,contentDetails&forHandle=%40${enc(handle)}&key=${enc(key)}")
  val items=channel.optJSONArray("items")?:throw IllegalStateException("चैनल नहीं मिला");if(items.length()==0)throw IllegalStateException("चैनल नहीं मिला")
  val item=items.getJSONObject(0);val sn=item.getJSONObject("snippet");val st=item.getJSONObject("statistics");val uploads=item.getJSONObject("contentDetails").getJSONObject("relatedPlaylists").getString("uploads")
  val vids=recent(uploads,10,key)
  val result=Stats(sn.optString("title","YouTube Channel"),if(st.optBoolean("hiddenSubscriberCount"))"Hidden" else st.optString("subscriberCount","0"),st.optString("viewCount","0").toLongOrNull()?:0L,st.optString("videoCount","0").toLongOrNull()?:0L,uploads,vids.firstOrNull())
  cached=result;cacheAt=System.currentTimeMillis();return result
 }
 fun recent(uploads:String,n:Int=10,key:String=prefs.get("youtube_key")):List<Video>{
  val list=get("https://www.googleapis.com/youtube/v3/playlistItems?part=contentDetails&playlistId=${enc(uploads)}&maxResults=${n.coerceIn(1,50)}&key=${enc(key)}").optJSONArray("items")?:return emptyList()
  val ids=(0 until list.length()).map{list.getJSONObject(it).getJSONObject("contentDetails").getString("videoId")};if(ids.isEmpty())return emptyList()
  val v=get("https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics&id=${ids.joinToString(","){enc(it)}}&key=${enc(key)}").optJSONArray("items")?:return emptyList()
  return (0 until v.length()).map{i->val x=v.getJSONObject(i);val s=x.optJSONObject("statistics")?:JSONObject();Video(x.optString("id"),x.optJSONObject("snippet")?.optString("title")?:"(बिना शीर्षक)",x.optJSONObject("snippet")?.optString("publishedAt")?:"",s.optString("viewCount","0").toLongOrNull()?:0L,s.optString("likeCount","0").toLongOrNull()?:0L,s.optString("commentCount","0").toLongOrNull()?:0L)}.sortedByDescending{it.publishedAt}
 }
 fun lastVideo()=stats().lastVideo
 private fun get(url:String):JSONObject {val response=client.newCall(Request.Builder().url(url).build()).execute();response.use{val body=it.body?.string().orEmpty();val json=JSONObject(body);if(!it.isSuccessful)throw IllegalStateException(json.optJSONObject("error")?.optString("message")?:"YouTube API error ${it.code}");return json}}
 private fun enc(s:String)=java.net.URLEncoder.encode(s,"UTF-8")
}
