package uk.sidehustle.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink=Color(0xFF0B1714)
private val Panel=Color(0xFF14231E)
private val Lime=Color(0xFFA3F56B)
private val Muted=Color(0xFF9BAAA2)
data class Idea(val title:String,val category:String,val range:String,val note:String)
private val ideas=listOf(
 Idea("Sell unused items","Reselling","£50–£300 / month","Start with items you own. Check completed-sale prices and fees before buying stock."),
 Idea("Local service gigs","Services","£100–£500 / month","Cleaning, garden help and small local jobs. Agree scope and payment first."),
 Idea("User research studies","Online","£20–£150 / month","Apply to reputable research panels. Invitations and earnings are not guaranteed."),
 Idea("Digital templates","Digital","£25–£250 / month","Create useful planners or spreadsheets; sales depend on demand and marketing."),
 Idea("Weekend event work","Flexible","£80–£400 / month","Look for verified employers and check travel costs, hours and pay terms."),
 Idea("Parking space rental","Property","Varies by area","Check lease, freeholder and insurer permission, then research local demand.")
)
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{App()}}}
@Composable fun App(){
 var tab by remember{mutableIntStateOf(0)}
 var search by remember{mutableStateOf("")}
 var filter by remember{mutableStateOf("All")}
 var saved by remember{mutableStateOf(setOf<String>())}
 var target by remember{mutableStateOf("300")}
 var hours by remember{mutableStateOf("5")}
 var earned by remember{mutableStateOf("0")}
 MaterialTheme(colorScheme=darkColorScheme(primary=Lime,background=Ink,surface=Panel,onSurface=Color.White,onBackground=Color.White)){
 Scaffold(containerColor=Ink,bottomBar={NavigationBar(containerColor=Panel){listOf("Discover","Calculator","Tracker","Saved").forEachIndexed{i,s->NavigationBarItem(selected=tab==i,onClick={tab=i},icon={Icon(when(i){0->Icons.Default.Explore;1->Icons.Default.Calculate;2->Icons.Default.ShowChart;else->Icons.Default.Bookmark},null)},label={Text(s,fontSize=10.sp)},colors=NavigationBarItemDefaults.colors(selectedIconColor=Ink,selectedTextColor=Lime,indicatorColor=Lime,unselectedIconColor=Muted,unselectedTextColor=Muted))}}}){pad->
 Column(Modifier.fillMaxSize().padding(pad).padding(horizontal=18.dp)){
 Row(Modifier.fillMaxWidth().padding(vertical=16.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("SIDEHUSTLE",color=Lime,fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=2.sp);Text("UK",fontSize=26.sp,fontWeight=FontWeight.Black)};Text("🇬🇧  UNITED KINGDOM",color=Muted,fontSize=10.sp)}
 when(tab){
 0->{
   Text("Make your spare hours count.",fontSize=28.sp,fontWeight=FontWeight.Bold,lineHeight=33.sp)
   Text("Practical ways to earn extra in the UK.",color=Muted,modifier=Modifier.padding(top=5.dp,bottom=12.dp))
   OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),placeholder={Text("Search opportunities…")},leadingIcon={Icon(Icons.Default.Search,null)},singleLine=true,shape=RoundedCornerShape(14.dp))
   Surface(color=Panel,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().padding(vertical=13.dp)){Column(Modifier.padding(16.dp)){Text("YOUR MONTHLY TARGET",color=Muted,fontSize=10.sp);Text("£300",color=Lime,fontSize=28.sp,fontWeight=FontWeight.Bold);Text("A planning goal, not a promise of earnings.",color=Muted,fontSize=11.sp)}}
   Text("Explore opportunities",fontSize=18.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(bottom=8.dp))
   Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("All","Reselling","Online","Services","Digital").forEach{FilterChip(selected=filter==it,onClick={filter=it},label={Text(it,fontSize=10.sp)})}}
   val shown=ideas.filter{(filter=="All"||it.category==filter)&&(search.isBlank()||it.title.contains(search,true)||it.note.contains(search,true))}
   LazyColumn(contentPadding=PaddingValues(top=10.dp,bottom=18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
    items(shown){idea->Surface(color=Panel,shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(15.dp)){Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(idea.category.uppercase(),color=Lime,fontSize=9.sp,fontWeight=FontWeight.Bold);Text(idea.title,fontSize=18.sp,fontWeight=FontWeight.Bold)};IconButton(onClick={saved=if(idea.title in saved)saved-idea.title else saved+idea.title}){Icon(if(idea.title in saved)Icons.Default.Bookmark else Icons.Default.BookmarkBorder,null,tint=Lime)}};Text(idea.range,color=Lime,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=5.dp));Text(idea.note,color=Muted,fontSize=12.sp,lineHeight=17.sp,modifier=Modifier.padding(top=6.dp))}}}
    item{Text("Earning ranges are indicative examples, not verified market averages. Check current demand, fees, tax and platform terms.",color=Muted,fontSize=10.sp)}
   }
  }
 1->Column(verticalArrangement=Arrangement.spacedBy(14.dp)){Text("Plan your target",fontSize=28.sp,fontWeight=FontWeight.Bold);Text("Work backwards from the extra income you want.",color=Muted);Surface(color=Panel,shape=RoundedCornerShape(18.dp)){Column(Modifier.padding(17.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("MONTHLY TARGET (£)",color=Muted,fontSize=10.sp);OutlinedTextField(target,{target=it.filter(Char::isDigit).take(5)},Modifier.fillMaxWidth(),singleLine=true);Text("HOURS PER WEEK",color=Muted,fontSize=10.sp);OutlinedTextField(hours,{hours=it.filter(Char::isDigit).take(2)},Modifier.fillMaxWidth(),singleLine=true);val h=hours.toDoubleOrNull()?:0.0;val t=target.toDoubleOrNull()?:0.0;val rate=if(h>0)t/(h*4.33)else 0.0;HorizontalDivider();Text("Required average",color=Muted);Text("£"+String.format("%.2f",rate)+" / hour",color=Lime,fontSize=28.sp,fontWeight=FontWeight.Bold);Text("Before costs and tax.",color=Muted,fontSize=11.sp)}};Text("Compare opportunities after travel, materials, platform fees and tax. This is a planning estimate, not take-home pay.",color=Muted,fontSize=12.sp)}
 2->Column(verticalArrangement=Arrangement.spacedBy(14.dp)){Text("Your progress",fontSize=28.sp,fontWeight=FontWeight.Bold);Text("Track what you actually bring in.",color=Muted);Surface(color=Panel,shape=RoundedCornerShape(18.dp)){Column(Modifier.padding(17.dp)){Text("RECORDED INCOME (£)",color=Muted,fontSize=10.sp);Text("£"+String.format("%.2f",earned.toDoubleOrNull()?:0.0),color=Lime,fontSize=30.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(vertical=8.dp));OutlinedTextField(earned,{earned=it.filter{c->c.isDigit()||c=='.'}.take(9)},Modifier.fillMaxWidth(),label={Text("Enter this month's income")});Text("Session-only tracker for now; data is not yet saved permanently.",color=Muted,fontSize=11.sp,modifier=Modifier.padding(top=9.dp))}}}
 else->Column(verticalArrangement=Arrangement.spacedBy(10.dp)){Text("Saved ideas",fontSize=28.sp,fontWeight=FontWeight.Bold);Text(if(saved.isEmpty())"Bookmark opportunities to build a shortlist." else saved.size.toString()+" saved opportunities",color=Muted);saved.forEach{Surface(color=Panel,shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth()){Text(it,Modifier.padding(16.dp),fontWeight=FontWeight.SemiBold)}}}
 }
 }
}}
}
