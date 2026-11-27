package ph.tttbe.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import ph.tttbe.review.*
import ph.tttbe.storage.AndroidStore
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

val manila: ZoneId = ZoneId.of("Asia/Manila")
val clockLabel: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
fun clock(minute: Int): String = LocalTime.ofSecondOfDay(minute * 60L).format(clockLabel)
fun following(minute: Int, now: Instant): Instant {
    val local = now.atZone(manila)
    val candidate = local.toLocalDate().atTime(LocalTime.ofSecondOfDay(minute*60L)).atZone(manila)
    return (if (candidate.toInstant()>now) candidate else candidate.plusDays(1)).toInstant()
}

class PracticeApp : Application() {
    val updates by lazy { EditionUpdates(this) }
    val worker = Executors.newSingleThreadExecutor()
    val db by lazy { AndroidStore(this) }
    val review by lazy { Review(db) }; val morning by lazy { Morning(db) }
    val occurrences by lazy { Occurrences(db) }; val keys by lazy { AlarmKeys(this) }
    val occurrence=kotlinx.coroutines.flow.MutableStateFlow<Occurrence?>(null)
    @Volatile var emergencyLeaving=false
    val serviceAccessFailed=kotlinx.coroutines.flow.MutableStateFlow(false)
    val prefs by lazy { getSharedPreferences("practice", MODE_PRIVATE) }
    val notices by lazy { getSystemService(NotificationManager::class.java) }
    val alarms by lazy { getSystemService(AlarmManager::class.java) }
    val started get() = prefs.getBoolean("started",false)
    val nightMinute get() = prefs.getInt("nightMinute",21*60)
    fun initPractice() {
        if (started) return
        db.transaction { DayOfWeek.entries.forEach { morning.setDay(it,LocalTime.of(7,0)) } }
        prefs.edit().putBoolean("started",true).commit(); reconcile()
    }
    fun noticesAllowed() = notices.areNotificationsEnabled() && (Build.VERSION.SDK_INT<33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    override fun onCreate() {
        super.onCreate()
        notices.createNotificationChannel(NotificationChannel("bedtime","Quiet bedtime check-ins",NotificationManager.IMPORTANCE_LOW).apply {setSound(null,null);enableVibration(false);lockscreenVisibility=Notification.VISIBILITY_PRIVATE})
        notices.createNotificationChannel(NotificationChannel("review", "Study reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { lockscreenVisibility=Notification.VISIBILITY_PRIVATE })
        notices.createNotificationChannel(NotificationChannel("morning-audio","Morning alarm",NotificationManager.IMPORTANCE_HIGH).apply {setSound(null,null);enableVibration(false);lockscreenVisibility=Notification.VISIBILITY_PRIVATE})
    }
    private fun broadcast(action: String, token: Long=0L): PendingIntent = PendingIntent.getBroadcast(this,action.hashCode(),Intent(this,ReminderReceiver::class.java).setAction(action).putExtra("token",token),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun screen(action: String): PendingIntent = PendingIntent.getActivity(this,action.hashCode(),Intent(this,MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun alarm(action: String, at: Instant?) {
        val target=broadcast(action)
        if (at==null) alarms.cancel(target) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at.toEpochMilli(),target)
    }
    fun confirm() {
        val now=Instant.now(); morning.confirmSleep(now)
        prefs.edit().remove("nightToken").remove("deferPosted").commit(); notices.cancel(1); reconcile(now)
    }
    fun defer(minute: Int) {
        val now=Instant.now(); morning.remindAt(now,following(minute,now)); prefs.edit().remove("nightToken").remove("deferPosted").commit(); notices.cancel(1); reconcile(now)
    }
    fun exactAllowed()=Build.VERSION.SDK_INT<31 || alarms.canScheduleExactAlarms()
    fun phoneAllowed()=!packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) || checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED
    fun capable()=exactAllowed() && phoneAllowed() && noticesAllowed() && notices.getNotificationChannel("morning-audio")?.importance!=NotificationManager.IMPORTANCE_NONE
    fun publishOccurrence() { occurrence.value=occurrences.pending() }
    fun exact(at:Long?) { val intent=broadcast(EXACT); if(at==null || !exactAllowed()) alarms.cancel(intent) else try { alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,intent) } catch(_:SecurityException){ serviceAccessFailed.value=true } }
    fun syncAlarm(now:Instant, origin:String) {
        var pending=occurrences.pending(); val enabled=prefs.getBoolean("armedAudio",false) && keys.available() && !prefs.getBoolean("remindersOff",false)
        val heldDay=prefs.getString("emergencyDay",null)
        if(origin=="foreground") {emergencyLeaving=false;if(heldDay!=null)prefs.edit().remove("emergencyDay").commit();if(pending?.reason=="emergency"){occurrences.resume(pending.day,"emergency");pending=occurrences.pending()}}
        else if(pending!=null && pending.day==heldDay){occurrences.interrupt(pending.day,"emergency");publishOccurrence();exact(null);return}
        if(emergencyLeaving){publishOccurrence();return}
        if(!enabled && pending==null) {occurrences.cancelFuture();exact(null);publishOccurrence();return}
        if(!capable()) {exact(null);stopService(Intent(this,WakePlayback::class.java));if(pending!=null && noticesAllowed()) notices.notify(2,notification("Morning review due","Continuous alarm unavailable — ordinary reminder only.",screen(OPEN_ALARM)).build());publishOccurrence();return}
        if(pending==null) {
            val stamp=db.rows("SELECT at FROM bedtime WHERE kind='confirmed'").singleOrNull()?.single()?.toLong(); val next=stamp?.let {morning.nextReview(Instant.ofEpochMilli(it).plusMillis(1))?.toInstant()}
            if(next==null) {occurrences.cancelFuture();exact(null);publishOccurrence();return}
            if(occurrences.armed()?.due!=next.toEpochMilli()) occurrences.plan(next)
            if(next.atZone(manila).toLocalDate()<now.atZone(manila).toLocalDate()){occurrences.tick(now);db.exec("UPDATE bedtime SET kind='unset',at=0,sawLock=0 WHERE kind='confirmed' AND at=?",stamp.toString());exact(null);publishOccurrence();return}
            if(next>now) {exact(next.toEpochMilli());publishOccurrence();return}
            if(origin=="boot" && next.atZone(manila).toLocalDate()==now.atZone(manila).toLocalDate()) {exact(now.plusSeconds(2).toEpochMilli());publishOccurrence();return}
            pending=occurrences.tick(now)
        }
        publishOccurrence(); if(pending==null || pending.reason=="emergency") {exact(null);return}
        if(origin=="boot" || origin=="background") {if(!WakePlayback.alive) exact(now.plusSeconds(2).toEpochMilli());return}
        if(!WakePlayback.alive) try { startForegroundService(Intent(this,WakePlayback::class.java));serviceAccessFailed.value=false } catch(_:RuntimeException){serviceAccessFailed.value=true;if(noticesAllowed()) notices.notify(2,notification("Morning review due","Continuous alarm unavailable — ordinary reminder only.",screen(OPEN_REVIEW)).build())}
    }
    fun reconcile(now: Instant=Instant.now(),origin:String="background") {
        if (!started) return
        syncAlarm(now,origin)
        if (prefs.getBoolean("remindersOff",false)) { alarm(NIGHT,null); alarm(WAKE,null); notices.cancel(1); notices.cancel(2); return }
        val deferred=morning.nextBedtimeReminder()
        val regular=following(nightMinute,now)
        val night=when {
            deferred==null -> regular
            deferred>now -> deferred
            prefs.getLong("deferPosted",0)!=deferred.toEpochMilli() -> { postNight(now); prefs.edit().putLong("deferPosted",deferred.toEpochMilli()).commit(); regular }
            else -> regular
        }
        alarm(NIGHT,night)
        val stamp=db.rows("SELECT at FROM bedtime WHERE kind='confirmed'").singleOrNull()?.single()?.toLong()
        val due=stamp?.let { morning.nextReview(Instant.ofEpochMilli(it).plusMillis(1))?.toInstant() }
        if (due!=null && due<=now && now.atZone(manila).dayOfWeek.value.toString() in db.rows("SELECT day FROM weekday").flatten()) {
            val day=now.atZone(manila).toLocalDate()
            val minute=db.rows("SELECT minute FROM weekday WHERE day=?",day.dayOfWeek.value.toString()).single().single().toLong()
            val today=day.atStartOfDay(manila).plusMinutes(minute).toInstant()
            if (now<today) alarm(WAKE,today) else {
                val key="$stamp/$day"; if (prefs.getString("wakePosted",null)!=key && noticesAllowed()) {
                    val fallback=prefs.getBoolean("armedAudio",false) && (!capable() || serviceAccessFailed.value);notices.notify(2,notification("Your morning review is due",if(fallback) "Continuous alarm unavailable — ordinary reminder only." else "Open TTTBE to see today’s review.",screen(OPEN_REVIEW)).build()); prefs.edit().putString("wakePosted",key).commit()
                }; alarm(WAKE,morning.nextReview(now.plusSeconds(1))?.toInstant())
            }
        } else alarm(WAKE,if(due!=null && due<=now) morning.nextReview(now.plusSeconds(1))?.toInstant() else due)
    }
    private fun notification(title: String, body: String, intent: PendingIntent) = Notification.Builder(this,"review").setSmallIcon(R.drawable.notice).setContentTitle(title).setContentText(body).setContentIntent(intent).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true)
    fun postNight(now: Instant) {
        if (!noticesAllowed()) return
        val token=now.toEpochMilli(); prefs.edit().putLong("nightToken",token).commit()
        notices.notify(1,notification("Matutulog ka na ba?","Tell TTTBE when to prepare your next morning review.",screen(OPEN_SLEEP)).setChannelId("bedtime")
            .addAction(Notification.Action.Builder(null,"Oo",broadcast(YES,token)).build())
            .addAction(Notification.Action.Builder(null,"Hindi pa",screen(OPEN_DEFER)).build()).build())
    }
    fun receive(action: String?, token: Long) {
        if(action==EXACT){if(started) reconcile(Instant.now(),"exact");return}
        if (!started) return
        if (prefs.getBoolean("remindersOff",false) && action in setOf(YES,NIGHT,WAKE)) return
        when(action) {
            YES -> if (token!=0L && prefs.getLong("nightToken",0)==token) confirm()
            NIGHT -> { val now=Instant.now(); if (morning.nextBedtimeReminder()?.let { it<=now && prefs.getLong("deferPosted",0)!=it.toEpochMilli() }!=true) postNight(now); reconcile(now) }
            WAKE,Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED,AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> reconcile(Instant.now(),"boot")
        }
    }
    companion object {
        const val EXACT="ph.tttbe.EXACT"; const val OPEN_ALARM="ph.tttbe.OPEN_ALARM"
        const val NIGHT="ph.tttbe.NIGHT"; const val WAKE="ph.tttbe.WAKE"; const val YES="ph.tttbe.YES"
        const val OPEN_SLEEP="ph.tttbe.OPEN_SLEEP"; const val OPEN_DEFER="ph.tttbe.OPEN_DEFER"; const val OPEN_REVIEW="ph.tttbe.OPEN_REVIEW"
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app=context.applicationContext as PracticeApp; val pending=goAsync()
        app.worker.execute { try { app.receive(intent.action,intent.getLongExtra("token",0L)) } finally { pending.finish() } }
    }
}
