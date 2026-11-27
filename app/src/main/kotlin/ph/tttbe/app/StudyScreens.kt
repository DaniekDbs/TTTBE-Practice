package ph.tttbe.app

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.*
import ph.tttbe.review.*

@Composable fun BankScreen(host:MainActivity,state:Snapshot) {
    Kicker("Library   /   source index");Title("Question bank"); Text("${state.bankCount} approved · ${state.draftCount} awaiting review",style=MaterialTheme.typography.titleMedium)
    Copy("Choose an authorized CSV, JSON, or PDF. Imported questions stay out of your daily set until someone approves them.")
    Primary("Import a file",!host.busy) { host.importPicker() }
    val sources=File(host.filesDir,"sources").listFiles()?.filter { it.extension=="pdf" }.orEmpty()
    if(sources.isNotEmpty()) { Section("Source documents"); sources.forEach { file -> TextButton(onClick={ host.sourcePage=0;host.sourceBack=Page.Bank;host.selectedPdf=file; host.page=Page.Source }) { Text(host.app.prefs.getString(file.name,file.name) ?: file.name) } } }
    if(host.sourceIndex.isNotEmpty()){Section("By document");host.sourceIndex.forEachIndexed {index,row->HorizontalDivider();TextButton(onClick={host.openDocument(row[0])},modifier=Modifier.fillMaxWidth()){Column(Modifier.weight(1f)){Kicker("Document %02d".format(index+1));Text(row[0],style=bodyInk.current);Text("${row[1]} approved · ${row[2]} awaiting review",style=MaterialTheme.typography.labelLarge)}}}}
    HorizontalDivider(); Section("Review queue")
    if(state.drafts.isEmpty()) Copy("No drafts to review. Import a file to begin.")
    else { state.drafts.forEach { row -> TextButton(onClick={ host.inspect(row[0],row[1].toInt()) }) { Text("${row[0]} · v${row[1]}\n${row[2]}",modifier=Modifier.fillMaxWidth()) }; HorizontalDivider() }; if(state.draftCount>state.drafts.size) Copy("Showing the next ${state.drafts.size}. The queue advances as you approve records.") }
}

@Composable fun Draft(host:MainActivity) {
    val item=host.inspecting ?: return
    Title("Check source and key"); Copy("${item.id} · v${item.version} · ${item.category}"); if(item.scenario.isNotBlank()) Copy(item.scenario); Section(item.stem)
    item.choices.forEachIndexed { index,text -> Text("${index+1}. $text") }; Line("Verified answer",item.choices[item.answer]); Line("Rationale",item.rationale); Line("Source", "${item.source} · ${item.location}\n${item.rationaleSource}"); Line("Classification","${item.topic} · ${item.bloom}")
    var checked by rememberSaveable(item.id,item.version) { mutableStateOf(false) }
    Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { Checkbox(checked,onCheckedChange={ checked=it }); Text("I checked the question, key and rationale against the original source.") }
    Primary("Approve question",checked && !host.busy) { host.change({ host.page=Page.Bank; host.message="Question approved for review." }) { host.app.review.bank.approve(item.id,item.version) } }; Copy("To correct content, import a higher version with the same ID. Do not approve the incorrect version.")
}

private data class PdfPage(val count:Int,val bitmap:Bitmap,val text:String)
private fun pdfPage(file:File, position:Int):PdfPage = ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor -> PdfRenderer(descriptor).use { renderer ->
    require(position in 0 until renderer.pageCount){"The cited page is outside this document."};renderer.openPage(position).use { page -> val ratio=minOf(1000f/page.width,1350f/page.height); val bmp=Bitmap.createBitmap((page.width*ratio).toInt().coerceAtLeast(1),(page.height*ratio).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888); bmp.eraseColor(android.graphics.Color.WHITE); page.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        PdfPage(renderer.pageCount,bmp,if(Build.VERSION.SDK_INT>=35) runCatching { page.textContents.joinToString("\n") { it.text }.take(16000) }.getOrDefault("") else "") }
} }

