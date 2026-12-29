package com.example.autoreply

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Message matching/date extraction. Wire this to Telegram updates after rules are configured. */
object MessageMatcher {
    private val numericDate = Regex("(?<!\\d)(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})(?!\\d)")
    private val russianDate = Regex("(?i)\\b(\\d{1,2})\\s+(января|февраля|марта|апреля|мая|июня|июля|августа|сентября|октября|ноября|декабря)\\s+(\\d{4})\\b")
    private val months = mapOf(
        "января" to 1, "февраля" to 2, "марта" to 3, "апреля" to 4,
        "мая" to 5, "июня" to 6, "июля" to 7, "августа" to 8,
        "сентября" to 9, "октября" to 10, "ноября" to 11, "декабря" to 12
    )

    fun firstDate(text: String): String? {
        val candidates = mutableListOf<Pair<Int, String>>()
        numericDate.findAll(text).forEach { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val year = m.groupValues[3].toInt()
            runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let {
                candidates += m.range.first to it.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            }
        }
        russianDate.findAll(text).forEach { m ->
            val day = m.groupValues[1].toInt()
            val month = months[m.groupValues[2].lowercase(Locale("ru"))] ?: return@forEach
            val year = m.groupValues[3].toInt()
            runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let {
                candidates += m.range.first to it.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            }
        }
        return candidates.minByOrNull { it.first }?.second
    }

    fun matchesPrefix(message: String, configuredPrefix: String): Boolean =
        message.trimStart().startsWith(configuredPrefix, ignoreCase = true)

    fun renderReply(template: String, date: String): String = template.replace("{date}", date)
}
