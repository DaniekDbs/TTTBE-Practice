package ph.tttbe.review

data class Counts(val correct: Int, val total: Int) {
    val percent: Double? get() = if (total==0) null else 100.0*correct/total
}

data class TopicEvidence(val first: Counts, val attemptedInBank: Int, val bankSize: Int, val retries: Counts) {
    val unseen get() = bankSize-attemptedInBank
    fun limited(threshold: Int = 10) = first.total < threshold
}

class Evidence(private val db: Store) {
    fun breakdown(fromMillis:Long, untilMillis:Long, topic:String="", bloom:String=""): Map<String,Counts> = db.rows("""
        SELECT i.bloom,SUM(t.correct),COUNT(*) FROM firstExposure f JOIN attempt t ON t.sessionId=f.sessionId AND t.position=f.position
        JOIN assignment a ON a.sessionId=f.sessionId AND a.position=f.position JOIN item i ON i.id=a.id AND i.version=a.version
        WHERE t.at>=? AND t.at<? AND (?='' OR i.topic=?) AND (?='' OR i.bloom=?) GROUP BY i.bloom ORDER BY i.bloom
    """.trimIndent(),fromMillis.toString(),untilMillis.toString(),topic,topic,bloom,bloom).associate { it[0] to Counts(it[1].toInt(),it[2].toInt()) }

    fun topic(topic: String, fromMillis: Long = Long.MIN_VALUE, untilMillis: Long = Long.MAX_VALUE): TopicEvidence {
        require(fromMillis<untilMillis)
        val bounds = arrayOf(topic,fromMillis.toString(),untilMillis.toString())
        val first = db.rows("""
            SELECT COALESCE(SUM(t.correct),0),COUNT(*) FROM firstExposure f
            JOIN attempt t ON f.sessionId=t.sessionId AND f.position=t.position
            JOIN assignment a ON a.sessionId=f.sessionId AND a.position=f.position
            JOIN item i ON i.id=a.id AND i.version=a.version
            WHERE i.topic=? AND t.at>=? AND t.at<?
        """.trimIndent(),*bounds).single()
        val bank = db.rows("SELECT COUNT(f.id),COUNT(*) FROM approved a JOIN item i USING(id,version) LEFT JOIN firstExposure f ON f.id=a.id WHERE i.topic=?",topic).single()
        val retries = db.rows("SELECT COALESCE(SUM(r.correct),0),COUNT(*) FROM retry r JOIN item i USING(id,version) WHERE i.topic=? AND r.at>=? AND r.at<?",*bounds).single()
        return TopicEvidence(Counts(first[0].toInt(),first[1].toInt()),bank[0].toInt(),bank[1].toInt(),Counts(retries[0].toInt(),retries[1].toInt()))
    }
}
