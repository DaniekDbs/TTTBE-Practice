package ph.tttbe.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.*

class EditionProof {
    private val driver=InstrumentationRegistry.getInstrumentation()
    private val app get()=driver.targetContext.applicationContext as PracticeApp
    private fun all(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null)emptyList() else listOf(node)+(0 until node.childCount).flatMap {all(node.getChild(it))}
    private fun nodes()=all(driver.uiAutomation.rootInActiveWindow)
    @Test fun contrast(){val pages=listOf("FBF8F1","202225","12100F").map {requireNotNull(parseInk(it))};val accents=listOf("000000","FFFFFF","FF0000","FFFF00","00FF00","263FA6","7F3866","A75026","45484E","12100F","808080").map {requireNotNull(parseInk(it))};for(page in pages)for(accent in accents){assertTrue(ratio(readable(accent,page),page)>=4.5f);assertTrue(ratio(foregroundOn(accent),accent)>=4.5f)}}
    private fun visible(text:String)=nodes().any {it.isVisibleToUser && it.text?.toString()==text}
    private fun await(text:String){repeat(60){if(visible(text))return;Thread.sleep(120)};error("Not visible: $text")}
    private fun frame(label:String){driver.waitForIdleSync();Thread.sleep(320);val bitmap=requireNotNull(driver.uiAutomation.takeScreenshot());File(app.cacheDir,"proof-$label.png").outputStream().use {assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))};bitmap.recycle()}
    @Test fun render(){require(Build.HARDWARE in listOf("ranchu","goldfish") && app.db.rows("SELECT COUNT(*) FROM item WHERE category!='Nonclinical test fixture'").single().single()=="0");val baseline=requireNotNull(app.review.active());assertEquals(18,baseline.answered);val args=InstrumentationRegistry.getArguments();val batch=args.getString("batch") ?: "gate";val host=driver.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        repeat(60){if(host.data==null)Thread.sleep(100)};val real=requireNotNull(host.data);val q=requireNotNull(real.item);val long=q.copy(scenario="Read the two entries together. The reviewer recorded an initial response and then checked the cited passage before saving a correction. The original response remains in the record. ".repeat(3).trim(),choices=listOf("Marker A","Marker B","Marker C","Marker D"),rationaleSource="Review worksheet, annotated edition · Appendix IV, comparison of initial and corrected responses, source register and cross-references, pages 141–143.")
        val themes=if(batch=="gate")listOf("Day") else listOf("Day","Dark","Night");val fixture=ph.tttbe.review.Occurrence("test-proof",0,"ringing","",baseline.sessionId)
        for(theme in themes){for(page in listOf(Page.Today,Page.Quiz,Page.Appearance,Page.Alarm)){
            driver.runOnMainSync {host.paper=Paper(mode=theme);host.data=real;host.page=page;host.message="";if(page==Page.Alarm)app.occurrence.value=fixture else app.occurrence.value=null};await(when(page){Page.Today->"Today’s PNLE review";Page.Quiz->q.stem;Page.Appearance->"Appearance";else->"Emergency exit"});Thread.sleep(550);frame("$batch-$theme-${page.name}")
            if(page==Page.Alarm){for(label in listOf("Enter override code","Emergency exit")){val element=nodes().first {it.isVisibleToUser && it.text?.toString()==label};val control=generateSequence(element){it.parent}.first {it.isClickable};val bounds=android.graphics.Rect();control.getBoundsInScreen(bounds);val display=app.resources.displayMetrics;assertTrue("$label: $bounds",bounds.height()>=48*display.density && bounds.top>=0 && bounds.bottom<=driver.uiAutomation.takeScreenshot().let {val height=it.height;it.recycle();height})}}
            if(page==Page.Appearance){val scroll=nodes().firstOrNull {it.isScrollable};repeat(12){if(nodes().none {it.text?.contains("Readable annotation ink")==true && it.isVisibleToUser}){scroll?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);Thread.sleep(250)}};frame("$batch-$theme-PrintProof")}
        }}
        if(batch!="gate"){driver.runOnMainSync {app.occurrence.value=null;host.data=real.copy(item=long);host.paper=Paper(mode="Day",hex="#FFFF00",face="Atkinson Hyperlegible");host.page=Page.Quiz};frame("$batch-long-extreme");repeat(12){if(nodes().none {it.text?.contains("141–143")==true && it.isVisibleToUser}){nodes().firstOrNull {it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);Thread.sleep(250)}};frame("$batch-long-citation");assertTrue(nodes().any {it.text?.contains("141–143")==true})};assertEquals(baseline,app.review.active());driver.runOnMainSync {host.finish()}
    }
}