@Composable private fun Field(label:String,value:String,set:(String)->Unit,lines:Int=1) { OutlinedTextField(value=value,onValueChange=set,label={ Text(label) },minLines=lines,modifier=Modifier.fillMaxWidth()) }
@Composable fun SourceScreen(host:MainActivity) {
    val source=host.selectedPdf ?: return; var position by rememberSaveable(source.name) { mutableIntStateOf(host.sourcePage) }; var page by remember { mutableStateOf<PdfPage?>(null) }; var error by remember { mutableStateOf("") }
    LaunchedEffect(source,position) { page=null; error=""; try { page=withContext(Dispatchers.IO) { pdfPage(source,position) } } catch(failure: Exception) { if(failure is CancellationException) throw failure; error="Couldn’t render this PDF. Use a readable PDF or import an authorized CSV or JSON." } }
    Title("Source worksheet"); val sourceName=host.app.prefs.getString(source.name,source.name) ?: source.name; Copy(sourceName)
    val current=page; if(current==null) { Copy(error.ifBlank { "Opening page…" }); return }
    Image(current.bitmap.asImageBitmap(),"Source page ${position+1}",modifier=Modifier.fillMaxWidth().aspectRatio(current.bitmap.width.toFloat()/current.bitmap.height)); Row(horizontalArrangement=Arrangement.SpaceBetween,modifier=Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) { TextButton(enabled=position>0,onClick={ position-- }) { Text("Previous") }; Text("${position+1} / ${current.count}"); TextButton(enabled=position+1<current.count,onClick={ position++ }) { Text("Next page") } }
    key(position) {
        var stem by rememberSaveable { mutableStateOf("") }; var choices by rememberSaveable { mutableStateOf("") }; var answer by rememberSaveable { mutableStateOf("") }; var rationale by rememberSaveable { mutableStateOf("") }; var ref by rememberSaveable { mutableStateOf("") }; var topic by rememberSaveable { mutableStateOf("") }; var id by rememberSaveable { mutableStateOf("") }; var bloom by rememberSaveable { mutableStateOf("Remember") }; var menu by remember { mutableStateOf(false) }
        Section("Draft from page ${position+1}"); Copy("Transcribe one complete item. Check every field against the source; never guess a key or rationale.")
        if(current.text.isNotBlank()) Secondary("Copy extracted text into question") { stem=current.text } else Copy("No selectable text available here. Use manual transcription.")
        Field("Stable item ID",id,{id=it}); Field("Question",stem,{stem=it},2); Field("Choices · one per line",choices,{choices=it},3); Field("Verified answer · choice number",answer,{answer=it}); Field("Rationale",rationale,{rationale=it},2); Field("Rationale source and location",ref,{ref=it}); Field("Primary topic",topic,{topic=it}); Box { TextButton(onClick={menu=true}) { Text("Bloom’s level: $bloom") }; DropdownMenu(menu,{menu=false}) { listOf("Remember","Understand","Apply","Analyze","Evaluate","Create").forEach { level -> DropdownMenuItem({Text(level)},{bloom=level;menu=false}) } } }
        Primary("Save as draft",!host.busy) { val item=Question(id.trim(),1,sourceName,"Page ${position+1}","Other authorized material",stem=stem.trim(),choices=choices.lines().map(String::trim).filter(String::isNotBlank),answer=(answer.trim().toIntOrNull() ?: 0)-1,rationale=rationale.trim(),rationaleSource=ref.trim(),topic=topic.trim(),bloom=bloom); host.change({host.page=Page.Bank; host.message="Draft saved, not approved."}) {host.app.review.bank.stage(listOf(item))} }
    }
}

