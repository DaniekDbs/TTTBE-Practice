package ph.tttbe.app

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import ph.tttbe.review.*
import java.time.*

@RunWith(AndroidJUnit4::class)
class PracticeIntegration {
    @Test fun prepareInterruptedReviewOnDisposableEmulator() {
        assumeTrue(Build.MODEL.contains("sdk",true) || Build.HARDWARE in listOf("ranchu","goldfish"))
        val app=InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PracticeApp
        require(app.db.rows("SELECT 1 FROM item LIMIT 1").isEmpty()) { "Use a fresh disposable emulator. Existing banks must not be changed." }
        app.initPractice(); require(app.noticesAllowed()) { "Grant notification permission on the disposable emulator before running this test." }
        app.postNight(Instant.now()); val notice=app.notices.activeNotifications.single { it.id==1 }.notification; assertEquals("Matutulog ka na ba?",notice.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)); assertEquals(listOf("Oo","Hindi pa"),notice.actions.map {it.title.toString()}); notice.actions.first().actionIntent.send()
        for (attempt in 0..30) { if(app.notices.activeNotifications.none {it.id==1}) break; Thread.sleep(100) }; assertTrue(app.notices.activeNotifications.none {it.id==1}); assertEquals("confirmed",app.db.rows("SELECT kind FROM bedtime").single().single())
        val array=JSONArray()
        repeat(50) { index -> array.put(JSONObject().put("id","QA-%02d".format(index+1)).put("version",1).put("source","Nonclinical emulator fixture").put("location","Item ${index+1}").put("category","Nonclinical test fixture").put("stem","Which marker matches the fixture key?").put("choices",JSONArray().put("Marker A").put("Marker B")).put("answer",1).put("rationale","The nonclinical fixture specifies marker A.").put("rationaleSource","QA manifest").put("topic","Fixture topic").put("bloom","Remember")) }
        val importer=ReviewImport(app.review.bank); assertEquals(50,importer.stageJson(array.toString())); assertEquals(50,importer.stageJson(array.toString())); assertEquals(Start.Shortage(0),app.review.start(LocalDate.now(manila)))
        repeat(50) { app.review.bank.approve("QA-%02d".format(it+1),1) }
        val now=Instant.now(); app.morning.confirmSleep(now.minusSeconds(86400)); app.morning.setDay(now.atZone(manila).dayOfWeek,LocalTime.MIDNIGHT)
        val session=(((app.morning.route(Interaction.OpenReview,now,WakeRule.AtOrAfterScheduledTime) as Entry.Session).result as Start.Ready).progress).sessionId
        repeat(18) { index -> assertTrue(app.review.submit(session,index,1,now.toEpochMilli())); assertFalse(app.review.submit(session,index,0,now.toEpochMilli())); if(index<17) assertTrue(app.review.next(session,index)) }
        val state=app.review.active()!!; assertEquals(18,state.answered); assertEquals(32,state.assigned-state.answered); assertTrue(state.feedback); assertEquals(0,state.correct)
    }
}
