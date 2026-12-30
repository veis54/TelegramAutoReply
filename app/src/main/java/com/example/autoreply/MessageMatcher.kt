package com.example.autoreply

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale


object MessageMatcher {
    const val KGT = "На КГТ необходимо"
    private val numericDate = Regex("""(?<![\d./-])(\d{1,2})[./-](\d{1,2})(?:[./-](\d{4}|\d{2})|(?![./-]\d))(?!\d)""")
    private val russianDate = Regex("""\b(\d{1,2})\s+(января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)\b(?:\s+(\d{4}|\d{2})\b)?""",RegexOption.IGNORE_CASE)
    private val spaces = Regex("""[\s\p{Z}]+""")
    private val hidden = Regex("""[\u200B-\u200F\u2060\uFEFF]""")
    private fun clean(s:String) = spaces.replace(hidden.replace(s,"")," ").trim()
    private val trigger = Regex("""(?<![\p{L}\d_])На КГТ необходимо(?![\p{L}\d_])""",RegexOption.IGNORE_CASE)
    private val months = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4,
        "мая" to 5, "июня" to 6, "июля" to 7, "августа" to 8,
        "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12
    )

    fun firstDate(raw: String, today:LocalDate=LocalDate.now()): String? {
        val text=clean(raw)
        fun year(value:String,month:Int) = when(value.length) {
            0 -> today.year + if(today.monthValue==12 && month==1) 1 else 0
            2 -> 2000 + value.toInt()
            else -> value.toInt()
        }
        val candidates = mutableListOf<Pair<Int, String>>()
        numericDate.findAll(text).forEach { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val year = year(m.groupValues[3],month)
            runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let {
                candidates += m.range.first to it.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            }
        }
        russianDate.findAll(text).forEach { m ->
            val day = m.groupValues[1].toInt()
            val month = months[m.groupValues[2].lowercase(Locale("ru"))] ?: return@forEach
            val year = year(m.groupValues[3],month)
            runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let {
                candidates += m.range.first to it.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            }
        }
        return candidates.minByOrNull { it.first }?.second
    }

    fun matchesPrefix(message: String, configuredPrefix: String): Boolean =
        when {
            clean(configuredPrefix).isBlank() -> false
            clean(configuredPrefix).equals(KGT,true) -> trigger.containsMatchIn(clean(message))
            else -> clean(message).startsWith(clean(configuredPrefix),ignoreCase=true)
        }

    fun renderReply(template: String, date: String): String = template.replace("{data}",date,true).replace("{date}",date,true)
}
