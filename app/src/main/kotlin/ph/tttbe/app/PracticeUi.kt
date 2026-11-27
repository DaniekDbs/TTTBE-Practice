package ph.tttbe.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import ph.tttbe.review.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale

 

@Composable fun Title(text: String) { Text(text,style=MaterialTheme.typography.headlineLarge,modifier=Modifier.semantics { heading() }) }
@Composable fun Section(text: String) { Spacer(Modifier.height(5.dp)); Text(text,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Medium,modifier=Modifier.semantics { heading() }) }
@Composable fun Copy(text: String) { Text(text,style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable fun Primary(label:String, enabled:Boolean=true, click:()->Unit) { val raw=buttonInk.current;Button(onClick=click,enabled=enabled,colors=ButtonDefaults.buttonColors(containerColor=raw,contentColor=foregroundOn(raw)),border=if(enabled && ratio(raw,MaterialTheme.colorScheme.surface)<3f) BorderStroke(1.dp,MaterialTheme.colorScheme.outline) else null,shape=RoundedCornerShape(5.dp),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text(label,style=MaterialTheme.typography.titleMedium) } }
@Composable fun Secondary(label:String, enabled:Boolean=true, click:()->Unit) { OutlinedButton(onClick=click,enabled=enabled,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(label) } }
@Composable fun Line(label:String,value:String) { Column(verticalArrangement=Arrangement.spacedBy(2.dp)) { Text(label,style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant); Text(value,style=MaterialTheme.typography.titleMedium) } }

@Composable private fun Colophon(){
    Kicker("PNLE   /   Personal review edition");HorizontalDivider(thickness=2.dp,color=MaterialTheme.colorScheme.onSurface);Title("TTTBE by J²HD");Copy("Harry’s annotated reviewer")
    Spacer(Modifier.height(12.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(18.dp)){Text("01",style=MaterialTheme.typography.headlineLarge,color=MaterialTheme.colorScheme.primary);Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)){Kicker("Edition specimen");Text("✓   Answer marked",style=bodyInk.current);HorizontalDivider();Text("Source   /   This edition · p. 1",style=MaterialTheme.typography.bodyMedium)}};HorizontalDivider()
}

@Composable fun PracticeUi(host:MainActivity) {
    Edition(host.paper) {
        val page=host.page; val data=host.data; val roots=listOf(Page.Today to "Today",Page.Bank to "Bank",Page.Evidence to "Progress")
        val alarm by host.app.occurrence.collectAsState();LaunchedEffect(alarm?.day){if(alarm!=null && alarm?.reason!="emergency")host.openAlarm()};val lightBars=MaterialTheme.colorScheme.surface.luminance()>.45f;SideEffect {androidx.core.view.WindowCompat.getInsetsController(host.window,host.window.decorView).apply {isAppearanceLightStatusBars=lightBars;isAppearanceLightNavigationBars=lightBars}}
        BackHandler(page !in listOf(Page.Intro,Page.Today)) { host.back() }
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(),horizontalAlignment=Alignment.CenterHorizontally) {
                if(page!=Page.Alarm) Row(Modifier.widthIn(max=660.dp).fillMaxWidth().padding(horizontal=20.dp).heightIn(min=56.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    if(page !in roots.map { it.first } && page!=Page.Intro) TextButton(onClick={ host.back() }) { Text("Back") } else Kicker("TTTBE   /   PNLE")
                    if(alarm!=null)TextButton(onClick={host.openAlarm()}){Text("Alarm controls")} else if(page in roots.map {it.first})TextButton(onClick={host.page=Page.Settings}){Text("Settings")} else Text("Personal edition",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(page in roots.map { it.first }) TabRow(selectedTabIndex=roots.indexOfFirst { it.first==page },modifier=Modifier.widthIn(max=660.dp)) { roots.forEach { (destination,label) -> Tab(selected=page==destination,onClick={ host.page=destination; host.message="" },text={ Text(label) }) } }
                if(host.message.isNotBlank()) Surface(color=MaterialTheme.colorScheme.secondaryContainer,modifier=Modifier.widthIn(max=660.dp).fillMaxWidth()) { Row(Modifier.padding(start=20.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) { Text(host.message,Modifier.weight(1f).semantics { liveRegion=LiveRegionMode.Polite },style=MaterialTheme.typography.bodyMedium); TextButton(onClick={ host.message="" }) { Text("Dismiss") } } }
                key(page,if(page==Page.Quiz) data?.active?.position else null) {
                    Column(Modifier.weight(1f).widthIn(max=660.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp,vertical=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        if(page==Page.Intro) {
                            Colophon()
                            Copy("Study questions your reviewer has checked, even in airplane mode. A call can interrupt a question without erasing your answer.")
                            Line("Practice mode","Your other apps stay available."); Copy("Strict Review is unavailable on this build. You don’t need to enroll or reset your phone.")
                            Primary("Set up Practice",!host.busy) { host.setup() }
                        } else if(page==Page.Alarm){AlarmScreen(host)} else if(data==null) { Text("Opening your local review…") }
                        else when(page) {
                            Page.Permissions -> ReminderAccess(host); Page.Updates -> UpdatesScreen(host)
                            Page.Today -> Today(host,data); Page.Sleep -> Sleep(host,data); Page.Schedule -> Schedule(host,data)
                            Page.Quiz -> Quiz(host,data); Page.Results -> Results(host); Page.Bank -> BankScreen(host,data); Page.Draft -> Draft(host)
                            Page.Source -> SourceScreen(host); Page.Evidence -> EvidenceScreen(host,data); Page.Pause -> PauseScreen(host,data); Page.Missed -> Missed(host)
                            Page.Appearance -> Appearance(host);Page.Settings -> Settings(host);Page.Enroll -> Enrollment(host);Page.Sound -> SoundSettings(host);Page.MissedIndex -> MissedIndex(host,data)
                            Page.Document -> {Kicker("Source index");Title(host.document);host.records.groupBy {it[3]}.forEach {(status,rows)->Section("$status · ${rows.size}");rows.forEach {row->Secondary("${row[0]}  /  ${row[2]}"){host.openRecord(row)}}}}
                            Page.Record -> host.inspecting?.let {Kicker("Approved   /   ${it.id}");MarkedItem("§",it,-1,true){}}
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Today(host:MainActivity,state:Snapshot) {
    val active=state.active
    Kicker(host.today().format(java.time.format.DateTimeFormatter.ofPattern("EEEE  /  dd MMMM yyyy",Locale.ENGLISH)))
    Title("Today’s PNLE review")
    if(active!=null) {
        Text("${active.answered} of ${active.assigned} answered",style=MaterialTheme.typography.headlineMedium)
        val ink=MaterialTheme.colorScheme.primary;val rule=MaterialTheme.colorScheme.outline; Canvas(Modifier.fillMaxWidth().height(32.dp).semantics {contentDescription="${active.answered} saved, ${active.assigned-active.answered} remaining"}) {val cell=size.width/active.assigned;repeat(active.assigned){index->val high=if(index%5==0)size.height else size.height*.65f;drawRect(if(index<active.answered)ink else rule,Offset(index*cell,size.height-high),Size((if(index<active.answered)cell*.65f else 1.dp.toPx()),high))}}; Kicker("Folio %02d   /   %02d".format(active.position+1,active.assigned))
        Copy(if(active.feedback) "Your last answer is saved. Return to its feedback." else "Your assigned questions stay the same until you finish.")
        Primary(if(active.answered==0) "Start" else "Resume review") { host.page=Page.Quiz }
        Secondary("Emergency exit — use my phone") { host.emergency() }
    } else if(state.history.firstOrNull()?.let { it[0]==host.today().toString() && it[1] in listOf("completed","paused") }==true) {
        val last=state.history.first(); Section(if(last[1]=="completed") "Completed today" else "Paused by user"); Copy("${last[2]} of ${last[3]} answered. Your next scheduled day gets a new review."); Secondary("See study progress") { host.page=Page.Evidence }
    } else if(state.bankCount==0) {
        HorizontalDivider();Section("Start with your bank");Kicker("0 approved questions")
        Copy("Import material you have permission to use. Your reviewer checks each question and rationale before it appears in a review.")
        Primary("Open question bank") { host.page=Page.Bank }
    } else {
        Line("Question bank","${state.bankCount} approved"); val shorter=host.shortage?.takeIf { it in 1..49 }
        Primary(if(shorter!=null) "Start $shorter-item practice" else "Start a review",!host.busy) { host.session(shorter!=null) }
    }
    HorizontalDivider(); Line("Next scheduled review · Manila",state.next); Line("Bedtime",state.sleep)
    Secondary("Bedtime check-in") { host.page=Page.Sleep }; Secondary("Review schedule") { host.page=Page.Schedule }
    EditionNotice(host)
    if(!host.app.noticesAllowed()) TextButton(onClick={ host.notifyPermission() }) { Text("Enable study reminders") }
}

@Composable private fun Sleep(host:MainActivity,state:Snapshot) {
    Kicker("Evening note");Spacer(Modifier.height(18.dp));Title("Matutulog ka na ba?")
    Copy("Say yes when you’re going to sleep. Your review waits until the scheduled morning time, even if you check your phone overnight.")
    Line("Next review · Manila",state.next); Line("Current check-in",state.sleep)
    Primary("Oo, matutulog na ako",!host.busy) { host.change({ host.page=Page.Today; host.message="Bedtime saved. Magandang gabi!" }) { host.app.confirm() } }
    Secondary("Hindi pa — pumili ng oras",!host.busy) { host.deferPicker() }
    if(!host.app.noticesAllowed()) Secondary("Enable reminders") { host.notifyPermission() }
}

@Composable private fun Schedule(host:MainActivity,state:Snapshot) {
    Title("Review schedule"); Copy("Times use Asia/Manila. Changes apply to future sets; an unfinished set keeps its place.")
    DayOfWeek.entries.forEach { day -> val minute=state.days[day.value]; val label=day.getDisplayName(TextStyle.FULL,Locale.ENGLISH)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(label,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            if(minute!=null) TextButton(onClick={ host.pickTime(minute) { chosen -> host.change { host.app.morning.setDay(day,LocalTime.ofSecondOfDay(chosen*60L)); host.app.reconcile() } } }) { Text(clock(minute)) }
            Switch(checked=minute!=null,onCheckedChange={ enabled -> host.change { host.app.morning.setDay(day,if(enabled) LocalTime.of(7,0) else null); host.app.reconcile() } },modifier=Modifier.semantics { contentDescription="$label review" })
        }
    }
    HorizontalDivider(); Line("Bedtime notification",clock(host.app.nightMinute)); Secondary("Change bedtime reminder") { host.pickTime(host.app.nightMinute) { chosen -> host.change { host.app.prefs.edit().putInt("nightMinute",chosen).commit(); host.app.reconcile() } } }
    Copy("Practice shows notifications when Android permits. If one is late or turned off, open TTTBE. Calls and alarms use Android’s normal controls.")
    val off=host.remindersOff; Secondary(if(off) "Turn study reminders on" else "Turn study reminders off",!host.busy) {host.change({host.message=if(off) "Study reminders on." else "Study reminders off."}) {host.app.prefs.edit().putBoolean("remindersOff",!off).commit();host.app.reconcile()} }
}

@Composable private fun Quiz(host:MainActivity,state:Snapshot) {
    val session=state.active; val item=state.item
    if(session==null || item==null) { Title("No active review"); Secondary("Back to today") { host.page=Page.Today }; return }
    val key="${session.sessionId}/${session.position}";val choice=if(host.selectionKey==key)host.selectedAnswer else -1
    Kicker("Review sheet   /   ${item.topic}");Text("${session.answered} of ${session.assigned} answered",style=MaterialTheme.typography.labelLarge);HorizontalDivider(thickness=2.dp,color=MaterialTheme.colorScheme.onSurface);MarkedItem("%02d".format(session.position+1),item,if(session.feedback)state.chosen ?: -1 else choice,session.feedback,{host.citation(item)}){host.selectionKey=key;host.selectedAnswer=it}
    if(!session.feedback) {
        Primary("Submit answer",choice>=0 && !host.busy) { host.change { host.app.review.submit(session.sessionId,session.position,choice,System.currentTimeMillis()) } }
    } else {
        val last=session.answered==session.assigned; Primary(if(last) "Finish and unlock" else "Next",!host.busy) { host.change { if(last) { host.app.review.finish(session.sessionId,host.today()); val saved=host.app.review.progress(session.sessionId); host.show { host.result=saved; host.page=Page.Results } } else host.app.review.next(session.sessionId,session.position) } }
    }
    Secondary("Emergency exit — use my phone") { host.emergency() }; TextButton(onClick={ host.phone() }) { Text("Open phone dial pad") }; TextButton(onClick={ host.page=Page.Pause }) { Text("Pause for today") }
}

@Composable private fun Results(host:MainActivity) {
    val result=host.result ?: return; Kicker("Filed   /   ${result.day}");Title("Review complete");HorizontalDivider();Section("${result.correct} of ${result.assigned} correct");Copy("All ${result.assigned} first answers are saved. Finishing a carried-over set also satisfies today.")
    Primary("See study progress") { host.page=Page.Evidence }; Secondary("Return to phone") { host.finish() }
}
