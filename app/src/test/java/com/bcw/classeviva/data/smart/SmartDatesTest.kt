package com.bcw.classeviva.data.smart

import org.junit.Test
import java.time.LocalDate
import kotlin.test.assertEquals

class SmartDatesTest {
    private val base = LocalDate.of(2027, 1, 12) // martedì

    private fun days(text: String, on: LocalDate = base) = SmartDates.find(ruleText(text), on).map { it.from.toString().drop(5) }

    @Test
    fun `date in italiano`() {
        assertEquals(listOf("01-19"), days("al 19"))
        assertEquals(listOf("01-19"), days("il 19/01"))
        assertEquals(listOf("01-19"), days("martedì 19 gennaio"))
        assertEquals(listOf("01-19"), days("19 gen."))
        assertEquals(listOf("02-01"), days("1° febbraio"))
        assertEquals(listOf("02-01"), days("primo febbraio"))
        assertEquals(listOf("01-14"), days("giovedì"))
        assertEquals(listOf("01-19"), days("martedì prossimo"))
        assertEquals(listOf("01-05"), days("martedì scorso"))
        assertEquals(listOf("01-13", "01-14"), days("domani o dopodomani"))
        assertEquals(listOf("01-12", "01-19"), days("dal 12 al 19"))
        assertEquals(listOf("12-22"), days("il 22 dicembre"))
        // Il giorno più vicino, anche nel mese dopo.
        assertEquals(listOf("02-03"), days("al 3", LocalDate.of(2027, 1, 28)))
        assertEquals(listOf("01-18"), days("a lunedì 18"))
        assertEquals("2028-01-15", SmartDates.find(ruleText("15/01/2028"), base).single().from.toString())
    }

    @Test
    fun `numeri che non sono date`() {
        for (t in listOf("pag. 12", "es. 3/4", "pag. 20 es. 3/4 e 5/6", "alle 8:30", "cap. 3 e 4", "il 50% dei punti", "dal 15 al 20 pagine".substringAfter("al "), "la 3ª ora", "20 euro", "del 1987", "ore 10.30"))
            assertEquals(emptyList(), days(t), t)
    }

    @Test
    fun `preposizioni`() {
        val found = SmartDates.find(ruleText("Consegnare entro lunedì 18 gennaio il modulo del 5 gennaio"), base)
        assertEquals(listOf("entro", "del"), found.map { it.preposition })
    }
}
