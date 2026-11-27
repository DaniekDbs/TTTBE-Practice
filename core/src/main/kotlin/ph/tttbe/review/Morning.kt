package ph.tttbe.review

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class WakeRule { FirstUnlock, AtOrAfterScheduledTime }
enum class Interaction { CallOrEmergency, Alarm, DeviceUnlocked, OpenReview }
sealed interface Entry {
    data object SystemFirst : Entry
    data object PhoneAvailable : Entry
    data class Session(val result: Start) : Entry
}

class Morning(private val db: Store, private val zone: ZoneId = ZoneId.of("Asia/Manila")) {
    fun setDay(day: DayOfWeek, start: LocalTime?) {
        if (start == null) db.exec("DELETE FROM weekday WHERE day=?",day.value.toString())
        else db.exec("INSERT OR REPLACE INTO weekday VALUES(?,?)",day.value.toString(),(start.hour*60+start.minute).toString())
    }

    fun nextReview(now: Instant): ZonedDateTime? {
        val local = now.atZone(zone)
        for (offset in 0L..7L) {
            val date = local.toLocalDate().plusDays(offset)
            val minute = minute(date.dayOfWeek) ?: continue
            val candidate = date.atTime(LocalTime.ofSecondOfDay(minute*60L)).atZone(zone)
            if (!candidate.toInstant().isBefore(now)) return candidate
        }
        return null
    }

    private fun minute(day: DayOfWeek) = db.rows("SELECT minute FROM weekday WHERE day=?",day.value.toString()).singleOrNull()?.single()?.toInt()

    fun confirmSleep(now: Instant) = db.exec("UPDATE bedtime SET kind='confirmed',at=?,sawLock=0 WHERE singleton=1",now.toEpochMilli().toString())

    fun remindAt(now: Instant, chosen: Instant) {
        require(chosen.isAfter(now)) { "Choose a future time" }
        db.exec("UPDATE bedtime SET kind='remind',at=?,sawLock=0 WHERE singleton=1",chosen.toEpochMilli().toString())
    }

    fun nextBedtimeReminder(): Instant? = db.rows("SELECT at FROM bedtime WHERE kind='remind'").singleOrNull()?.single()?.toLong()?.let(Instant::ofEpochMilli)
    fun lockedAfterBedtime() = db.exec("UPDATE bedtime SET sawLock=1 WHERE kind='confirmed'")

    fun route(event: Interaction, now: Instant, rule: WakeRule): Entry {
        if (event==Interaction.CallOrEmergency || event==Interaction.Alarm) return Entry.SystemFirst
        val review = Review(db)
        return db.transaction {
            review.active()?.let { return@transaction Entry.Session(Start.Ready(it)) }
            val local = now.atZone(zone)
            val earliest = minute(local.dayOfWeek) ?: return@transaction Entry.PhoneAvailable
            val stamp = db.rows("SELECT at,sawLock FROM bedtime WHERE kind='confirmed' AND at<?",now.toEpochMilli().toString()).singleOrNull() ?: return@transaction Entry.PhoneAvailable
            val scheduled = local.toLocalDate().atTime(LocalTime.ofSecondOfDay(earliest*60L)).atZone(zone).toInstant()
            val afterBedtime = Instant.ofEpochMilli(stamp[0].toLong()).isBefore(scheduled)
            val confirmed = if (rule==WakeRule.AtOrAfterScheduledTime) afterBedtime && (event==Interaction.OpenReview || stamp[1]=="1") else stamp[1]=="1"
            if (!confirmed || (rule==WakeRule.AtOrAfterScheduledTime && local.hour*60+local.minute<earliest)) return@transaction Entry.PhoneAvailable
            val result = review.start(local.toLocalDate())
            if (result !is Start.Shortage) db.exec("UPDATE bedtime SET kind='unset',at=0,sawLock=0")
            if (result==Start.AlreadySatisfied) Entry.PhoneAvailable else Entry.Session(result)
        }
    }
}

class PauseForToday(private val review: Review, private val elapsedMillis: () -> Long, private val verifyPin: (CharArray) -> Boolean) {
    private data class Challenge(val session: String, val reason: String, val started: Long)
    private var challenge: Challenge? = null

    fun request(session: String, reason: String) {
        require(reason.isNotBlank() && review.active()?.sessionId==session)
        challenge = Challenge(session,reason,elapsedMillis())
    }

    fun confirm(pin: CharArray, day: java.time.LocalDate): Boolean {
        try {
            val current = challenge ?: return false
            if (elapsedMillis()-current.started<60_000 || !verifyPin(pin)) return false
            challenge = null
            return review.pauseAuthorized(current.session,day,current.reason)
        } finally { pin.fill('\u0000') }
    }
}
