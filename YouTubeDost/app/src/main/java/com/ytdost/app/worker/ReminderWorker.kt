package com.ytdost.app.worker
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ytdost.app.MainActivity
import com.ytdost.app.data.AppPrefs
import com.ytdost.app.data.YouTubeRepository
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
class ReminderWorker(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
 override suspend fun doWork():Result=runCatching{
  val p=AppPrefs(applicationContext);if(!p.getBoolean("auto_talk",true))return Result.success()
  val now=LocalTime.now();if(!now.isBefore(LocalTime.of(8,0))&&now.isBefore(LocalTime.of(23,0))){}else return Result.success()
  val last=p.get("last_notify_at").toLongOrNull()?:0L;val gap=p.getInt("gap_hours",6).coerceAtLeast(1)*3600000L
  if(System.currentTimeMillis()-last<gap)return Result.success()
  val stats=YouTubeRepository(p).stats(true);val video=stats.lastVideo?:return Result.success()
  val published=runCatching{Instant.parse(video.publishedAt)}.getOrNull()?:return Result.success()
  val days=Duration.between(published,Instant.now()).toDays()
  if(days>=p.getInt("days_no_upload",3)){
   val message=when(p.get("mode","दोस्ताना")){"मोटिवेशन"->"चलो आज एक नया वीडियो बनाते हैं! आखिरी वीडियो को $days दिन हो गए।";"सीरियस"->"आखिरी वीडियो को $days दिन हो गए हैं। आज अगला वीडियो अपलोड करने की योजना बनाइए।";else->"भाई, आखिरी वीडियो को $days दिन हो गए। आज कुछ नया डालते हैं!"}
   notify(message);p.put("last_notify_at",System.currentTimeMillis().toString())
  };Result.success()
 }.getOrElse{Result.retry()}
 private fun notify(message:String){
  val manager=applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager;val id="youtube_dost_reminders"
  if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(NotificationChannel(id,"YouTube Dost reminders",NotificationManager.IMPORTANCE_DEFAULT))
  val intent=Intent(applicationContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
  val pending=PendingIntent.getActivity(applicationContext,10,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  manager.notify(1001,NotificationCompat.Builder(applicationContext,id).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("YouTube Dost").setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message)).setContentIntent(pending).setAutoCancel(true).build())
 }
}
class BootReceiver:android.content.BroadcastReceiver(){
 override fun onReceive(context:Context,intent:Intent?){if(intent?.action==Intent.ACTION_BOOT_COMPLETED){val r=androidx.work.PeriodicWorkRequestBuilder<ReminderWorker>(30,java.util.concurrent.TimeUnit.MINUTES).build();androidx.work.WorkManager.getInstance(context).enqueueUniquePeriodicWork("youtube_dost_checks",androidx.work.ExistingPeriodicWorkPolicy.UPDATE,r)}}
}
