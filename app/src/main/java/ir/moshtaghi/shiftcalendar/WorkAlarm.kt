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
import java.util.concurrent.TimeUnit

object WorkAlarm {
    const val PREFS = "shift_calendar"
    const val CHANNEL = "work_alarm"
    const val ACTION_STOP = "ir.moshtaghi.shiftcalendar.STOP_ALARM"
    private const val REQUEST_ALARM = 701
    private const val REQUEST_STOP = 702

    private data class StageAlarm(val name:String,val days:Int,val enabled:Boolean,val time:String)

    private fun validTime(time:String):Boolean {
        val p=time.split(":")
        val h=p.getOrNull(0)?.toIntOrNull() ?: return false
        val m=p.getOrNull(1)?.toIntOrNull() ?: return false
        return p.size==2 && h in 0..23 && m in 0..59
    }

    fun isEnabled(context:Context):Boolean {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        return when(prefs.getString("mode","")) {
            "اداری" -> prefs.getBoolean("alarm_enabled",false) && validTime(prefs.getString("alarm_time","") ?: "")
            "شیفتی" -> {
                val current=(prefs.getString("stages","") ?: "")
                val histories=prefs.all.filterKeys{it.startsWith("cycle_")}.values.mapNotNull{it as? String}
                (listOf(current)+histories.mapNotNull{it.substringAfter("|",missingDelimiterValue="").takeIf{v->v.isNotBlank()}}).any{raw->
                    raw.split(";").any { row ->
                        val p=row.split(",")
                        p.size>=6 && p[4]=="1" && validTime(p[5]) && p[0]!="استراحت"
                    }
                }
            }
            else -> false
        }
    }

