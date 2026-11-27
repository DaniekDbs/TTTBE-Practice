package ph.tttbe.app

import android.content.Intent
import android.view.WindowManager
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

@Composable private fun Protect(host:MainActivity){DisposableEffect(host){val flag=WindowManager.LayoutParams.FLAG_SECURE;host.window.addFlags(flag);onDispose {host.window.clearFlags(flag)}}}
@Composable private fun Secret(label:String,value:String,numeric:Boolean=true,limit:Int=6,edit:(String)->Unit){OutlinedTextField(value,{edit((if(numeric)it.filter {digit->digit in '0'..'9'} else it).take(limit))},label={Text(label)},modifier=Modifier.fillMaxWidth(),singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=if(numeric)KeyboardType.NumberPassword else KeyboardType.Password))}
@Composable fun Enrollment(host:MainActivity){
    Protect(host);var old by remember {mutableStateOf("")};var code by remember {mutableStateOf("")};var repeatCode by remember {mutableStateOf("")};var key by remember {mutableStateOf("")};var saved by remember {mutableStateOf(false)};var forgotten by remember {mutableStateOf(false)}
    Kicker("Alarm access");Title(if(host.replacing)"Replace your code" else if(host.credential)"Change override code" else "Your override code")
    val verify=host.hasPin() && !host.replacing
    if(forgotten && !host.replacing){Unlock(host,true){forgotten=false};return}
    if(key.isEmpty()){
        Copy("Six digits silence one morning alarm. You never need a code to take a call or leave Practice.");if(verify)Secret("Current code or previous pause PIN",old,limit=12){old=it};Secret("New six-digit code",code){code=it};Secret("Confirm new code",repeatCode){repeatCode=it};if(repeatCode.length==6 && code!=repeatCode)Text("The two codes do not match.",color=correction.current)
        Primary("Create offline recovery key",!host.busy && code.length==6 && code==repeatCode && (!verify || old.length>=6)){key=host.app.keys.createKey()};if(host.credential)Secondary("Use my recovery key"){forgotten=true}
    }else{
        Section("Save your one-time key");Copy("Write it down somewhere private, away from this phone. It cannot be shown again after you continue.");Text(key,style=MaterialTheme.typography.titleLarge);Row(Modifier.fillMaxWidth().clickable {saved=!saved}.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){Checkbox(saved,null);Spacer(Modifier.width(10.dp));Text("I saved my offline recovery key.")}
        Primary("Save code and continue",saved && !host.busy){val previous=old.toCharArray();val pin=code.toCharArray();val secret=key;host.change({host.page=Page.Sound;host.message="Code saved. Choose your wake sound."}){try{host.app.keys.enroll(previous,pin,secret)}catch(failure:Exception){host.show {key="";saved=false;old=""};throw failure};host.app.initPractice();host.app.prefs.edit().putBoolean("soundSetup",true).commit()}}
        Secondary("Back to code"){key="";saved=false}
    }
}
@Composable fun SoundSettings(host:MainActivity){
    DisposableEffect(Unit){onDispose {host.stopPreview()}};val failed by host.app.serviceAccessFailed.collectAsState();val enabled=host.audioArmed;val setup=host.app.prefs.getBoolean("soundSetup",false)
    Kicker("Morning  /  playback");Title("Wake sound");Copy("A tone, then “Do your dailies now,” repeats until you enter your code. Calls take priority. Android controls volume and Do Not Disturb.")
    val pending by host.app.occurrence.collectAsState();SelectField("Tone",host.tone,listOf("Folio","Bell","Pulse","Choose local audio…")){if(it.startsWith("Choose"))host.pickSound() else host.chooseTone(it)};Secondary("Preview sound",pending==null){host.previewTone()}
    if(!host.app.capable() || failed){Section("Continuous alarm unavailable — ordinary reminder only.");Copy("Android must allow notifications, exact alarms, and call-state access on phones. Without notification access, open TTTBE to check for reminders.");if(!host.app.phoneAllowed() || !host.app.noticesAllowed())Secondary("Allow call detection and notifications"){host.requestAccess()};if(!host.app.exactAllowed())Secondary("Allow exact alarms"){host.exactAccess()};if(host.app.capable() && failed)Secondary("Retry alarm access"){host.change {host.app.syncAlarm(java.time.Instant.now(),"visible")}}}
    else Line("Continuous alarm",if(enabled && host.remindersOff)"Study reminders are off" else if(enabled)"Armed for eligible mornings" else "Not armed")
    if(!host.accessReady)Secondary("Open Android notification settings"){host.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,host.packageName))}
    if(!host.credential){Primary("Set up override code"){host.page=Page.Enroll};return}
    fun finish(armed:Boolean){host.stopPreview();host.change({host.page=if(setup)Page.Today else Page.Settings;host.message=if(armed)"Continuous alarm armed." else "Ordinary reminders only for future mornings."}){host.app.prefs.edit().putBoolean("armedAudio",armed).putBoolean("soundSetup",false).apply{if(armed)putBoolean("remindersOff",false)}.commit();host.app.reconcile(origin="visible");if(armed)host.show {cacheSpeech(host.applicationContext)}}}
    if(!enabled || setup)Primary(if(enabled)"Keep continuous alarm armed" else "Arm continuous alarm",host.accessReady && !host.busy){finish(true)};Secondary(if(enabled)"Use ordinary reminders for future mornings" else "Keep ordinary reminders",!host.busy){finish(false)}
}
@Composable private fun Unlock(host:MainActivity,recover:Boolean,done:()->Unit){var value by remember(recover){mutableStateOf("")};Secret(if(recover)"One-time recovery key" else "Six-digit override code",value,!recover,if(recover)48 else 6){value=it};Primary(if(recover)"Use key and replace code" else "Silence this alarm",!host.busy && if(recover)value.replace("-","").trim().length==32 else value.length==6){val secret=value.toCharArray();value="";host.change({done();host.page=if(recover)Page.Enroll else host.alarmReturn;host.message=if(recover)"Key consumed. Create a replacement code and key." else "Alarm silenced. Your review is unchanged."}){require(host.app.keys.unlock(secret,recover)){if(recover)"Recovery key did not match." else "Wrong code. The alarm is still pending."};host.stopService(Intent(host,WakePlayback::class.java));host.app.publishOccurrence()}}}
@Composable fun AlarmScreen(host:MainActivity){var entry by remember {mutableStateOf("")};val occurrence by host.app.occurrence.collectAsState();var now by remember {mutableStateOf(ZonedDateTime.now(manila))};LaunchedEffect(Unit){while(true){now=ZonedDateTime.now(manila);delay(1000)}}
    Kicker(if(occurrence?.reason=="call")"Morning alarm  /  call in progress" else "Morning alarm  /  pending");Text(now.format(clockLabel),style=MaterialTheme.typography.headlineLarge);HorizontalDivider(thickness=2.dp,color=MaterialTheme.colorScheme.onSurface)
    if(occurrence==null){Copy("No alarm is pending.");Secondary("Return to review"){host.back()};return}
    Primary("Enter override code"){entry="code"};Secondary("Emergency exit"){host.emergency()}
    val failed by host.app.serviceAccessFailed.collectAsState();if(!host.accessReady || failed)Copy("Continuous alarm unavailable — ordinary reminder only.")
    if(entry.isNotEmpty()){Protect(host);Unlock(host,entry=="key"){entry=""}}else Copy("Leave for a call at any time. Emergency exit keeps this alarm quiet until you return.")
    TextButton(onClick={entry="key"}){Text("Use offline recovery key")};TextButton(onClick={host.page=Page.Quiz}){Text("Return to review without silencing")}
}
@Composable fun Settings(host:MainActivity){Kicker("Personal edition");Title("Settings");Section("Reading");Secondary("Appearance"){host.page=Page.Appearance};Section("Sleep and mornings");Secondary("Review schedule"){host.page=Page.Schedule};Secondary("Morning alarm and sound"){host.page=Page.Sound};Secondary("Reminder permissions"){host.page=Page.Permissions};Secondary(if(host.credential)"Change override code" else "Set up override code"){host.page=Page.Enroll};Section("This edition");Secondary("Updates"){host.page=Page.Updates};Copy("Practice keeps your phone available. Strict Review is unavailable.")}
