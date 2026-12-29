package ir.moshtaghi.shiftcalendar

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.Calendar

object WorkAlarm {
    const val PREFS = "shift_calendar"
    const val CHANNEL = "work_alarm"
    const val ACTION_STOP = "ir.moshtaghi.shiftcalendar.STOP_ALARM"
    private const val REQUEST_ALARM = 701
    private const val REQUEST_STOP = 702

    fun schedule(context: Context, time: String) {
        val parts = time.split(":")
        if (parts.size != 2) return
        val hour = parts[0].toIntOrNull() ?: return
        val minute = parts[1].toIntOrNull() ?: return
        if (hour !in 0..23 || minute !in 0..59) return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val intent = Intent(context, WorkAlarmReceiver::class.java)
        val pi = PendingIntent.getBroadcast(context, REQUEST_ALARM, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    fun cancel(context: Context) {
        val pi = PendingIntent.getBroadcast(context, REQUEST_ALARM, Intent(context, WorkAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
        context.getSystemService(NotificationManager::class.java).cancel(71)
    }

    fun repeat(context: Context) {
        val pi = PendingIntent.getBroadcast(context, REQUEST_ALARM, Intent(context, WorkAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val next = System.currentTimeMillis() + 5 * 60 * 1000L
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP, next, pi)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
        }
    }

    fun show(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) nm.createNotificationChannel(NotificationChannel(CHANNEL, "یادآور کاری", NotificationManager.IMPORTANCE_HIGH))
        val stop = Intent(context, WorkAlarmReceiver::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getBroadcast(context, REQUEST_STOP, stop, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(context, 703, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("یادآور شروع کار")
            .setContentText("زمان آماده شدن برای کار است.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "خاموش کردن", stopPi)
            .build()
        nm.notify(71, notification)
    }
}

class WorkAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences(WorkAlarm.PREFS, Context.MODE_PRIVATE)
        if (intent?.action == WorkAlarm.ACTION_STOP) {
            context.startActivity(
                Intent(context, AlarmChallengeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            return
        }
        if (!prefs.getBoolean("alarm_enabled", false)) return
        WorkAlarm.show(context)
        WorkAlarm.repeat(context)
    }
}

class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences(WorkAlarm.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("alarm_enabled", false)) WorkAlarm.schedule(context, prefs.getString("alarm_time", "06:00") ?: "06:00")
        EventNotifications.sync(context, prefs.getString("personal_events", "") ?: "")
    }
}