    private fun scheduleAt(context:Context, at:Long) {
        val intent=Intent(context,WorkAlarmReceiver::class.java)
        val pi=PendingIntent.getBroadcast(context,REQUEST_ALARM,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager=context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP,at,pi)
        } catch (_:SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
        }
    }

    fun scheduleNext(context:Context) {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        cancelPending(context)
        if(!isEnabled(context)) return
        val now=System.currentTimeMillis()
        val mode=prefs.getString("mode","") ?: ""
        val next=if(mode=="اداری") nextAdmin(prefs,now) else nextShift(prefs,now)
        if(next!=null) scheduleAt(context,next)
    }

    private fun dayAlarmOverride(prefs:android.content.SharedPreferences,y:Int,m:Int,d:Int):Pair<String,String> {
        val raw=prefs.getString("day_${y}_${m+1}_${d}","") ?: ""
        val parts=raw.split("|")
        return (parts.getOrNull(4) ?: "پیش‌فرض") to parts.getOrNull(5).orEmpty()
    }

    private fun nextAdmin(prefs:android.content.SharedPreferences,now:Long):Long? {
        val days=(prefs.getString("admin_days","") ?: "").split(",").map{it.trim()}.filter{it.isNotBlank()}.toSet()
        val time=prefs.getString("alarm_time","") ?: return null
        if(days.isEmpty() || !validTime(time)) return null
        val parts=time.split(":").map{it.toInt()}
        for(offset in 0..370) {
            val cal=PersianCalendar(Locale("fa","IR")).apply {
                timeInMillis=now
                add(Calendar.DAY_OF_MONTH,offset)
                set(Calendar.HOUR_OF_DAY,parts[0]);set(Calendar.MINUTE,parts[1]);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
            }
            val name=when(cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SATURDAY -> "شنبه"; Calendar.SUNDAY -> "یکشنبه"; Calendar.MONDAY -> "دوشنبه"
                Calendar.TUESDAY -> "سه‌شنبه"; Calendar.WEDNESDAY -> "چهارشنبه"; Calendar.THURSDAY -> "پنجشنبه"
                else -> "جمعه"
            }
            val override=dayAlarmOverride(prefs,cal.get(Calendar.YEAR),cal.get(Calendar.MONTH),cal.get(Calendar.DAY_OF_MONTH))
            if(override.first=="خاموش") continue
            if(override.first=="روشن" && validTime(override.second)) {
                val custom=override.second.split(":").map{it.toInt()}
                cal.set(Calendar.HOUR_OF_DAY,custom[0]);cal.set(Calendar.MINUTE,custom[1]);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0)
                if(cal.timeInMillis>now) return cal.timeInMillis
                continue
            }
            if(name in days && cal.timeInMillis>now) return cal.timeInMillis
        }
        return null
    }

    private fun parseStages(raw:String):List<StageAlarm> = raw.split(";").mapNotNull { row ->
        val p=row.split(",")
        if(p.size<2) return@mapNotNull null
        val days=p[1].toIntOrNull() ?: return@mapNotNull null
        StageAlarm(p[0],days.coerceAtLeast(1),p.getOrNull(4)=="1",p.getOrNull(5).orEmpty())
    }

    private fun stageForDate(prefs:android.content.SharedPreferences,y:Int,m:Int,d:Int):StageAlarm? {
        val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
        val allHistory=prefs.all.filterKeys{it.startsWith("cycle_")}.mapNotNull{(key,value)->
            val date=key.removePrefix("cycle_")
            val raw=value as? String ?: return@mapNotNull null
            val halves=raw.split("|",limit=2)
            if(halves.size!=2) return@mapNotNull null
            val anchor=halves[0].split(",").mapNotNull{it.toIntOrNull()}
            val stages=parseStages(halves[1])
            if(anchor.size!=3 || stages.isEmpty()) null else Triple(date,anchor,stages)
        }
        val history=allHistory.filter{it.first<=target}.maxByOrNull{it.first}
        if(history==null && allHistory.isNotEmpty()) return null
        val anchorY=history?.second?.get(0) ?: prefs.getInt("ay",0)
        val anchorM=(history?.second?.get(1) ?: (prefs.getInt("am",-1)+1))-1
        val anchorD=history?.second?.get(2) ?: prefs.getInt("ad",0)
        val stages=history?.third ?: parseStages(prefs.getString("stages","") ?: "")
        if(anchorY !in 1403..1433 || anchorM !in 0..11 || anchorD !in 1..31 || stages.isEmpty()) return null
        val anchorKey=String.format(Locale.US,"%04d-%02d-%02d",anchorY,anchorM+1,anchorD)
        if(target<anchorKey) return null
        fun millis(yy:Int,mm:Int,dd:Int)=PersianCalendar(Locale("fa","IR")).apply {
            clear();set(Calendar.YEAR,yy);set(Calendar.MONTH,mm);set(Calendar.DAY_OF_MONTH,dd);set(Calendar.HOUR_OF_DAY,12)
        }.timeInMillis
        val diff=TimeUnit.MILLISECONDS.toDays(millis(y,m,d)-millis(anchorY,anchorM,anchorD)).toInt()
        val cycle=stages.sumOf{it.days}
        if(cycle<=0) return null
        var position=((diff%cycle)+cycle)%cycle
        stages.forEach { stage ->
            if(position<stage.days) return stage
            position-=stage.days
        }
        return stages.firstOrNull()
    }

    private fun nextShift(prefs:android.content.SharedPreferences,now:Long):Long? {
        for(offset in 0..740) {
            val date=PersianCalendar(Locale("fa","IR")).apply { timeInMillis=now; add(Calendar.DAY_OF_MONTH,offset) }
            val override=dayAlarmOverride(prefs,date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
            if(override.first=="خاموش") continue
            val stage=stageForDate(prefs,date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
            val time=if(override.first=="روشن" && validTime(override.second)) override.second else {
                if(stage==null || stage.name=="استراحت" || !stage.enabled || !validTime(stage.time)) continue
                stage.time
            }
            val p=time.split(":").map{it.toInt()}
            date.set(Calendar.HOUR_OF_DAY,p[0]);date.set(Calendar.MINUTE,p[1]);date.set(Calendar.SECOND,0);date.set(Calendar.MILLISECOND,0)
            if(date.timeInMillis>now) return date.timeInMillis
        }
        return null
    }

    private fun cancelPending(context:Context) {
        val pi=PendingIntent.getBroadcast(context,REQUEST_ALARM,Intent(context,WorkAlarmReceiver::class.java),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if(pi!=null) (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    }

    fun cancel(context:Context) {
        cancelPending(context)
        context.getSystemService(NotificationManager::class.java).cancel(71)
    }

    fun repeat(context:Context) {
        val pi=PendingIntent.getBroadcast(context,REQUEST_ALARM,Intent(context,WorkAlarmReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager=context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val next=System.currentTimeMillis()+5*60*1000L
        try {
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP,next,pi)
        } catch (_:SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,pi)
        }
    }

    fun show(context:Context) {
        val nm=context.getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) nm.createNotificationChannel(NotificationChannel(CHANNEL,"یادآور کاری",NotificationManager.IMPORTANCE_HIGH))
        val stop=Intent(context,WorkAlarmReceiver::class.java).setAction(ACTION_STOP)
        val stopPi=PendingIntent.getBroadcast(context,REQUEST_STOP,stop,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open=PendingIntent.getActivity(context,703,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification=NotificationCompat.Builder(context,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("یادآور شروع کار")
            .setContentText("زمان آماده شدن برای کار است.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"خاموش کردن",stopPi)
            .build()
        nm.notify(71,notification)
    }
}

class WorkAlarmReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent?) {
        if(intent?.action==WorkAlarm.ACTION_STOP) {
            context.startActivity(Intent(context,AlarmChallengeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            return
        }
        if(!WorkAlarm.isEnabled(context)) return
        WorkAlarm.show(context)
        WorkAlarm.repeat(context)
    }
}

class AlarmBootReceiver:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent?) {
        WorkAlarm.scheduleNext(context)
        val prefs=context.getSharedPreferences(WorkAlarm.PREFS,Context.MODE_PRIVATE)
        EventNotifications.sync(context,prefs.getString("personal_events","") ?: "")
    }
}
