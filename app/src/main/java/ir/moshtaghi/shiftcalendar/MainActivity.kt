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
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
private data class PersonalEvent(val title:String,val kind:String,val year:Int,val month:Int,val day:Int,val notify:Boolean=false,val offsets:String="",val time:String="09:00",val completed:Boolean=false)
class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{CalendarApp()}}
 override fun onResume(){
  super.onResume()
  if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.S){
   val prefs=getSharedPreferences("shift_calendar",0)
   val granted=getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
   val wasGranted=prefs.getBoolean("exact_alarm_access",false)
   if(granted != wasGranted){runCatching { WorkAlarm.scheduleNext(this) };runCatching { EventNotifications.sync(this,prefs.getString("personal_events","")?:"") }}
   prefs.edit().putBoolean("exact_alarm_access",granted).apply()
  }
 }
}


@Composable
private fun NumberPicker(value:Int?, range:IntRange, label:String, onSelected:(Int)->Unit, modifier:Modifier=Modifier){
 var expanded by remember{mutableStateOf(false)}
 Box(modifier.height(68.dp)){
  OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth().height(68.dp).defaultMinSize(minHeight=68.dp),shape=RoundedCornerShape(4.dp),contentPadding=PaddingValues(horizontal=8.dp,vertical=5.dp)){
   Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)){
    Text(label,style=MaterialTheme.typography.labelSmall,maxLines=1,softWrap=false)
    Text(value?.let{fa(it)}.orEmpty(),fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium,maxLines=1,softWrap=false)
   }
  }
  DropdownMenu(expanded=expanded,onDismissRequest={expanded=false},modifier=Modifier.heightIn(max=320.dp)){
   range.forEach{n->DropdownMenuItem(text={Text(fa(n))},onClick={expanded=false;onSelected(n)})}
  }
 }
}
@Composable
private fun ClockPicker(value:String,label:String,onChanged:(String)->Unit,modifier:Modifier=Modifier.fillMaxWidth(0.5f)){
 val parts=value.split(":")
 val hour=parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0,23)
 val minute=parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0,59)
 Column(modifier.height(92.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
  Text(label,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelSmall,maxLines=1,softWrap=false,fontSize=11.sp,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
  CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically){
    NumberPicker(hour,0..23,"ساعت",{onChanged(String.format(Locale.US,"%02d:%02d",it,minute?:0))},Modifier.width(44.dp))
    NumberPicker(minute,0..59,"دقیقه",{onChanged(String.format(Locale.US,"%02d:%02d",hour?:0,it))},Modifier.width(44.dp))
   }
  }
 }
}

