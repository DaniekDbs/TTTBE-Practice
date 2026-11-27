package ph.tttbe.app

import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.media.*
import android.net.Uri
import android.os.*
import android.speech.tts.*
import android.telephony.*
import java.io.File
import java.util.Locale

internal val alarmAudio=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
internal fun toneId(name:String)=when(name){"Bell"->R.raw.bell;"Pulse"->R.raw.pulse;else->R.raw.folio}
internal fun player(context:Context,raw:Int,uri:Uri?=null):MediaPlayer {val media=MediaPlayer();try {media.setAudioAttributes(alarmAudio);if(uri!=null) media.setDataSource(context,uri) else context.resources.openRawResourceFd(raw).use {media.setDataSource(it.fileDescriptor,it.startOffset,it.length)};return media} catch(failure:Exception){media.release();throw failure} }

internal fun cacheSpeech(context:Context) {
    val final=File(context.filesDir,"daily-voice.wav"); if(final.exists()) return
    val temp=File.createTempFile("voice-",".wav",context.cacheDir); var tts:TextToSpeech?=null
    val handler=Handler(Looper.getMainLooper()); val cleanup=Runnable {tts?.shutdown();temp.delete()}
    tts=TextToSpeech(context){ status -> handler.post {val engine=tts ?: return@post; val voice=if(status==TextToSpeech.SUCCESS) engine.voices?.firstOrNull {it.locale.language==Locale.ENGLISH.language && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty()} else null
        if(voice==null){cleanup.run();return@post};engine.voice=voice;engine.setOnUtteranceProgressListener(object:UtteranceProgressListener(){override fun onStart(id:String){};override fun onDone(id:String){if(temp.length()>128) temp.renameTo(final);handler.post(cleanup)};override fun onError(id:String){handler.post(cleanup)}});engine.synthesizeToFile("Do your dailies now",Bundle(),temp,"daily");handler.postDelayed(cleanup,15000)
    } }
}

@Suppress("DEPRECATION") class WakePlayback:Service() {
    companion object { @Volatile var alive=false; @Volatile var toneCount=0L; @Volatile var phraseCount=0L; @Volatile var stoppedAt=0L }
    private val app get()=application as PracticeApp
    private var occurrenceDay:String?=null;private var closing=false
    private val handler=Handler(Looper.getMainLooper());private var media:MediaPlayer?=null;private var generation=0;private var inCall=false;private var focused=false;private var registered=false;private var held:PowerManager.WakeLock?=null
    private val audio by lazy {getSystemService(AudioManager::class.java)};private val phone by lazy {getSystemService(TelephonyManager::class.java)}
    private val request by lazy {AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(alarmAudio).setOnAudioFocusChangeListener({change -> if(change<=0){focused=false;quiet();if(change==AudioManager.AUDIOFOCUS_LOSS) handler.postDelayed(::restartAudio,2500)} else {focused=true;if(!inCall) play(false)}},handler).build()}
    private val listener by lazy {object:PhoneStateListener(){override fun onCallStateChanged(state:Int,number:String?){callChanged(state!=TelephonyManager.CALL_STATE_IDLE)}}}
    override fun onBind(intent:Intent?)=null
    override fun onCreate(){super.onCreate();alive=true}
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val tap=PendingIntent.getActivity(this,729,Intent(this,MainActivity::class.java).setAction(PracticeApp.OPEN_ALARM).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note=Notification.Builder(this,"morning-audio").setSmallIcon(R.drawable.notice).setContentTitle("Morning review alarm").setContentText("Open to enter your override code or use Emergency exit.").setContentIntent(tap).setCategory(Notification.CATEGORY_ALARM).setOngoing(true).setOnlyAlertOnce(true).build()
        startForeground(73,note);app.worker.execute {app.publishOccurrence();handler.post {if(!closing)attach()}};return START_STICKY
    }
    private fun attach(){val pending=app.occurrence.value;if(!app.capable() || app.emergencyLeaving || pending==null || pending.reason=="emergency" || pending.day==app.prefs.getString("emergencyDay",null)){stopSelf();return};occurrenceDay=pending.day
        if(held==null) held=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"TTTBE:review-alarm").apply {setReferenceCounted(false);acquire()}
        try { if(packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)){if(!registered){phone.listen(listener,PhoneStateListener.LISTEN_CALL_STATE);registered=true};callChanged(phone.callState!=TelephonyManager.CALL_STATE_IDLE)} else callChanged(false) }catch(_:SecurityException){app.serviceAccessFailed.value=true;stopSelf()}
    }
    private fun callChanged(value:Boolean){if(closing)return;val day=occurrenceDay ?: return;inCall=value;if(value)quiet();app.worker.execute {if(value)app.occurrences.interrupt(day,"call") else app.occurrences.resume(day,"call");app.publishOccurrence();handler.post {if(!value && !inCall && !closing && media==null)restartAudio()}}}
    private fun canPlay()=!closing && !app.emergencyLeaving && !inCall && app.occurrence.value?.let {it.day==occurrenceDay && it.phase=="ringing"}==true
    private fun restartAudio(){if(!canPlay())return;if(audio.mode==AudioManager.MODE_IN_COMMUNICATION || audio.mode==AudioManager.MODE_IN_CALL){quiet();handler.postDelayed(::restartAudio,1500);return};focused=audio.requestAudioFocus(request)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;if(focused) play(false) else handler.postDelayed(::restartAudio,2000)}
    private fun quiet(){generation++;handler.removeCallbacksAndMessages(null);media?.release();media=null}
    private fun play(spoken:Boolean){if(media!=null || !focused || !canPlay())return;if(audio.mode in listOf(AudioManager.MODE_IN_CALL,AudioManager.MODE_IN_COMMUNICATION)){quiet();handler.postDelayed(::restartAudio,1500);return}
        val stamp=generation;val choice=app.prefs.getString("tone","Folio")?:"Folio";val cached=File(filesDir,"daily-voice.wav");val uri=if(spoken) cached.takeIf {it.length()>128}?.let(Uri::fromFile) else if(choice=="Local file") app.prefs.getString("audioUri",null)?.let(Uri::parse) else null;val raw=if(spoken) R.raw.dailies else toneId(choice)
        fun launch(selected:Uri?){val next=try {player(this,raw,selected)}catch(_:Exception){player(this,raw)};media=next;next.setOnPreparedListener {if(stamp==generation && !inCall && focused) it.start()};next.setOnCompletionListener {if(stamp==generation){it.release();media=null;if(spoken)phraseCount++ else toneCount++;handler.postDelayed({play(!spoken)},if(spoken) 1250 else 220)}};next.setOnErrorListener {source,_,_->source.release();media=null;if(stamp==generation) handler.postDelayed({if(selected!=null)launch(null) else play(!spoken)},500);true};next.prepareAsync();if(!spoken && selected!=null) handler.postDelayed({if(media===next && generation==stamp){next.release();media=null;play(true)}},4500)};launch(uri)
    }
    override fun onDestroy(){closing=true;quiet();stoppedAt=SystemClock.elapsedRealtime();alive=false;if(registered) runCatching {phone.listen(listener,PhoneStateListener.LISTEN_NONE)};audio.abandonAudioFocusRequest(request);held?.let {if(it.isHeld)it.release()};stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy()}
}
