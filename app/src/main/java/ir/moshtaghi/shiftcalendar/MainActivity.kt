package ir.moshtaghi.shiftcalendar

import com.ibm.icu.util.PersianCalendar
import android.os.Bundle
import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

private fun requestExactAlarmAccess(context:Context){
 if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.S){
  val manager=context.getSystemService(AlarmManager::class.java)
  if(!manager.canScheduleExactAlarms()){
   try{
    val intent=Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+context.packageName))
    if(context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
   }catch(_:Exception){}
  }
 }
}
private val week = listOf("ش","ی","د","س","چ","پ","ج")
private val months = listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
private fun enDigits(value:String)=value.map{if(it in '۰'..'۹') ('0'.code+(it.code-'۰'.code)).toChar() else it}.joinToString("")
private fun validClock(value:String):Boolean { val v=enDigits(value); return v.matches(Regex("\\d{2}:\\d{2}")) && (v.substringBefore(":").toIntOrNull()?.let{it in 0..23}==true) && (v.substringAfter(":").toIntOrNull()?.let{it in 0..59}==true) }
private fun fa(n:Int)=n.toString().map { "۰۱۲۳۴۵۶۷۸۹"[it-'0'] }.joinToString("")
private fun pc(y:Int,m:Int,d:Int)=PersianCalendar(Locale("fa","IR")).apply { clear(); set(Calendar.YEAR,y); set(Calendar.MONTH,m); set(Calendar.DAY_OF_MONTH,d); set(Calendar.HOUR_OF_DAY,12) }
private fun today():Triple<Int,Int,Int>{ val c=PersianCalendar(Locale("fa","IR")); return Triple(c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)) }
private data class Stage(val name:String,val days:Int,val startTime:String="",val endTime:String="",val alarmEnabled:Boolean=false,val alarmTime:String="",val colorHex:String="#F0F4F7",val subtitle:String="")
private data class PersonalEvent(val title:String,val kind:String,val year:Int,val month:Int,val day:Int,val notify:Boolean=false,val offsets:String="",val time:String="09:00")
class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{CalendarApp()}}
 override fun onResume(){
  super.onResume()
  if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.S){
   val prefs=getSharedPreferences("shift_calendar",0)
   val granted=getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
   val wasGranted=prefs.getBoolean("exact_alarm_access",false)
   if(granted != wasGranted){WorkAlarm.scheduleNext(this);EventNotifications.sync(this,prefs.getString("personal_events","")?:"")}
   prefs.edit().putBoolean("exact_alarm_access",granted).apply()
  }
 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CalendarApp(){
 val context=LocalContext.current
 val prefs=remember{context.getSharedPreferences("shift_calendar",0)}
 val t=today()
 var year by remember{mutableIntStateOf(t.first)}
 var month by remember{mutableIntStateOf(t.second)}
 var yearView by remember{mutableStateOf(false)}
 var mode by remember{mutableStateOf(prefs.getString("mode","")?:"")}
 var stages by remember{mutableStateOf<List<Stage>>(prefs.getString("stages",null)?.split(";")?.mapNotNull { item -> val p=item.split(","); if(p.size>=2 && p[1].toIntOrNull()!=null) Stage(p[0],p[1].toInt().coerceAtLeast(1),p.getOrNull(2).orEmpty(),p.getOrNull(3).orEmpty(),p.getOrNull(4)=="1",p.getOrNull(5).orEmpty(),p.getOrNull(6)?: "#F0F4F7",p.getOrNull(7).orEmpty()) else null } ?: emptyList())}
 var ay by remember{mutableIntStateOf(prefs.getInt("ay",0))}
 var anchorYearInput by remember{mutableStateOf(if(prefs.getInt("ay",0)>=1403)prefs.getInt("ay",0).toString() else "")}
 var anchorMonthInput by remember{mutableStateOf(if(prefs.getInt("am",-1) in 0..11)(prefs.getInt("am",-1)+1).toString() else "")}
 var anchorDayInput by remember{mutableStateOf(if(prefs.getInt("ad",0) in 1..31)prefs.getInt("ad",0).toString() else "")}
 var am by remember{mutableIntStateOf(prefs.getInt("am",-1))}
 var ad by remember{mutableIntStateOf(prefs.getInt("ad",0))}
 var applyY by remember{mutableIntStateOf(t.first)}
 var applyM by remember{mutableIntStateOf(t.second)}
 var applyD by remember{mutableIntStateOf(t.third)}
 var selected by remember{mutableIntStateOf(0)}
 var showSettings by remember{mutableStateOf(false)}
 var showModeChoice by remember{mutableStateOf(!prefs.getBoolean("onboarding_complete",false))}
 var showReports by remember{mutableStateOf(false)}
 var showSwapDialog by remember{mutableStateOf(false)}
  var showEvents by remember{mutableStateOf(false)}
  var eventTitle by remember{mutableStateOf("")}
 var eventKind by remember{mutableStateOf("سالانه")}
  var eventYear by remember{mutableStateOf(t.first.toString())}
  var eventMonth by remember{mutableStateOf((t.second+1).toString())}
  var eventDay by remember{mutableStateOf(t.third.toString())}
 var editingEventIndex by remember{mutableIntStateOf(-1)}
 var eventNotify by remember{mutableStateOf(false)}
 var eventReminder1 by remember{mutableStateOf(false)}
 var eventReminder3 by remember{mutableStateOf(false)}
 var eventReminder0 by remember{mutableStateOf(false)}
 var eventReminderTime by remember{mutableStateOf("")}
 var refresh by remember{mutableIntStateOf(0)}
 var ex by remember{mutableStateOf("")}
 var customExceptionTypes by remember{mutableStateOf((prefs.getString("custom_exception_types","")?:"").split("~").filter{it.isNotBlank()})}
 var note by remember{mutableStateOf("")}
 var dayStart by remember{mutableStateOf("")}
 var dayEnd by remember{mutableStateOf("")}
 var dayAlarmMode by remember{mutableStateOf("پیش‌فرض")}
 var dayAlarmTime by remember{mutableStateOf("")}
 var newName by remember{mutableStateOf("")}
 var newDays by remember{mutableStateOf("")}
 var alarmEnabled by remember{mutableStateOf(prefs.getBoolean("alarm_enabled",false))}
 var alarmTime by remember{mutableStateOf(prefs.getString("alarm_time","")?:"")}
 var alarmPauseDays by remember{mutableStateOf("")}
 var workStart by remember{mutableStateOf(prefs.getString("work_start","")?:"")}
 var workEnd by remember{mutableStateOf(prefs.getString("work_end","")?:"")}
 var coworkerNames by remember{mutableStateOf(prefs.getString("coworkers","")?:"")}
 var memberPlansText by remember{mutableStateOf(prefs.getString("member_plans","")?:"")}
 var memberAnchorYear by remember{mutableStateOf(if(prefs.getInt("member_ay",0)>=1403)prefs.getInt("member_ay",0).toString() else "")}
 var memberAnchorMonth by remember{mutableStateOf(if(prefs.getInt("member_am",-1) in 0..11)(prefs.getInt("member_am",-1)+1).toString() else "")}
 var memberAnchorDay by remember{mutableStateOf(if(prefs.getInt("member_ad",0) in 1..31)prefs.getInt("member_ad",0).toString() else "")}
 val parsedMemberAy=enDigits(memberAnchorYear).toIntOrNull()?:0
 val parsedMemberAm=(enDigits(memberAnchorMonth).toIntOrNull()?.minus(1))?:-1
 val parsedMemberAd=enDigits(memberAnchorDay).toIntOrNull()?:0
 val memberAnchorValid=parsedMemberAy in 1403..1433 && parsedMemberAm in 0..11 && parsedMemberAd in 1..31
 val coworkerAy=if(memberAnchorValid)parsedMemberAy else ay
 val coworkerAm=if(memberAnchorValid)parsedMemberAm else am
 val coworkerAd=if(memberAnchorValid)parsedMemberAd else ad
 val memberPlans = remember(memberPlansText) {
  memberPlansText.split(";").mapNotNull { line ->
   val parts=line.split(":",limit=2)
   if(parts.size!=2 || parts[0].isBlank()) null else {
    val sequence=parts[1].split(">").map{it.trim()}.filter{it.isNotEmpty()}
    if(sequence.isEmpty()) null else runCatching { ShiftMemberPlan(parts[0].trim(),sequence) }.getOrNull()
   }
  }
 }
 var adminDays by remember{mutableStateOf(prefs.getString("admin_days","")?:"")}
 var adminHolidays by remember{mutableStateOf(prefs.getString("admin_holidays","")?:"")}
 val saved=remember(refresh){prefs.all.filterKeys{it.startsWith("day_")}.mapValues { entry -> entry.value as? String ?: "" }}
  val personalEvents=remember(refresh){(prefs.getString("personal_events","")?: "").split(";").mapNotNull{raw->val p=raw.split("~");if(p.size>=5)runCatching{PersonalEvent(p[0],p[1],p[2].toInt(),p[3].toInt(),p[4].toInt(),p.getOrNull(5)=="1",p.getOrNull(6).orEmpty(),p.getOrNull(7)?:"09:00")}.getOrNull()else null}}
 LaunchedEffect(refresh){EventNotifications.sync(context,prefs.getString("personal_events","")?: "")}
 fun dayKey(y:Int,m:Int,d:Int)="day_"+y+"_"+m+"_"+d
 fun adminConfigAt(y:Int,m:Int,d:Int):List<String>{
  val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
  val history=prefs.all.filterKeys{it.startsWith("admin_config_")}.mapNotNull{(key,value)->
   val date=key.removePrefix("admin_config_")
   val raw=value as? String ?: return@mapNotNull null
   if(date<=target) date to raw else null
  }
  val raw=history.maxByOrNull{it.first}?.second ?: if(prefs.all.keys.none{it.startsWith("admin_config_")}) listOf(prefs.getString("admin_days","")?:"",prefs.getString("work_start","")?:"",prefs.getString("work_end","")?:"",if(prefs.getBoolean("alarm_enabled",false))"1" else "0",prefs.getString("alarm_time","")?:"").joinToString("~") else ""
  return raw.split("~")
 }
 fun modeAt(y:Int,m:Int,d:Int):String {
  val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
  val entries=prefs.all.filterKeys{it.startsWith("mode_date_")}.mapNotNull{(key,value)->
   val date=key.removePrefix("mode_date_")
   val valueText=value as? String ?: return@mapNotNull null
   if(date<=target) date to valueText else null
  }
  return entries.maxByOrNull{it.first}?.second ?: prefs.getString("mode_initial",prefs.getString("mode","") ?: "") ?: ""
 }
 fun stageInfoAt(y:Int,m:Int,d:Int):Stage?{
  val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
  val allHistory=prefs.all.filterKeys{it.startsWith("cycle_")}.mapNotNull{(key,value)->
   val date=key.removePrefix("cycle_")
   val raw=value as? String ?: return@mapNotNull null
   val halves=raw.split("|",limit=2); if(halves.size!=2)return@mapNotNull null
   val anchor=halves[0].split(",").mapNotNull{it.toIntOrNull()}
   val parsed=halves[1].split(";").mapNotNull{item->val p=item.split(",");if(p.size>=2&&p[1].toIntOrNull()!=null)Stage(p[0],p[1].toInt().coerceAtLeast(1),p.getOrNull(2).orEmpty(),p.getOrNull(3).orEmpty(),p.getOrNull(4)=="1",p.getOrNull(5).orEmpty(),p.getOrNull(6)?: "#F0F4F7",p.getOrNull(7).orEmpty())else null}
   if(anchor.size!=3||parsed.isEmpty())null else Triple(date,anchor,parsed)
  }
  val history=allHistory.filter{it.first<=target}.maxByOrNull{it.first}
  if(history==null && allHistory.isNotEmpty()) return null
  if(history==null && (ay<1403 || am !in 0..11 || ad !in 1..31 || stages.isEmpty())) return null
  val anchorY=history?.second?.get(0)?:ay
  val anchorM=(history?.second?.get(1)?:am+1)-1
  val anchorD=history?.second?.get(2)?:ad
  val activeStages=history?.third?:stages
  val diff=TimeUnit.MILLISECONDS.toDays(pc(y,m,d).timeInMillis-pc(anchorY,anchorM,anchorD).timeInMillis).toInt()
  if(diff<0 || activeStages.isEmpty()) return null
  val cycle=activeStages.sumOf{it.days.coerceAtLeast(1)}
  if(cycle<=0) return null
  var pos=((diff%cycle)+cycle)%cycle
  for(s in activeStages){if(pos<s.days)return s;pos-=s.days}
  return activeStages.firstOrNull()
 }
 fun stageAt(y:Int,m:Int,d:Int):String=stageInfoAt(y,m,d)?.name ?: "تنظیم‌نشده"
 val count=pc(year,month,1).getActualMaximum(Calendar.DAY_OF_MONTH)
 val offset=pc(year,month,1).get(Calendar.DAY_OF_WEEK)%7
 val days=(0 until offset).map{0}+(1..count).toList()
 MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xFF245B80))){
 CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Rtl){
 Scaffold(topBar={TopAppBar(title={Text("تقویم کاری من",fontWeight=FontWeight.Bold)},actions={TextButton(onClick={editingEventIndex=-1;eventTitle="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";showEvents=true}){Text("مناسبت‌ها")};TextButton(onClick={showReports=true}){Text("گزارش")};TextButton(onClick={showSettings=true}){Text("تنظیمات")}})}){p->
 Column(Modifier.fillMaxSize().padding(p).padding(10.dp).pointerInput(year,month,yearView){
 var drag=0f
 detectHorizontalDragGestures(onHorizontalDrag={_,amount->drag+=amount},onDragEnd={
  if(drag < -70f){
   if(yearView){if(year<1433)year++}else if(year<1433||month<11){if(month==11){month=0;year++}else month++}
  }else if(drag > 70f){
   if(yearView){if(year>1403)year--}else if(year>1403||month>0){if(month==0){month=11;year--}else month--}
  }
  drag=0f
 })
}){
  if(yearView){
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
    TextButton(onClick={if(year>1403)year--}){Text("سال قبل")}
    Text("سال "+fa(year),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
    TextButton(onClick={if(year<1433)year++}){Text("سال بعد")}
   }
   LazyVerticalGrid(columns=GridCells.Fixed(3),modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
    items(months){monthName->
     Card(Modifier.fillMaxWidth().height(90.dp).clickable{month=months.indexOf(monthName);yearView=false},shape=RoundedCornerShape(12.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFF0F4F7))){
      Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text(monthName,fontWeight=FontWeight.SemiBold)}
     }
    }
   }
  }else{
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
   TextButton(onClick={if(year>1403||month>0){if(month==0){month=11;year--}else month--}}){Text("ماه قبل")}
   Text(months[month]+" "+fa(year),Modifier.clickable{yearView=true},style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
   TextButton(onClick={if(year<1433||month<11){if(month==11){month=0;year++}else month++}}){Text("ماه بعد")}
  }
  }
  if(!yearView){

  Row(Modifier.fillMaxWidth()){week.forEach{Text(it,Modifier.weight(1f),fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)}}
  LazyVerticalGrid(columns=GridCells.Fixed(7),modifier=Modifier.weight(1f)){
   items(days){d->if(d==0)Spacer(Modifier.height(78.dp))else{
    val k=dayKey(year,month,d);val data=saved[k].orEmpty()
    val weekday=pc(year,month,d).get(Calendar.DAY_OF_WEEK)
    val weekdayName=when(weekday){Calendar.SUNDAY->"یکشنبه";Calendar.MONDAY->"دوشنبه";Calendar.TUESDAY->"سه‌شنبه";Calendar.WEDNESDAY->"چهارشنبه";Calendar.THURSDAY->"پنجشنبه";Calendar.FRIDAY->"جمعه";else->"شنبه"}
    val dayMode=modeAt(year,month,d)
    val dateKey=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,d)
    val adminConfig=adminConfigAt(year,month,d)
    val dayAdminDays=adminConfig.getOrNull(0).orEmpty()
    val officialHoliday=adminHolidays.split(",").map{enDigits(it.trim())}.contains(dateKey)
    val holiday=officialHoliday || if(dayMode=="اداری") !dayAdminDays.split(",").map{it.trim()}.contains(weekdayName) else weekday==Calendar.FRIDAY
    val label=if(data.substringBefore("|").isNotBlank())data.substringBefore("|") else if(holiday)"تعطیل" else if(dayMode=="شیفتی")stageInfoAt(year,month,d)?.name.orEmpty() else if(dayMode=="اداری" && dayAdminDays.isNotBlank())"روزکاری" else ""
    val current=year==t.first&&month==t.second&&d==t.third
    val stageColor=stageInfoAt(year,month,d)?.colorHex?.let{runCatching{Color(android.graphics.Color.parseColor(it))}.getOrNull()}?:Color(0xFFF0F4F7)
    Card(Modifier.padding(3.dp).height(78.dp).fillMaxWidth().clickable{
     selected=d
     val parts=data.split("|")
     ex=parts.getOrNull(0).orEmpty()
     note=parts.getOrNull(1).orEmpty()
     dayStart=parts.getOrNull(2).orEmpty()
     dayEnd=parts.getOrNull(3).orEmpty()
     dayAlarmMode=parts.getOrNull(4)?.takeIf{it in listOf("پیش‌فرض","روشن","خاموش")} ?: "پیش‌فرض"
     dayAlarmTime=parts.getOrNull(5).orEmpty()
    },shape=RoundedCornerShape(12.dp),colors=CardDefaults.cardColors(containerColor=if(current)Color(0xFFDCEAF4)else if(holiday)Color(0xFFFFEEEE)else if(dayMode=="شیفتی")stageColor else Color(0xFFF0F4F7)),border=if(data.isNotBlank())BorderStroke(1.dp,Color(0xFFB36B36))else null){
     Column(Modifier.fillMaxSize().padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
      Text(fa(d),fontWeight=if(current)FontWeight.ExtraBold else FontWeight.Medium,color=if(holiday)Color.Red else Color.Black)
      Text(label,style=MaterialTheme.typography.labelSmall,maxLines=1)
      if(dayMode=="شیفتی") stageInfoAt(year,month,d)?.subtitle?.takeIf{it.isNotBlank()}?.let{Text(it,style=MaterialTheme.typography.labelSmall,maxLines=1,color=Color.DarkGray)}
       personalEvents.filter{it.day.coerceAtMost(count)==d && (it.kind=="ماهانه" || (it.kind=="سالانه" && it.month==month+1))}.take(2).forEach{Text(it.title,style=MaterialTheme.typography.labelSmall,color=Color(0xFF8A4B9D),maxLines=1)}
      if(data.isNotBlank())Text("●",color=Color(0xFFB36B36))
     }
    }
   }}
  }
  }
  Text("حالت برنامه: "+if(mode.isBlank())"انتخاب‌نشده" else mode,Modifier.align(Alignment.CenterHorizontally),color=MaterialTheme.colorScheme.primary)
 }
}

