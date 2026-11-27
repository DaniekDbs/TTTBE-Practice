package ph.tttbe.storage

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.Instant

data class ManagementSnapshot(val deviceOwner: Boolean, val permitted: Boolean, val locked: Boolean) {
    val strictAvailable: Boolean get() = false
}

object SystemSafety {
    fun inspect(context: Context): ManagementSnapshot {
        val policy=context.getSystemService(DevicePolicyManager::class.java)
        val activity=context.getSystemService(ActivityManager::class.java)
        return ManagementSnapshot(policy.isDeviceOwnerApp(context.packageName),policy.isLockTaskPermitted(context.packageName),activity.lockTaskModeState==ActivityManager.LOCK_TASK_MODE_LOCKED)
    }

    fun openPhoneDialPad(): Intent = Intent(Intent.ACTION_DIAL)
}

class LocalReminder(private val context: Context, private val receiver: Class<out BroadcastReceiver>) {
    private val alarm = context.getSystemService(AlarmManager::class.java)
    private fun intent() = PendingIntent.getBroadcast(context,0,Intent(context,receiver).setAction("ph.tttbe.BEDTIME_CHECK_IN"),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun schedule(at: Instant) = alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at.toEpochMilli(),intent())
    fun cancel() = alarm.cancel(intent())
}
