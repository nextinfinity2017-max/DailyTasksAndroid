package com.example.dailytasks

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale

data class Task(var name: String, var done: Boolean)
data class Day(var date: String, var done: Boolean, val tasks: MutableList<Task>)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { DailyTasksApp(this) } }
    }
}

@Composable
fun DailyTasksApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("daily_tasks", Context.MODE_PRIVATE) }
    var fileUri by remember { mutableStateOf(prefs.getString("uri", null)?.let(Uri::parse)) }
    var days by remember { mutableStateOf(mutableListOf<Day>()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var newTask by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("برای شروع، فایل متنی برنامه را انتخاب یا ایجاد کن.") }

    fun readFile(uri: Uri) {
        try {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            days = parseDays(text)
            val today = jalaliToday()
            if (days.none { it.date == today }) {
                val yesterday = jalaliYesterday()
                val copied = days.firstOrNull { it.date == yesterday }?.tasks?.map { Task(it.name, false) }?.toMutableList() ?: mutableListOf()
                days.add(0, Day(today, false, copied))
                saveDays(context, uri, days)
            }
            days = days.sortedByDescending { dateKey(it.date) }.toMutableList()
            message = "فایل متنی متصل است."
        } catch (_: Exception) { message = "خواندن فایل ممکن نشد؛ دوباره فایل را انتخاب کن." }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
            fileUri = uri; prefs.edit().putString("uri", uri.toString()).apply(); readFile(uri)
        }
    }
    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            fileUri = uri; prefs.edit().putString("uri", uri.toString()).apply()
            days = mutableListOf(Day(jalaliToday(), false, mutableListOf()))
            saveDays(context, uri, days); message = "فایل ساخته شد."
        }
    }

    LaunchedEffect(fileUri) { fileUri?.let { readFile(it) } }

    fun persist() { fileUri?.let { saveDays(context, it, days) } }
    val current = days.firstOrNull { it.date == selected }

    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("مدیریت کارهای روزانه", fontSize = 23.sp)
            Spacer(Modifier.height(8.dp))
            Text(message, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openFile.launch(arrayOf("text/plain", "text/*")) }) { Text("انتخاب فایل TXT") }
                OutlinedButton(onClick = { createFile.launch("DailyTasks.txt") }) { Text("ساخت فایل TXT") }
            }
            Spacer(Modifier.height(12.dp))
            if (selected == null) {
                Text("روزها", fontSize = 19.sp)
                LazyColumn {
                    itemsIndexed(days, key = { _, d -> d.date }) { _, day ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(day.done, { day.done = it; persist(); days = days.toMutableList() })
                            Text(day.date, Modifier.weight(1f), fontSize = 18.sp)
                            TextButton(onClick = { selected = day.date }) { Text("کارها") }
                        }
                        HorizontalDivider()
                    }
                }
            } else if (current != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { selected = null; newTask = "" }) { Text("بازگشت") }
                    Text(current.date, fontSize = 20.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(value = newTask, onValueChange = { newTask = it }, modifier = Modifier.weight(1f).padding(8.dp), decorationBox = { inner -> if (newTask.isEmpty()) Text("نام کار جدید..."); inner() })
                    Button(onClick = { if (newTask.isNotBlank()) { current.tasks.add(Task(newTask.trim(), false)); newTask = ""; persist(); days = days.toMutableList() } }) { Text("افزودن") }
                }
                LazyColumn {
                    itemsIndexed(current.tasks) { index, task ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(task.done, { task.done = it; persist(); days = days.toMutableList() })
                            var edit by remember(task.name) { mutableStateOf(task.name) }
                            BasicTextField(edit, { edit = it; task.name = it }, Modifier.weight(1f).padding(8.dp))
                            TextButton(onClick = { current.tasks.removeAt(index); persist(); days = days.toMutableList() }) { Text("حذف") }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

fun parseDays(raw: String): MutableList<Day> {
    val result = mutableListOf<Day>(); var day: Day? = null
    raw.lineSequence().forEach { line ->
        if (line.isBlank()) return@forEach
        if (line.startsWith("[") && line.contains("]|")) {
            val split = line.removePrefix("[").split("]|", limit = 2)
            day = Day(split[0], split.getOrNull(1) == "1", mutableListOf()); result.add(day!!)
        } else if (day != null && line.contains("|")) {
            val p = line.split("|", limit = 2); day!!.tasks.add(Task(p[0], p.getOrNull(1) == "1"))
        } else if (day != null) day!!.tasks.add(Task(line, false))
    }
    return result
}
fun serialize(days: List<Day>) = days.joinToString("\n\n") { d ->
    "[${d.date}]|${if (d.done) 1 else 0}\n" + d.tasks.joinToString("\n") { "${it.name}|${if (it.done) 1 else 0}" }
} + "\n"
fun saveDays(ctx: Context, uri: Uri, days: List<Day>) {
    try { ctx.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(serialize(days)) } } catch (_: Exception) {}
}
fun dateKey(s: String) = s.replace("/", "").toIntOrNull() ?: 0

// Gregorian-to-Jalali conversion (Borkowski algorithm)
fun jalaliToday(): String = gregorianToJalali(LocalDate.now()).let { "%04d/%02d/%02d".format(Locale.US, it[0], it[1], it[2]) }
fun jalaliYesterday(): String = gregorianToJalali(LocalDate.now().minusDays(1)).let { "%04d/%02d/%02d".format(Locale.US, it[0], it[1], it[2]) }
fun gregorianToJalali(date: LocalDate): IntArray {
    val gy = date.year; val gm = date.monthValue; val gd = date.dayOfMonth
    val gdm = intArrayOf(0,31,59,90,120,151,181,212,243,273,304,334)
    var gy2 = if (gm > 2) gy + 1 else gy
    var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm-1]
    var jy = -1595 + 33 * (days / 12053); days %= 12053
    jy += 4 * (days / 1461); days %= 1461
    if (days > 365) { jy += (days - 1) / 365; days = (days - 1) % 365 }
    val jm: Int; val jd: Int
    if (days < 186) { jm = 1 + days / 31; jd = 1 + days % 31 }
    else { jm = 7 + (days - 186) / 30; jd = 1 + (days - 186) % 30 }
    return intArrayOf(jy, jm, jd)
}