if(showEvents) AlertDialog(
 onDismissRequest={showEvents=false},
 title={Text("مناسبت‌های شخصی")},
 text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text("مناسبت سالانه مثل تولد و سالگرد ازدواج یا ماهانه مثل سررسید وام و قسط ثبت کن.")
  OutlinedTextField(eventTitle,{eventTitle=it},label={Text("عنوان مناسبت")},singleLine=true)
  Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
   FilterChip(selected=eventKind=="سالانه",onClick={eventKind="سالانه"},label={Text("سالانه")})
   FilterChip(selected=eventKind=="ماهانه",onClick={eventKind="ماهانه"},label={Text("ماهانه")})
  }
  if(eventKind=="سالانه") OutlinedTextField(eventMonth,{eventMonth=it.filter{c->c.isDigit()}},label={Text("ماه (۱ تا ۱۲)")},singleLine=true)
  OutlinedTextField(eventDay,{eventDay=it.filter{c->c.isDigit()}},label={Text(if(eventKind=="ماهانه")"روز هر ماه" else "روز")},singleLine=true)
  Divider()
  Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=eventNotify,onCheckedChange={eventNotify=it});Text("برای این مناسبت نوتیفیکیشن بده")}
  if(eventNotify){
   Text("زمان‌های یادآوری (می‌توانی چند مورد را انتخاب کنی)")
   Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
    FilterChip(selected=eventReminder3,onClick={eventReminder3=!eventReminder3},label={Text("۳ روز قبل")})
    FilterChip(selected=eventReminder1,onClick={eventReminder1=!eventReminder1},label={Text("۱ روز قبل")})
    FilterChip(selected=eventReminder0,onClick={eventReminder0=!eventReminder0},label={Text("روز مناسبت")})
   }
   OutlinedTextField(eventReminderTime,{eventReminderTime=it},label={Text("ساعت یادآوری (HH:mm)")},singleLine=true)
  }
  Button(onClick={
   val d=enDigits(eventDay).toIntOrNull()?:0
   val m=enDigits(eventMonth).toIntOrNull()?:1
   if(eventTitle.isNotBlank() && d in 1..31 && (eventKind=="ماهانه" || m in 1..12)){
    val clean=eventTitle.replace("~"," ").replace(";"," ")
    val offsets=listOf(if(eventReminder3)"3" else "",if(eventReminder1)"1" else "",if(eventReminder0)"0" else "").filter{it.isNotBlank()}.joinToString(",")
    val validTime=eventReminderTime.matches(Regex("\\d{2}:\\d{2}")) && (eventReminderTime.substringBefore(":").toIntOrNull()?.let{it in 0..23} == true) && (eventReminderTime.substringAfter(":").toIntOrNull()?.let{it in 0..59} == true)
    if(eventNotify && (offsets.isBlank() || !validTime)) return@Button
    val item=PersonalEvent(clean,eventKind,0,if(eventKind=="ماهانه")0 else m,d,eventNotify,offsets,if(validTime)enDigits(eventReminderTime) else "09:00")
    val updated=if(editingEventIndex in personalEvents.indices) personalEvents.toMutableList().also{it[editingEventIndex]=item} else personalEvents+item
    prefs.edit().putString("personal_events",updated.joinToString(";"){listOf(it.title,it.kind,it.year.toString(),it.month.toString(),it.day.toString(),if(it.notify)"1" else "0",it.offsets,it.time).joinToString("~")}).apply()
    if(eventNotify) requestExactAlarmAccess(context)
    if(eventNotify && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),992)
    refresh++;eventTitle="";eventDay="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";editingEventIndex=-1
   }
  },modifier=Modifier.fillMaxWidth()){Text(if(editingEventIndex>=0)"ذخیره تغییرات" else "ثبت مناسبت")}
  Divider()
  personalEvents.forEachIndexed{index,item->
   Row(verticalAlignment=Alignment.CenterVertically){
    Text(item.title+" ـ "+item.kind+" ـ "+(if(item.kind=="ماهانه")"روز "+fa(item.day)+" هر ماه" else fa(item.day)+" "+months[item.month-1]),Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
    TextButton(onClick={
     editingEventIndex=index
     eventTitle=item.title
     eventKind=item.kind
     eventMonth=if(item.month in 1..12)item.month.toString() else (t.second+1).toString()
     eventDay=item.day.toString()
     eventNotify=item.notify
     eventReminder3=item.offsets.split(",").contains("3")
     eventReminder1=item.offsets.split(",").contains("1")
     eventReminder0=item.offsets.split(",").contains("0")
     eventReminderTime=item.time
    }){Text("ویرایش")}
    TextButton(onClick={
     val updated=personalEvents.toMutableList().also{it.removeAt(index)}
     prefs.edit().putString("personal_events",updated.joinToString(";"){listOf(it.title,it.kind,it.year.toString(),it.month.toString(),it.day.toString(),if(it.notify)"1" else "0",it.offsets,it.time).joinToString("~")}).apply();refresh++
    }){Text("حذف")}
   }
  }
 }},
 confirmButton={TextButton(onClick={showEvents=false}){Text("بستن")}}
)