@Composable fun EvidenceScreen(host:MainActivity,state:Snapshot) {
    Kicker("Progress   /   first exposures");Title("What should I study next?");SelectField("Period",if(host.duration==0)"All time" else "${host.duration} days",listOf("7 days","30 days","All time")){host.duration=it.substringBefore(' ').toIntOrNull() ?: 0;host.refresh()}
    val ranked=state.evidence.entries.filter { !it.value.limited(host.threshold) }.sortedBy { it.value.first.percent }; val weak=ranked.firstOrNull()
    val topic=weak?.key?.takeIf {name->state.missed.any {it[2]==name}};val count=state.missed.count {topic==null || it[2]==topic};if(topic!=null)Section(topic);if(count>0)Primary("$count missed · read rationales"){host.missedTopic=topic.orEmpty();host.page=Page.MissedIndex} else Copy("No first-exposure misses in this period. Explore under-practiced topics below.");if(weak==null && count>0)Copy("Too few distinct items to rank topics yet.")
    var limits by remember { mutableStateOf(false) }; Box { TextButton(onClick={limits=true}) {Text("Ranking minimum: ${host.threshold} items")}; DropdownMenu(limits,{limits=false}) { listOf(5,10,20,30).forEach { num -> DropdownMenuItem({Text("$num items")},{host.threshold=num;host.app.prefs.edit().putInt("threshold",num).apply();limits=false}) } } }
    HorizontalDivider(); Section("Accuracy and coverage"); Copy("Accuracy counts first exposures in the selected period. Coverage counts distinct items in the current approved bank, not exam mastery.")
    state.evidence.forEach { (topic,evidence) -> val first=evidence.first; val percent=first.percent?.let { "${Math.round(it)}% (${first.correct}/${first.total})" } ?: "No data"
        Text(topic,style=MaterialTheme.typography.titleMedium); Copy(if(evidence.bankSize==0 && first.total==0) "No material imported" else "$percent first-attempt accuracy · ${evidence.attemptedInBank}/${evidence.bankSize} current items covered · ${evidence.unseen} unseen"+(if(evidence.limited(host.threshold)) "\nNeeds more practice data." else "")+(if(evidence.retries.total>0) "\nRetries: ${evidence.retries.correct}/${evidence.retries.total} correct." else "")); HorizontalDivider() }
    Section("Am I improving?"); FilterMenu("Topic",host.topicFilter,state.evidence.keys.toList()) {host.topicFilter=it;host.refresh()}; FilterMenu("Bloom’s level",host.levelFilter,listOf("Remember","Understand","Apply","Analyze","Evaluate","Create")) {host.levelFilter=it;host.refresh()}
    state.bloom.forEach { (level,counts) -> Line(level,"${counts.correct}/${counts.total} on first exposure"+if(counts.total<host.threshold) " · limited evidence" else "") }; val current=Counts(state.bloom.values.sumOf {it.correct},state.bloom.values.sumOf {it.total})
    if(current.total==0) Copy("No first attempts match these filters."); if(host.duration==0) Copy("Select 7 or 30 days to compare two equal periods.") else { val prior=state.prior; val trend=if(current.total<host.threshold || prior.total<host.threshold) "Inconclusive: not enough distinct items in both periods." else "${java.lang.String.format(java.util.Locale.ENGLISH,"%+.1f",current.percent!!-prior.percent!!)} percentage points."; Copy("Current ${current.correct}/${current.total} · preceding ${prior.correct}/${prior.total}. $trend") }
    Section("Missed on first exposure"); if(state.missed.isEmpty()) Copy("No first-exposure misses in this period.") else Secondary("All ${state.missed.size} missed questions"){host.missedTopic="";host.page=Page.MissedIndex}
    Section("Daily history"); if(state.history.isEmpty()) Copy("Your first review will appear here.") else state.history.forEach { row -> Line("${row[0]} · ${when(row[1]) { "paused" -> "Paused by user"; "completed" -> "Completed"; else -> "In progress" }}","${row[2]}/${row[3]} answered · ${row[4]} correct") }
}

