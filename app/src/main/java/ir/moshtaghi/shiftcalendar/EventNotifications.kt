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
import com.ibm.icu.util.PersianCalendar
import java.util.Calendar
import java.util.Locale

object EventNotifications {
    private const val PREFS = "shift_calendar"
    private const val CHANNEL = "personal_events"
    private const val ACTION = "ir.moshtaghi.shiftcalendar.EVENT_REMINDER"
    private const val IDS_KEY = "event_notification_ids"

    fun sync(context: Context, raw: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldIds = prefs.getString(IDS_KEY, "").orEmpty().split(",").mapNotNull { it.toIntOrNull() }
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        oldIds.forEach { id ->
            val pi = PendingIntent.getBroadcast(context, id, Intent(context, EventReminderReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pi != null) manager.cancel(pi)
        }
        val newIds = mutableListOf<Int>()
        raw.split(";").forEachIndexed { eventIndex, line ->
            if (line.isBlank()) return@forEachIndexed
            val p = line.split("~")
            if (p.size < 5) return@forEachIndexed
            val title = p[0]
            val kind = p[1]
            val year = p[2].toIntOrNull() ?: 0
            val month = p[3].toIntOrNull() ?: return@forEachIndexed
            val day = p[4].toIntOrNull() ?: return@forEachIndexed
            val enabled = p.getOrNull(5) == "1"
            val completed = p.getOrNull(8) == "1"
            val offsets = p.getOrNull(6).orEmpty().split(",").mapNotNull { it.toIntOrNull() }.filter { it in 0..30 }.distinct()
            val time = p.getOrNull(7) ?: "09:00"
            if (!enabled || completed || offsets.isEmpty() || day !in 1..31) return@forEachIndexed
            offsets.forEach { offset ->
                val id = ((eventIndex.toString() + "|" + title + "|" + kind + "|" + year + "|" + month + "|" + day + "|" + offset).hashCode() and 0x7fffffff).coerceAtLeast(1)
                newIds.add(id)
                scheduleNext(context, id, title, kind, year, month, day, offset, time)
            }
        }
        prefs.edit().putString(IDS_KEY, newIds.distinct().joinToString(",")).apply()
    }

    private fun enDigits(value:String)=value.map{if(it in '۰'..'۹') ('0'.code+(it.code-'۰'.code)).toChar() else it}.joinToString("")

    private fun nextTime(kind: String, year: Int, month: Int, day: Int, offset: Int, time: String): Long? {
        val parts = enDigits(time).split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 9
        val minute = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
        val now = System.currentTimeMillis()
        val current = PersianCalendar(Locale("fa", "IR"))
        val startYear = current.get(Calendar.YEAR)
        val startMonth = current.get(Calendar.MONTH)
        val count = when(kind) { "ماهانه" -> 36; "یک‌بار" -> 1; else -> 4 }
        for (i in 0 until count) {
            val y: Int
            val m: Int
            if (kind == "ماهانه") {
                val total = startYear * 12 + startMonth + i
                y = total / 12
                m = total % 12
            } else if (kind == "یک‌بار") {
                y = year
                m = month - 1
            } else {
                y = startYear + i
                m = month - 1
            }
            if (m !in 0..11) continue
            val event = PersianCalendar(Locale("fa", "IR")).apply {
                clear()
                set(Calendar.YEAR, y)
                set(Calendar.MONTH, m)
                set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 12)
            }
            val actualDay = day.coerceAtMost(event.getActualMaximum(Calendar.DAY_OF_MONTH))
            event.set(Calendar.DAY_OF_MONTH, actualDay)
            event.set(Calendar.HOUR_OF_DAY, hour)
            event.set(Calendar.MINUTE, minute)
            event.set(Calendar.SECOND, 0)
            event.set(Calendar.MILLISECOND, 0)
            event.add(Calendar.DAY_OF_MONTH, -offset)
            if (event.timeInMillis > now) return event.timeInMillis
        }
        return null
    }

    fun scheduleNext(context: Context, id: Int, title: String, kind: String, year: Int, month: Int, day: Int, offset: Int, time: String) {
        val at = nextTime(kind, year, month, day, offset, time) ?: return
        val intent = Intent(context, EventReminderReceiver::class.java).setAction(ACTION)
            .putExtra("id", id).putExtra("title", title).putExtra("kind", kind)
            .putExtra("year", year).putExtra("month", month).putExtra("day", day).putExtra("offset", offset).putExtra("time", time)
        val pi = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun show(context: Context, id: Int, title: String, offset: Int) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) nm.createNotificationChannel(NotificationChannel(CHANNEL, "یادآور مناسبت‌ها", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, id + 900000, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val whenText = if (offset == 0) "امروز" else "$offset روز مانده"
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText("یادآوری مناسبت: $whenText")
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        nm.notify(id, n)
    }
}

class EventReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != "ir.moshtaghi.shiftcalendar.EVENT_REMINDER") return
        val id = intent.getIntExtra("id", 0)
        val title = intent.getStringExtra("title") ?: return
        val kind = intent.getStringExtra("kind") ?: return
        val year = intent.getIntExtra("year", 0)
        val month = intent.getIntExtra("month", 0)
        val day = intent.getIntExtra("day", 0)
        val offset = intent.getIntExtra("offset", 0)
        val time = intent.getStringExtra("time") ?: "09:00"
        EventNotifications.show(context, id, title, offset)
        EventNotifications.scheduleNext(context, id, title, kind, year, month, day, offset, time)
    }
}