if(showModeChoice) AlertDialog(
 onDismissRequest={},
 title={Text("کدام حالت کاری مد نظر شماست؟")},
 text={Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
  Text("ابتدا حالت کاری را انتخاب کن. در مرحله بعد اطلاعات برنامه‌ات را خودت وارد می‌کنی.")
  listOf("شیفتی","اداری").forEach { choice ->
   OutlinedButton(onClick={mode=choice;showModeChoice=false;showSettings=true},modifier=Modifier.fillMaxWidth()){Text(choice)}
  }
 }},
 confirmButton={}
)
if(showSwapDialog && selected>0) AlertDialog(
 onDismissRequest={showSwapDialog=false},
 title={Text("انتخاب همکار برای جابه‌جایی")},
 text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text("برنامه تو از تاریخ انتخاب‌شده به بعد با برنامه این همکار جایگزین می‌شود. روزهای گذشته تغییر نمی‌کنند.")
  memberPlans.forEach{member->
   OutlinedButton(onClick={
    val memberStage=if(coworkerAy in 1403..1433 && coworkerAm in 0..11 && coworkerAd in 1..31) UnifiedShiftPlan.stageForDate(member,stages.map{ShiftStageDefinition(it.name,it.days)},coworkerAy,coworkerAm,coworkerAd,year,month,selected) else member.sequence.first()
    val startIndex=member.sequence.indexOf(memberStage).coerceAtLeast(0)
    val orderedSequence=member.sequence.drop(startIndex)+member.sequence.take(startIndex)
    val replacementStages=orderedSequence.map{name->stages.firstOrNull{it.name==name}?:Stage(name,1)}
    val anchor="${year},${month+1},${selected}"
    val raw=replacementStages.joinToString(";"){"${it.name.replace(","," ")},${it.days},${enDigits(it.startTime)},${enDigits(it.endTime)},${if(it.alarmEnabled)"1" else "0"},${enDigits(it.alarmTime)},${it.colorHex},${it.subtitle.replace(","," ").replace(";"," ")}"}
    prefs.edit().putString("cycle_"+String.format(Locale.US,"%04d-%02d-%02d",year,month+1,selected),anchor+"|"+raw).apply()
    refresh++
    WorkAlarm.scheduleNext(context)
    showSwapDialog=false
    selected=0
    android.widget.Toast.makeText(context,"جابه‌جایی از این تاریخ اعمال شد.",android.widget.Toast.LENGTH_LONG).show()
   },modifier=Modifier.fillMaxWidth()){Text(member.memberName+" ("+member.sequence.joinToString(" ← ")+")")}
  }
 }},
 confirmButton={TextButton(onClick={showSwapDialog=false}){Text("انصراف")}}
)

