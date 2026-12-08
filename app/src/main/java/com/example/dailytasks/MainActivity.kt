
    
  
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

// Immutable models: every edit creates a new value, so Compose can observe it.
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
        setContent { MaterialTheme { DailyTasksApp(this) } }
    }
}

@Composable
fun DailyTasksApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("daily_tasks", Context.MODE_PRIVATE) }
    var fileUri by remember { mutableStateOf(prefs.getString("uri", null)?.let(Uri::parse)) }
    val days = remember { mutableStateListOf<Day>() }
    var selected by remember { mutableStateOf<String?>(null) }
    var newTask by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("برای شروع، فایل متنی برنامه را انتخاب یا ایجاد کن.") }

    fun persist() {
        fileUri?.let { saveDays(context, it, days.toList()) }
    }

    fun replaceDay(updated: Day) {
        val index = days.indexOfFirst { it.date == updated.date }
        if (index >= 0) {
            days[index] = updated
            persist()
        }
    }

    fun updateDayDone(date: String, done: Boolean) {
        val day = days.firstOrNull { it.date == date } ?: return
        replaceDay(day.copy(done = done))
    }

    fun addTask(date: String, name: String) {
        val day = days.firstOrNull { it.date == date } ?: return
        replaceDay(day.copy(tasks = day.tasks + Task(name = name, done = false)))
    }

    fun updateTask(date: String, taskId: String, transform: (Task) -> Task) {
        val day = days.firstOrNull { it.date == date } ?: return
        val updatedTasks = day.tasks.map { task ->
            if (task.id == taskId) transform(task) else task
        }
        replaceDay(day.copy(tasks = updatedTasks))
    }

    fun deleteTask(date: String, taskId: String) {
        val day = days.firstOrNull { it.date == date } ?: return
        replaceDay(day.copy(tasks = day.tasks.filterNot { it.id == taskId }))
    }

    fun readFile(uri: Uri) {
        try {
            val text = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.use { it.readText() } ?: ""
            val loadedDays = parseDays(text)
            val today = jalaliToday()
            if (loadedDays.none { it.date == today }) {
                val yesterday = jalaliYesterday()

