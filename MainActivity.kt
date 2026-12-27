package app.dayora

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Date

private const val DAY_MS = 86_400_000L
private val persian = ULocale("fa_IR@calendar=persian")

private fun calendarAt(day: Long) = Calendar.getInstance(TimeZone.getTimeZone("UTC"), persian).apply {
    timeInMillis = day * DAY_MS + DAY_MS / 2
}

private fun format(day: Long, pattern: String, locale: ULocale = persian): String {
    val f = SimpleDateFormat(pattern, locale)
    f.timeZone = TimeZone.getTimeZone("UTC")
    return f.format(Date(day * DAY_MS + DAY_MS / 2))
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = Db.get(this).tasks()
        val prefs = getSharedPreferences("falcon", MODE_PRIVATE)
        setContent {
            var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
            val (accent, base) = themes[theme % themes.size]
            val top by animateColorAsState(base, tween(700), label = "bg")
            MaterialTheme(colorScheme = darkColorScheme(primary = accent)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, Color(0xFF07060C))))) {
                        Surface(color = Color.Transparent, contentColor = Color.White) {
                            Home(dao) { theme++; prefs.edit().putInt("theme", theme % themes.size).apply() }
                        }
                    }
                }
            }
        }
    }
}

private val themes = listOf(
    Color(0xFFB98CFF) to Color(0xFF2A1553),
    Color(0xFF45E0D0) to Color(0xFF063A52),
    Color(0xFFFFC857) to Color(0xFF3D2A08),
)

@Composable
fun Ring(value: Float) {
    val shown by animateFloatAsState(value, tween(900), label = "ring")
    val color = MaterialTheme.colorScheme.primary
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
            val line = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color.copy(alpha = .18f), 0f, 360f, false, style = line)
            drawArc(color, -90f, 360f * shown, false, style = line)
        }
        Text("${(shown * 100).toInt()}٪", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun FocusTimer() {
    var end by rememberSaveable { mutableLongStateOf(0L) }
    var left by remember { mutableLongStateOf(0L) }
    LaunchedEffect(end) {
        do {
            left = ((end - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            delay(500)
        } while (left > 0)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (left > 0) "تمرکز: %d:%02d".format(left / 60, left % 60) else "تایمر تمرکز", Modifier.weight(1f))
        TextButton({ end = if (left > 0) 0L else System.currentTimeMillis() + 25 * 60_000 }) {
            Text(if (left > 0) "توقف" else "شروع ۲۵ دقیقه")
        }
    }
}

@Composable
fun Home(dao: TaskDao, nextTheme: () -> Unit) {
    val context = LocalContext.current
    var weekView by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<List<Task>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val tasks by remember { dao.all() }.collectAsState(emptyList())
    val today = LocalDate.now().toEpochDay()
    var selected by rememberSaveable { mutableLongStateOf(today) }
    var title by rememberSaveable { mutableStateOf("") }

    val cal = calendarAt(selected)
    val first = selected - (cal.get(Calendar.DAY_OF_MONTH) - 1)
    val length = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val offset = calendarAt(first).get(Calendar.DAY_OF_WEEK) % 7
    val dayTasks = tasks.filter { it.day == selected }
    val done = dayTasks.count { it.done }

    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) pending = parsePlan(said, selected)
    }
    if (pending.isNotEmpty()) AlertDialog(
        onDismissRequest = { pending = emptyList() },
        title = { Text("این‌ها را ثبت کنم؟") },
        text = { Column { pending.forEach { Text(format(it.day, "EEEE d MMMM") + ": " + it.title) } } },
        confirmButton = { TextButton({
            val list = pending
            pending = emptyList()
            scope.launch { list.forEach { dao.save(it) } }
        }) { Text("ثبت") } },
        dismissButton = { TextButton({ pending = emptyList() }) { Text("لغو") } }
    )

    Scaffold(containerColor = Color.Transparent, contentColor = Color.White, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "برنامه‌ات را بگو")
            try { mic.launch(intent) } catch (e: android.content.ActivityNotFoundException) {
                Toast.makeText(context, "سرویس تشخیص گفتار پیدا نشد", Toast.LENGTH_LONG).show()
            }
        }) { Text("🎤 برنامه را بگو") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("فالکون", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    TextButton({ weekView = !weekView }) { Text(if (weekView) "نمای ماه" else "نمای هفته") }
                    TextButton(nextTheme) { Text("تم 🎨") }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ selected = first - 1 }) { Text("ماه قبل") }
                    Text(format(first, "MMMM y"), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge)
                    TextButton({ selected = first + length }) { Text("ماه بعد") }
                }
                AnimatedContent(targetState = weekView to first, label = "view",
                    transitionSpec = { (fadeIn(tween(350)) + slideInVertically { it / 8 }) togetherWith fadeOut(tween(200)) }
                ) { (showWeek, month) ->
                    Column {
                        if (showWeek) {
                            val start = selected - calendarAt(selected).get(Calendar.DAY_OF_WEEK) % 7
                            (start..start + 6).forEach { day ->
                                val list = tasks.filter { it.day == day }
                                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { selected = day; weekView = false }) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(format(day, "EEEE d MMMM"), color = MaterialTheme.colorScheme.primary)
                                        Text(if (list.isEmpty()) "برنامه‌ای نیست" else list.joinToString("، ") { it.title })
                                    }
                                }
                            }
                        } else {
                Row { listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center) } }
                val cells = List(calendarAt(month).get(Calendar.DAY_OF_WEEK) % 7) { null } + (0 until calendarAt(month).getActualMaximum(Calendar.DAY_OF_MONTH)).map { month + it }
                cells.chunked(7).forEach { week ->
                    Row {
                        week.forEach { day ->
                            Box(
                                Modifier.weight(1f).height(48.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                                    .background(if (day == selected) MaterialTheme.colorScheme.primary.copy(alpha = .35f) else Color.Transparent)
                                    .clickable(enabled = day != null) { selected = day!! },
                                contentAlignment = Alignment.Center
                            ) {
                                if (day != null) {
                                    val mark = if (tasks.any { it.day == day && !it.done }) "\n•" else ""
                                    Text(format(day, "d") + mark, textAlign = TextAlign.Center,
                                        color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)
                                }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                        }
                    }
                }
                TextButton({ selected = today }) { Text("امروز") }
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .09f), contentColor = Color.White)) {
                    Column(Modifier.padding(16.dp)) {
                        Text(format(selected, "EEEE d MMMM y"), style = MaterialTheme.typography.titleMedium)
                        Text(format(selected, "d MMMM y", ULocale("en_US")))
                        Text("انجام‌شده: $done از ${dayTasks.size}")
                        Ring(if (dayTasks.isEmpty()) 0f else done.toFloat() / dayTasks.size)
                        if (dayTasks.isNotEmpty() && done == dayTasks.size) Text("آفرین! همه انجام شد 🎉")
                        FocusTimer()
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(title, { title = it }, Modifier.weight(1f), label = { Text("کار جدید") }, singleLine = true)
                    TextButton(enabled = title.isNotBlank(), onClick = {
                        val task = Task(day = selected, title = title.trim())
                        title = ""
                        scope.launch { dao.save(task) }
                    }) { Text("افزودن") }
                }
            }
            items(dayTasks, key = { it.id }) { task ->
                Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(task.done, { scope.launch { dao.save(task.copy(done = it)) } })
                    Text(task.title, Modifier.weight(1f), textDecoration = if (task.done) TextDecoration.LineThrough else null)
                    TextButton({ scope.launch { dao.delete(task) } }) { Text("حذف") }
                }
            }
        }
    }
}
