package ph.tttbe.review

import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

private class Disk(file: Path) : Store, AutoCloseable {
    private val connection = DriverManager.getConnection("jdbc:sqlite:$file")
    init {
        exec("PRAGMA foreign_keys=ON")
        if (rows("SELECT 1 FROM sqlite_master WHERE name='session'").isEmpty()) transaction { Schema.statements.forEach { exec(it) } }
    }
    override fun exec(sql: String, vararg values: String) {
        connection.prepareStatement(sql).use { stmt -> values.forEachIndexed { index, value -> stmt.setString(index+1,value) }; stmt.execute() }
    }
    override fun rows(sql: String, vararg values: String) = connection.prepareStatement(sql).use { stmt ->
        values.forEachIndexed { index, value -> stmt.setString(index+1,value) }; stmt.executeQuery().use { result ->
            buildList { while (result.next()) add(List(result.metaData.columnCount) { result.getString(it+1) }) }
        }
    }
    override fun <T> transaction(block: () -> T): T {
        if (!connection.autoCommit) return block()
        connection.autoCommit=false
        try { return block().also { connection.commit() } } catch (thrown: Throwable) { connection.rollback(); throw thrown }
        finally { connection.autoCommit=true }
    }
    override fun close() = connection.close()
}

class ReviewTest {
    private lateinit var path: Path
    private lateinit var db: Disk
    private val review get() = Review(db)
    private val morning get() = Morning(db)
    private val friday = LocalDate.parse("2026-11-27")
    private val night = Instant.parse("2026-11-26T14:00:00Z")
    private val early = Instant.parse("2026-11-26T21:00:00Z")
    private val due = Instant.parse("2026-11-26T23:00:00Z")
    @Before fun open() { path=Files.createTempFile("tttbe-test-",".db"); db=Disk(path) }
    @After fun close() { db.close(); Files.deleteIfExists(path) }
    private fun restart() { db.close(); db=Disk(path) }
    private fun fixture(index: Int) = Question(id="fixture-%03d".format(index),version=1,source="NONCLINICAL FIXTURE",location="item $index",category="Nonclinical test fixture",stem="Test marker $index",choices=listOf("Marker A","Marker B"),answer=0,rationale="Fixture key A.",rationaleSource="Fixture manifest",topic="Cardiovascular",bloom="Remember")
    private fun load(items: List<Question>) { review.bank.stage(items); items.forEach { review.bank.approve(it.id,it.version) } }
    private fun start(count: Int=50): Progress { load((1..count).map(::fixture)); return (review.start(friday, count<50) as Start.Ready).progress }

    @Test fun occurrenceIsUniqueEvenAfterReturnOrDismissal() {
        val session=start();val occurrence=Occurrences(db);morning.confirmSleep(night);occurrence.plan(due)
        assertNull(occurrence.tick(due.minusMillis(1)));val ringing=requireNotNull(occurrence.tick(due.plusSeconds(15*3600)));assertEquals(session.sessionId,ringing.session)
        occurrence.plan(due);assertEquals(ringing,occurrence.tick(due));occurrence.interrupt(ringing.day,"call");occurrence.interrupt(ringing.day,"emergency");restart();val restored=Occurrences(db);restored.resume(ringing.day,"call");assertEquals("emergency",restored.pending()?.reason)
        restored.resume(ringing.day,"emergency");assertEquals(ringing,restored.pending());restored.dismiss(ringing.day);restored.plan(due);assertNull(restored.tick(due));assertEquals(session,review.active())
    }
    @Test fun missedUnstartedAlarmExpiresAndIncompleteBankNeverRings(){
        val occurrence=Occurrences(db);morning.confirmSleep(night);occurrence.plan(due);load((1..49).map(::fixture));assertNull(occurrence.tick(due));assertNull(review.active());load(listOf(fixture(50)));assertNull(occurrence.tick(due.plusSeconds(86400)));assertEquals("expired",db.rows("SELECT phase FROM alarmOccurrence").single().single());assertNull(review.active())
    }
    @Test fun fullBankCanBecomeEligibleLaterOnTheSameDay(){val occurrence=Occurrences(db);morning.confirmSleep(night);occurrence.plan(due);assertNull(occurrence.tick(due));load((1..50).map(::fixture));assertNotNull(occurrence.tick(due.plusSeconds(3500)))}
    @Test fun noSleepOrOnlyShortAssignmentDoesNotRing(){val occurrence=Occurrences(db);start(12);occurrence.plan(due);assertNull(occurrence.tick(due));morning.confirmSleep(night);occurrence.plan(due);assertNull(occurrence.tick(due));assertEquals(12,review.active()?.assigned)}

