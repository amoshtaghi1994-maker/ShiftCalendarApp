package ir.moshtaghi.shiftcalendar

import android.icu.util.PersianCalendar
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale

private val week = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")
private fun fa(n:Int):String = n.toString().map { "۰۱۲۳۴۵۶۷۸۹"[it-'0'] }.joinToString("")
private fun pc(y:Int,m:Int,d:Int)=PersianCalendar(Locale("fa","IR")).apply { clear(); set(Calendar.YEAR,y); set(Calendar.MONTH,m); set(Calendar.DAY_OF_MONTH,d) }
private fun today():Triple<Int,Int,Int> { val c=PersianCalendar(Locale("fa","IR")); return Triple(c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)) }
private val months=listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
class MainActivity:ComponentActivity(){ override fun onCreate(savedInstanceState:Bundle?){ super.onCreate(savedInstanceState); setContent { CalendarApp() } } }
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CalendarApp(){
 val t=today(); var y by remember { mutableIntStateOf(t.first) }; var m by remember { mutableIntStateOf(t.second) }
 var mode by remember { mutableStateOf("شیفتی") }; var stages by remember { mutableStateOf(listOf("صبح","شب","استراحت")) }
 var chosen by remember { mutableIntStateOf(0) }; var exc by remember { mutableStateOf("") }; var memo by remember { mutableStateOf("") }; var settings by remember { mutableStateOf(false) }
 val ctx=androidx.compose.ui.platform.LocalContext.current; val prefs=remember { ctx.getSharedPreferences("calendar",0) }
 LaunchedEffect(Unit){ mode=prefs.getString("mode","شیفتی") ?: "شیفتی" }
 val count=pc(y,m,1).getActualMaximum(Calendar.DAY_OF_MONTH); val offset=(pc(y,m,1).get(Calendar.DAY_OF_WEEK)+5)%7
 MaterialTheme(colorScheme=lightColorScheme(primary=Color(0xFF245B80))) { CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
 Scaffold(topBar={TopAppBar(title={Text("تقویم کاری من",fontWeight=FontWeight.Bold)},actions={TextButton(onClick={settings=true}){Text("تنظیمات")}})}) { p-> Column(Modifier.fillMaxSize().padding(p).padding(10.dp)) {
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){ TextButton(onClick={if(m==0){m=11;y--}else m--}){Text("قبلی")}; Text(months[m]+" "+fa(y),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold); TextButton(onClick={if(m==11){m=0;y++}else m++}){Text("بعدی")} }
 Row(Modifier.fillMaxWidth()){week.forEach{Text(it,Modifier.weight(1f),fontWeight=FontWeight.Bold)} }
 val days=(0 until offset).map{0}+(1..count).toList()
 LazyVerticalGrid(columns=GridCells.Fixed(7),modifier=Modifier.weight(1f)){items(days){d-> if(d==0) Spacer(Modifier.height(78.dp)) else { val current=y==t.first&&m==t.second&&d==t.third; val label=if(mode=="شیفتی") stages[((y*372+m*31+d)%stages.size)] else "روزکاری"; Card(Modifier.padding(3.dp).height(78.dp).fillMaxWidth().clickable{chosen=d;exc="";memo=""},colors=CardDefaults.cardColors(containerColor=if(current) Color(0xFFDCEAF4) else Color(0xFFF0F2F4))){Column(Modifier.fillMaxSize().padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){Text(fa(d),fontWeight=if(current) FontWeight.ExtraBold else FontWeight.Medium);Text(label,style=MaterialTheme.typography.labelSmall)}} } } }
 Text("حالت برنامه: "+mode,Modifier.align(Alignment.CenterHorizontally),color=MaterialTheme.colorScheme.primary)
 } }
 if(chosen>0) AlertDialog(onDismissRequest={chosen=0},title={Text("روز "+fa(chosen))},text={Column{Text("وضعیت: "+(if(mode=="شیفتی") stages[((y*372+m*31+chosen)%stages.size)] else "روزکاری"));OutlinedTextField(exc,{exc=it},label={Text("استثنا")});OutlinedTextField(memo,{memo=it},label={Text("یادداشت")})}},confirmButton={TextButton(onClick={chosen=0}){Text("ذخیره")}},dismissButton={TextButton(onClick={chosen=0}){Text("بستن")}})
 if(settings) AlertDialog(onDismissRequest={settings=false},title={Text("تنظیمات")},text={Column{Text("نوع برنامه");Row{listOf("شیفتی","اداری").forEach{s->FilterChip(selected=mode==s,onClick={mode=s;prefs.edit().putString("mode",s).apply()},label={Text(s)})}};Text("مراحل چرخه");stages.forEachIndexed{i,s->Row(verticalAlignment=Alignment.CenterVertically){Text(s,Modifier.weight(1f));TextButton(onClick={stages=stages.toMutableList().also{it.removeAt(i)}.ifEmpty{listOf("صبح")}}){Text("حذف")}}};var newStage by remember{mutableStateOf("")};OutlinedTextField(newStage,{newStage=it},label={Text("مرحله جدید")});TextButton(onClick={if(newStage.isNotBlank()){stages=stages+newStage;newStage=""}}){Text("افزودن")}},confirmButton={TextButton(onClick={settings=false}){Text("تمام")}})
 } }
}
