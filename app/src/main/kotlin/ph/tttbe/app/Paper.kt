package ph.tttbe.app

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import ph.tttbe.review.Question
import kotlinx.coroutines.launch

data class Paper(val mode:String="Follow system",val hex:String="",val face:String="Source Serif 4",val size:Int=19,val leading:Int=145){
    fun save(prefs:SharedPreferences){prefs.edit().putString("paper.mode",mode).putString("paper.ink",hex).putString("paper.face",face).putInt("paper.size",size).putInt("paper.leading",leading).apply()}
    companion object {fun load(prefs:SharedPreferences)=Paper(prefs.getString("paper.mode","Follow system")!!,prefs.getString("paper.ink","")!!,prefs.getString("paper.face","Source Serif 4")!!,prefs.getInt("paper.size",19).coerceIn(16,28),prefs.getInt("paper.leading",145).coerceIn(125,180))}
}
private val serif=FontFamily(Font(R.font.source_serif));private val legible=FontFamily(Font(R.font.atkinson_regular))
internal val bodyInk=staticCompositionLocalOf {TextStyle.Default};internal val buttonInk=staticCompositionLocalOf {Color.Black};internal val correction=staticCompositionLocalOf {Color.Red}
internal fun ratio(first:Color,second:Color):Float {val left=first.luminance();val right=second.luminance();return (maxOf(left,right)+.05f)/(minOf(left,right)+.05f)}
internal fun readable(raw:Color,page:Color):Color {val end=if(page.luminance()>.18f)Color.Black else Color.White;return (0..100).asSequence().map {lerp(raw,end,it/100f)}.firstOrNull {ratio(it,page)>=4.55f} ?: end}
internal fun foregroundOn(color:Color)=if(ratio(color,Color.Black)>ratio(color,Color.White))Color.Black else Color.White
internal fun parseInk(hex:String)=hex.removePrefix("#").takeIf {it.matches(Regex("[a-fA-F0-9]{6}"))}?.toInt(16)?.let {Color(it or 0xff000000.toInt())}
@Composable fun Edition(paper:Paper,content:@Composable ()->Unit){
    val dark=paper.mode=="Dark" || paper.mode=="Night" || (paper.mode=="Follow system" && isSystemInDarkTheme());val night=paper.mode=="Night"
    val page=if(night)Color(0xff12100f) else if(dark)Color(0xff202225) else Color(0xfffbf8f1)
    val ink=if(night)Color(0xffd7c6ac) else if(dark)Color(0xfff2eee8) else Color(0xff211f20)
    val raw=parseInk(paper.hex) ?: if(night)Color(0xffc3ae92) else if(dark)Color(0xffa6b9ff) else Color(0xff263fa6)
    val primary=readable(raw,page);val error=if(night)Color(0xffd09e86) else if(dark)Color(0xffffae91) else Color(0xffa43d24)
    val panel=lerp(page,ink,.07f);val tint=lerp(page,primary,.10f);val sub=lerp(ink,page,.24f);val rule=lerp(page,ink,.26f)
    val colors=(if(dark)darkColorScheme() else lightColorScheme()).copy(primary=primary,onPrimary=foregroundOn(primary),background=page,onBackground=ink,surface=page,onSurface=ink,surfaceVariant=panel,onSurfaceVariant=sub,secondary=primary,secondaryContainer=tint,onSecondaryContainer=ink,primaryContainer=tint,onPrimaryContainer=ink,error=error,outline=lerp(ink,page,.42f),outlineVariant=rule,surfaceContainer=panel,surfaceContainerHigh=panel,surfaceContainerHighest=panel,surfaceContainerLow=page)
    val style=TextStyle(fontFamily=when(paper.face){"Source Serif 4"->serif;"Atkinson Hyperlegible"->legible;else->FontFamily.SansSerif},fontSize=paper.size.sp,lineHeight=(paper.size*paper.leading/100f).sp)
    CompositionLocalProvider(bodyInk provides style,buttonInk provides raw,correction provides error){MaterialTheme(colorScheme=colors,typography=Typography(headlineLarge=TextStyle(fontFamily=serif,fontSize=41.sp,lineHeight=45.sp,letterSpacing=(-1).sp),headlineMedium=TextStyle(fontFamily=serif,fontSize=32.sp,lineHeight=37.sp),bodyLarge=style),content=content)}
}
@Composable fun Kicker(text:String){Text(text.uppercase(java.util.Locale.ENGLISH),color=MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.labelMedium.copy(letterSpacing=1.4.sp,fontWeight=FontWeight.Bold))}
@Composable fun MarkedItem(number:String,item:Question,pick:Int,marked:Boolean,onSource:(()->Unit)?=null,select:(Int)->Unit){
    val colors=MaterialTheme.colorScheme
    if(item.scenario.isNotBlank()){Kicker("Shared situation");Text(item.scenario,style=bodyInk.current)}
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){Text(number,Modifier.widthIn(min=36.dp),color=colors.primary,style=MaterialTheme.typography.headlineMedium);Text(item.stem,Modifier.weight(1f),style=bodyInk.current.copy(fontSize=(bodyInk.current.fontSize.value+3).sp,lineHeight=(bodyInk.current.lineHeight.value+4).sp))}
    Column {item.choices.forEachIndexed {index,label ->val selected=pick==index;val right=marked && index==item.answer;val wrong=marked && selected && !right;val mark=if(wrong)correction.current else colors.primary
        HorizontalDivider();val action=if(marked)Modifier else Modifier.selectable(selected=selected,role=Role.RadioButton,onClick={select(index)})
        Row(Modifier.fillMaxWidth().then(action).background(if(selected || right)lerp(colors.surface,mark,.07f) else Color.Transparent).heightIn(min=48.dp).padding(horizontal=6.dp,vertical=9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
            Box(Modifier.size(30.dp).border(if(selected || right)2.dp else 1.dp,if(selected || right)mark else colors.outline,CircleShape),contentAlignment=Alignment.Center){Text(('A'+index).toString(),color=if(selected || right)mark else colors.onSurface,style=MaterialTheme.typography.labelLarge)}
            Column(Modifier.weight(1f)){Text(label,style=bodyInk.current);if(right || wrong || selected) Text(when{right && selected->"✓  Your answer · correct answer";right->"✓  Correct answer";wrong->"×  Your answer";else->"•  Selected"},color=mark,style=MaterialTheme.typography.labelLarge)}
        }
    };HorizontalDivider()}
    if(marked){Kicker("Annotation  /  Rationale");Text(item.rationale,style=bodyInk.current);Text("Source   ${item.source} · ${item.location}\n${item.rationaleSource}",color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium);if(onSource!=null)TextButton(onClick=onSource){Text("Locate source")} }
}
private val guide=Question("guide",1,"TTTBE Practice guide","Morning alarm","Other authorized material",stem="Which action silences this alarm occurrence?",choices=listOf("Opening the reviewer","Entering the override code"),answer=1,rationale="Opening the reviewer keeps the alarm pending. The correct code silences this occurrence without changing your answers.",rationaleSource="Alarm controls · Override",topic="Practice guide",bloom="Understand")
@Composable fun SelectField(label:String,current:String,items:List<String>,choose:(String)->Unit){var open by remember {mutableStateOf(false)};Box{OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("$label: $current",Modifier.weight(1f));Text("▾")};DropdownMenu(open,{open=false}){items.forEach {DropdownMenuItem(text={Text(it)},onClick={choose(it);open=false})}}}}
@OptIn(ExperimentalFoundationApi::class)
@Composable fun Appearance(host:MainActivity){var draft by remember {mutableStateOf(host.paper)};var entry by remember {mutableStateOf(host.paper.hex)};var mixer by remember {mutableStateOf(false)};val valid=entry.isEmpty() || parseInk(entry)!=null;val proof=remember {BringIntoViewRequester()};val scope=rememberCoroutineScope()
    Title("Appearance");Copy("Set the page you want to read. Nothing changes until you apply it.")
    TextButton(onClick={scope.launch {proof.bringIntoView()}}){Text("View live print proof")}
    SelectField("Display",draft.mode,listOf("Follow system","Day","Dark","Night")){draft=draft.copy(mode=it)}
    SelectField("Reading font",draft.face,listOf("Source Serif 4","Atkinson Hyperlegible","System sans")){draft=draft.copy(face=it)}
    val inks=linkedMapOf("Edition default" to "","Ultramarine" to "#263FA6","Mulberry" to "#7F3866","Copper" to "#A75026","Graphite" to "#45484E")
    SelectField("Annotation ink",inks.entries.find {it.value==entry}?.key ?: "Custom",inks.keys.toList()){entry=inks.getValue(it);draft=draft.copy(hex=entry)}
    OutlinedTextField(entry,{entry=it.trim().take(7);if(entry.isEmpty() || parseInk(entry)!=null)draft=draft.copy(hex=entry)},modifier=Modifier.fillMaxWidth(),label={Text("Custom accent · #RRGGBB")},singleLine=true,isError=!valid,supportingText={Text(if(valid)"Blank uses the preset ink." else "Enter six hex digits, for example #284ABE.")})
    TextButton(onClick={mixer=!mixer}){Text(if(mixer)"Close color mixer" else "Mix a custom color")};if(mixer){val color=parseInk(entry) ?: MaterialTheme.colorScheme.primary;Box(Modifier.fillMaxWidth().height(20.dp).background(color).border(1.dp,MaterialTheme.colorScheme.outline));listOf("Red","Green","Blue").forEachIndexed {index,channel->val shift=16-index*8;val rgb=color.toArgb() and 0xffffff;val value=(rgb shr shift) and 255;Text("$channel   $value");Slider(value.toFloat(),{amount->entry="#%06X".format((rgb and (255 shl shift).inv()) or (Math.round(amount) shl shift));draft=draft.copy(hex=entry)},valueRange=0f..255f,steps=254,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp))}}
    SelectField("Reading size","${draft.size} sp",listOf(16,19,22,25,28).map {"$it sp"}){draft=draft.copy(size=it.substringBefore(' ').toInt())};SelectField("Line spacing","${draft.leading}%",listOf("125%","145%","160%","180%")){draft=draft.copy(leading=it.dropLast(1).toInt())}
    Edition(draft){Surface(color=MaterialTheme.colorScheme.surface,contentColor=MaterialTheme.colorScheme.onSurface,border=BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){Box(Modifier.bringIntoViewRequester(proof)){Kicker("Print proof  /  live preview")};val item=host.sample ?: guide;MarkedItem("01",item,if(item.answer==0)1 else 0,true){};Text("Readable annotation ink   #%06X".format(MaterialTheme.colorScheme.primary.toArgb() and 0xffffff),color=MaterialTheme.colorScheme.primary)}}}
    Primary("Apply appearance",valid){host.paper=draft;draft.save(host.app.prefs);host.page=Page.Settings};Secondary("Cancel"){host.back()};Secondary("Restore defaults"){draft=Paper();entry=""}
}
