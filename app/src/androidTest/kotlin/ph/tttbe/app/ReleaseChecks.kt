package ph.tttbe.app

import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import ph.tttbe.review.Occurrence
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

class ReleaseChecks {
    private val driver=InstrumentationRegistry.getInstrumentation()
    private val app get()=driver.targetContext.applicationContext as PracticeApp
    private fun disposable(){require(Build.HARDWARE in setOf("ranchu","goldfish"));require(app.packageManager.getPackageInfo(app.packageName,0).versionName=="0.2-updater-fixture")}
    private fun await(description:String, condition:()->Boolean){repeat(140){if(condition())return;Thread.sleep(100)};error(description)}
    private fun start()=driver.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    private fun nodes(node:AccessibilityNodeInfo?):List<AccessibilityNodeInfo> = if(node==null) emptyList() else listOf(node)+(0 until node.childCount).flatMap {nodes(node.getChild(it))}
    private fun tree()=nodes(driver.uiAutomation.rootInActiveWindow)
    private fun click(text:String){await(text){val target=tree().firstOrNull { it.text?.toString()?.equals(text,true)==true && it.isVisibleToUser };val button=generateSequence(target){it.parent}.firstOrNull {it.isClickable && it.isEnabled};if(button!=null)button.performAction(AccessibilityNodeInfo.ACTION_CLICK) else {tree().firstOrNull {it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);Thread.sleep(100);false}};Thread.sleep(300)}
    private fun sourceFile(name:String):File {val file=File(app.cacheDir,name);ParcelFileDescriptor.AutoCloseInputStream(driver.uiAutomation.executeShellCommand("cat /data/local/tmp/$name")).use { input -> file.outputStream().use {input.copyTo(it)} };return file}
    private fun sha(file:File)=file.inputStream().use {java.security.DigestInputStream(it,MessageDigest.getInstance("SHA-256")).use { hashed -> val buffer=ByteArray(32768);while(hashed.read(buffer)!=-1){};hashed.messageDigest.digest().joinToString(""){byte->"%02x".format(byte)} }}
    private fun json(code:Int,hash:String,size:Long)=JSONObject().put("draft",false).put("prerelease",false).put("tag_name","v0.3.0").put("assets",JSONArray().put(JSONObject().put("name","TTTBE-Practice-$code.apk").put("size",size).put("digest","sha256:$hash").put("browser_download_url","https://github.com/DaniekDbs/TTTBE-Practice/releases/download/v0.3.0/TTTBE-Practice-$code.apk")))

    @Test fun verifyDownloadsAndChecks(){
        disposable();val good=sourceFile("edition-release.apk");val other=sourceFile("edition-other.apk");val goodHash=sha(good);var payload=good;var metadata=json(3,goodHash,good.length()).toString();var offline=false;var checks=0
        val feed=object:ReleaseSource{override fun latest():String {checks++;if(offline)throw IOException();return metadata};override fun download(release:EditionRelease,destination:File){payload.copyTo(destination,true)}}
        val updates=EditionUpdates(app,feed,"qa-${UUID.randomUUID()}");fun check(){updates.check(true);await("check"){!updates.state.value.busy}}
        fun download(expected:Boolean){val callback=java.util.concurrent.CountDownLatch(1);updates.fetch {callback.countDown()};await("download"){!updates.state.value.busy};assertEquals(expected,updates.state.value.ready);assertEquals(expected,callback.await(if(expected)2 else 0,java.util.concurrent.TimeUnit.SECONDS))}
        check();assertEquals(3L,updates.state.value.release!!.code);updates.check(false);assertEquals(1,checks);download(true)
        metadata=json(3,"0".repeat(64),good.length()).toString();check();download(false);assertTrue(updates.state.value.message.contains("verify"))
        payload=other;metadata=json(3,sha(other),other.length()).toString();check();download(false)
        metadata=json(10,goodHash,good.length()).toString();check();assertEquals(10L,updates.state.value.release!!.code);payload=good;download(false)
        metadata=json(2,goodHash,good.length()).toString();check();assertTrue(updates.state.value.message.contains("up to date"));val previous=updates.state.value.checked
        offline=true;check();assertTrue(updates.state.value.message.contains("Offline"));assertEquals(previous,updates.state.value.checked)
        offline=false;metadata="{}";check();assertTrue(updates.state.value.message.contains("verify"));updates.automatic(false);updates.check(false);assertFalse(updates.state.value.busy)
        val invalid=json(3,goodHash,good.length());invalid.getJSONArray("assets").getJSONObject(0).put("browser_download_url","https://example.com/update");assertTrue(runCatching {EditionRelease.read(invalid.toString())}.isFailure)
        good.delete();other.delete()
    }
    @Test fun firstRunDenial(){disposable();require(!app.started);val host=start();click("Set up Practice");click("Allow notifications");click("Don’t allow");await("reminder page"){host.page==Page.Permissions};assertFalse(app.noticesAllowed());click("Continue to Practice without setup");await("offline Practice"){app.started && host.page==Page.Today};assertFalse(app.prefs.getBoolean("armedAudio",false));driver.runOnMainSync {host.finish()}}
    @Test fun screens(){disposable();require(app.started);val host=start();await("local data"){host.data!=null};val batch=InstrumentationRegistry.getArguments().getString("batch") ?: "compact";require(batch in setOf("compact","tablet"));for(theme in listOf("Day","Dark","Night"))for(page in listOf(Page.Updates,Page.Permissions)){
        driver.runOnMainSync {host.paper=Paper(mode=theme);host.page=page;host.message=""};val title=if(page==Page.Updates)"Updates" else "Set up reminders";await(title){tree().any {it.isVisibleToUser && it.text?.toString()==title}};Thread.sleep(250)
        val image=requireNotNull(driver.uiAutomation.takeScreenshot());File(app.cacheDir,"edition-$batch-$theme-$page.png").outputStream().use {assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,it))};image.recycle();val action=if(page==Page.Updates)"Check now" else "Done";await(action){if(tree().any {it.text?.toString()==action && it.isVisibleToUser})true else {tree().firstOrNull {it.isScrollable}?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);Thread.sleep(180);false}}
    };driver.runOnMainSync {host.finish()}}
    @Test fun pendingDefers(){disposable();val host=start();await("local data"){host.data!=null};val pending=Occurrence("fixture",0,"ringing","","fixture");driver.runOnMainSync {app.occurrence.value=pending;host.installUpdate();assertTrue(host.message.contains("pending alarm"));assertEquals(pending,app.occurrence.value);app.occurrence.value=null;host.finish()}}
}
