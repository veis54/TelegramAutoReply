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
}