@Composable
private fun SettingsTile(title:String,subtitle:String,onClick:()->Unit){
 Card(Modifier.fillMaxWidth().height(76.dp).clickable(onClick=onClick),shape=RoundedCornerShape(4.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
  Column(Modifier.fillMaxSize().padding(horizontal=16.dp, vertical=10.dp),verticalArrangement=Arrangement.Center){
   Text(title,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium)
   Text(subtitle,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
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
 var stages by remember{mutableStateOf<List<Stage>>(prefs.getString("stages",null)?.split(";")?.mapNotNull { item -> val p=item.split(","); if(p.size>=2 && p[1].toIntOrNull()!=null) Stage(p[0],p[1].toInt().coerceAtLeast(1),p.getOrNull(2).orEmpty(),p.getOrNull(3).orEmpty(),p.getOrNull(4)=="1",p.getOrNull(5).orEmpty(),p.getOrNull(6)?: "#F0F4F7",p.getOrNull(7).orEmpty()) else null } ?: listOf(Stage("",1)))}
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
 var showResetConfirm by remember{mutableStateOf(false)}
 var settingsPage by remember{mutableStateOf("home")}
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
 var expandedStageIndex by remember{mutableIntStateOf(-1)}
 var anchorStageIndex by remember{mutableIntStateOf(0)}
 var deleteStageIndex by remember{mutableIntStateOf(-1)}
 var completeEventIndex by remember{mutableIntStateOf(-1)}
 var deleteEventIndex by remember{mutableIntStateOf(-1)}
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
 var adminDayHoursText by remember{mutableStateOf(prefs.getString("admin_day_hours",null) ?: if(workStart.isNotBlank() || workEnd.isNotBlank()) adminDays.split(",").filter{it.isNotBlank()}.joinToString(";"){"$it~${enDigits(workStart)}~${enDigits(workEnd)}"} else "")}
 var weeklyOffDays by remember{mutableStateOf((prefs.getString("weekly_off_days","")?:"").split(",").filter{it.isNotBlank()})}
 var holidayYear by remember{mutableIntStateOf(t.first)}
 var holidayMonth by remember{mutableIntStateOf(t.second+1)}
 var holidayDay by remember{mutableIntStateOf(t.third)}
 val saved=remember(refresh){prefs.all.filterKeys{it.startsWith("day_")}.mapValues { entry -> entry.value as? String ?: "" }}
  val personalEvents=remember(refresh){(prefs.getString("personal_events","")?: "").split(";").mapNotNull{raw->val p=raw.split("~");if(p.size>=5)runCatching{PersonalEvent(p[0],p[1],p[2].toInt(),p[3].toInt(),p[4].toInt(),p.getOrNull(5)=="1",p.getOrNull(6).orEmpty(),p.getOrNull(7)?:"09:00",p.getOrNull(8)=="1")}.getOrNull()else null}}
 LaunchedEffect(refresh){runCatching { EventNotifications.sync(context,prefs.getString("personal_events","")?: "") }}
 fun dayKey(y:Int,m:Int,d:Int)="day_"+y+"_"+m+"_"+d
 fun adminConfigAt(y:Int,m:Int,d:Int):List<String>{
  val target=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
  val history=prefs.all.filterKeys{it.startsWith("admin_config_")}.mapNotNull{(key,value)->
   val date=key.removePrefix("admin_config_")
   val raw=value as? String ?: return@mapNotNull null
   if(date<=target) date to raw else null
  }
  val raw=history.maxByOrNull{it.first}?.second ?: if(prefs.all.keys.none{it.startsWith("admin_config_")}) listOf(prefs.getString("admin_days","")?:"",prefs.getString("work_start","")?:"",prefs.getString("work_end","")?:"",if(prefs.getBoolean("alarm_enabled",false))"1" else "0",prefs.getString("alarm_time","")?:"",prefs.getString("admin_day_hours","")?:"").joinToString("~") else ""
  return raw.split("~")
 }
 fun adminHoursFor(day:String,config:List<String>):Pair<String,String>{
  val raw=config.getOrNull(5).orEmpty()
  val row=raw.split(";").firstOrNull{it.substringBefore("~")==day}
  if(row!=null){val p=row.split("~");return (p.getOrNull(1).orEmpty()) to (p.getOrNull(2).orEmpty())}
  if(raw.isBlank()) return config.getOrNull(1).orEmpty() to config.getOrNull(2).orEmpty()
  return "" to ""
 }
 fun setAdminHours(day:String,start:String,end:String){
  val rows=if(adminDayHoursText.isBlank() && (workStart.isNotBlank() || workEnd.isNotBlank())) adminDays.split(",").filter{it.isNotBlank()}.map{"$it~${enDigits(workStart)}~${enDigits(workEnd)}"}.toMutableList() else adminDayHoursText.split(";").filter{it.isNotBlank()}.toMutableList()
  rows.removeAll{it.substringBefore("~")==day}
  if(start.isNotBlank() || end.isNotBlank()) rows.add("$day~${enDigits(start)}~${enDigits(end)}")
  adminDayHoursText=rows.joinToString(";")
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
 Scaffold(topBar={TopAppBar(title={Text("تقویم کاری من",fontWeight=FontWeight.Bold)},actions={IconButton(onClick={year=t.first;month=t.second;yearView=false}){Icon(Icons.Outlined.Undo,contentDescription="بازگشت به امروز",modifier=Modifier.size(24.dp))};IconButton(onClick={showSettings=true}){Icon(Icons.Outlined.Settings,contentDescription="تنظیمات",modifier=Modifier.size(24.dp))}})}){p->
 Column(Modifier.fillMaxSize().padding(p).padding(10.dp).pointerInput(year,month,yearView){
 var drag=0f
 detectHorizontalDragGestures(onHorizontalDrag={_,amount->drag+=amount},onDragEnd={
  if(drag > 70f){
   if(yearView){if(year<1433)year++}else if(year<1433||month<11){if(month==11){month=0;year++}else month++}
  }else if(drag < -70f){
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
     Card(Modifier.fillMaxWidth().height(90.dp).clickable{month=months.indexOf(monthName);yearView=false},shape=RoundedCornerShape(3.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFF0F4F7))){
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

  Row(Modifier.fillMaxWidth()){
   week.forEach{dayName->Box(Modifier.weight(1f),contentAlignment=Alignment.Center){Text(dayName,fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary)}}
  }
  LazyVerticalGrid(columns=GridCells.Fixed(7),modifier=Modifier.weight(1f)){
   items(days){d->if(d==0)Spacer(Modifier.height(78.dp))else{
    val k=dayKey(year,month,d);val data=saved[k].orEmpty()
    val weekday=pc(year,month,d).get(Calendar.DAY_OF_WEEK)
    val weekdayName=when(weekday){Calendar.SUNDAY->"یکشنبه";Calendar.MONDAY->"دوشنبه";Calendar.TUESDAY->"سه‌شنبه";Calendar.WEDNESDAY->"چهارشنبه";Calendar.THURSDAY->"پنجشنبه";Calendar.FRIDAY->"جمعه";else->"شنبه"}
    val dayMode=modeAt(year,month,d)
    val dateKey=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,d)
    val adminConfig=adminConfigAt(year,month,d)
    val dayAdminDays=adminConfig.getOrNull(0).orEmpty()
    val officialHoliday=isIranOfficialHoliday(year,month,d)
    val weeklyOff=dayMode=="اداری" && !dayAdminDays.split(",").map{it.trim()}.contains(weekdayName)
     val organizationHoliday=data.substringBefore("|")=="تعطیلی سازمانی"
     val selectedWeeklyOff=weekdayName in weeklyOffDays
     val holidayMark=officialHoliday || organizationHoliday || selectedWeeklyOff
     val holiday=holidayMark || weeklyOff
    val exceptionLabel=data.substringBefore("|")
    val dateIsAdminHoliday=dayMode=="اداری" && (weekdayName !in dayAdminDays.split(",").map{it.trim()} || officialHoliday || organizationHoliday || adminHolidays.split(",").map{enDigits(it.trim())}.contains(dateKey) || selectedWeeklyOff)
    val label=if(dayMode=="شیفتی")stageInfoAt(year,month,d)?.name.orEmpty() else if(dayMode=="اداری")if(dateIsAdminHoliday)"تعطیل" else "روزکاری" else ""
    val current=year==t.first&&month==t.second&&d==t.third
    val stageColor=stageInfoAt(year,month,d)?.colorHex?.let{runCatching{Color(android.graphics.Color.parseColor(it))}.getOrNull()}?:Color(0xFFF0F4F7)
    Card(Modifier.padding(3.dp).height(78.dp).fillMaxWidth().clickable{
     selected=d
     val parts=data.split("|")
     ex=parts.getOrNull(0).orEmpty()
     note=parts.getOrNull(1).orEmpty()
     val defaultStage=if(dayMode=="شیفتی")stageInfoAt(year,month,d) else null
     val defaultAdmin=if(dayMode=="اداری")adminConfigAt(year,month,d) else emptyList()
     val defaultAdminHours=adminHoursFor(weekdayName,defaultAdmin)
     dayStart=parts.getOrNull(2).orEmpty().let{if(it=="NONE")"NONE" else it.ifBlank{defaultStage?.startTime.orEmpty().ifBlank{defaultAdminHours.first}}}
     dayEnd=parts.getOrNull(3).orEmpty().let{if(it=="NONE")"NONE" else it.ifBlank{defaultStage?.endTime.orEmpty().ifBlank{defaultAdminHours.second}}}
     dayAlarmMode=parts.getOrNull(4)?.takeIf{it in listOf("پیش‌فرض","روشن","خاموش")} ?: "پیش‌فرض"
     dayAlarmTime=parts.getOrNull(5).orEmpty()
    },shape=RoundedCornerShape(3.dp),colors=CardDefaults.cardColors(containerColor=if(dayMode=="شیفتی")stageColor else if(holidayMark)Color(0xFFFFEEEE)else Color(0xFFF0F4F7)),border=if(data.isNotBlank())BorderStroke(1.dp,Color.Red)else null){
     Box(Modifier.fillMaxSize().padding(4.dp)){
      if(personalEvents.any{it.day.coerceAtMost(count)==d && (!it.completed || year<t.first || (year==t.first && (month<t.second || (month==t.second && d<=t.third)))) && (it.kind=="ماهانه" || ((it.kind=="سالانه" || it.kind=="یک‌بار") && it.month==month+1 && (it.kind!="یک‌بار" || it.year==year)))}) Text("●",Modifier.align(Alignment.TopEnd),color=Color(0xFF1976D2),style=MaterialTheme.typography.titleSmall)
      Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
       Box(Modifier.size(30.dp).then(if(current)Modifier.border(1.5.dp,MaterialTheme.colorScheme.primary,CircleShape)else Modifier),contentAlignment=Alignment.Center){
        Text(fa(d),fontWeight=if(current)FontWeight.ExtraBold else FontWeight.Medium,color=if(holidayMark)Color.Red else Color.Black)
       }
       if(label.isNotBlank()) Text(label,style=MaterialTheme.typography.labelSmall,fontWeight=FontWeight.Medium,maxLines=1)
       if(exceptionLabel.isNotBlank()) Text(exceptionLabel,style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.Bold,maxLines=1,color=Color(0xFF9B3A24))
      }
     }
    }
   }}
  }
  }
  Text("حالت برنامه: "+if(mode.isBlank())"انتخاب‌نشده" else mode,Modifier.align(Alignment.CenterHorizontally),color=MaterialTheme.colorScheme.primary)
 }
}

if(showResetConfirm) AlertDialog(
 onDismissRequest={showResetConfirm=false},
 title={Text("پاک‌سازی و شروع مجدد؟")},
 text={Text("تمام تنظیمات و برنامه‌های کاری، تاریخچه تغییر حالت و استثناهای روزانه پاک می‌شوند. رویدادهای شخصی حذف نمی‌شوند. این کار قابل بازگشت نیست.")},
 confirmButton={TextButton(onClick={
  val editor=prefs.edit()
  prefs.all.keys.filter{key->key.startsWith("day_") || key.startsWith("mode_date_") || key.startsWith("cycle_") || key.startsWith("admin_config_")}.forEach{editor.remove(it)}
  listOf("mode","mode_initial","stages","ay","am","ad","alarm_enabled","alarm_time","work_start","work_end","admin_days","admin_holidays","admin_day_hours","weekly_off_days","custom_exception_types","coworkers","member_plans","member_ay","member_am","member_ad","onboarding_complete").forEach{editor.remove(it)}
  editor.apply()
  runCatching{WorkAlarm.cancel(context)}
  mode=""
  stages=listOf(Stage("",1))
  ay=0;am=-1;ad=0
  anchorYearInput="";anchorMonthInput="";anchorDayInput=""
  alarmEnabled=false;alarmTime=""
  workStart="";workEnd=""
  adminDays="";adminHolidays="";adminDayHoursText="";weeklyOffDays=emptyList()
  coworkerNames="";memberPlansText="";memberAnchorYear="";memberAnchorMonth="";memberAnchorDay=""
  customExceptionTypes=emptyList()
  refresh++
  showResetConfirm=false
  showSettings=false
  settingsPage="home"
  showModeChoice=true
 }){Text("پاک‌سازی و شروع مجدد",color=Color.Red)}},
 dismissButton={TextButton(onClick={showResetConfirm=false}){Text("انصراف")}}
)
if(deleteStageIndex>=0) AlertDialog(
 onDismissRequest={deleteStageIndex=-1},
 title={Text("حذف شیفت؟")},
 text={Text("این شیفت حذف شود؟ تغییرات پس از ذخیره اعمال می‌شود.")},
 confirmButton={TextButton(onClick={if(stages.size>1)stages=stages.toMutableList().also{it.removeAt(deleteStageIndex)};expandedStageIndex=-1;deleteStageIndex=-1}){Text("تأیید")}},
 dismissButton={TextButton(onClick={deleteStageIndex=-1}){Text("انصراف")}}
)
if(completeEventIndex>=0 && completeEventIndex in personalEvents.indices) AlertDialog(
 onDismissRequest={completeEventIndex=-1},
 title={Text("اتمام رویداد؟")},
 text={Text("تکرارهای آینده متوقف شوند؟ سوابق قبلی باقی می‌مانند.")},
 confirmButton={TextButton(onClick={
  val updated=personalEvents.toMutableList().also{it[completeEventIndex]=it[completeEventIndex].copy(completed=true)}
  prefs.edit().putString("personal_events",updated.joinToString(";"){listOf(it.title,it.kind,it.year.toString(),it.month.toString(),it.day.toString(),if(it.notify)"1" else "0",it.offsets,it.time,if(it.completed)"1" else "0").joinToString("~")}).apply()
  refresh++;completeEventIndex=-1
 }){Text("تأیید")}},
 dismissButton={TextButton(onClick={completeEventIndex=-1}){Text("انصراف")}}
)
if(deleteEventIndex>=0 && deleteEventIndex in personalEvents.indices) AlertDialog(
 onDismissRequest={deleteEventIndex=-1},
 title={Text("حذف رویداد؟")},
 text={Text("این رویداد و یادآوری‌های آن حذف شوند؟")},
 confirmButton={TextButton(onClick={
  val updated=personalEvents.toMutableList().also{it.removeAt(deleteEventIndex)}
  prefs.edit().putString("personal_events",updated.joinToString(";"){listOf(it.title,it.kind,it.year.toString(),it.month.toString(),it.day.toString(),if(it.notify)"1" else "0",it.offsets,it.time,if(it.completed)"1" else "0").joinToString("~")}).apply()
  refresh++;deleteEventIndex=-1
 }){Text("تأیید")}},
 dismissButton={TextButton(onClick={deleteEventIndex=-1}){Text("انصراف")}}
)
if(showEvents) AlertDialog(
 onDismissRequest={showEvents=false},
 title={Text("مناسبت‌های شخصی")},
 text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text("مناسبت سالانه مثل تولد و سالگرد ازدواج یا ماهانه مثل سررسید وام و قسط ثبت کن.")
  OutlinedTextField(eventTitle,{eventTitle=it},label={Text("عنوان مناسبت")},singleLine=true)
  Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
   FilterChip(selected=eventKind=="یک‌بار",onClick={eventKind="یک‌بار"},label={Text("یک‌بار")})
   FilterChip(selected=eventKind=="سالانه",onClick={eventKind="سالانه"},label={Text("سالانه")})
   FilterChip(selected=eventKind=="ماهانه",onClick={eventKind="ماهانه"},label={Text("ماهانه")})
  }
  val eventMonthNumber=((enDigits(eventMonth).toIntOrNull()?:1)-1).coerceIn(0,11)
  val eventYearNumber=enDigits(eventYear).toIntOrNull()?.coerceIn(1403,1433)?:t.first
  val eventMaxDay=if(eventKind=="ماهانه")31 else pc(eventYearNumber,eventMonthNumber,1).getActualMaximum(Calendar.DAY_OF_MONTH)
  CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){
   Row(horizontalArrangement=Arrangement.spacedBy(6.dp),modifier=Modifier.fillMaxWidth()){
    if(eventKind=="یک‌بار") NumberPicker(eventYearNumber,1403..1433,"سال",{eventYear=it.toString();eventDay=enDigits(eventDay).toIntOrNull()?.coerceAtMost(pc(it,eventMonthNumber,1).getActualMaximum(Calendar.DAY_OF_MONTH))?.toString()?: "1"},Modifier.weight(1f))
    if(eventKind!="ماهانه") NumberPicker(eventMonthNumber+1,1..12,"ماه",{eventMonth=it.toString();val y=enDigits(eventYear).toIntOrNull()?:t.first;eventDay=enDigits(eventDay).toIntOrNull()?.coerceAtMost(pc(y,it-1,1).getActualMaximum(Calendar.DAY_OF_MONTH))?.toString()?: "1"},Modifier.weight(1f))
    NumberPicker(enDigits(eventDay).toIntOrNull()?.coerceIn(1,eventMaxDay)?:1,1..eventMaxDay,if(eventKind=="ماهانه")"روز هر ماه" else "روز",{eventDay=it.toString()},Modifier.weight(1f))
   }
  }
  Divider()
  Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=eventNotify,onCheckedChange={eventNotify=it});Text("برای این مناسبت نوتیفیکیشن بده")}
  if(eventNotify){
   Text("زمان‌های یادآوری (می‌توانی چند مورد را انتخاب کنی)")
   Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
    FilterChip(selected=eventReminder3,onClick={eventReminder3=!eventReminder3},label={Text("۳ روز قبل")})
    FilterChip(selected=eventReminder1,onClick={eventReminder1=!eventReminder1},label={Text("۱ روز قبل")})
    FilterChip(selected=eventReminder0,onClick={eventReminder0=!eventReminder0},label={Text("روز مناسبت")})
   }
   ClockPicker(eventReminderTime,"ساعت یادآوری",{eventReminderTime=it})
  }
  Button(onClick={
   val d=enDigits(eventDay).toIntOrNull()?:0
   val m=enDigits(eventMonth).toIntOrNull()?:1
   val y=enDigits(eventYear).toIntOrNull()?:t.first
   if(eventTitle.isNotBlank() && d in 1..31 && (eventKind=="ماهانه" || m in 1..12) && (eventKind!="یک‌بار" || y in 1403..1433)){
    val clean=eventTitle.replace("~"," ").replace(";"," ")
    val offsets=listOf(if(eventReminder3)"3" else "",if(eventReminder1)"1" else "",if(eventReminder0)"0" else "").filter{it.isNotBlank()}.joinToString(",")
    val validTime=eventReminderTime.matches(Regex("\\d{2}:\\d{2}")) && (eventReminderTime.substringBefore(":").toIntOrNull()?.let{it in 0..23} == true) && (eventReminderTime.substringAfter(":").toIntOrNull()?.let{it in 0..59} == true)
    if(eventNotify && (offsets.isBlank() || !validTime)) return@Button
    val item=PersonalEvent(clean,eventKind,if(eventKind=="یک‌بار")y else 0,if(eventKind=="ماهانه")0 else m,d,eventNotify,offsets,if(validTime)enDigits(eventReminderTime) else "09:00",personalEvents.getOrNull(editingEventIndex)?.completed==true)
    val updated=if(editingEventIndex in personalEvents.indices) personalEvents.toMutableList().also{it[editingEventIndex]=item} else personalEvents+item
    prefs.edit().putString("personal_events",updated.joinToString(";"){listOf(it.title,it.kind,it.year.toString(),it.month.toString(),it.day.toString(),if(it.notify)"1" else "0",it.offsets,it.time,if(it.completed)"1" else "0").joinToString("~")}).apply()
    if(eventNotify) requestExactAlarmAccess(context)
    if(eventNotify && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),992)
    refresh++;eventTitle="";eventDay="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";editingEventIndex=-1
   }
  },modifier=Modifier.fillMaxWidth()){Text(if(editingEventIndex>=0)"ذخیره تغییرات" else "ثبت مناسبت")}
  Divider()
  personalEvents.forEachIndexed{index,item->
   Row(verticalAlignment=Alignment.CenterVertically){
    Text(item.title+" ـ "+item.kind+" ـ "+(if(item.kind=="ماهانه")"روز "+fa(item.day)+" هر ماه" else fa(item.day)+" "+months[item.month-1]+if(item.kind=="یک‌بار")" "+fa(item.year) else "")+if(item.completed)" ـ اتمام‌یافته" else "",Modifier.weight(1f),style=MaterialTheme.typography.bodySmall)
    TextButton(onClick={
     editingEventIndex=index
     eventTitle=item.title
     eventKind=item.kind
     eventMonth=if(item.month in 1..12)item.month.toString() else (t.second+1).toString()
     eventYear=if(item.year in 1403..1433)item.year.toString() else t.first.toString()
     eventDay=item.day.toString()
     eventNotify=item.notify
     eventReminder3=item.offsets.split(",").contains("3")
     eventReminder1=item.offsets.split(",").contains("1")
     eventReminder0=item.offsets.split(",").contains("0")
     eventReminderTime=item.time
    }){Text("ویرایش")}
    if(item.kind!="یک‌بار" && !item.completed) TextButton(onClick={completeEventIndex=index}){Text("اتمام")}
    TextButton(onClick={deleteEventIndex=index}){Text("حذف")}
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
if(selected>0)AlertDialog(onDismissRequest={selected=0},title={Text("جزئیات "+fa(selected)+" "+months[month])},text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
 val selectedMode=modeAt(year,month,selected)
 val selectedStage=if(selectedMode=="شیفتی")stageInfoAt(year,month,selected) else null
 val selectedAdminConfig=adminConfigAt(year,month,selected)
 val selectedAdminDays=selectedAdminConfig.getOrNull(0).orEmpty().split(",").map{it.trim()}
 val selectedWeekday=when(pc(year,month,selected).get(Calendar.DAY_OF_WEEK)){Calendar.SUNDAY->"یکشنبه";Calendar.MONDAY->"دوشنبه";Calendar.TUESDAY->"سه‌شنبه";Calendar.WEDNESDAY->"چهارشنبه";Calendar.THURSDAY->"پنجشنبه";Calendar.FRIDAY->"جمعه";else->"شنبه"}
 val selectedDateKey=String.format(Locale.US,"%04d-%02d-%02d",year,month+1,selected)
 val selectedHoliday=adminHolidays.split(",").map{enDigits(it.trim())}.contains(selectedDateKey) || (selectedMode=="اداری" && (selectedWeekday !in selectedAdminDays || selectedWeekday in weeklyOffDays)) || isIranOfficialHoliday(year,month,selected) || ex=="تعطیلی سازمانی"
 val holidayReasons=listOfNotNull(if(isIranOfficialHoliday(year,month,selected))"تعطیلی رسمی تقویمی" else null,if(ex=="تعطیلی سازمانی")"تعطیلی سازمانی" else null,if(adminHolidays.split(",").map{enDigits(it.trim())}.contains(selectedDateKey))"تعطیلی ثبت‌شده" else null)
 if(holidayReasons.isNotEmpty()) Text("تعطیلی: "+holidayReasons.joinToString("، "),color=Color.Red,fontWeight=FontWeight.SemiBold)
 val defaultStatus=when(selectedMode){"شیفتی"->selectedStage?.name?:"تنظیم‌نشده";"اداری"->if(selectedAdminDays.none{it.isNotBlank()})"تنظیم‌نشده" else if(selectedHoliday)"تعطیل" else "روزکاری";else->"تنظیم‌نشده"}
 Text("وضعیت پیش‌فرض: "+defaultStatus)
 selectedStage?.subtitle?.takeIf{it.isNotBlank()}?.let{Text("توضیحات: "+it)}
 val selectedAdminHours=adminHoursFor(selectedWeekday,selectedAdminConfig)
 val effectiveStart=if(dayStart=="NONE")"" else dayStart.ifBlank{if(selectedMode=="شیفتی")selectedStage?.startTime.orEmpty() else selectedAdminHours.first}
 val effectiveEnd=if(dayEnd=="NONE")"" else dayEnd.ifBlank{if(selectedMode=="شیفتی")selectedStage?.endTime.orEmpty() else selectedAdminHours.second}
 if(selectedStage?.name!="استراحت" && effectiveStart.isNotBlank() && effectiveEnd.isNotBlank()) Text("ساعت حضور: "+effectiveStart+" تا "+effectiveEnd)
 val dayEvents=personalEvents.filter{it.day.coerceAtMost(pc(year,month,1).getActualMaximum(Calendar.DAY_OF_MONTH))==selected && (!it.completed || year<t.first || (year==t.first && (month<t.second || selected<=t.third))) && (it.kind=="ماهانه" || ((it.kind=="سالانه" || it.kind=="یک‌بار") && it.month==month+1 && (it.kind!="یک‌بار" || it.year==year)))}
 if(dayEvents.isNotEmpty()){Text("مناسبت‌های این روز",fontWeight=FontWeight.Bold);dayEvents.forEach{Text("• "+it.title+" ("+it.kind+")",color=Color(0xFF8A4B9D))}}
 Text("نوع استثنا")
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()){
  FilterChip(selected=ex=="تعطیلی سازمانی",onClick={ex=if(ex=="تعطیلی سازمانی")"" else "تعطیلی سازمانی"},label={Text("تعطیلی سازمانی",maxLines=1,softWrap=false)},modifier=Modifier.weight(0.8f).height(56.dp))
  OutlinedTextField(ex.takeIf{it!="تعطیلی سازمانی"}?:"",{if(ex!="تعطیلی سازمانی")ex=it},label={Text("نوع دلخواه / ویرایش استثنا",maxLines=1,softWrap=false,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center)},singleLine=true,modifier=Modifier.weight(1.2f).height(56.dp))
 }
 OutlinedTextField(note,{note=it},label={Text("یادداشت")},minLines=2)
 if(ex.isNotBlank() || dayStart.isNotBlank() || dayEnd.isNotBlank() || dayAlarmMode!="پیش‌فرض"){
  Text("ساعت حضور این روز (اختیاری)")
  CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){
   Row(horizontalArrangement=Arrangement.spacedBy(16.dp),modifier=Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
    TextButton(onClick={dayStart="NONE";dayEnd="NONE"},contentPadding=PaddingValues(horizontal=3.dp)){Text("×",color=Color.Red,style=MaterialTheme.typography.titleMedium)}
    ClockPicker(dayStart.takeUnless{it=="NONE"}.orEmpty(),"ساعت شروع حضور",{dayStart=it},Modifier.weight(1f))
    ClockPicker(dayEnd.takeUnless{it=="NONE"}.orEmpty(),"ساعت پایان حضور",{dayEnd=it},Modifier.weight(1f))
   }
  }
  Text("وضعیت آلارم این روز")
  Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
   listOf("پیش‌فرض","روشن","خاموش").forEach{v->FilterChip(selected=dayAlarmMode==v,onClick={dayAlarmMode=v},label={Text(v)})}
  }
  if(dayAlarmMode=="روشن") ClockPicker(dayAlarmTime,"ساعت آلارم",{dayAlarmTime=it})
 }
}},confirmButton={TextButton(onClick={val validOverride=dayAlarmMode!="روشن" || validClock(dayAlarmTime)
 val validHours=(dayStart.isBlank() || dayStart=="NONE" || validClock(dayStart)) && (dayEnd.isBlank() || dayEnd=="NONE" || validClock(dayEnd))
 if(!validOverride || !validHours){android.widget.Toast.makeText(context,"ساعت‌ها را با قالب HH:mm وارد کن.",android.widget.Toast.LENGTH_LONG).show();return@TextButton}
 val value=listOf(ex.replace("|"," "),note.replace("|"," "),if(dayStart=="NONE")"NONE" else enDigits(dayStart),if(dayEnd=="NONE")"NONE" else enDigits(dayEnd),dayAlarmMode,enDigits(dayAlarmTime)).joinToString("|")
 val builtIn=listOf("مرخصی","ماموریت","مرخصی ساعتی","اضافه‌کاری","سایر")
 if(ex.isNotBlank() && ex !in builtIn && ex !in customExceptionTypes){
  customExceptionTypes=customExceptionTypes+ex
  prefs.edit().putString("custom_exception_types",customExceptionTypes.joinToString("~")).apply()
 }
 if(dayAlarmMode=="روشن") requestExactAlarmAccess(context)
 if(dayAlarmMode=="روشن" && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),994)
 prefs.edit().putString(dayKey(year,month,selected),if(ex.isBlank()&&note.isBlank()&&dayStart.isBlank()&&dayEnd.isBlank()&&dayAlarmMode=="پیش‌فرض")"" else value).apply();refresh++;runCatching { WorkAlarm.scheduleNext(context) };selected=0}){Text("ذخیره")}},dismissButton={TextButton(onClick={prefs.edit().remove(dayKey(year,month,selected)).apply();refresh++;runCatching { WorkAlarm.scheduleNext(context) };selected=0}){Text("بازگشت به پیش‌فرض")}})
