package app.dayora

import java.time.LocalDate

private val dayWords = Regex("پس ?فردا|فردا|امروز|(?:(?:یک|یه|دو|سه|چهار|پنج|[1-5۱-۵]) ?)?شنبه|جمعه")
private val filler = Regex("^(?:(?:هم|من|که|رو|میخوام|می خوام|باید)\\s+)+|(?:\\s+(?:و|بعد|بعدش|هم|من))+$")

private fun dateFor(word: String, today: LocalDate): LocalDate {
    val w = word.replace(" ", "")
    if (w == "امروز") return today
    if (w == "فردا") return today.plusDays(1)
    if (w == "پسفردا") return today.plusDays(2)
    val target = when (w.removeSuffix("شنبه")) {
        "" -> 6
        "یک", "یه", "1", "۱" -> 7
        "دو", "2", "۲" -> 1
        "سه", "3", "۳" -> 2
        "چهار", "4", "۴" -> 3
        "پنج", "5", "۵" -> 4
        else -> 5
    }
    return today.plusDays(((target - today.dayOfWeek.value + 7) % 7).toLong())
}

fun parsePlan(speech: String, fallback: Long): List<Task> {
    val text = speech.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ')
    val found = dayWords.findAll(text).toList()
    if (found.isEmpty()) return listOf(Task(day = fallback, title = text.trim()))
    val today = LocalDate.now()
    val lead = text.substring(0, found[0].range.first).trim().replace(filler, "")
    return found.mapIndexedNotNull { i, m ->
        val end = found.getOrNull(i + 1)?.range?.first ?: text.length
        var title = text.substring(m.range.last + 1, end).trim().replace(filler, "")
        if (i == 0 && lead.isNotBlank()) title = "$lead $title".trim()
        if (title.isBlank()) null else Task(day = dateFor(m.value, today).toEpochDay(), title = title)
    }
}
