package com.example.dailytasks

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/*
 * Immutable data models.
 * Every edit replaces the affected Task/Day value in the SnapshotStateList.
 * This makes every change observable by Jetpack Compose immediately.
 */
data class Task(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val done: Boolean
)

data class Day(
    val date: String,
    val done: Boolean,
    val tasks: List<Task>
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                DailyTasksApp(this)
            }
        }
    }
}

@Composable
fun DailyTasksApp(context: Context) {
    val prefs = remember {
        context.getSharedPreferences("daily_tasks", Context.MODE_PRIVATE)
    }

    var fileUri by remember {
        mutableStateOf(prefs.getString("uri", null)?.let(Uri::parse))
    }

    // SnapshotStateList observes insertions, removals and replacements.
    val days = remember { mutableStateListOf<Day>() }

    var selected by remember { mutableStateOf<String?>(null) }
    var newTask by remember { mutableStateOf("") }
    var message by remember {
        mutableStateOf("برای شروع، فایل متنی برنامه را انتخاب یا ایجاد کن.")
    }

    fun persist() {
        val uri = fileUri ?: return
        saveDays(context, uri, days.toList())
    }

    fun replaceDay(updatedDay: Day) {
        val index = days.indexOfFirst { it.date == updatedDay.date }
        if (index >= 0) {
            days[index] = updatedDay
            persist()
        }
    }

    fun updateDayDone(date: String, done: Boolean) {
        val day = days.firstOrNull { it.date == date } ?: return
        replaceDay(day.copy(done = done))
    }

    fun addTask(date: String, name: String) {
        val day = days.firstOrNull { it.date == date } ?: return
        val updated = day.copy(
            tasks = day.tasks + Task(name = name, done = false)
        )
        replaceDay(updated)
    }

    fun updateTask(
        date: String,
        taskId: String,
        transform: (Task) -> Task
    ) {
        val day = days.firstOrNull { it.date == date } ?: return
        val updatedTasks = day.tasks.map { task ->
            if (task.id == taskId) transform(task) else task
        }
        replaceDay(day.copy(tasks = updatedTasks))
    }

    fun deleteTask(date: String, taskId: String) {
        val day = days.firstOrNull { it.date == date } ?: return
        replaceDay(
            day.copy(tasks = day.tasks.filterNot { it.id == taskId })
        )
    }

    fun loadDays(uri: Uri) {
        try {
            val text = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: ""

            val loadedDays = parseDays(text)
            val today = jalaliToday()

            if (loadedDays.none { it.date == today }) {
                val yesterday = jalaliYesterday()
                val copiedTasks = loadedDays
                    .firstOrNull { it.date == yesterday }
                    ?.tasks
                    ?.map { oldTask ->
                        Task(name = oldTask.name, done = false)
                    }
                    .orEmpty()

                loadedDays.add(
                    Day(
                        date = today,
                        done = false,
                        tasks = copiedTasks
                    )
                )

                saveDays(
                    context,
                    uri,
                    loadedDays.sortedByDescending { dateKey(it.date) }
                )
            }

            val sortedDays = loadedDays.sortedByDescending {
                dateKey(it.date)
            }

            // Update the existing observable list instead of replacing its
            // reference with a normal MutableList.
            days.clear()
            days.addAll(sortedDays)
            message = "فایل متنی متصل است."
        } catch (_: Exception) {
            message = "خواندن فایل ممکن نشد؛ دوباره فایل را انتخاب کن."
        }
    }

    val openFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Some document providers do not support persistable access.
            }

            fileUri = uri
            prefs.edit().putString("uri", uri.toString()).apply()
            loadDays(uri)
        }
    }

    val createFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            fileUri = uri
            prefs.edit().putString("uri", uri.toString()).apply()

            days.clear()
            days.add(
                Day(
                    date = jalaliToday(),
                    done = false,
                    tasks = emptyList()
                )
            )

            saveDays(context, uri, days.toList())
            message = "فایل ساخته شد."
        }
    }

    LaunchedEffect(fileUri) {
        fileUri?.let { loadDays(it) }
    }

    val currentDay = days.firstOrNull { it.date == selected }

    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides
            androidx.compose.ui.unit.LayoutDirection.Rtl
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Text(
                text = "مدیریت کارهای روزانه",
                fontSize = 23.sp
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = message,
                fontSize = 13.sp
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        openFile.launch(arrayOf("text/plain", "text/*"))
                    }
                ) {
                    Text("انتخاب فایل TXT")
                }

                OutlinedButton(
                    onClick = {
                        createFile.launch("DailyTasks.txt")
                    }
                ) {
                    Text("ساخت فایل TXT")
                }
            }

            Spacer(Modifier.height(12.dp))

            if (selected == null) {
                Text("روزها", fontSize = 19.sp)

                LazyColumn {
                    items(
                        items = days,
                        key = { day -> day.date }
                    ) { day ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = day.done,
                                onCheckedChange = { checked ->
                                    updateDayDone(day.date, checked)
                                }
                            )

                            Text(
                                text = day.date,
                                modifier = Modifier.weight(1f),
                                fontSize = 18.sp
                            )

                            TextButton(
                                onClick = {
                                    selected = day.date
                                    newTask = ""
                                }
                            ) {
                                Text("کارها")
                            }
                        }

                        HorizontalDivider()
                    }
                }
            } else if (currentDay != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selected = null
                            newTask = ""
                        }
                    ) {
                        Text("بازگشت")
                    }

                    Text(
                        text = currentDay.date,
                        fontSize = 20.sp
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = newTask,
                        onValueChange = { newTask = it },
                        modifier = Modifier
                            .weight(1f)
                            .padding(8.dp),
                        decorationBox = { innerTextField ->
                            if (newTask.isEmpty()) {
                                Text("نام کار جدید...")
                            }
                            innerTextField()
                        }
                    )

                    Button(
                        onClick = {
                            val taskName = newTask.trim()
                            if (taskName.isNotEmpty()) {
                                addTask(currentDay.date, taskName)
                                newTask = ""
                            }
                        }
                    ) {
                        Text("افزودن")
                    }
                }

                LazyColumn {
                    items(
                        items = currentDay.tasks,
                        key = { task -> task.id }
                    ) { task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = task.done,
                                onCheckedChange = { checked ->
                                    updateTask(currentDay.date, task.id) {
                                        it.copy(done = checked)
                                    }
                                }
                            )

                            BasicTextField(
                                value = task.name,
                                onValueChange = { newName ->
                                    updateTask(currentDay.date, task.id) {
                                        it.copy(name = newName)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(8.dp)
                            )

                            TextButton(
                                onClick = {
                                    deleteTask(currentDay.date, task.id)
                                }
                            ) {
                                Text("حذف")
                            }
                        }

                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

fun parseDays(raw: String): MutableList<Day> {
    val result = mutableListOf<Day>()
    var currentDay: Day? = null

    raw.lineSequence().forEach { line ->
        if (line.isBlank()) return@forEach

        if (line.startsWith("[") && line.contains("]|")) {
            val parts = line
                .removePrefix("[")
                .split("]|", limit = 2)

            val parsedDay = Day(
                date = parts[0],
                done = parts.getOrNull(1) == "1",
                tasks = emptyList()
            )

            result.add(parsedDay)
            currentDay = parsedDay
        } else if (currentDay != null) {
            val parts = line.split("|", limit = 2)
            val taskName = parts[0]
            val taskDone = parts.getOrNull(1) == "1"

            val index = result.lastIndex
            val oldDay = result[index]
            result[index] = oldDay.copy(
                tasks = oldDay.tasks + Task(
                    name = taskName,
                    done = taskDone
                )
            )
            currentDay = result[index]
        }
    }

    return result
}

fun serialize(days: List<Day>): String {
    return days.joinToString("\n\n") { day ->
        "[${day.date}]|${if (day.done) 1 else 0}\n" +
            day.tasks.joinToString("\n") { task ->
                "${task.name}|${if (task.done) 1 else 0}"
            }
    } + "\n"
}

fun saveDays(context: Context, uri: Uri, days: List<Day>) {
    try {
        context.contentResolver
            .openOutputStream(uri, "wt")
            ?.bufferedWriter()
            ?.use { writer ->
                writer.write(serialize(days))
            }
    } catch (_: Exception) {
        // Keep the UI responsive if the selected document cannot be written.
    }
}

fun dateKey(date: String): Int {
    return date.replace("/", "").toIntOrNull() ?: 0
}

fun jalaliToday(): String {
    val parts = gregorianToJalali(LocalDate.now())
    return "%04d/%02d/%02d".format(
        Locale.US,
        parts[0],
        parts[1],
        parts[2]
    )
}

fun jalaliYesterday(): String {
    val parts = gregorianToJalali(LocalDate.now().minusDays(1))
    return "%04d/%02d/%02d".format(
        Locale.US,
        parts[0],
        parts[1],
        parts[2]
    )
}

// Gregorian-to-Jalali conversion (Borkowski algorithm).
fun gregorianToJalali(date: LocalDate): IntArray {
    val gy = date.year
    val gm = date.monthValue
    val gd = date.dayOfMonth

    val gdm = intArrayOf(
        0, 31, 59, 90, 120, 151,
        181, 212, 243, 273, 304, 334
    )

    val gy2 = if (gm > 2) gy + 1 else gy

    var days = 355666 +
        365 * gy +
        (gy2 + 3) / 4 -
        (gy2 + 99) / 100 +
        (gy2 + 399) / 400 +
        gd +
        gdm[gm - 1]

    var jy = -1595 + 33 * (days / 12053)
    days %= 12053

    jy += 4 * (days / 1461)
    days %= 1461

    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }

    val jm: Int
    val jd: Int

    if (days < 186) {
        jm = 1 + days / 31
        jd = 1 + days % 31
    } else {
        jm = 7 + (days - 186) / 30
        jd = 1 + (days - 186) % 30
    }

    return intArrayOf(jy, jm, jd)
}
