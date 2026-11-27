package ph.tttbe.app

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import ph.tttbe.review.*
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

class UpgradeSnapshot {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PracticeApp
    private fun emulator() = require(Build.HARDWARE in setOf("goldfish","ranchu"))
    private fun fingerprint():String {
        val tables=listOf("item","choice","approved","assignment","attempt","alarmCredential","alarmOccurrence")
        val digest=MessageDigest.getInstance("SHA-256")
        for(table in tables) for(row in app.db.rows("SELECT * FROM $table ORDER BY rowid")) for(field in row){val bytes=field.toByteArray();digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array());digest.update(bytes)}
        return android.util.Base64.encodeToString(digest.digest(),android.util.Base64.NO_WRAP)
    }
    @Test fun seedOnActualV2() {
        emulator();require(app.packageManager.getPackageInfo(app.packageName,0).versionName=="0.2-annotated");require(app.db.rows("SELECT 1 FROM item LIMIT 1").isEmpty());app.initPractice()
        val questions=(1..51).map { Question("update-$it",1,"Edition QA","Row $it","Nonclinical test fixture",stem="Which mark matches?",choices=listOf("First","Second"),answer=0,rationale="First is the fixture mark.",rationaleSource="Edition QA",topic="Fixture",bloom="Remember") }
        app.review.bank.stage(questions);questions.take(50).forEach {app.review.bank.approve(it.id,1)}
        val day=LocalDate.now(manila);val session=(app.review.start(day) as Start.Ready).progress.sessionId
        repeat(18){position->assertTrue(app.review.submit(session,position,1,System.currentTimeMillis()));if(position!=17)assertTrue(app.review.next(session,position))}
        Paper(mode="Night",hex="#6258BD").save(app.prefs);app.keys.enroll(charArrayOf(),"870613".toCharArray(),UUID.randomUUID().toString().replace("-",""))
        app.db.exec("INSERT INTO alarmOccurrence(day,due,phase,reason,sessionId) VALUES(?,?,'interrupted','emergency',?)",day.toString(),System.currentTimeMillis().toString(),session)
        app.prefs.edit().putString("emergencyDay",day.toString()).putBoolean("armedAudio",true).commit()
        File(app.filesDir,"qa-upgrade-fingerprint").writeText(fingerprint());assertPreserved()
    }
    @Test fun assertPreserved() {
        emulator();val progress=requireNotNull(app.review.active());assertEquals(18,progress.answered);assertEquals(32,progress.assigned-progress.answered);assertTrue(progress.feedback)
        assertEquals(File(app.filesDir,"qa-upgrade-fingerprint").readText(),fingerprint());assertEquals("Night",Paper.load(app.prefs).mode);assertEquals("#6258BD",Paper.load(app.prefs).hex);assertTrue(app.keys.verify("870613".toCharArray()));assertEquals("emergency",app.occurrences.pending()?.reason);assertTrue(app.prefs.getBoolean("armedAudio",false))
    }
}