    @Test fun additiveUpgradePreservesEveryOriginalTable(){
        db.exec("DROP TABLE alarmOccurrence");db.exec("DROP TABLE alarmCredential");val session=start().sessionId
        review.bank.stage(listOf(fixture(1).copy(version=2,rationale="Unapproved revision")));repeat(18){position->review.submit(session,position,1,position.toLong());if(position<17)review.next(session,position)};review.retry(review.current(review.active()!!).id,1,0,100);morning.confirmSleep(night);morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0))
        val tables=db.rows("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").flatten()
        fun contents()=tables.associateWith {db.rows("SELECT * FROM $it ORDER BY rowid")}
        val before=contents();db.transaction {Schema.annotated.forEach {db.exec(it)}};restart();assertEquals(before,contents());assertEquals(18,review.active()?.answered);assertTrue(db.rows("SELECT * FROM alarmCredential").isEmpty());assertNull(Occurrences(db).pending())
    }

    @Test fun interruptionAt18RestoresExactFeedbackAndAllAssignments() {
        val session = start().sessionId
        val keys = db.rows("SELECT id,version FROM assignment ORDER BY position")
        repeat(18) { index ->
            assertTrue(review.submit(session,index,1,100)); assertFalse(review.submit(session,index,0,101))
            if (index<17) assertTrue(review.next(session,index))
        }
        assertEquals(Entry.SystemFirst,morning.route(Interaction.CallOrEmergency,due,WakeRule.FirstUnlock))
        assertEquals(Entry.SystemFirst,morning.route(Interaction.Alarm,due,WakeRule.FirstUnlock))
        restart()
        val resumed = review.active()!!
        assertTrue(resumed.feedback); assertEquals(17,resumed.position); assertEquals(18,resumed.answered); assertEquals(32,resumed.assigned-resumed.answered)
        assertEquals(0,resumed.correct); assertEquals(1,review.chosen(resumed)); assertEquals(keys,db.rows("SELECT id,version FROM assignment ORDER BY position"))
        assertFalse(review.finish(session,friday)); assertTrue(review.next(session,17)); restart(); assertEquals(18,review.active()!!.position)
    }

    @Test fun allWrongStillFinishesAndCreditsCarryDay() {
        val session = start().sessionId
        repeat(50) { index -> assertTrue(review.submit(session,index,1,index.toLong())); if (index<49) assertTrue(review.next(session,index)) }
        restart(); assertTrue(review.active()!!.feedback); assertEquals(0,review.active()!!.correct)
        assertTrue(review.finish(session,friday.plusDays(1))); restart(); assertNull(review.active())
        assertEquals(Start.AlreadySatisfied,review.start(friday)); assertEquals(Start.AlreadySatisfied,review.start(friday.plusDays(1)))
    }

    @Test fun deferredBedtimeIsNeverTreatedAsSleep() {
        morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0)); morning.remindAt(night,night.plusSeconds(600)); restart()
        assertEquals(night.plusSeconds(600),morning.nextBedtimeReminder()); morning.lockedAfterBedtime()
        assertEquals(Entry.PhoneAvailable,morning.route(Interaction.DeviceUnlocked,due,WakeRule.FirstUnlock))
        assertThrows(IllegalArgumentException::class.java) { morning.remindAt(night,night) }
    }

    @Test fun aBedtimeAnswerIsNotAWakeAndAScheduledUnlockOnlyStartsOnce() {
        load((1..50).map(::fixture)); morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0)); morning.confirmSleep(night)
        assertEquals(Entry.PhoneAvailable,morning.route(Interaction.OpenReview,due,WakeRule.FirstUnlock)); morning.lockedAfterBedtime(); restart()
        assertEquals(due,morning.nextReview(early)?.toInstant()); assertEquals(Entry.PhoneAvailable,morning.route(Interaction.DeviceUnlocked,early,WakeRule.AtOrAfterScheduledTime))
        assertEquals(Entry.SystemFirst,morning.route(Interaction.CallOrEmergency,due,WakeRule.AtOrAfterScheduledTime)); assertNull(review.active())
        val result = morning.route(Interaction.DeviceUnlocked,due,WakeRule.AtOrAfterScheduledTime)
        assertTrue(result is Entry.Session); assertEquals(result,morning.route(Interaction.OpenReview,due,WakeRule.AtOrAfterScheduledTime)); assertEquals(50,review.active()!!.assigned)
    }

    @Test fun earlierUnlockIsAvailableAsExplicitPolicy() {
        load((1..50).map(::fixture)); morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0)); morning.confirmSleep(night); morning.lockedAfterBedtime()
        assertTrue(morning.route(Interaction.DeviceUnlocked,early,WakeRule.FirstUnlock) is Entry.Session)
    }

    @Test fun practiceReopenAfterProcessDeathNeedsNoUnlockWatcher() {
        load((1..50).map(::fixture)); morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0)); morning.confirmSleep(night); restart()
        assertEquals(Entry.PhoneAvailable,morning.route(Interaction.OpenReview,early,WakeRule.AtOrAfterScheduledTime))
        val first=morning.route(Interaction.OpenReview,due,WakeRule.AtOrAfterScheduledTime); assertTrue(first is Entry.Session); restart()
        assertEquals(first,morning.route(Interaction.OpenReview,due.plusSeconds(60),WakeRule.AtOrAfterScheduledTime))
    }

    @Test fun tonightConfirmationAfterTodaysReviewTimeDoesNotImmediatelyStart() {
        load((1..50).map(::fixture)); morning.setDay(DayOfWeek.FRIDAY,LocalTime.of(7,0)); morning.setDay(DayOfWeek.SATURDAY,LocalTime.of(7,0)); morning.confirmSleep(due.plusSeconds(3600)); morning.lockedAfterBedtime()
        assertEquals(Entry.PhoneAvailable,morning.route(Interaction.OpenReview,due.plusSeconds(3601),WakeRule.AtOrAfterScheduledTime))
        assertTrue(morning.route(Interaction.OpenReview,due.plusSeconds(86400),WakeRule.AtOrAfterScheduledTime) is Entry.Session)
    }

    @Test fun draftDuplicatesAndOversizedSharedSituationNeverLock() {
        val items = (1..51).map { index -> if (index<50) fixture(index) else fixture(index).copy(groupId="pair",scenario="Test context",groupOrder=52-index) }
        review.bank.stage(items); review.bank.stage(items); assertEquals(Start.Shortage(0),review.start(friday))
        items.take(49).forEach { review.bank.approve(it.id,1) }; assertEquals(Start.Shortage(49),review.start(friday)); assertNull(review.active())
        items.drop(49).forEach { review.bank.approve(it.id,1) }; val progress=(review.start(friday) as Start.Ready).progress
        val order=db.rows("SELECT id FROM assignment WHERE sessionId=? ORDER BY position",progress.sessionId).flatten()
        assertEquals(50,order.distinct().size); assertEquals(order.indexOf("fixture-051")+1,order.indexOf("fixture-050"))
    }

    @Test fun impossibleGroupCombinationOffersShortVoluntaryPracticeOnly() {
        load((1..51).map { index -> fixture(index).copy(groupId="group${(index-1)/3}",scenario="Fixture scenario",groupOrder=(index-1)%3+1) })
        assertEquals(Start.Shortage(48),review.start(friday)); assertNull(review.active())
        assertEquals(48,(review.start(friday,true) as Start.Ready).progress.assigned)
    }

    @Test fun revisionCannotChangeAssignedRationaleOrFirstScore() {
        val original=fixture(1); val session=start(1).sessionId
        val revised=original.copy(version=2,answer=1,rationale="Revised fixture")
        load(listOf(revised)); assertEquals(original,review.current(review.active()!!))
        assertThrows(IllegalArgumentException::class.java) { review.bank.stage(listOf(original.copy(rationale="Conflict"))) }
        assertThrows(IllegalArgumentException::class.java) { review.bank.stage(listOf(original.copy(version=3,rationale=""))) }
        assertTrue(review.submit(session,0,0,1)); assertEquals(1,review.active()!!.correct)
    }

    @Test fun lateOrWrongPinCannotPauseAndEmergencyNeedsNoChallenge() {
        val session=start().sessionId; review.submit(session,0,1,20); var elapsed=100L
        val pause=PauseForToday(review,{ elapsed },{ String(it)=="2468" }); pause.request(session,"Family")
        assertFalse(pause.confirm("2468".toCharArray(),friday)); assertEquals(Entry.SystemFirst,morning.route(Interaction.CallOrEmergency,due,WakeRule.FirstUnlock))
        elapsed+=60_000; assertFalse(pause.confirm("9999".toCharArray(),friday)); assertTrue(pause.confirm("2468".toCharArray(),friday))
        restart(); assertEquals("paused",review.progress(session)!!.status); assertEquals(1,review.progress(session)!!.answered); assertEquals(Start.AlreadySatisfied,review.start(friday))
    }

    @Test fun clinicalExampleRunsAgainstRealSqlAndRetriesAreSeparate() {
        val session=start(40).sessionId
        repeat(20) { index -> review.submit(session,index,if (index<12) 0 else 1,100); review.next(session,index) }
        (13..17).forEach { index -> review.retry(fixture(index).id,1,0,110) }; val evidence=Evidence(db).topic("Cardiovascular")
        assertEquals(Counts(12,20),evidence.first); assertEquals(60.0,evidence.first.percent!!,0.001); assertEquals(20,evidence.attemptedInBank); assertEquals(40,evidence.bankSize); assertEquals(20,evidence.unseen); assertEquals(Counts(5,5),evidence.retries)
        assertNull(Evidence(db).topic("Unknown").first.percent); assertEquals(0,Evidence(db).topic("Cardiovascular",101,120).first.total)
        review.bank.retire(fixture(1).id); assertEquals(39,Evidence(db).topic("Cardiovascular").bankSize); assertEquals(Counts(12,20),Evidence(db).topic("Cardiovascular").first)
    }

    @Test fun importedFilesAreDraftsAndConflictsRollbackTheWholeBatch() {
        val importer=ReviewImport(review.bank)
        val json="""{"id":"import-1","version":1,"source":"NONCLINICAL FIXTURE","location":"1","category":"Nonclinical test fixture","stem":"A, B?","choices":["A","B"],"answer":2,"rationale":"Test only","rationaleSource":"Manifest","topic":"Fixtures","bloom":"Remember"}"""
        val header="id,version,source,location,category,originEvidence,scenario,groupId,groupOrder,stem,choices,answer,rationale,rationaleSource,topic,subtopic,bloom,examArea,tags"
        val row="""import-1,1,NONCLINICAL FIXTURE,1,Nonclinical test fixture,,,,0,"A, B?","[""A"",""B""]",2,Test only,Manifest,Fixtures,,Remember,,"""
        assertEquals(1,importer.stageJson("[$json]")); assertEquals(1,importer.stageCsv("\uFEFF$header\r\n$row\r\n")); assertEquals(Start.Shortage(0),review.start(friday)); assertEquals(1,db.rows("SELECT id FROM item").size)
        val new=json.replace("import-1","import-2"); val conflict=json.replace("Test only","Different")
        assertThrows(IllegalArgumentException::class.java) { importer.stageJson("[$new,$conflict]") }; assertNull(review.bank.question("import-2",1))
        assertThrows(IllegalArgumentException::class.java) { importer.stageJson("[${new.replace("Test only","")}]") }
        review.bank.approve("import-1",1); assertEquals(1,(review.start(friday,true) as Start.Ready).progress.assigned)
    }

    @Test fun smallSamplesAndTrueZeroAreNotNoData() {
        load(listOf(fixture(1),fixture(2)).map { it.copy(topic="Fluid and electrolytes") }); val session=(review.start(friday,true) as Start.Ready).progress.sessionId
        review.submit(session,0,1,1); val zero=Evidence(db).topic("Fluid and electrolytes"); assertEquals(0.0,zero.first.percent!!,0.0); assertTrue(zero.limited())
        review.next(session,0); review.submit(session,1,0,2); val small=Evidence(db).topic("Fluid and electrolytes"); assertEquals(Counts(1,2),small.first); assertTrue(small.limited())
        assertNull(Evidence(db).topic("Other").first.percent)
    }
}
