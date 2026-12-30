package com.example.autoreply
import org.junit.Test
import org.junit.Assert.*
class MessageMatcherTest {
    @Test fun firstDate() {
        assertEquals("02.01.2027", MessageMatcher.firstDate("Запись 2 января 2027, затем 03.01.2027"))
        assertEquals("02.01.2027", MessageMatcher.firstDate("Запись 2/1/2027, затем 3 января 2027"))
        assertEquals("01.03.2027", MessageMatcher.firstDate("31.02.2027 затем 01.03.2027"))
        assertNull(MessageMatcher.firstDate("даты нет"))
    }
    @Test fun prefixAndReply() {
        assertTrue(MessageMatcher.matchesPrefix("  ЗАПИСЬ на 15.01.2027","Запись"))
        assertFalse(MessageMatcher.matchesPrefix("Сегодня запись","Запись"))
        assertEquals("Буду 15.01.2027",MessageMatcher.renderReply("Буду {date}","15.01.2027"))
    }
    @Test fun kgt() {
        val p = "На КГТ необходимо"
        assertTrue(MessageMatcher.matchesPrefix("Доброе утро!\nНА\u00a0КГТ   необходимо 3 человека",p))
        assertTrue(MessageMatcher.matchesPrefix("На КГТ необходимо",p))
        assertFalse(MessageMatcher.matchesPrefix("На КГТ необходимости нет",p))
        assertFalse(MessageMatcher.matchesPrefix("На КГТ нужно",p))
        val now = java.time.LocalDate.of(2026,12,30)
        assertEquals("02.01.2027",MessageMatcher.firstDate("На КГТ необходимо 02.01 и 03.01.27",now))
        assertEquals("31.12.2026",MessageMatcher.firstDate("31 декабря, 01.01.27",now))
        assertEquals("31.12.2026",MessageMatcher.firstDate("31.12.26",now))
        assertNull(MessageMatcher.firstDate("На КГТ необходимо 5 человек",now))
        assertEquals("31.12.2026",MessageMatcher.renderReply("{data}","31.12.2026"))
    }
}
