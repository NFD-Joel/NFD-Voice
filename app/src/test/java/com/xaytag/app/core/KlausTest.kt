package com.xaytag.app.core

import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class KlausTest {
    /** Montag, 28. Dezember 2026, 15 Uhr. */
    private val now = LocalDateTime.of(2026, 12, 28, 15, 0)
    private fun p(vararg s: String) = understand(s.toList(), now)
    private fun Plan.short() = when (what) {
        What.EVENT, What.TASK -> "$what ${if (allDay) start!!.toLocalDate().toString() else "$start"} $title" + (if (repeat.isNotEmpty()) " $repeat" else "") + if (what == What.EVENT && !allDay && end != start!!.plusHours(1)) " bis ${end!!.toLocalTime()}" else ""
        What.LIST -> "LIST${if (append) "+" else ""} $title: ${items.joinToString("|")}"
        What.ALARM -> "ALARM ${start?.toLocalTime()} ${days.joinToString("") { it.name.take(2) }} $title".trim()
        What.TIMER -> "TIMER $seconds $title".trim()
        What.OPEN -> "OPEN $app"; else -> "$what $text" }
    private fun check(vararg c: Pair<String, String>) { val bad = c.mapNotNull { (s, e) -> val r = runCatching { p(s).short() }.getOrElse { "$it" }; if (r == e) null else "$s\n   soll $e\n   ist  $r" }; assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty()) }

    @Test fun events() = check(
        "Klaus, morgen um 15 Uhr Zahnarzt in den Kalender." to "EVENT 2026-12-29T15:00 Zahnarzt",
        "Hey Klaus, trag bitte am Freitag um 10 Uhr einen Termin beim Zahnarzt ein" to "EVENT 2027-01-01T10:00 Termin beim Zahnarzt",
        "Termin mit Juan übermorgen um halb vier" to "EVENT 2026-12-30T15:30 Termin mit Juan",
        "Agenda una reunión con Pedro el viernes a las 10" to "EVENT 2027-01-01T10:00 Reunión con Pedro",
        "Mañana a las 3 y media de la tarde dentista" to "EVENT 2026-12-29T15:30 Dentista",
        "Mañana por la mañana llevar el auto al taller" to "EVENT 2026-12-29T09:00 Llevar el auto al taller",
        "Am 5. Januar Geburtstagsessen um 20 Uhr" to "EVENT 2027-01-05T20:00 Geburtstagsessen",
        "El 15 de enero viaje a Asunción" to "EVENT 2027-01-15 Viaje a Asunción",
        "Tomorrow at 3 pm meeting with the boss" to "EVENT 2026-12-29T15:00 Meeting with the boss",
        "Trag Fußball am Samstag von 16 bis 18 Uhr in den Kalender ein" to "EVENT 2027-01-02T16:00 Fußball bis 18:00",
        "Jeden Dienstag um 19 Uhr Training" to "EVENT 2026-12-29T19:00 Training weekly",
        "In zwei Wochen Prüfung" to "EVENT 2027-01-11 Prüfung",
        "Nächste Woche Mittwoch um 9 Uhr TÜV" to "EVENT 2027-01-06T09:00 TÜV",
        "Heute Abend um 8 Grillen bei Lukas" to "EVENT 2026-12-28T20:00 Grillen bei Lukas",
        "Freitagabend Kino" to "EVENT 2027-01-01T19:00 Kino",
        "Morgen um viertel nach drei Besprechung für zwei Stunden" to "EVENT 2026-12-29T15:15 Besprechung bis 17:15",
        "Zahnarzt 7.1. um 8:30" to "EVENT 2027-01-07T08:30 Zahnarzt",
        "Morgen früh um 6 Uhr Abfahrt" to "EVENT 2026-12-29T06:00 Abfahrt",
    )
    @Test fun tasks() = check(
        "Erinnere mich morgen um 8 Uhr daran, den Motor abzuholen" to "TASK 2026-12-29T08:00 Motor abzuholen",
        "Erinnere mich in zwei Stunden an die Wäsche" to "TASK 2026-12-28T17:00 Die Wäsche",
        "Recuérdame pagar la luz el lunes" to "TASK 2027-01-04 Pagar la luz",
        "Remind me to call Ana tomorrow at 9 am" to "TASK 2026-12-29T09:00 Call Ana",
        "Neue Aufgabe: Rechnung schreiben bis Freitag" to "TASK 2027-01-01 Rechnung schreiben bis",
        "Erinnere mich daran, Miete zu überweisen" to "TASK 2026-12-28 Miete zu überweisen",
    )
    @Test fun lists() = check(
        "Mach mir eine Einkaufsliste mit Milch, Brot und Eiern" to "LIST Einkaufsliste: Milch|Brot|Eiern",
        "Einkaufsliste: Milch, 2 Liter Öl, Brot." to "LIST Einkaufsliste: Milch|2 Liter Öl|Brot",
        "Setz Butter und Käse auf die Einkaufsliste" to "LIST+ Einkaufsliste: Butter|Käse",
        "Haz una lista de compras con pan, leche y yerba" to "LIST Lista de compras: Pan|Leche|Yerba",
        "Agrega jabón a la lista de compras" to "LIST+ Lista de compras: Jabón",
        "Checkliste für die Baustelle: Bohrmaschine, Kabel, Leiter" to "LIST Checkliste für die Baustelle: Bohrmaschine|Kabel|Leiter",
        "Make a shopping list with eggs and rice" to "LIST Shopping list: Eggs|Rice",
        "Schreib Zahnpasta auf meine Einkaufsliste" to "LIST+ Einkaufsliste: Zahnpasta",
    ).also { assertEquals("LIST Einkaufsliste: Milch|Brot|Eier", p("Mach eine Einkaufsliste.", "Milch.", "Brot.", "Eier.").short()) }
    @Test fun clock() = check(
        "Stell einen Timer auf 10 Minuten" to "TIMER 600", "Timer zehn Minuten" to "TIMER 600", "Pon un temporizador de una hora y media" to "TIMER 5400", "Timer 5 Minuten für die Nudeln" to "TIMER 300 Die Nudeln", "Set a timer for 90 seconds" to "TIMER 90", "Timer halbe Stunde" to "TIMER 1800", "Temporizador de 5 minutos" to "TIMER 300", "Timer 10" to "TIMER 600", "Timer 1 Stunde 20 Minuten" to "TIMER 4800",
        "Weck mich um 6:30 Uhr" to "ALARM 06:30", "Stell den Wecker auf halb sieben" to "ALARM 06:30", "Pon la alarma a las 6" to "ALARM 06:00", "Despiértame mañana a las 5 y media" to "ALARM 05:30", "Wecker um 6 Uhr von Montag bis Freitag" to "ALARM 06:00 MOTUWETHFR", "Wake me up at 7 am" to "ALARM 07:00", "Wecker jeden Samstag um 8 Uhr" to "ALARM 08:00 SA", "Alarma todos los días a las 6 y cuarto" to "ALARM 06:15 MOTUWETHFRSASU", "Wecker morgen 5 Uhr 45" to "ALARM 05:45",
    )
    /** Ein Wochentag allein ist einmalig, sonst klingelt es ungefragt jede Woche. */
    @Test fun onceOrWeekly() {
        p("Weck mich am Freitag um 6 Uhr").let { assertTrue(it.days.isEmpty()); assertEquals(LocalDateTime.of(2027, 1, 1, 6, 0), it.start) }
        p("Wecker am Montag um 18 Uhr").let { assertTrue(it.days.isEmpty()); assertEquals(LocalDateTime.of(2026, 12, 28, 18, 0), it.start) }
        p("Pon la alarma el lunes a las 6").let { assertTrue(it.days.isEmpty()); assertEquals(LocalDateTime.of(2027, 1, 4, 6, 0), it.start) }
        assertEquals(setOf(DayOfWeek.MONDAY), p("Wecker montags um 6 Uhr").days); assertEquals(setOf(DayOfWeek.MONDAY), p("Alarma los lunes a las 6").days); assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), p("Wecker Montag und Donnerstag um 6 Uhr").days)
        check("Entrenamiento los martes a las 19" to "EVENT 2026-12-29T19:00 Entrenamiento weekly", "Mittwochs um 18 Uhr Training" to "EVENT 2026-12-30T18:00 Training weekly", "Training am Mittwoch um 18 Uhr" to "EVENT 2026-12-30T18:00 Training", "Dentista el martes a las 10" to "EVENT 2026-12-29T10:00 Dentista")
        assertEquals(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), p("Jeden Dienstag und Donnerstag um 19 Uhr Training").days)
    }
    @Test fun moneyAndNotes() = check(
        "50.000 nafta" to "MONEY 50.000 nafta", "Ich habe heute 45.000 für Fleisch ausgegeben" to "MONEY Ich habe heute 45.000 für Fleisch ausgegeben", "Gasté 30 mil en el almuerzo" to "MONEY Gasté 30 mil en el almuerzo", "Trag 12.500 Milch ins Budget ein" to "MONEY 12.500 Milch", "Anota 5.000 peaje en gastos" to "MONEY 5.000 peaje",
        "Notiz: Der Schlüssel ist bei Ana" to "NOTE Der Schlüssel ist bei Ana", "Notiere, dass die Pumpe 15.000 kostet" to "NOTE Die Pumpe 15.000 kostet", "Toma nota que falta aceite" to "NOTE Falta aceite", "Merk dir, das Auto steht hinten" to "NOTE Das Auto steht hinten", "Schreib auf: Filter bestellen" to "NOTE Filter bestellen",
        "Öffne den Kalender" to "OPEN com.xaytag.calendar", "Abre las notas" to "OPEN com.xaytag.notes", "Open calculator" to "OPEN com.xaytag.calculator",
    )
    /** So hat die Erkennung künstlich gesprochene Sätze wirklich geschrieben. */
    @Test fun heard() = check(
        "Stell einen Time auf 10 Minuten." to "TIMER 600", "Pon un temporisador de 5 minutos." to "TIMER 300", "Acht mir eine Einkaufsliste mit Milch, Broot und Eiern." to "LIST Einkaufsliste: Milch|Broot|Eiern", "Setzbutter auf die Einkaufsliste." to "LIST+ Einkaufsliste: Butter",
        "Um Freitag um 19 Uhr 30 grillen bei Lukas." to "EVENT 2027-01-01T19:30 Grillen bei Lukas", "Agenda una reunión con Pedro el Viernes a las 10." to "EVENT 2027-01-01T10:00 Reunión con Pedro", "Pon la alarma a las 6.30." to "ALARM 06:30", "Caste 30.000 en el almuerzo." to "MONEY Caste 30.000 en el almuerzo", "Notiz, Schlüssel ist da na." to "NOTE Schlüssel ist da na",
    )
    @Test fun unsure() {
        for (s in listOf("Das Wetter ist schön", "Klaus", "", "Ich weiß nicht")) assertFalse(s, p(s).sure)
        val a = Said(listOf(Heard("Pon la alarma a la seis", "es", -0.5f), Heard("Bonn la Alarma", "de", -0.4f))); assertEquals(What.ALARM, listOf(a).plan(now).first.what)
        // Beliebiger Unsinn darf nie abstürzen
        val w = "morgen um 25 Uhr 99 halb viertel nach am 31. Februar 32.13. Timer Liste mil y media von bis a las jeden Montag und in 0 Tagen : , . 7 Kalender Wecker Termin".split(' '); val r = java.util.Random(7)
        repeat(4000) { val s = List(1 + r.nextInt(9)) { w[r.nextInt(w.size)] }.joinToString(" "); try { p(s) } catch (e: Throwable) { throw AssertionError(s, e) } }
        assertEquals(setOf(DayOfWeek.TUESDAY), p("Jeden Dienstag um 19 Uhr Training").days)
    }
}