if(showSettings) Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){ Column(Modifier.fillMaxSize().padding(16.dp)){ Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){ Row(verticalAlignment=Alignment.CenterVertically){ if(settingsPage!="home") TextButton(onClick={settingsPage="home"}){Text("بازگشت")}; Text(if(settingsPage=="home")"تنظیمات" else "تنظیمات کاری",fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleLarge) }; TextButton(onClick={showSettings=false;settingsPage="home";mode=prefs.getString("mode",mode)?:mode}){Text("بستن")} }; Divider(); Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
 if(settingsPage=="home"){
  Text("بخش موردنظر را انتخاب کن.",style=MaterialTheme.typography.bodyMedium)
  SettingsTile("تنظیمات برنامه کاری",if(mode=="اداری")"ساعت کار، روزهای کاری و تعطیلات" else "چرخه، ساعت و آلارم شیفت‌ها"){settingsPage="work"}
  SettingsTile("رویدادهای شخصی","ثبت و مدیریت مناسبت‌ها و یادآورها"){showSettings=false;settingsPage="home";editingEventIndex=-1;eventTitle="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";showEvents=true}
  SettingsTile("پاک‌سازی و شروع مجدد","حذف برنامه کاری و تنظیمات آن"){showResetConfirm=true}
  }else if(settingsPage=="work"){
 Text("نوع برنامه کاری")

 Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("شیفتی","اداری").forEach{s->FilterChip(selected=mode==s,onClick={mode=s},label={Text(s)})}}
 TextButton(onClick={showSettings=false;editingEventIndex=-1;eventTitle="";eventNotify=false;eventReminder1=false;eventReminder3=false;eventReminder0=false;eventReminderTime="";showEvents=true}){Text("رویدادهای شخصی")}
 Divider()
 if(mode=="اداری"){
 Text("آلارم روزانه")
 Row(verticalAlignment=Alignment.CenterVertically){
  Checkbox(checked=alarmEnabled,onCheckedChange={enabled->
   alarmEnabled=enabled
   prefs.edit().putBoolean("alarm_enabled",enabled).putString("alarm_time",alarmTime).apply()
   if(enabled && alarmTime.matches(Regex("\\d{2}:\\d{2}"))){
    if(android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),991)
    try{WorkAlarm.scheduleNext(context)}catch(_:Exception){android.widget.Toast.makeText(context,"مجوز آلارم دقیق را از تنظیمات اندروید فعال کن.",android.widget.Toast.LENGTH_LONG).show()}
   }else WorkAlarm.cancel(context)
  })
  Text("فعال باشد")
 }
 ClockPicker(alarmTime,"ساعت آلارم",{alarmTime=it})
 }
 Text("تعطیلی هفتگی برای نمایش تقویم و برنامه‌ریزی اضافه‌کاری")
 val weekdaysForOff=listOf("شنبه","یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه")
 Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
  weekdaysForOff.chunked(4).forEach{group->Row(horizontalArrangement=Arrangement.spacedBy(3.dp),modifier=Modifier.fillMaxWidth()){group.forEach{day->FilterChip(selected=day in weeklyOffDays,onClick={weeklyOffDays=if(day in weeklyOffDays)weeklyOffDays-day else weeklyOffDays+day},label={Text(day,style=MaterialTheme.typography.labelSmall)})}}}
 }
 if(mode=="اداری"){
  Text("روزهای کاری و ساعت مستقل هر روز")
  val weekdays=listOf("شنبه","یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه")
  val chosenDays=adminDays.split(",").filter{it.isNotBlank()}
  Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
   weekdays.forEach{day->
    val isWorkday=chosenDays.contains(day)
    val oldConfig=listOf("",workStart,workEnd,"","",adminDayHoursText)
    val hours=adminHoursFor(day,oldConfig)
    Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(4.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceVariant)){
     Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
      Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()){
       Checkbox(checked=isWorkday,onCheckedChange={checked->
        adminDays=if(checked)(chosenDays+day).distinct().joinToString(",") else chosenDays.filter{it!=day}.joinToString(",")
       })
       Text(day,fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
       if(isWorkday) TextButton(onClick={setAdminHours(day,"","")},contentPadding=PaddingValues(horizontal=8.dp)){Text("×",color=Color.Red,style=MaterialTheme.typography.titleMedium)}
       else Text("غیرکاری",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
      }
      if(isWorkday){
       CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){
        Row(horizontalArrangement=Arrangement.spacedBy(16.dp),modifier=Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
         ClockPicker(hours.first,"ساعت شروع",{setAdminHours(day,it,hours.second)},Modifier.weight(1f))
         ClockPicker(hours.second,"ساعت پایان",{setAdminHours(day,hours.first,it)},Modifier.weight(1f))
        }
       }
      }
     }
    }
   }
  }
  }
 if(mode=="اداری"){
  Text("تعطیلات رسمی از تقویم نمایش داده می‌شوند. تعطیلی سازمانی را از کاشی همان روز ثبت کن.")
 }
 if(mode=="شیفتی"){
  Text("مراحل چرخه و تعداد روز")
  stages.forEachIndexed{i,s->
   Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Rtl){
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.fillMaxWidth()){
     OutlinedTextField(s.name,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(name=v.replace(","," ").replace(";"," "))}},Modifier.weight(2f).height(68.dp).defaultMinSize(minHeight=68.dp),label={Text("نام شیفت",maxLines=1,softWrap=false,modifier=Modifier.fillMaxWidth(),textAlign=TextAlign.Center)},singleLine=true)
     NumberPicker(s.days.coerceIn(1,365),1..365,"روز",{n->stages=stages.toMutableList().also{it[i]=it[i].copy(days=n)}},Modifier.weight(1f).height(68.dp))
     IconButton(onClick={expandedStageIndex=if(expandedStageIndex==i)-1 else i},modifier=Modifier.size(44.dp)){Icon(Icons.Outlined.Settings,contentDescription="تنظیمات شیفت",modifier=Modifier.size(22.dp))}
     TextButton(onClick={if(stages.size>1)deleteStageIndex=i},modifier=Modifier.size(44.dp)){Text("×",color=Color.Red,style=MaterialTheme.typography.titleMedium)}
    }
    }
    if(expandedStageIndex==i){
     CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){
     Row(horizontalArrangement=Arrangement.spacedBy(16.dp),modifier=Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
      TextButton(onClick={stages=stages.toMutableList().also{it[i]=it[i].copy(startTime="",endTime="")}},contentPadding=PaddingValues(horizontal=3.dp)){Text("×",color=Color.Red,style=MaterialTheme.typography.titleMedium)}
      ClockPicker(s.startTime,"ساعت شروع",{v->stages=stages.toMutableList().also{it[i]=it[i].copy(startTime=v)}},Modifier.weight(1f))
      ClockPicker(s.endTime,"ساعت پایان",{v->stages=stages.toMutableList().also{it[i]=it[i].copy(endTime=v)}},Modifier.weight(1f))
     }
     }
     Row(verticalAlignment=Alignment.CenterVertically){
      Checkbox(checked=s.alarmEnabled,onCheckedChange={v->stages=stages.toMutableList().also{it[i]=it[i].copy(alarmEnabled=v)}})
      Text("آلارم این مرحله")
      if(s.alarmEnabled) ClockPicker(s.alarmTime,"زمان آلارم",{v->stages=stages.toMutableList().also{it[i]=it[i].copy(alarmTime=v)}},Modifier.fillMaxWidth(0.5f))
     }
    OutlinedTextField(s.subtitle,{v->stages=stages.toMutableList().also{it[i]=it[i].copy(subtitle=v)}},Modifier.fillMaxWidth(),label={Text("توضیح کوتاه (اختیاری)")},singleLine=true)
    Text("رنگ کاشی")
    Row(horizontalArrangement=Arrangement.spacedBy(9.dp),verticalAlignment=Alignment.CenterVertically){
     listOf("#F0F4F7","#DCEAF4","#E8F5E9","#FFF3E0","#F3E5F5","#E3F2FD","#FFEBEE").forEach{hex->
      val chosen=s.colorHex.equals(hex,ignoreCase=true)
      Card(
       Modifier.size(36.dp).clickable{stages=stages.toMutableList().also{it[i]=it[i].copy(colorHex=hex)}},
       shape=RoundedCornerShape(4.dp),
       border=if(chosen) BorderStroke(3.dp,MaterialTheme.colorScheme.primary) else BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant),
       colors=CardDefaults.cardColors(containerColor=Color(android.graphics.Color.parseColor(hex)))
      ){if(chosen) Box(Modifier.fillMaxSize().padding(3.dp).border(1.dp,MaterialTheme.colorScheme.primary,RoundedCornerShape(2.dp)))}
     }
    }
    }
    Divider()
   }
  }
  TextButton(onClick={stages=stages+Stage("",1);expandedStageIndex=stages.lastIndex}){Text("+ افزودن شیفت")}
  Text("تاریخ شروع برنامه")
  CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){NumberPicker(anchorYearInput.toIntOrNull()?.coerceIn(1403,1433)?:t.first,1403..1433,"سال",{anchorYearInput=it.toString();ay=it},Modifier.weight(1f));NumberPicker(anchorMonthInput.toIntOrNull()?.coerceIn(1,12)?:1,1..12,"ماه",{anchorMonthInput=it.toString();am=it-1},Modifier.weight(1f));NumberPicker(anchorDayInput.toIntOrNull()?.coerceIn(1,31)?:1,1..31,"روز",{anchorDayInput=it.toString();ad=it},Modifier.weight(1f))}}
  Text("شیفت فعال در تاریخ شروع")
  Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
   stages.forEachIndexed{i,stage->FilterChip(selected=anchorStageIndex==i,onClick={anchorStageIndex=i},label={Text(stage.name.ifBlank{"شیفت "+fa(i+1)})})}
  }
 }
  if(mode=="اداری"){
   Text("اعمال تغییرات از این تاریخ به بعد (گذشته تغییر نمی‌کند)")
   CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr){Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){NumberPicker(applyY,1403..1433,"سال",{applyY=it;applyD=applyD.coerceAtMost(pc(it,applyM,1).getActualMaximum(Calendar.DAY_OF_MONTH))},Modifier.weight(1f));NumberPicker(applyM+1,1..12,"ماه",{applyM=it-1;applyD=applyD.coerceAtMost(pc(applyY,it-1,1).getActualMaximum(Calendar.DAY_OF_MONTH))},Modifier.weight(1f));NumberPicker(applyD.coerceIn(1,pc(applyY,applyM,1).getActualMaximum(Calendar.DAY_OF_MONTH)),1..pc(applyY,applyM,1).getActualMaximum(Calendar.DAY_OF_MONTH),"روز",{applyD=it},Modifier.weight(1f))}}
  }
}}; Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){ if(settingsPage=="work") TextButton(onClick={
 if(mode=="شیفتی" && (stages.isEmpty() || ay !in 1403..1433 || am !in 0..11 || ad !in 1..31)){
 android.widget.Toast.makeText(context,"مراحل شیفت و تاریخ شروع را کامل وارد کن.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="شیفتی" && stages.any{it.name.isNotBlank() && ((it.startTime.isNotBlank() && !validClock(it.startTime)) || (it.endTime.isNotBlank() && !validClock(it.endTime)) || (it.alarmEnabled && !validClock(it.alarmTime)))}){
 android.widget.Toast.makeText(context,"ساعت شروع و پایان هر مرحله کاری را وارد کن؛ در صورت فعال بودن آلارم، ساعت آن را هم بنویس.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="اداری" && adminDayHoursText.split(";").filter{it.isNotBlank()}.any{row->val p=row.split("~");(p.getOrNull(1).orEmpty().isNotBlank()&&!validClock(p[1]))||(p.getOrNull(2).orEmpty().isNotBlank()&&!validClock(p[2]))}){
 android.widget.Toast.makeText(context,"قالب ساعت یکی از روزها معتبر نیست.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 if(mode=="اداری" && adminDays.isBlank()){
 android.widget.Toast.makeText(context,"روزهای کاری اداری را وارد کن.",android.widget.Toast.LENGTH_LONG).show()
 return@TextButton
 }
 val effectiveY=if(mode=="شیفتی")ay else applyY
 val effectiveM=if(mode=="شیفتی")am else applyM
 val effectiveD=if(mode=="شیفتی")ad else applyD
 val effectiveDateKey=String.format(Locale.US,"%04d-%02d-%02d",effectiveY,effectiveM+1,effectiveD)
 val editor=prefs.edit()
 // Remove later schedule versions so the newly selected mode remains active from its start date onward.
 prefs.all.keys.filter{key->
  val prefix=when{key.startsWith("mode_date_")->"mode_date_";key.startsWith("cycle_")->"cycle_";key.startsWith("admin_config_")->"admin_config_";else->""}
  prefix.isNotEmpty() && key.removePrefix(prefix)>=effectiveDateKey
 }.forEach{editor.remove(it)}
 if(!prefs.contains("mode_initial") && mode.isNotBlank()) editor.putString("mode_initial",mode)
 editor.putString("mode_date_"+String.format(Locale.US,"%04d-%02d-%02d",effectiveY,effectiveM+1,effectiveD),mode)
 editor.putString("mode",mode)
 if(mode=="اداری") editor.putString("admin_config_"+String.format(Locale.US,"%04d-%02d-%02d",effectiveY,effectiveM+1,effectiveD),listOf(adminDays,"","",if(alarmEnabled && validClock(alarmTime))"1" else "0",enDigits(alarmTime),adminDayHoursText).joinToString("~"))
 if(mode=="شیفتی" && stages.isNotEmpty() && ay>=1403 && am in 0..11 && ad in 1..31) editor.putString("cycle_"+String.format(Locale.US,"%04d-%02d-%02d",effectiveY,effectiveM+1,effectiveD),ay.toString()+","+ (am+1)+","+ad+"|"+(stages.drop(anchorStageIndex.coerceIn(0,stages.lastIndex))+stages.take(anchorStageIndex.coerceIn(0,stages.lastIndex))).joinToString(";"){"${it.name.replace(","," ")},${it.days},${enDigits(it.startTime)},${enDigits(it.endTime)},${if(it.alarmEnabled)"1" else "0"},${enDigits(it.alarmTime)},${it.colorHex},${it.subtitle.replace(","," ").replace(";"," ")}"})
 if(ay>=1403 && am in 0..11 && ad in 1..31) editor.putInt("ay",ay).putInt("am",am).putInt("ad",ad)
 editor.putString("stages",stages.joinToString(";") { "${it.name.replace(","," ")},${it.days},${enDigits(it.startTime)},${enDigits(it.endTime)},${if(it.alarmEnabled)"1" else "0"},${enDigits(it.alarmTime)},${it.colorHex},${it.subtitle.replace(","," ").replace(";"," ")}" })
 .putString("alarm_time",enDigits(alarmTime)).putBoolean("alarm_enabled",mode=="اداری" && alarmEnabled && validClock(alarmTime))
 .putString("work_start","").putString("work_end","").putString("admin_day_hours",adminDayHoursText)
 .putString("weekly_off_days",weeklyOffDays.joinToString(","))
 .putString("coworkers",coworkerNames).putString("member_plans",memberPlansText).putInt("member_ay",if(memberAnchorValid)parsedMemberAy else 0).putInt("member_am",if(memberAnchorValid)parsedMemberAm else -1).putInt("member_ad",if(memberAnchorValid)parsedMemberAd else 0).putString("admin_days",adminDays).putString("admin_holidays",adminHolidays).apply()
 val wantsAlarm=(mode=="اداری" && alarmEnabled) || (mode=="شیفتی" && stages.any{it.alarmEnabled}) || prefs.all.any{(key,value)->key.startsWith("day_") && (value as? String)?.split("|")?.let{it.getOrNull(4)=="روشن"}==true}
 if(wantsAlarm) runCatching { requestExactAlarmAccess(context) }
 if(wantsAlarm && android.os.Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && context is Activity) ActivityCompat.requestPermissions(context,arrayOf(Manifest.permission.POST_NOTIFICATIONS),993)
 runCatching { WorkAlarm.scheduleNext(context) }
 editor.putBoolean("onboarding_complete",true).apply()
 refresh++
 showModeChoice=false
 showSettings=false
 settingsPage="home"
}){Text("ذخیره")} } } }
}
}
}