if(showReports){
 val monthEntries=saved.filterKeys{it.startsWith("day_${year}_${month+1}_")}.values
 val yearEntries=saved.filterKeys{it.startsWith("day_${year}_")}.values
 fun countKind(items:Collection<String>,kind:String)=items.count{it.substringBefore("|").trim()==kind}
 AlertDialog(onDismissRequest={showReports=false},title={Text("گزارش مرخصی و اضافه‌کاری")},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text("ماه ${months[month]} ${fa(year)}",fontWeight=FontWeight.Bold)
  Text("مرخصی: ${fa(countKind(monthEntries,"مرخصی"))} روز")
  Text("مرخصی ساعتی: ${fa(countKind(monthEntries,"مرخصی ساعتی"))} روز")
  Text("ماموریت: ${fa(countKind(monthEntries,"ماموریت"))} روز")
  Text("اضافه‌کاری: ${fa(countKind(monthEntries,"اضافه‌کاری"))} روز")
  Divider()
  Text("جمع سال ${fa(year)}",fontWeight=FontWeight.Bold)
  Text("مرخصی: ${fa(countKind(yearEntries,"مرخصی"))} روز")
  Text("مرخصی ساعتی: ${fa(countKind(yearEntries,"مرخصی ساعتی"))} روز")
  Text("ماموریت: ${fa(countKind(yearEntries,"ماموریت"))} روز")
  Text("اضافه‌کاری: ${fa(countKind(yearEntries,"اضافه‌کاری"))} روز")
 }},confirmButton={TextButton(onClick={showReports=false}){Text("بستن")}})
}
if(selected>0)AlertDialog(onDismissRequest={selected=0},title={Text("جزئیات "+fa(selected)+" "+months[month])},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
 val selectedMode=modeAt(year,month,selected)
 val selectedStage=if(selectedMode=="شیفتی")stageInfoAt(year,month,selected) else null
 val selectedAdminConfig=adminConfigAt(year,month,selected)
 val selectedAdminDays=selectedAdminConfig.getOrNull(0).orEmpty().split(",").map{it.trim()}
 val selectedWeekday=when(pc(year,month,selected).get(Calendar.DAY_OF_WEEK)){Calendar.SUNDAY->"یکشنبه";Calendar.MONDAY->"دوشنبه";Calendar.TUESDAY->"سه‌شنبه";Calendar.WEDNESDAY->"چهارشنبه";Calendar.THURSDAY->"پنجشنبه";Calendar.FRIDAY->"جمعه";else->"شنبه"}
 val selectedDateKey=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,selected)
 val selectedHoliday=adminHolidays.split(",").map{enDigits(it.trim())}.contains(selectedDateKey) || (selectedMode=="اداری" && selectedWeekday !in selectedAdminDays)
 val defaultStatus=when(selectedMode){"شیفتی"->selectedStage?.name?:"تنظیم‌نشده";"اداری"->if(selectedAdminDays.none{it.isNotBlank()})"تنظیم‌نشده" else if(selectedHoliday)"تعطیل" else "روزکاری";else->"تنظیم‌نشده"}
 Text("وضعیت پیش‌فرض: "+defaultStatus)
 val effectiveStart=dayStart.ifBlank{if(selectedMode=="شیفتی")selectedStage?.startTime.orEmpty() else selectedAdminConfig.getOrNull(1).orEmpty()}
 val effectiveEnd=dayEnd.ifBlank{if(selectedMode=="شیفتی")selectedStage?.endTime.orEmpty() else selectedAdminConfig.getOrNull(2).orEmpty()}
 if(selectedStage?.name!="استراحت" && effectiveStart.isNotBlank() && effectiveEnd.isNotBlank()) Text("ساعت حضور: "+effectiveStart+" تا "+effectiveEnd)
 val dayEvents=personalEvents.filter{it.day.coerceAtMost(pc(year,month,1).getActualMaximum(Calendar.DAY_OF_MONTH))==selected && (it.kind=="ماهانه" || (it.kind=="سالانه" && it.month==month+1))}
 if(dayEvents.isNotEmpty()){Text("مناسبت‌های این روز",fontWeight=FontWeight.Bold);dayEvents.forEach{Text("• "+it.title+" ("+it.kind+")",color=Color(0xFF8A4B9D))}}
 TextButton(onClick={editingEventIndex=-1;eventTitle="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";eventYear=year.toString();eventMonth=(month+1).toString();eventDay=selected.toString();showEvents=true}){Text("افزودن مناسبت برای این روز")}
 if(memberPlans.isNotEmpty()) {
  Divider()
  if(modeAt(year,month,selected)=="شیفتی") TextButton(onClick={showSwapDialog=true}){Text("جابه‌جایی شیفت با همکار از این تاریخ به بعد")}
  Text("وضعیت شیفت همکاران",fontWeight=FontWeight.Bold)
  memberPlans.forEach { member ->
   val assigned=if(member.sequence.size==1) member.sequence.first() else if(coworkerAy in 1403..1433 && coworkerAm in 0..11 && coworkerAd in 1..31) UnifiedShiftPlan.stageForDate(member,stages.map{ShiftStageDefinition(it.name,it.days)},coworkerAy,coworkerAm,coworkerAd,year,month,selected) else "تنظیم‌نشده"
   Text(member.memberName+" : "+assigned)
  }
 }
 Text("نوع استثنا")
 Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
  listOf("مرخصی","ماموریت").forEach{kind->FilterChip(selected=ex==kind,onClick={ex=if(ex==kind)"" else kind},label={Text(kind)})}
 }
 Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
  listOf("مرخصی ساعتی","اضافه‌کاری","سایر").forEach{kind->FilterChip(selected=ex==kind,onClick={ex=if(ex==kind)"" else kind},label={Text(kind)})}
 }
 if(customExceptionTypes.isNotEmpty()) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
  customExceptionTypes.forEach{kind->FilterChip(selected=ex==kind,onClick={ex=if(ex==kind)"" else kind},label={Text(kind)})}
 }
 OutlinedTextField(ex,{ex=it},label={Text("نوع دلخواه / ویرایش استثنا")},singleLine=true)
 OutlinedTextField(note,{note=it},label={Text("یادداشت")},minLines=2)
 if(ex.isNotBlank() || dayStart.isNotBlank() || dayEnd.isNotBlank() || dayAlarmMode!="پیش‌فرض"){
  Text("ساعت حضور این روز (اختیاری)")
  Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
   OutlinedTextField(dayStart,{dayStart=it},Modifier.weight(1f),label={Text("شروع HH:mm")},singleLine=true)
   OutlinedTextField(dayEnd,{dayEnd=it},Modifier.weight(1f),label={Text("پایان HH:mm")},singleLine=true)
  }
  Text("وضعیت آلارم این روز")
  Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
   listOf("پیش‌فرض","روشن","خاموش").forEach{v->FilterChip(selected=dayAlarmMode==v,onClick={dayAlarmMode=v},label={Text(v)})}
  }
  if(dayAlarmMode=="روشن") OutlinedTextField(dayAlarmTime,{dayAlarmTime=it},label={Text("ساعت آلارم (HH:mm)")},singleLine=true)
 }
}},confirmButton={TextButton(onClick={val validOverride=dayAlarmMode!="روشن" || validClock(dayAlarmTime)
 val validHours=(dayStart.isBlank() || validClock(dayStart)) && (dayEnd.isBlank() || validClock(dayEnd))
 if(!validOverride || !validHours){android.widget.Toast.makeText(context,"ساعت‌ها را با قالب HH:mm وارد کن.",android.widget.Toast.LENGTH_LONG).show();return@TextButton}
 val value=listOf(ex.replace("|"," "),note.replace("|"," "),enDigits(dayStart),enDigits(dayEnd),dayAlarmMode,enDigits(dayAlarmTime)).joinToString("|")
 val builtIn=listOf("مرخصی","ماموریت","مرخصی ساعتی","اضافه‌کاری","سایر")
 if(ex.isNotBlank() && ex !in builtIn && ex !in customExceptionTypes){
  customExceptionTypes=customExceptionTypes+ex
  prefs.edit().putString("custom_exception_types",customExceptionTypes.joinToString("~")).apply()
 }
 if(dayAlarmMode=="روشن") requestExactAlarmAccess(context)
 if(dayAlarmMode=="روشن" && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),994)
 prefs.edit().putString(dayKey(year,month,selected),if(ex.isBlank()&&note.isBlank()&&dayStart.isBlank()&&dayEnd.isBlank()&&dayAlarmMode=="پیش‌فرض")"" else value).apply();refresh++;WorkAlarm.scheduleNext(context);selected=0}){Text("ذخیره")}},dismissButton={TextButton(onClick={prefs.edit().remove(dayKey(year,month,selected)).apply();refresh++;WorkAlarm.scheduleNext(context);selected=0}){Text("بازگشت به پیش‌فرض")}})
