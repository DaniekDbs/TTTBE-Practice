package ph.tttbe.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import ph.tttbe.review.*
import ph.tttbe.storage.SystemSafety
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import java.security.MessageDigest
import android.util.Base64

enum class Page { Intro, Permissions, Updates, Enroll, Sound, Alarm, Settings, Appearance, Today, Sleep, Schedule, Bank, Document, Record, Draft, Quiz, Results, Evidence, Pause, Source, Missed, MissedIndex }
data class Snapshot(val active: Progress?, val item: Question?, val chosen: Int?, val bankCount: Int, val drafts: List<List<String>>, val draftCount: Int, val days: Map<Int,Int>, val next: String, val sleep: String, val history: List<List<String>>, val evidence: Map<String,TopicEvidence>, val missed: List<List<String>>,val bloom:Map<String,Counts>,val prior:Counts)
val standardTopics=listOf("Adult Health", "Maternal and Newborn Nursing", "Child Health Nursing", "Community Health Nursing", "Mental Health Nursing", "Leadership and Management")

class MainActivity : ComponentActivity() {
    val app get()=application as PracticeApp
    var page by mutableStateOf(Page.Today); var data by mutableStateOf<Snapshot?>(null); var message by mutableStateOf(""); var busy by mutableStateOf(false)
    var inspecting by mutableStateOf<Question?>(null); var result by mutableStateOf<Progress?>(null); var shortage by mutableStateOf<Int?>(null)
    var selectedPdf by mutableStateOf<File?>(null); var missedItem by mutableStateOf<Question?>(null)
    var duration by mutableIntStateOf(0); var threshold by mutableIntStateOf(10)
    var topicFilter by mutableStateOf(""); var levelFilter by mutableStateOf("")
    var paper by mutableStateOf(Paper()); var credential by mutableStateOf(false); var replacing by mutableStateOf(false)
    var accessReady by mutableStateOf(false);var remindersOff by mutableStateOf(false);var audioArmed by mutableStateOf(false)
    var selectionKey by mutableStateOf("");var selectedAnswer by mutableIntStateOf(-1)
    var sourceIndex by mutableStateOf(emptyList<List<String>>()); var sample by mutableStateOf<Question?>(null)
    var tone by mutableStateOf("Folio"); var missedTopic by mutableStateOf(""); var alarmReturn=Page.Today
    var document by mutableStateOf("");var records by mutableStateOf(emptyList<List<String>>());var recordReturn=Page.Bank
    var sourcePage=0;var sourceBack=Page.Bank
    fun citation(item:Question){val matches=File(filesDir,"sources").listFiles().orEmpty().filter {app.prefs.getString(it.name,null)==item.source};if(matches.size!=1){message="${item.source} · ${item.location}. No matching local PDF; consult the cited original.";return};sourcePage=(Regex("(?i)(?:page|p\\.)\\s*(\\d+)").find(item.location)?.groupValues?.get(1)?.toIntOrNull()?.minus(1) ?: 0).coerceAtLeast(0);sourceBack=page;selectedPdf=matches.single();page=Page.Source}
    fun openDocument(source:String)=change {val rows=app.db.rows("SELECT i.id,i.version,i.stem,CASE WHEN a.version=i.version THEN 'Approved' ELSE 'Awaiting review' END FROM item i LEFT JOIN approved a ON i.id=a.id WHERE i.source=? AND (a.version IS NULL OR i.version>=a.version) ORDER BY 4 DESC,i.id,i.version DESC",source);show {document=source;records=rows;page=Page.Document}}
    fun openRecord(row:List<String>)=change {val item=requireNotNull(app.review.bank.question(row[0],row[1].toInt()));show {recordReturn=Page.Document;inspecting=item;page=if(row[3]=="Approved") Page.Record else Page.Draft} }
    private var genuineReturn=true; private var preview:android.media.MediaPlayer?=null
    private val audio by lazy {getSystemService(android.media.AudioManager::class.java)}
    private val previewFocus by lazy {android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(alarmAudio).setOnAudioFocusChangeListener {change->if(change<0)stopPreview()}.build()}
    var accessRevision by mutableIntStateOf(0)
    private val access=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { accessRevision++; refresh(); job {if(app.started)app.reconcile(origin="visible")} }
    private val soundPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) runCatching { contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);app.prefs.edit().putString("audioUri",uri.toString()).apply(); chooseTone("Local file") }.onFailure {message="Could not keep access to this sound. Choose another file."} }
    private var opened=false; private var pendingAction: String?=null
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> message=if(granted) "Reminders are on." else "Reminders are off. Bedtime check-in still works here."; refresh() }
    private val picker=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) importUri(uri) }
    val pause by lazy { PauseForToday(app.review,SystemClock::elapsedRealtime,::verifyPin) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(); page=if(!app.started) Page.Intro else Page.Today
        savedInstanceState?.getString("utilityPage")?.let { page=Page.valueOf(it) }
        selectionKey=savedInstanceState?.getString("selectionKey").orEmpty();selectedAnswer=savedInstanceState?.getInt("selection",-1) ?: -1
        paper=Paper.load(app.prefs);tone=app.prefs.getString("tone","Folio") ?: "Folio";pendingAction=intent.action; threshold=app.prefs.getInt("threshold",10)
        setContent { PracticeUi(this) }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); pendingAction=intent.action; if(hasWindowFocus()) foreground() }
    override fun onResume() { super.onResume(); accessRevision++; foreground(); if(app.started)app.updates.check(false) }
    override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);outState.putString("selectionKey",selectionKey);outState.putInt("selection",selectedAnswer);if(page==Page.Updates || page==Page.Permissions)outState.putString("utilityPage",page.name)}
    override fun onStop() { genuineReturn=true; stopPreview(); super.onStop() }
    fun chooseTone(name:String){stopPreview();tone=name;app.prefs.edit().putString("tone",name).apply()}
    fun pickSound()=soundPicker.launch(arrayOf("audio/*"))
    fun stopPreview(){preview?.release();preview=null;audio.abandonAudioFocusRequest(previewFocus)}
    fun previewTone(){stopPreview();if(app.occurrence.value!=null)return;if(audio.mode!=android.media.AudioManager.MODE_NORMAL || audio.requestAudioFocus(previewFocus)!=android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED){message="Audio is in use. Try the preview after the call.";return};runCatching { val media=player(this,toneId(tone),if(tone=="Local file") app.prefs.getString("audioUri",null)?.let(Uri::parse) else null);preview=media;media.setOnPreparedListener {if(preview===it && audio.mode==android.media.AudioManager.MODE_NORMAL)it.start() else stopPreview()};media.setOnCompletionListener {if(preview===it)stopPreview()};media.setOnErrorListener {_,_,_->stopPreview();message="Cannot preview that sound.";true};media.prepareAsync();Handler(mainLooper).postDelayed({if(preview===media)stopPreview()},4500) }.onFailure {stopPreview();message="Cannot open this sound. Choose another file."} }
    fun requestAccess(){ val needed=buildList {if(!app.phoneAllowed())add(Manifest.permission.READ_PHONE_STATE);if(Build.VERSION.SDK_INT>=33 && !app.noticesAllowed())add(Manifest.permission.POST_NOTIFICATIONS)}; if(needed.isNotEmpty())access.launch(needed.toTypedArray()) else notifyPermission() }
    fun exactAccess(){if(Build.VERSION.SDK_INT>=31)runCatching {startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:$packageName")))}.onFailure {message="Open Alarms & reminders in Android Settings."} }
    fun today(): LocalDate = LocalDate.now(manila)
    fun askOne(permission:String){
        if(app.prefs.getBoolean("asked:$permission",false) && !shouldShowRequestPermissionRationale(permission)){
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")));return
        }
        app.prefs.edit().putBoolean("asked:$permission",true).apply(); access.launch(arrayOf(permission))
    }
    fun quietForUpdate() = app.occurrence.value==null && audio.mode==android.media.AudioManager.MODE_NORMAL
    fun installUpdate(){
        if(!quietForUpdate()){message="Installation can wait. Finish the call or silence the pending alarm first.";return}
        app.updates.fetch { app.worker.execute { val pending=app.occurrences.pending()!=null; show {
            if(page!=Page.Updates || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) || !hasWindowFocus())return@show
            if(pending || !quietForUpdate()){message="Update verified. Installation is deferred while a call or alarm is active.";return@show}
            try {
                if(!packageManager.canRequestPackageInstalls()){
                    message="Allow installs from TTTBE in Android, then return and tap Install verified update.";startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
                } else {
                    val uri=androidx.core.content.FileProvider.getUriForFile(this,"$packageName.updates",app.updates.file)
                    startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));message="Android handles installation. Cancelling leaves your edition unchanged."
                }
            } catch (_:ActivityNotFoundException){message="Android’s installer is unavailable on this device."} catch (_:SecurityException){message="Android did not allow installation. Your edition is unchanged."}
        } } }
    }
    private fun foreground() {
        val action=pendingAction; pendingAction=null; val first=!opened; opened=true;val returned=genuineReturn;genuineReturn=false
        job {
            var due: Start?=null
            if(app.started) { app.reconcile(origin=if(returned) "foreground" else "visible"); due=(app.morning.route(Interaction.OpenReview,Instant.now(),WakeRule.AtOrAfterScheduledTime) as? Entry.Session)?.result; if(due is Start.Ready) app.notices.cancel(2) }
            val state=snapshot(); show { data=state
                if(app.started && (app.occurrence.value!=null && (first || returned || action==PracticeApp.OPEN_ALARM))) openAlarm()
                else if(app.started && replacing) page=Page.Enroll
                else if(first && app.prefs.getBoolean("soundSetup",false)) page=Page.Sound
                else if(app.started && page!=Page.Alarm) when(action) {
                    PracticeApp.OPEN_SLEEP,PracticeApp.OPEN_DEFER -> { page=Page.Sleep; if(action==PracticeApp.OPEN_DEFER) deferPicker() }
                    PracticeApp.OPEN_REVIEW -> page=if((state.active?.answered ?: 0)>0) Page.Quiz else Page.Today
                    else -> if(first && page==Page.Today && (state.active?.answered ?: 0)>0) page=Page.Quiz
                }; if(due is Start.Shortage) shortage=due.fitting
            }
        }
    }
    private fun snapshot(): Snapshot {
        val db=app.db; val active=app.review.active(); val days=db.rows("SELECT day,minute FROM weekday ORDER BY day").associate { it[0].toInt() to it[1].toInt() }
        val access=app.capable();val off=app.prefs.getBoolean("remindersOff",false);val armed=app.prefs.getBoolean("armedAudio",false);show {accessReady=access;remindersOff=off;audioArmed=armed}
        val enrolled=app.keys.available();val reset=app.keys.needsReplacement();val sources=db.rows("SELECT i.source,SUM(CASE WHEN a.version=i.version THEN 1 ELSE 0 END),SUM(CASE WHEN a.version IS NULL OR i.version>a.version THEN 1 ELSE 0 END) FROM item i LEFT JOIN approved a ON a.id=i.id WHERE a.version IS NULL OR i.version>=a.version GROUP BY i.source ORDER BY i.source COLLATE NOCASE");val specimen=db.rows("SELECT a.id,a.version FROM attempt t JOIN assignment a ON a.sessionId=t.sessionId AND a.position=t.position ORDER BY t.at DESC LIMIT 1").singleOrNull()?.let {app.review.bank.question(it[0],it[1].toInt())}; show {credential=enrolled;replacing=reset;sourceIndex=sources;sample=specimen}
        val drafts="FROM item i LEFT JOIN approved a ON a.id=i.id WHERE a.id IS NULL OR i.version>a.version"
        val topics=(db.rows("SELECT DISTINCT topic FROM item ORDER BY topic").flatten()+standardTopics).distinct()
        val from=if(duration==0) Long.MIN_VALUE else today().minusDays(duration.toLong()-1).atStartOfDay(manila).toInstant().toEpochMilli()
        val sleep=db.rows("SELECT kind,at FROM bedtime").single(); val text=when(sleep[0]) { "confirmed" -> "Bedtime confirmed"; "remind" -> "Check in at "+Instant.ofEpochMilli(sleep[1].toLong()).atZone(manila).format(clockLabel); else -> "Not checked in" }
        val evidence=Evidence(db); val until=today().plusDays(1).atStartOfDay(manila).toInstant().toEpochMilli(); val previous=if(duration==0) emptyList() else evidence.breakdown(today().minusDays(2L*duration-1).atStartOfDay(manila).toInstant().toEpochMilli(),from,topicFilter,levelFilter).values
        return Snapshot(active,active?.let(app.review::current),active?.let(app.review::chosen),db.rows("SELECT COUNT(*) FROM approved").single().single().toInt(),db.rows("SELECT i.id,i.version,i.stem $drafts ORDER BY i.id,i.version DESC LIMIT 30"),db.rows("SELECT COUNT(*) $drafts").single().single().toInt(),days,app.morning.nextReview(Instant.now())?.format(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a",Locale.ENGLISH))?:"No days selected",text,
            db.rows("SELECT s.day,s.status,COUNT(t.picked),COUNT(a.id),COALESCE(SUM(t.correct),0) FROM session s JOIN assignment a ON a.sessionId=s.id LEFT JOIN attempt t ON t.sessionId=a.sessionId AND t.position=a.position GROUP BY s.id ORDER BY s.day DESC LIMIT 30"),topics.associateWith { evidence.topic(it,from,until) },db.rows("SELECT i.id,i.version,i.topic,i.stem,t.picked FROM firstExposure f JOIN attempt t ON t.sessionId=f.sessionId AND t.position=f.position JOIN assignment a ON a.sessionId=f.sessionId AND a.position=f.position JOIN item i ON i.id=a.id AND i.version=a.version WHERE t.correct=0 AND t.at>=? AND t.at<? ORDER BY i.topic,i.id",from.toString(),until.toString()),evidence.breakdown(from,until,topicFilter,levelFilter),Counts(previous.sumOf { it.correct },previous.sumOf { it.total }))
    }
    fun show(block: ()->Unit) = runOnUiThread { if(!isDestroyed && !isFinishing) block() }
    fun job(block: ()->Unit) { app.worker.execute { try { block() } catch(failure: Exception) { show { message=failure.localizedMessage ?: "Could not complete the action. Please try again." } } finally { show { busy=false } } } }
    fun change(after: ()->Unit={}, work: ()->Unit) { if(busy) return; busy=true; job { work(); val state=snapshot(); show { data=state; after() } } }
    fun refresh() { job { val state=snapshot(); show { data=state } } }
    fun setup(){page=Page.Permissions}
    fun startWithoutAlarm()=change({page=Page.Today;message=if(app.noticesAllowed())"Practice is ready. Continuous audio is off." else "Practice is ready. Open the app for reminders; notifications are off."}) { app.initPractice() }
    fun notifyPermission() { if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) permissions.launch(Manifest.permission.POST_NOTIFICATIONS) else startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,packageName)) }
    fun pickTime(minute: Int, confirm: (Int)->Unit) = TimePickerDialog(this,{ _,hour,minutes -> confirm(hour*60+minutes) },minute/60,minute%60,android.text.format.DateFormat.is24HourFormat(this)).show()
    fun deferPicker() { val later=ZonedDateTime.now(manila).plusMinutes(30); pickTime(later.hour*60+later.minute) { chosen -> change({ page=Page.Today; message="We’ll ask again at ${clock(chosen)}." }) { app.defer(chosen) } } }
    fun session(short: Boolean) = change {
        when(val start=app.review.start(today(),short)) {
            is Start.Ready -> show { page=Page.Quiz; shortage=null }; is Start.Shortage -> show { shortage=start.fitting; message=if(start.fitting==0) "No eligible questions. Import and approve material first." else "A full set needs 50 distinct questions. A shorter set is available." }; Start.AlreadySatisfied -> show { message="Today’s review is already finished or paused." }
        }
    }
    fun importPicker()=picker.launch(arrayOf("*/*"))
    private fun importUri(uri: Uri) = change {
        val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: "Document"
        val isPdf=name.endsWith(".pdf",true) || contentResolver.getType(uri)=="application/pdf"
        val limit=if(isPdf) 48*1024*1024 else 6*1024*1024
        val tmp=File.createTempFile("incoming-",null,cacheDir)
        try {
            contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { output -> val bytes=ByteArray(16384); var total=0; while(true) { val read=input.read(bytes); if(read<0) break; total+=read; require(total<=limit) { "File too large. Split the source into smaller files." }; output.write(bytes,0,read) } } } ?: error("Cannot open file. Choose it again.")
            if(isPdf) {
                val folder=File(filesDir,"sources").apply { mkdirs() }; val target=File(folder,"${UUID.randomUUID()}.pdf"); tmp.copyTo(target); app.prefs.edit().putString(target.name,name).apply(); show { sourcePage=0;sourceBack=Page.Bank;selectedPdf=target; page=Page.Source }
            } else {
                val importer=ReviewImport(app.review.bank); val text=tmp.readText(); val count=when { name.endsWith(".csv",true) -> importer.stageCsv(text); name.endsWith(".json",true) -> importer.stageJson(text); else -> error("Choose a CSV, JSON or PDF file.") }
                show { page=Page.Bank; message="$count records processed. Check drafts against the source before approval." }
            }
        } finally { tmp.delete() }
    }
    fun inspect(id: String, version: Int, missed: Boolean=false) = change { val question=requireNotNull(app.review.bank.question(id,version)); show { if(missed) { missedItem=question; page=Page.Missed } else { recordReturn=Page.Bank;inspecting=question; page=Page.Draft } } }
    fun emergency(dial:Boolean=false){
        stopPreview();app.emergencyLeaving=true;stopService(Intent(this,WakePlayback::class.java))
        app.occurrence.value?.let { app.prefs.edit().putString("emergencyDay",it.day).commit() }
        app.worker.execute {try {app.occurrences.pending()?.let {app.occurrences.interrupt(it.day,"emergency")};app.publishOccurrence()}finally {app.emergencyLeaving=false}}
        if(dial)try {startActivity(SystemSafety.openPhoneDialPad())}catch(_:ActivityNotFoundException){moveTaskToBack(true)} else moveTaskToBack(true)
    }
    fun phone()=emergency(true)
    fun openAlarm(){stopPreview();if(page!=Page.Alarm){alarmReturn=if(page in listOf(Page.Quiz,Page.Today))page else Page.Today;page=Page.Alarm};message=""}
    fun back() { stopPreview();page=when(page) { Page.Permissions -> if(!app.started) Page.Intro else Page.Settings;Page.Updates -> Page.Settings;Page.Enroll -> if(!app.started) Page.Permissions else if(replacing) Page.Intro else Page.Settings; Page.Sound -> if(!app.started) Page.Enroll else Page.Settings;Page.Appearance,Page.Schedule -> Page.Settings;Page.Alarm -> alarmReturn;Page.Record,Page.Draft -> recordReturn;Page.Source -> sourceBack;Page.Document -> Page.Bank;Page.Missed -> Page.MissedIndex;Page.MissedIndex -> Page.Evidence; Page.Pause -> Page.Quiz; else -> Page.Today }; message="" }
    fun hasPin()=credential || app.prefs.contains("pinHash")
    private fun derive(pin: CharArray,salt: ByteArray): ByteArray { val spec=PBEKeySpec(pin,salt,160000,256); return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() } }
    private fun verifyPin(pin: CharArray): Boolean { if(app.keys.available())return app.keys.verify(pin);if(!app.prefs.contains("pinHash")) return false; val salt=Base64.decode(app.prefs.getString("pinSalt",null),Base64.NO_WRAP); return MessageDigest.isEqual(derive(pin,salt),Base64.decode(app.prefs.getString("pinHash",null),Base64.NO_WRAP)) }
}
