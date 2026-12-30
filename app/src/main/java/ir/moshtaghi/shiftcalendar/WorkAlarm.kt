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
    const val ACTION_RESUME = "ir.moshtaghi.shiftcalendar.RESUME_ALARM"
    private const val REQUEST_RESUME = 704
    private const val REQUEST_ALARM = 701
    private const val REQUEST_STOP = 702

    private data class StageAlarm(val name:String,val days:Int,val enabled:Boolean,val time:String)

    private fun enDigits(value:String)=value.map{if(it in '۰'..'۹') ('0'.code+(it.code-'۰'.code)).toChar() else it}.joinToString("")

    private fun validTime(time:String):Boolean {
        val p=enDigits(time).split(":")
        val h=p.getOrNull(0)?.toIntOrNull() ?: return false
        val m=p.getOrNull(1)?.toIntOrNull() ?: return false
        return p.size==2 && h in 0..23 && m in 0..59
    }

    fun isEnabled(context:Context):Boolean {
        val prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val adminAlarm=(prefs.getBoolean("alarm_enabled",false) && validTime(prefs.getString("alarm_time","") ?: "")) ||
            prefs.all.any{(key,value)->key.startsWith("admin_config_") && (value as? String)?.split("~")?.let{it.getOrNull(3)=="1" && validTime(it.getOrNull(4).orEmpty())}==true}
        val current=(prefs.getString("stages","") ?: "")
        val histories=prefs.all.filterKeys{it.startsWith("cycle_")}.values.mapNotNull{it as? String}
        val shiftAlarm=(listOf(current)+histories.mapNotNull{it.substringAfter("|",missingDelimiterValue="").takeIf{v->v.isNotBlank()}}).any{raw->
            raw.split(";").any { row ->
                val p=row.split(",")
                p.size>=6 && p[4]=="1" && validTime(p[5]) && p[0]!="استراحت"
            }
        }
        val exceptionAlarm=prefs.all.any{(key,value)->key.startsWith("day_") && (value as? String)?.split("|")?.let{it.getOrNull(4)=="روشن" && validTime(it.getOrNull(5).orEmpty())}==true}
        return adminAlarm || shiftAlarm || exceptionAlarm
    }

    private fun modeForDate(prefs:android.content.SharedPreferences,y:Int,m:Int,d:Int):String {
        val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
        val entries=prefs.all.filterKeys{it.startsWith("mode_date_")}.mapNotNull{(key,value)->
            val date=key.removePrefix("mode_date_")
            val mode=value as? String ?: return@mapNotNull null
            if(date<=target) date to mode else null
        }
        return entries.maxByOrNull{it.first}?.second ?: prefs.getString("mode_initial",prefs.getString("mode","") ?: "") ?: ""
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
        cancelResume(context)
        val now=System.currentTimeMillis()
        val pauseUntil=prefs.getLong("alarm_pause_until",0L)
        if(pauseUntil>now){scheduleResume(context,pauseUntil);return}
        if(pauseUntil>0L)prefs.edit().putLong("alarm_pause_until",0L).apply()
        if(!isEnabled(context)) return
        val adminNext=nextAdmin(prefs,now)
        val shiftNext=nextShift(prefs,now)
        val next=listOfNotNull(adminNext,shiftNext).minOrNull()
        if(next!=null) scheduleAt(context,next)
    }

    private fun dayAlarmOverride(prefs:android.content.SharedPreferences,y:Int,m:Int,d:Int):Pair<String,String> {
        val raw=prefs.getString("day_${y}_${m+1}_${d}","") ?: ""
        val parts=raw.split("|")
        return (parts.getOrNull(4) ?: "پیش‌فرض") to parts.getOrNull(5).orEmpty()
    }

    private fun adminConfigForDate(prefs:android.content.SharedPreferences,y:Int,m:Int,d:Int):List<String> {
        val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
        val all=prefs.all.filterKeys{it.startsWith("admin_config_")}.mapNotNull{(key,value)->
            val date=key.removePrefix("admin_config_")
            val raw=value as? String ?: return@mapNotNull null
            date to raw
        }
        val raw=all.filter{it.first<=target}.maxByOrNull{it.first}?.second
            ?: if(all.isEmpty()) listOf(prefs.getString("admin_days","") ?: "",prefs.getString("work_start","") ?: "",prefs.getString("work_end","") ?: "",if(prefs.getBoolean("alarm_enabled",false))"1" else "0",prefs.getString("alarm_time","") ?: "").joinToString("~") else ""
        return raw.split("~")
    }

    private fun nextAdmin(prefs:android.content.SharedPreferences,now:Long):Long? {
        val exceptionNext=nextExceptionAlarm(prefs,now)
        var normalNext:Long?=null
        for(offset in 0..740) {
            val cal=PersianCalendar(Locale("fa","IR")).apply {
                timeInMillis=now
                add(Calendar.DAY_OF_MONTH,offset)
                set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
            }
            val y=cal.get(Calendar.YEAR);val m=cal.get(Calendar.MONTH);val d=cal.get(Calendar.DAY_OF_MONTH)
            if(modeForDate(prefs,y,m,d)!="اداری") continue
            val config=adminConfigForDate(prefs,y,m,d)
            val days=config.getOrNull(0).orEmpty().split(",").map{it.trim()}.filter{it.isNotBlank()}.toSet()
            val enabled=config.getOrNull(3)=="1"
            val time=config.getOrNull(4).orEmpty()
            val name=when(cal.get(Calendar.DAY_OF_WEEK)) {
                Calendar.SATURDAY -> "شنبه"; Calendar.SUNDAY -> "یکشنبه"; Calendar.MONDAY -> "دوشنبه"
                Calendar.TUESDAY -> "سه‌شنبه"; Calendar.WEDNESDAY -> "چهارشنبه"; Calendar.THURSDAY -> "پنجشنبه"
                else -> "جمعه"
            }
            val dateKey=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
            val officialHoliday=isIranOfficialHoliday(y,m,d)
            val dayData=prefs.getString("day_${y}_${m+1}_${d}","") ?: ""
            val organizationHoliday=dayData.substringBefore("|")=="تعطیلی سازمانی"
            val dateKey=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
            val registeredHoliday=(prefs.getString("admin_holidays","") ?: "").split(",").map{enDigits(it.trim())}.contains(dateKey)
            val weeklyOff=(prefs.getString("weekly_off_days","") ?: "").split(",").contains(name)
            // No default alarm on any administrative holiday or non-working day.
            if(name !in days || officialHoliday || organizationHoliday || registeredHoliday || weeklyOff) continue
            val override=dayAlarmOverride(prefs,y,m,d)
            if(override.first=="خاموش") continue
            if(override.first=="روشن" && validTime(override.second)) {
                val custom=enDigits(override.second).split(":").map{it.toInt()}
                cal.set(Calendar.HOUR_OF_DAY,custom[0]);cal.set(Calendar.MINUTE,custom[1])
                if(cal.timeInMillis>now){normalNext=cal.timeInMillis;break}
                continue
            }
            if(enabled && validTime(time)) {
                val hm=enDigits(time).split(":").map{it.toInt()}
                cal.set(Calendar.HOUR_OF_DAY,hm[0]);cal.set(Calendar.MINUTE,hm[1])
                if(cal.timeInMillis>now){normalNext=cal.timeInMillis;break}
            }
        }
        return listOfNotNull(normalNext,exceptionNext).minOrNull()
    }

    private fun nextExceptionAlarm(prefs:android.content.SharedPreferences,now:Long):Long? {
        return prefs.all.mapNotNull{(key,value)->
            if(!key.startsWith("day_")) return@mapNotNull null
            val date=key.removePrefix("day_").split("_").mapNotNull{it.toIntOrNull()}
            val parts=(value as? String)?.split("|") ?: return@mapNotNull null
            if(date.size!=3 || parts.getOrNull(4)!="روشن") return@mapNotNull null
            val dayMode=modeForDate(prefs,date[0],date[1]-1,date[2])
            if(dayMode.isBlank()) return@mapNotNull null
            if(dayMode=="اداری") {
                val config=adminConfigForDate(prefs,date[0],date[1]-1,date[2])
                val selectedDays=config.getOrNull(0).orEmpty().split(",").map{it.trim()}.filter{it.isNotBlank()}.toSet()
                val calDay=PersianCalendar(Locale("fa","IR")).apply { clear();set(Calendar.YEAR,date[0]);set(Calendar.MONTH,date[1]-1);set(Calendar.DAY_OF_MONTH,date[2]) }
                val weekday=when(calDay.get(Calendar.DAY_OF_WEEK)) {
                    Calendar.SATURDAY -> "شنبه"; Calendar.SUNDAY -> "یکشنبه"; Calendar.MONDAY -> "دوشنبه"
                    Calendar.TUESDAY -> "سه‌شنبه"; Calendar.WEDNESDAY -> "چهارشنبه"; Calendar.THURSDAY -> "پنجشنبه"
                    else -> "جمعه"
                }
                val key=String.format(Locale.US,"%04d-%02d-%02d",date[0],date[1],date[2])
                val official=isIranOfficialHoliday(date[0],date[1]-1,date[2])
                if(weekday !in selectedDays || official || parts.firstOrNull()=="تعطیلی سازمانی") return@mapNotNull null
            }
            val time=parts.getOrNull(5).orEmpty()
            if(!validTime(time)) return@mapNotNull null
            val hm=enDigits(time).split(":").map{it.toInt()}
            val cal=PersianCalendar(Locale("fa","IR")).apply {
                clear();set(Calendar.YEAR,date[0]);set(Calendar.MONTH,date[1]-1);set(Calendar.DAY_OF_MONTH,date[2])
                set(Calendar.HOUR_OF_DAY,hm[0]);set(Calendar.MINUTE,hm[1]);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0)
            }
            cal.timeInMillis.takeIf{it>now}
        }.minOrNull()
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
        val exceptionNext=nextExceptionAlarm(prefs,now)
        var normalNext:Long?=null
        for(offset in 0..740) {
            val date=PersianCalendar(Locale("fa","IR")).apply { timeInMillis=now; add(Calendar.DAY_OF_MONTH,offset) }
            if(modeForDate(prefs,date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))!="شیفتی") continue
            val override=dayAlarmOverride(prefs,date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
            if(override.first=="خاموش") continue
            val stage=stageForDate(prefs,date.get(Calendar.YEAR),date.get(Calendar.MONTH),date.get(Calendar.DAY_OF_MONTH))
            val time=when {
                override.first=="روشن" -> override.second.takeIf{validTime(it)} ?: continue
                stage==null || stage.name=="استراحت" || !stage.enabled || !validTime(stage.time) -> continue
                else -> stage.time
            }
            val p=enDigits(time).split(":").map{it.toInt()}
            date.set(Calendar.HOUR_OF_DAY,p[0]);date.set(Calendar.MINUTE,p[1]);date.set(Calendar.SECOND,0);date.set(Calendar.MILLISECOND,0)
            if(date.timeInMillis>now){normalNext=date.timeInMillis;break}
        }
        return listOfNotNull(normalNext,exceptionNext).minOrNull()
    }

    private fun scheduleResume(context:Context,at:Long) {
        val intent=Intent(context,WorkAlarmReceiver::class.java).setAction(ACTION_RESUME)
        val pi=PendingIntent.getBroadcast(context,REQUEST_RESUME,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager=context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP,at,pi)
        } catch (_:SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi)
        }
    }

    private fun cancelResume(context:Context) {
        val pi=PendingIntent.getBroadcast(context,REQUEST_RESUME,Intent(context,WorkAlarmReceiver::class.java).setAction(ACTION_RESUME),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if(pi!=null)(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    }

    private fun cancelPending(context:Context) {
        val pi=PendingIntent.getBroadcast(context,REQUEST_ALARM,Intent(context,WorkAlarmReceiver::class.java),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
        if(pi!=null) (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
    }

    fun cancel(context:Context) {
        cancelPending(context)
        cancelResume(context)
        context.stopService(Intent(context,AlarmToneService::class.java))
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
        if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) {
            val channel=NotificationChannel(CHANNEL,"یادآور کاری",NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(null,null)
            nm.createNotificationChannel(channel)
        }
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
        if(intent?.action==WorkAlarm.ACTION_RESUME) {
            context.getSharedPreferences(WorkAlarm.PREFS,Context.MODE_PRIVATE).edit().putLong("alarm_pause_until",0L).apply()
            WorkAlarm.scheduleNext(context)
            return
        }
        if(!WorkAlarm.isEnabled(context)) return
        WorkAlarm.show(context)
        try {
            val tone=Intent(context,AlarmToneService::class.java)
            if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.O) context.startForegroundService(tone) else context.startService(tone)
        } catch (_:Exception) {}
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
