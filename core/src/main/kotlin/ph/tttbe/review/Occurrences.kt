package ph.tttbe.review

import java.time.Instant
import java.time.ZoneId

data class Occurrence(val day:String,val due:Long,val phase:String,val reason:String,val session:String)

class Occurrences(private val db:Store) {
    private val zone=ZoneId.of("Asia/Manila")
    private fun read(where:String,vararg args:String)=db.rows("SELECT day,due,phase,reason,sessionId FROM alarmOccurrence WHERE $where ORDER BY due LIMIT 1",*args).singleOrNull()?.let { Occurrence(it[0],it[1].toLong(),it[2],it[3],it[4]) }
    fun pending()=read("phase IN ('ringing','interrupted')")
    fun armed()=read("phase='armed'")
    fun plan(due:Instant) { val day=due.atZone(zone).toLocalDate().toString(); db.transaction { cancelFuture(); db.exec("DELETE FROM alarmOccurrence WHERE day=? AND phase='cancelled'",day); db.exec("INSERT OR IGNORE INTO alarmOccurrence(day,due,phase) VALUES(?,?,'armed')",day,due.toEpochMilli().toString()) } }
    fun cancelFuture()=db.exec("UPDATE alarmOccurrence SET phase='cancelled' WHERE phase='armed'")
    fun tick(now:Instant):Occurrence?=db.transaction {
        val day=now.atZone(zone).toLocalDate(); db.exec("UPDATE alarmOccurrence SET phase='expired' WHERE phase='armed' AND day<?",day.toString()); pending()?.let {return@transaction it}
        val target=armed() ?: return@transaction null; if(target.day!=day.toString() || target.due>now.toEpochMilli()) return@transaction null
        if(db.rows("SELECT 1 FROM bedtime WHERE kind='confirmed'").isEmpty()) {cancelFuture();return@transaction null}
        val review=Review(db); val active=review.active(); val ready=active ?: (review.start(day) as? Start.Ready)?.progress
        if(ready==null || ready.assigned!=50) return@transaction null
        db.exec("UPDATE alarmOccurrence SET phase='ringing',sessionId=? WHERE day=? AND phase='armed'",ready.sessionId,target.day); db.exec("UPDATE bedtime SET kind='unset',at=0,sawLock=0");pending()
    }
    fun interrupt(day:String,reason:String) { require(reason in setOf("emergency","call"));db.exec("UPDATE alarmOccurrence SET phase='interrupted',reason=? WHERE day=? AND (phase='ringing' OR (phase='interrupted' AND reason='call'))",reason,day) }
    fun resume(day:String,reason:String)=db.exec("UPDATE alarmOccurrence SET phase='ringing',reason='' WHERE day=? AND phase='interrupted' AND reason=?",day,reason)
    fun dismiss(day:String)=db.exec("UPDATE alarmOccurrence SET phase='dismissed',reason='' WHERE day=? AND phase IN ('ringing','interrupted')",day)
}