if(showSettings)AlertDialog(onDismissRequest={showSettings=false},title={Text("تنظیمات برنامه")},text={Column(Modifier.heightIn(max=520.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)){
 Text("نوع برنامه")
 Divider()
 if(mode=="اداری"){
 Text("ساعت‌های پیش‌فرض حضور")
 Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
  OutlinedTextField(workStart,{workStart=it},Modifier.weight(1f),label={Text("شروع کار (HH:mm)")},singleLine=true)
  OutlinedTextField(workEnd,{workEnd=it},Modifier.weight(1f),label={Text("پایان کار (HH:mm)")},singleLine=true)
 }
 Text("آلارم روزانه")
 Row(verticalAlignment=Alignment.CenterVertically){
  Checkbox(checked=alarmEnabled,onCheckedChange={enabled->
   alarmEnabled=enabled
   prefs.edit().putBoolean("alarm_enabled",enabled).putString("alarm_time",alarmTime).apply()
   if(enabled && alarmTime.matches(Regex("\\d{2}:\\d{2}"))){
    if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),991)
    try{WorkAlarm.scheduleNext(context)}catch(_:SecurityException){android.widget.Toast.makeText(context,"مجوز آلارم دقیق را از تنظیمات اندروید فعال کن.",android.widget.Toast.LENGTH_LONG).show()}
   }else WorkAlarm.cancel(context)
  })
  Text("فعال باشد")
 }
 OutlinedTextField(alarmTime,{alarmTime=it},label={Text("ساعت آلارم (HH:mm)")},singleLine=true)
 }
 Text("توقف موقت آلارم")
 Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
  OutlinedTextField(alarmPauseDays,{alarmPauseDays=it.filter{c->c.isDigit()}},Modifier.weight(1f),label={Text("مدت توقف به روز")},singleLine=true)
  TextButton(onClick={
   val days=enDigits(alarmPauseDays).toIntOrNull()
   if(days!=null && days in 1..30){
    prefs.edit().putLong("alarm_pause_until",System.currentTimeMillis()+TimeUnit.DAYS.toMillis(days.toLong())).apply()
    WorkAlarm.cancel(context);WorkAlarm.scheduleNext(context)
    android.widget.Toast.makeText(context,"آلارم موقتاً متوقف شد.",android.widget.Toast.LENGTH_LONG).show()
   }
  }){Text("اعمال")}
 }
 TextButton(onClick={prefs.edit().putLong("alarm_pause_until",0L).apply();WorkAlarm.scheduleNext(context);alarmPauseDays=""}){Text("لغو توقف موقت")}
 Text("برنامه افراد و همکاران")
 Text("افراد را با ; جدا کن و برای هر نفر بنویس: نام:شیفت. برای چرخشی، شیفت‌ها را با > جدا کن.")
 OutlinedTextField(memberPlansText,{memberPlansText=it},minLines=3,maxLines=5,label={Text("مثال: علی:صبح>شب>استراحت\nرضا:عصر")})
 Text("یک شیفت = ثابت؛ چند شیفت = چرخشی. می‌توانی افراد ثابت و چرخشی را کنار هم داشته باشی.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.secondary)
 Text("تاریخ شروع برنامه چرخشی همکاران (اگر خالی باشد، از تاریخ شروع شیفت خودت استفاده می‌شود)")
 Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
  OutlinedTextField(memberAnchorYear,{memberAnchorYear=enDigits(it).filter{c->c.isDigit()}},Modifier.weight(1f),label={Text("سال")},singleLine=true)
  OutlinedTextField(memberAnchorMonth,{memberAnchorMonth=enDigits(it).filter{c->c.isDigit()}},Modifier.weight(1f),label={Text("ماه")},singleLine=true)
  OutlinedTextField(memberAnchorDay,{memberAnchorDay=enDigits(it).filter{c->c.isDigit()}},Modifier.weight(1f),label={Text("روز")},singleLine=true)
 }
 Text("گروه‌ها / همکاران (با ویرگول جدا کن)")
 OutlinedTextField(coworkerNames,{coworkerNames=it},singleLine=true)
 if(mode=="اداری"){
  Text("روزهای کاری اداری (با ویرگول جدا کن)")
  OutlinedTextField(adminDays,{adminDays=it},minLines=2)
 }
 Text("تعطیلات رسمی و سازمانی (تاریخ‌ها را با کاما جدا کن؛ نمونه: 1405-01-01)")
 OutlinedTextField(adminHolidays,{adminHolidays=it},minLines=2)
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("شیفتی","اداری").forEach{s->FilterChip(selected=mode==s,onClick={mode=s},label={Text(s)})}}
 if(mode=="شیفتی"){
  Text("مراحل چرخه و تعداد روز")
  stages.forEachIndexed{i,s->
   Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
    Row(verticalAlignment=Alignment.CenterVertically){Text(s.name+" - "+fa(s.days)+" روز",Modifier.weight(1f));TextButton(onClick={if(stages.size>1)stages=stages.toMutableList().also{it.removeAt(i)}}){Text("حذف")}}
    if(s.name!="استراحت"){
     Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
      OutlinedTextField(s.startTime,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(startTime=v)}},Modifier.weight(1f),label={Text("شروع (HH:mm)")},singleLine=true)
      OutlinedTextField(s.endTime,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(endTime=v)}},Modifier.weight(1f),label={Text("پایان (HH:mm)")},singleLine=true)
     }
     Row(verticalAlignment=Alignment.CenterVertically){
      Checkbox(checked=s.alarmEnabled,onCheckedChange={v->stages=stages.toMutableList().also{it[i]=it[i].copy(alarmEnabled=v)}})
      Text("آلارم این مرحله")
      if(s.alarmEnabled) OutlinedTextField(s.alarmTime,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(alarmTime=v)}},Modifier.weight(1f),label={Text("زمان آلارم")},singleLine=true)
     }
    }else Text("استراحت: بدون ساعت کاری و آلارم")
    OutlinedTextField(s.subtitle,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(subtitle=v)}},Modifier.fillMaxWidth(),label={Text("توضیح کوتاه (اختیاری)")},singleLine=true)
    Text("رنگ کاشی")
    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)){
     listOf("#F0F4F7","#DCEAF4","#E8F5E9","#FFF3E0","#F3E5F5","#E3F2FD","#FFEBEE").forEach{hex->
      Card(Modifier.size(30.dp).clickable{stages=stages.toMutableList().also{it[i]=it[i].copy(colorHex=hex)}},shape=RoundedCornerShape(8.dp),colors=CardDefaults.cardColors(containerColor=Color(android.graphics.Color.parseColor(hex)))){}
     }
    }
    Divider()
   }
  }
  OutlinedTextField(newName,{newName=it},label={Text("نام مرحله جدید")},singleLine=true)
  OutlinedTextField(newDays,{newDays=it.filter{c->c.isDigit()}},label={Text("تعداد روز")},singleLine=true)
  TextButton(onClick={val n=enDigits(newDays).toIntOrNull();val stageName=newName.trim().replace(","," ").replace(";"," ");if(stageName.isNotBlank()&&n!=null&&n>0){stages=stages+Stage(stageName,n);newName="";newDays=""}}){Text("افزودن مرحله")}
  TextButton(onClick={newName="استراحت"}){Text("افزودن مرحله استراحت")}
  Text("تاریخ شروع چرخه")
  Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){OutlinedTextField(anchorYearInput,{anchorYearInput=it.filter{c->c.isDigit()};ay=enDigits(anchorYearInput).toIntOrNull()?:0},Modifier.weight(1f),label={Text("سال")});OutlinedTextField(anchorMonthInput,{anchorMonthInput=it.filter{c->c.isDigit()};am=(enDigits(anchorMonthInput).toIntOrNull()?.minus(1)?:-1).coerceIn(-1,11)},Modifier.weight(1f),label={Text("ماه")});OutlinedTextField(anchorDayInput,{anchorDayInput=it.filter{c->c.isDigit()};ad=enDigits(anchorDayInput).toIntOrNull()?:0},Modifier.weight(1f),label={Text("روز")})}
 }
  Text("اعمال تغییرات از این تاریخ به بعد (گذشته تغییر نمی‌کند)")
  Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){OutlinedTextField(applyY.toString(),{applyY=(enDigits(it).toIntOrNull()?:applyY).coerceIn(1403,1433)},Modifier.weight(1f),label={Text("سال اعمال")});OutlinedTextField((applyM+1).toString(),{applyM=((enDigits(it).toIntOrNull()?:applyM+1)-1).coerceIn(0,11)},Modifier.weight(1f),label={Text("ماه اعمال")});OutlinedTextField(applyD.toString(),{applyD=(enDigits(it).toIntOrNull()?:applyD).coerceIn(1,31)},Modifier.weight(1f),label={Text("روز اعمال")})}
}},confirmButton={TextButton(onClick={
 if(mode=="شیفتی" && (stages.isEmpty() || ay !in 1403..1433 || am !in 0..11 || ad !in 1..31)){
 android.widget.Toast.makeText(context,"مراحل شیفت و تاریخ شروع را کامل وارد کن.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="شیفتی" && stages.any{it.name!="استراحت" && (!validClock(it.startTime) || !validClock(it.endTime) || (it.alarmEnabled && !validClock(it.alarmTime)))}){
 android.widget.Toast.makeText(context,"ساعت شروع و پایان هر مرحله کاری را وارد کن؛ در صورت فعال بودن آلارم، ساعت آن را هم بنویس.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="اداری" && (!validClock(workStart) || !validClock(workEnd))){
 android.widget.Toast.makeText(context,"ساعت شروع و پایان کار اداری را وارد کن.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="اداری" && adminDays.isBlank()){
 android.widget.Toast.makeText(context,"روزهای کاری اداری را وارد کن.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 val editor=prefs.edit()
 if(!prefs.contains("mode_initial") && mode.isNotBlank()) editor.putString("mode_initial",mode)
 editor.putString("mode_date_"+String.format(Locale.US,"%04d-%02d-%02d",applyY,applyM+1,applyD),mode)
 editor.putString("mode",mode)
 if(mode=="اداری") editor.putString("admin_config_"+String.format(Locale.US,"%04d-%02d-%02d",applyY,applyM+1,applyD),listOf(adminDays,enDigits(workStart),enDigits(workEnd),if(alarmEnabled && validClock(alarmTime))"1" else "0",enDigits(alarmTime)).joinToString("~"))
 if(mode=="شیفتی" && stages.isNotEmpty() && ay>=1403 && am in 0..11 && ad in 1..31) editor.putString("cycle_"+String.format(Locale.US,"%04d-%02d-%02d",applyY,applyM+1,applyD),ay.toString()+","+ (am+1)+","+ad+"|"+stages.joinToString(";"){"${it.name.replace(","," ")},${it.days},${enDigits(it.startTime)},${enDigits(it.endTime)},${if(it.alarmEnabled)"1" else "0"},${enDigits(it.alarmTime)},${it.colorHex},${it.subtitle.replace(","," ").replace(";"," ")}"})
 if(ay>=1403 && am in 0..11 && ad in 1..31) editor.putInt("ay",ay).putInt("am",am).putInt("ad",ad)
 editor.putString("stages",stages.joinToString(";") { "${it.name.replace(","," ")},${it.days},${enDigits(it.startTime)},${enDigits(it.endTime)},${if(it.alarmEnabled)"1" else "0"},${enDigits(it.alarmTime)},${it.colorHex},${it.subtitle.replace(","," ").replace(";"," ")}" })
 .putString("alarm_time",enDigits(alarmTime)).putBoolean("alarm_enabled",mode=="اداری" && alarmEnabled && validClock(alarmTime))
 .putString("work_start",enDigits(workStart)).putString("work_end",enDigits(workEnd))
 .putString("coworkers",coworkerNames).putString("member_plans",memberPlansText).putInt("member_ay",if(memberAnchorValid)parsedMemberAy else 0).putInt("member_am",if(memberAnchorValid)parsedMemberAm else -1).putInt("member_ad",if(memberAnchorValid)parsedMemberAd else 0).putString("admin_days",adminDays).putString("admin_holidays",adminHolidays).apply()
 val wantsAlarm=(mode=="اداری" && alarmEnabled) || (mode=="شیفتی" && stages.any{it.alarmEnabled}) || prefs.all.any{(key,value)->key.startsWith("day_") && (value as? String)?.split("|")?.let{it.getOrNull(4)=="روشن"}==true}
 if(wantsAlarm) requestExactAlarmAccess(context)
 if(wantsAlarm && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),993)
 WorkAlarm.scheduleNext(context)
 editor.putBoolean("onboarding_complete",true).apply()
 showModeChoice=false
 showSettings=false
}){Text("ذخیره")}})
}
}
}
