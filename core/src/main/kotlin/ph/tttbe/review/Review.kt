package ph.tttbe.review

import java.time.LocalDate
import java.util.UUID

data class Progress(val sessionId: String, val day: LocalDate, val status: String, val position: Int, val feedback: Boolean, val answered: Int, val assigned: Int, val correct: Int)
sealed interface Start {
    data class Ready(val progress: Progress) : Start
    data class Shortage(val fitting: Int) : Start
    data object AlreadySatisfied : Start
}

class Review(private val db: Store) {
    val bank = Bank(db)

    fun progress(sessionId: String): Progress? = db.rows("""
        SELECT s.id,s.day,s.status,s.position,s.feedback,COUNT(t.picked),COUNT(a.id),COALESCE(SUM(t.correct),0)
        FROM session s JOIN assignment a ON a.sessionId=s.id
        LEFT JOIN attempt t ON a.sessionId=t.sessionId AND a.position=t.position
        WHERE s.id=? GROUP BY s.id
    """.trimIndent(), sessionId).singleOrNull()?.let {
        Progress(it[0], LocalDate.parse(it[1]), it[2], it[3].toInt(), it[4]=="1", it[5].toInt(), it[6].toInt(), it[7].toInt())
    }

    fun active(): Progress? = db.rows("SELECT id FROM session WHERE status='active'").singleOrNull()?.let { progress(it.single()) }

    fun start(day: LocalDate, allowShortPractice: Boolean = false): Start = db.transaction {
        active()?.let { return@transaction Start.Ready(it) }
        if (db.rows("SELECT 1 FROM credited WHERE day=?",day.toString()).isNotEmpty()) return@transaction Start.AlreadySatisfied
        val picked = bank.select(50)
        if (picked.isEmpty() || (!allowShortPractice && picked.size != 50)) return@transaction Start.Shortage(picked.size)
        val session = UUID.randomUUID().toString()
        db.exec("INSERT INTO session(id,day,status) VALUES(?,?,'active')",session,day.toString())
        picked.forEachIndexed { index, item -> db.exec("INSERT INTO assignment VALUES(?,?,?,?)",session,index.toString(),item[0],item[1]) }
        db.exec("INSERT INTO credited VALUES(?,?)",day.toString(),session)
        Start.Ready(requireNotNull(progress(session)))
    }

    fun current(progress: Progress): Question {
        val key = db.rows("SELECT id,version FROM assignment WHERE sessionId=? AND position=?",progress.sessionId,progress.position.toString()).single()
        return requireNotNull(bank.question(key[0],key[1].toInt()))
    }

    fun chosen(progress: Progress): Int? = db.rows("SELECT picked FROM attempt WHERE sessionId=? AND position=?",progress.sessionId,progress.position.toString()).singleOrNull()?.single()?.toInt()

    fun submit(session: String, position: Int, picked: Int, at: Long): Boolean = db.transaction {
        val state = progress(session) ?: return@transaction false
        if (state.status!="active" || state.feedback || state.position!=position) return@transaction false
        val item = current(state)
        require(picked in item.choices.indices)
        db.exec("INSERT INTO attempt VALUES(?,?,?,?,?)",session,position.toString(),picked.toString(),if (picked==item.answer) "1" else "0",at.toString())
        db.exec("INSERT OR IGNORE INTO firstExposure VALUES(?,?,?)",item.id,session,position.toString())
        db.exec("UPDATE session SET feedback=1 WHERE id=?",session)
        true
    }

    fun next(session: String, position: Int): Boolean = db.transaction {
        val state = progress(session) ?: return@transaction false
        if (state.status!="active" || !state.feedback || state.position!=position || state.answered==state.assigned) return@transaction false
        db.exec("UPDATE session SET position=position+1,feedback=0 WHERE id=?",session)
        true
    }

    fun finish(session: String, today: LocalDate): Boolean = db.transaction {
        val state = progress(session) ?: return@transaction false
        if (state.status!="active" || !state.feedback || state.answered!=state.assigned) return@transaction false
        close(session,today,"completed","")
        true
    }

    internal fun pauseAuthorized(session: String, today: LocalDate, reason: String): Boolean = db.transaction {
        if (active()?.sessionId!=session || reason.isBlank()) return@transaction false
        close(session,today,"paused",reason)
        true
    }

    private fun close(session: String, today: LocalDate, status: String, reason: String) {
        db.exec("UPDATE session SET status=?,reason=? WHERE id=?",status,reason,session)
        db.exec("INSERT OR IGNORE INTO credited VALUES(?,?)",today.toString(),session)
    }

    fun retry(id: String, version: Int, picked: Int, at: Long) = db.transaction {
        require(db.rows("SELECT 1 FROM firstExposure WHERE id=?",id).isNotEmpty())
        val item = requireNotNull(bank.question(id,version))
        require(picked in item.choices.indices)
        db.exec("INSERT INTO retry VALUES(?,?,?,?,?)",id,version.toString(),picked.toString(),if (picked==item.answer) "1" else "0",at.toString())
    }
}
