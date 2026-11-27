package ph.tttbe.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FirstEdition {
    private val driver=InstrumentationRegistry.getInstrumentation()
    private val app get()=driver.targetContext.applicationContext as PracticeApp
    private fun walk(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null)emptyList() else listOf(node)+(0 until node.childCount).flatMap {walk(node.getChild(it))}
    private fun nodes()=walk(driver.uiAutomation.rootInActiveWindow)
    private fun look(text:String):AccessibilityNodeInfo?=nodes().find {it.isVisibleToUser && it.text?.toString()==text}
    private fun waitUntil(description:String,test:()->Boolean){repeat(100){if(test())return;Thread.sleep(100)};error(description)}
    private fun tap(text:String){android.util.Log.i("TTTBE-UI-QA","Action: $text");repeat(35){attempt->val child=look(text);val button=generateSequence(child){it.parent}.firstOrNull {it.isClickable && it.isEnabled};if(button!=null){if(button.performAction(AccessibilityNodeInfo.ACTION_CLICK)){Thread.sleep(450);return};val box=android.graphics.Rect();button.getBoundsInScreen(box);val now=android.os.SystemClock.uptimeMillis();for(action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)){val event=android.view.MotionEvent.obtain(now,android.os.SystemClock.uptimeMillis(),action,box.exactCenterX(),box.exactCenterY(),0);event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN;driver.uiAutomation.injectInputEvent(event,true);event.recycle()};Thread.sleep(420);return};if(child==null && attempt>2){val metrics=app.resources.displayMetrics;val center=metrics.widthPixels/2;android.os.ParcelFileDescriptor.AutoCloseInputStream(driver.uiAutomation.executeShellCommand("input swipe $center ${metrics.heightPixels*3/4} $center ${metrics.heightPixels/3} 230")).use {it.readBytes()}};Thread.sleep(180)};error("Missing enabled action: $text")}
    private fun shot(name:String){driver.waitForIdleSync();Thread.sleep(450);val image=requireNotNull(driver.uiAutomation.takeScreenshot());File(app.cacheDir,"first-$name.png").outputStream().use {image.compress(Bitmap.CompressFormat.PNG,100,it)};image.recycle()}
    private fun enter(node:AccessibilityNodeInfo,text:String){assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text)}));driver.waitForIdleSync();Thread.sleep(300)}

    @Test fun setupAndRead(){require(Build.HARDWARE in listOf("ranchu","goldfish") && !app.started && app.db.rows("SELECT 1 FROM item LIMIT 1").isEmpty());val host=driver.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        waitUntil("intro credit"){look("TTTBE by J²HD")!=null};shot("intro");tap("Set up Practice");tap("Continue to alarm setup");waitUntil("code fields"){nodes().count {it.isEditable}==2};enter(nodes().filter {it.isEditable}[0],"915207");enter(nodes().filter {it.isEditable}[1],"915207");tap("Create offline recovery key");tap("I saved my offline recovery key.");tap("Save code and continue");waitUntil("enrollment"){app.keys.available() && host.page==Page.Sound};assertFalse(app.prefs.getBoolean("armedAudio",false));tap("Keep ordinary reminders");waitUntil("today"){host.page==Page.Today};reading(host)
    }
    @Test fun continueOnEnrolledTestInstall(){require(Build.HARDWARE in listOf("ranchu","goldfish") && app.started && app.db.rows("SELECT 1 FROM item LIMIT 1").isEmpty() && app.keys.verify("915207".toCharArray()));val host=driver.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity;reading(host)}
    private fun reading(host:MainActivity){tap("Bedtime check-in");waitUntil("bedtime prompt"){look("Matutulog ka na ba?")!=null};shot("bedtime");tap("Hindi pa — pumili ng oras");tap("OK");waitUntil("deferred, not asleep"){app.morning.nextBedtimeReminder()!=null};tap("Bedtime check-in");tap("Oo, matutulog na ako");waitUntil("confirmed, no alarm"){host.page==Page.Today && app.db.rows("SELECT kind FROM bedtime").single().single()=="confirmed"};assertNull(app.occurrences.pending())
        tap("Settings");tap("Appearance");tap("Display: Follow system");tap("Night");waitUntil("previewing Night"){look("Display: Night")!=null};tap("Reading font: Source Serif 4");tap("Atkinson Hyperlegible");waitUntil("previewing Atkinson"){look("Reading font: Atkinson Hyperlegible")!=null};waitUntil("accent editor"){nodes().any {it.isEditable}};enter(nodes().first {it.isEditable},"#FF0000");assertEquals(Paper(),Paper.load(app.prefs));tap("Apply appearance");if(host.page==Page.Appearance){shot("before-apply");tap("Apply appearance")};waitUntil("committed appearance"){Paper.load(app.prefs).mode=="Night"};val saved=Paper.load(app.prefs);assertEquals("Atkinson Hyperlegible",saved.face);assertEquals("#FF0000",saved.hex);tap("Appearance");tap("Restore defaults");tap("Cancel");assertEquals(saved,Paper.load(app.prefs));tap("Appearance");tap("Restore defaults");tap("Apply appearance");waitUntil("restored defaults"){Paper.load(app.prefs)==Paper()};assertNull(app.review.active());assertFalse(app.prefs.getBoolean("armedAudio",false));driver.runOnMainSync {host.finish()}
    }
}