@Composable private fun FilterMenu(label:String,selection:String,options:List<String>,select:(String)->Unit) { var open by remember {mutableStateOf(false)}; Box { OutlinedButton(onClick={open=true}) {Text("$label: ${selection.ifEmpty { "All" }}")}; DropdownMenu(open,{open=false}) { (listOf("")+options).forEach { value -> DropdownMenuItem({Text(value.ifEmpty {"All"})},{select(value);open=false}) } } } }

@Composable fun Missed(host:MainActivity) {
    val item=host.missedItem ?: return; Kicker("First exposure   /   ${item.topic}");Title("Missed question");val original=host.data?.missed?.find {it[0]==item.id && it[1]==item.version.toString()}?.getOrNull(4)?.toIntOrNull() ?: -1;MarkedItem("§",item,original,true,{host.citation(item)}){};Section("Try it again");Copy("A retry is recorded separately from your first answer.");var choice by rememberSaveable(item.id) { mutableIntStateOf(-1) }; var saved by rememberSaveable(item.id) { mutableStateOf(false) }
    if(!saved) { item.choices.forEachIndexed { index,label -> FilterChip(selected=choice==index,onClick={choice=index},label={Text(label)}) }; Primary("Save retry",choice>=0 && !host.busy) { host.change({ saved=true }) {host.app.review.retry(item.id,item.version,choice,System.currentTimeMillis())} } }
    if(saved) Line("Retry",if(choice==item.answer) "Correct" else "Incorrect")
}

@Composable fun MissedIndex(host:MainActivity,state:Snapshot){Kicker("Rationale index");Title(host.missedTopic.ifBlank {"Missed questions"});val rows=state.missed.filter {host.missedTopic.isBlank() || it[2]==host.missedTopic};Copy("${rows.size} missed on first exposure. Open an entry to read its rationale.");rows.forEachIndexed {index,row -> Secondary("%02d   %s".format(index+1,row[3])){host.inspect(row[0],row[1].toInt(),true)} }}

@Composable fun PauseScreen(host:MainActivity,state:Snapshot) {
    val active=state.active ?: return; Title("Pause for today"); Copy("If a call comes in, answer it normally. You can also leave Practice now without pausing; your answers stay saved."); Secondary("Open phone dial pad") { host.phone() }
    HorizontalDivider(); var pin by remember { mutableStateOf("") }; var reason by rememberSaveable { mutableStateOf("") }; var end by remember { mutableLongStateOf(0L) }; var left by remember { mutableLongStateOf(0L) }; val hasPin=host.hasPin()
    LaunchedEffect(end) { if(end>0) do {left=((end-SystemClock.elapsedRealtime()+999)/1000).coerceAtLeast(0); if(left>0) delay(250)} while(left>0) }
    if(!hasPin){Copy("Set a code before pausing. You can always leave for a call without one.");Primary("Set up override code"){host.page=Page.Enroll};return}
    Section("Deliberate day pause");Copy("Choose a reason, wait one minute and confirm your code. This set will say ‘Paused by user,’ not ‘Completed.’ Pausing does not silence a ringing alarm.")
    if(end==0L) { Field("Reason",reason,{reason=it}); Primary("Begin one-minute pause",reason.isNotBlank() && !host.busy) { host.change({end=SystemClock.elapsedRealtime()+60000;left=60}) { host.pause.request(active.sessionId,reason) } } }
    else { OutlinedTextField(pin,{pin=it.filter(Char::isDigit).take(12)},label={Text("Override code or previous pause PIN")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),modifier=Modifier.fillMaxWidth()); Primary(if(left>0) "Wait $left seconds" else "Confirm pause",pin.length>=6 && !host.busy && left==0L) { val entered=pin.toCharArray(); pin=""; host.change {require(host.pause.confirm(entered,host.today())) { "Code did not match or the wait is not over." };host.show { host.page=Page.Today; host.message="Paused by user. Your submitted answers are saved." }}} }
}
