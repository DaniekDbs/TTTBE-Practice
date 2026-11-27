package ph.tttbe.app

import android.content.Intent
import android.os.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.time.*

class AlarmEndurance {
    @Test fun twentyRealMinutes() {
        val ins=InstrumentationRegistry.getInstrumentation();val app=ins.targetContext.applicationContext as PracticeApp
        require(Build.HARDWARE in listOf("ranchu","goldfish") && app.db.rows("SELECT COUNT(*) FROM item WHERE category!='Nonclinical test fixture'").single().single()=="0")
        val baseline=app.review.active()!!;assertEquals(18,baseline.answered);assertEquals(50,baseline.assigned);require(app.capable());assertFalse("This run verifies the bundled spoken fallback",java.io.File(app.filesDir,"daily-voice.wav").exists())
        val code="724951";val recovery=app.keys.createKey();app.keys.enroll(if(app.keys.available())code.toCharArray() else charArrayOf(),code.toCharArray(),recovery);app.db.exec("DELETE FROM alarmOccurrence");app.prefs.edit().putBoolean("armedAudio",true).commit()
        ins.startActivitySync(Intent(app,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));val now=Instant.now();val local=now.atZone(manila);app.morning.setDay(local.dayOfWeek,LocalTime.MIDNIGHT);app.morning.confirmSleep(local.toLocalDate().atStartOfDay(manila).toInstant().minusSeconds(2));app.syncAlarm(now,"foreground");val day=app.occurrences.pending()!!.day
        val start=SystemClock.elapsedRealtime();var lastTone=WakePlayback.toneCount;var lastPhrase=WakePlayback.phraseCount
        repeat(40) {window -> Thread.sleep(30000);assertEquals(day,app.occurrences.pending()?.day);assertTrue("no tone completions in window $window",WakePlayback.toneCount>lastTone);assertTrue("no speech completions in window $window",WakePlayback.phraseCount>lastPhrase);lastTone=WakePlayback.toneCount;lastPhrase=WakePlayback.phraseCount;if(window==1) assertFalse(app.keys.unlock("000000".toCharArray(),false));if(window%10==0) android.util.Log.i("TTTBE-QA","elapsed=${SystemClock.elapsedRealtime()-start}, tone=$lastTone, speech=$lastPhrase") }
        val enter=SystemClock.elapsedRealtime();assertTrue(app.keys.unlock(code.toCharArray(),false));app.stopService(Intent(app,WakePlayback::class.java));while(WakePlayback.alive && SystemClock.elapsedRealtime()-enter<1200) Thread.sleep(10);val latency=WakePlayback.stoppedAt-enter
        assertTrue("dismiss latency $latency ms",latency in 0..999);assertNull(app.occurrences.pending());assertEquals(baseline,app.review.active());android.util.Log.i("TTTBE-QA","PASS elapsed=${SystemClock.elapsedRealtime()-start}ms, tone=$lastTone, speech=$lastPhrase, stop=${latency}ms, submissions=18")
    }
}
