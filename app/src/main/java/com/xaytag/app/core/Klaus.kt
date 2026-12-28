package com.xaytag.app.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class What { EVENT, TASK, NOTE, LIST, MONEY, ALARM, TIMER, OPEN }

/** Was Klaus verstanden hat. Eingetragen wird es erst in der jeweiligen App, wo der Nutzer es noch einmal sieht. */
data class Plan(
    val what: What, val title: String = "", val start: LocalDateTime? = null, val end: LocalDateTime? = null, val allDay: Boolean = false, /** "daily", "weekly" oder leer. */ val repeat: String = "",
    val days: Set<DayOfWeek> = emptySet(), val items: List<String> = emptyList(), /** Auf eine vorhandene Liste setzen. */ val append: Boolean = false, val seconds: Int = 0,
    /** Text ohne die Anrede, für Notizen und Budget. */ val text: String = "", val app: String = "", /** Zur Sicherheit nachfragen. */ val sure: Boolean = true,
)

private val PLAIN = mapOf('ä' to 'a', 'ö' to 'o', 'ü' to 'u', 'ß' to 's', 'á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u', 'ñ' to 'n')
/** Klein und ohne Akzente, aber gleich lang, damit Fundstellen im Original stimmen. */
private fun plain(s: String) = String(CharArray(s.length) { i -> s[i].lowercaseChar().let { PLAIN[it] ?: it } })

private val WORDS = listOf(
    "ein,eine,einen,einer,einem,un,una,one,a,an" to 1, "zwei,dos,two" to 2, "drei,tres,three" to 3, "vier,cuatro,four" to 4, "funf,cinco,five" to 5, "sechs,seis,six" to 6, "sieben,siete,seven" to 7, "acht,ocho,eight" to 8, "neun,nueve,nine" to 9, "zehn,diez,ten" to 10,
    "elf,once,eleven" to 11, "zwolf,doce,twelve" to 12, "funfzehn,quince,fifteen" to 15, "zwanzig,veinte,twenty" to 20, "funfundzwanzig,veinticinco" to 25, "dreisig,dreissig,treinta,thirty" to 30, "vierzig,cuarenta,forty" to 40, "funfundvierzig" to 45, "funfzig,cincuenta,fifty" to 50,
).flatMap { (w, n) -> w.split(',').map { it to n } }.toMap()
private val N = "(\\d{1,3}|" + WORDS.keys.sortedByDescending { it.length }.joinToString("|") + ")"
private fun num(s: String) = s.toIntOrNull() ?: WORDS.getValue(s)

private val MONTHS = listOf("januar,janner,enero,january,jan", "februar,febrero,february,feb", "marz,marzo,march,mar", "april,abril,apr", "mai,mayo,may", "juni,junio,june,jun", "juli,julio,july,jul", "august,agosto,aug", "september,septiembre,setiembre,sep,sept", "oktober,octubre,october,oct,okt", "november,noviembre,nov", "dezember,diciembre,december,dez,dic,dec")
    .flatMapIndexed { i, l -> l.split(',').map { it to i + 1 } }.toMap()
private val M = "(" + MONTHS.keys.sortedByDescending { it.length }.joinToString("|") + ")"
private val DAYS = listOf("montag,lunes,monday", "dienstag,martes,tuesday", "mittwoch,miercoles,wednesday", "donnerstag,jueves,thursday", "freitag,viernes,friday", "samstag,sonnabend,sabado,saturday", "sonntag,domingo,sunday")
    .flatMapIndexed { i, l -> l.split(',').map { it to DayOfWeek.of(i + 1) } }.toMap()
private val W = "(" + DAYS.keys.sortedByDescending { it.length }.joinToString("|") + ")s?"

/** Liest Stück für Stück aus dem Satz. Was gefunden ist, verschwindet, übrig bleibt der Titel. */
private class Rest(text: String) {
    var text = text; private set
    var low = plain(text); private set
    fun has(r: String) = Regex("(?<![\\p{L}\\d])(?:$r)(?![\\p{L}\\d])").containsMatchIn(low)
    fun take(r: String): MatchResult? {
        val m = Regex("(?<![\\p{L}\\d])(?:$r)(?![\\p{L}\\d])").find(low) ?: return null
        cut(m.range); return m
    }
    fun cut(r: IntRange) { val gap = " ".repeat(r.last - r.first + 1); text = text.replaceRange(r, gap); low = low.replaceRange(r, gap) }
}
private operator fun MatchResult.get(i: Int) = groups[i]?.value.orEmpty()

private enum class Part(val usual: Int) { EARLY(8), MORNING(9), NOON(12), AFTERNOON(15), EVENING(19), NIGHT(21) }
private fun part(s: String): Part? = when {
    s.isEmpty() -> null
    Regex("fruh|morgens|early").containsMatchIn(s) -> Part.EARLY
    Regex("nachmittag|tarde|afternoon").containsMatchIn(s) -> Part.AFTERNOON
    Regex("vormittag|manana|morning|morgen|madrugada").containsMatchIn(s) -> Part.MORNING
    Regex("mittag|mediodia|noon").containsMatchIn(s) -> Part.NOON
    Regex("abend|evening").containsMatchIn(s) -> Part.EVENING
    Regex("nacht|noche|night").containsMatchIn(s) -> Part.NIGHT
    else -> null
}

private class When { var date: LocalDate? = null; var time: LocalTime? = null; var until: LocalTime? = null; var part: Part? = null; var length: Long? = null; var repeat = ""; var days = emptySet<DayOfWeek>(); var exact: LocalDateTime? = null; var clear = false; val any get() = date != null || time != null || part != null || exact != null || repeat.isNotEmpty() }

private const val HOUR = "(?:stunden?|std|horas?|hours?)"; private const val MIN = "(?:minuten?|min|minutos?|minutes?)"; private const val SEC = "(?:sekunden?|sek|segundos?|seconds?)"
/** Dauer in Sekunden. */
private val LENGTH = "(?:(anderthalb|eineinhalb) $HOUR|(?:eine )?(halbe) stunde|(media) hora|(half) an hour|(?:eine )?(viertelstunde)|(?:einen? )?(cuarto) de hora|$N $HOUR (?:y (media)|(?:und |y |and )?$N $MIN)|$N $HOUR|$N $MIN(?: (?:und |y |and )?$N $SEC)?|$N $SEC)"
private fun seconds(m: MatchResult, at: Int): Int {
    fun g(i: Int) = m[at + i]
    return when {
        g(1).isNotEmpty() -> 5400
        g(2).isNotEmpty() || g(3).isNotEmpty() || g(4).isNotEmpty() -> 1800
        g(5).isNotEmpty() || g(6).isNotEmpty() -> 900
        g(7).isNotEmpty() -> num(g(7)) * 3600 + if (g(8).isNotEmpty()) 1800 else num(g(9)) * 60
        g(10).isNotEmpty() -> num(g(10)) * 3600
        g(11).isNotEmpty() -> num(g(11)) * 60 + if (g(12).isNotEmpty()) num(g(12)) else 0
        else -> num(g(13))
    }
}

/** Uhrzeit, wie man sie nach "um", "a las" oder "at" sagt. */
private const val PARTS = "morgens|fruh|vormittags?|mittags?|nachmittags?|abends?|nachts?|de la manana|de la tarde|de la noche|por la manana|por la tarde|por la noche|in the morning|in the afternoon|in the evening|at night"
private const val AMPM = "a ?\\.? ?m\\.?|p ?\\.? ?m\\.?"
private val CLOCK = "$N(?:(?::|\\.| ?h ?| uhr )(\\d{2}))?(?: uhr| hs| h| horas| o'?clock)?(?: (y media|y cuarto|menos cuarto))?(?: ($AMPM))?"

private fun Rest.whenever(now: LocalDateTime, night: Boolean): When {
    val w = When(); val today = now.toLocalDate(); val ahead = { d: LocalDate -> w.date = d }
    fun at(m: MatchResult, i: Int): LocalTime? {
        var h = num(m[i]); var min = m[i + 1].toIntOrNull() ?: 0; if (h > 24 || min > 59) return null
        when (m[i + 2]) { "y media" -> min = 30; "y cuarto" -> min = 15; "menos cuarto" -> { h = (h + 23) % 24; min = 45 } }
        val half = m[i + 3]; if (half.startsWith("p") && h < 12) h += 12; if (half.startsWith("a") && h == 12) h = 0
        if (half.isNotEmpty() || h > 12 || min > 0 && m[i].startsWith("0")) w.clear = true
        return LocalTime.of(h % 24, min)
    }

    // Wiederholung
    take("jeden tag|taglich|todos los dias|cada dia|every day|daily")?.let { w.repeat = "daily"; w.days = DayOfWeek.entries.toSet() }
    take("(?:an |unter der )?(?:wochentags|werktags|jeden wochentag|de lunes a viernes|lunes a viernes|(?:von )?montag bis freitag|weekdays|on weekdays|monday to friday)")?.let { w.repeat = "weekly"; w.days = (1..5).map(DayOfWeek::of).toSet() }
    take("(?:am |los )?(?:wochenenden?|fines? de semana)(?: immer)?")?.takeIf { night }?.let { w.repeat = "weekly"; w.days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }
    val several = "$W(?:(?:, | und | y | and )(?:los |el )?$W)?"
    (take("(?:jeden|jede|cada|todos los|every) $several") ?: Regex("$W").let { null })?.let { m -> w.repeat = "weekly"; w.days = listOf(m[1], m[2]).filter { it.isNotEmpty() }.map(DAYS::getValue).toSet() }
    // "montags", "los lunes" und "on mondays" heißt jede Woche, "am Montag" nicht
    val names = DAYS.keys.filter { !it.endsWith("s") }.joinToString("|"); val spanish = "lunes|martes|miercoles|jueves|viernes|sabado|domingo"
    if (w.repeat.isEmpty()) while (true) { val m = take("(?:(?:,|und|y|and) )?(?:los ($spanish)s?|(?:immer |on )?($names)s)(?: immer)?") ?: break; w.repeat = "weekly"; w.days += DAYS.getValue(m[1].ifEmpty { m[2] }) }
    if (night) { while (true) { val m = take("(?:am |los |el |und |y |and |on |nachsten |este |next )*$W") ?: break; w.days += DAYS.getValue(m[1]) }; if (w.days.size > 1) w.repeat = "weekly" }

    // In zwei Stunden
    take("(?:in|en|dentro de) $LENGTH")?.let { w.exact = now.plusSeconds(seconds(it, 0).toLong()).let { t -> if (t.second > 0) t.plusMinutes(1).truncatedTo(ChronoUnit.MINUTES) else t }; w.clear = true }
    take("(?:fur|lang|por|durante|for) $LENGTH")?.let { w.length = seconds(it, 0) / 60L }

    // Tag
    when {
        take("ubermorgen|pasado manana|(?:the )?day after tomorrow") != null -> ahead(today.plusDays(2))
        else -> {
            val h = take("(?:heute|hoy|today)(?: (morgen|fruh|vormittag|mittag|nachmittag|abend|nacht|por la manana|por la tarde|a la tarde|por la noche|a la noche))?(?: in ($N) wochen?)?") ?: take("(tonight|esta manana|esta tarde|esta noche|this morning|this afternoon|this evening)")
            if (h != null) { ahead(today.plusWeeks(h[3].ifEmpty { "0" }.let(::num).toLong())); w.part = part(h[1]) }
            else (take("(?<!la |esta )(?:morgen|manana|tomorrow)(?: (fruh|vormittag|mittag|nachmittag|abend|nacht|(?:por|a) la (?:manana|tarde|noche)|morning|afternoon|evening|night))?")?.let { ahead(today.plusDays(1)); w.part = part(it[1]) })
        }
    }
    take("(?:in|en|dentro de) $N (tag(?:en)?|dias?|days?|wochen?|semanas?|weeks?|monat(?:en)?|mes(?:es)?|months?)")?.let { m -> val n = num(m[1]).toLong(); val u = m[2]; ahead(if (u[0] == 'd' || u[0] == 't') today.plusDays(n) else if (u[0] == 'm') today.plusMonths(n) else today.plusWeeks(n)) }
    val year = "(?:,? (?:de |del )?(20\\d{2}))?"
    fun day(d: Int, m: Int, y: String) { runCatching { if (y.isNotEmpty()) LocalDate.of(y.toInt().let { if (it < 100) 2000 + it else it }, m, d) else LocalDate.of(today.year, m, d).let { if (it < today) it.plusYears(1) else it } }.getOrNull()?.let(ahead) }
    (take("(?:am |um |den |vom |el |on )?(?:the )?(\\d{1,2})(?:\\.|st|nd|rd|th)? ?(?:de |of )?$M$year"))?.let { day(it[1].toInt(), MONTHS.getValue(it[2]), it[3]) }
        ?: take("(?:on )?$M (?:the )?(\\d{1,2})(?:st|nd|rd|th)?$year")?.let { day(it[2].toInt(), MONTHS.getValue(it[1]), it[3]) }
        ?: take("(?:am |den |el )?(0?[1-9]|[12]\\d|3[01])[./](0?[1-9]|1[0-2])(?:[./](20\\d{2}|\\d{2})|\\.)?(?!\\.?\\d| uhr| hs)")?.takeIf { true }?.let { day(it[1].toInt(), it[2].toInt(), it[3]) }
    if (!night) take("(?:(nachste|kommende|proxima) (?:woche|semana)|next week)(?: am| el| on)?(?: $W)?")?.let { m -> val monday = today.with(DayOfWeek.MONDAY).plusWeeks(1); ahead(if (m[2].isNotEmpty()) monday.with(DAYS.getValue(m[2])) else today.plusWeeks(1)) }
    if (!night) take("(?:am |um |diesen |nachsten |kommenden |nachster |el |este |proximo |on |next |this )*$W(?: (?:nachste woche|que viene|proximo))?(?: (fruh|vormittag|mittag|nachmittag|abend|nacht|(?:por|a) la (?:manana|tarde|noche)|morning|afternoon|evening|night))?")?.let { m ->
        val d = DAYS.getValue(m[1]); if (w.date == null) { ahead(generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == d }); if (Regex("nachste woche").containsMatchIn(m.value)) w.date = today.with(DayOfWeek.MONDAY).plusWeeks(1).with(d) }; part(m[2])?.let { w.part = it }
    }
    // Freitagabend in einem Wort
    if (w.date == null) Regex("(?<!\\p{L})(${DAYS.keys.joinToString("|")})(abend|nachmittag|morgen|mittag|vormittag|nacht)(?!\\p{L})").find(low)?.let { m -> cut(m.range); val d = DAYS.getValue(m[1]); ahead(generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == d }); w.part = part(m[2]) }

    // Uhrzeit
    take("(?:von|zwischen|desde las?|de(?= \\d)|entre las?|from|between) $CLOCK (?:bis|und|hasta las?|a las?|a|y las?|to|until|and) $CLOCK")?.let { w.time = at(it, 1); w.until = at(it, 5) }
    if (w.time == null) (take("(?:um |gegen |ab |bis )?(halb) $N(?: uhr)?") ?: take("(?:um |gegen |ab )?(viertel|dreiviertel|$N(?: minuten)?) ?(nach|vor)? $N(?: uhr)?")?.takeIf { it[3].isNotEmpty() || it[1] == "dreiviertel" })?.let { m ->
        if (m[1] == "halb") w.time = LocalTime.of((num(m[2]) + 23) % 24, 30)
        else { val h = num(m[4]); val x = when { m[1] == "viertel" || m[1] == "dreiviertel" -> 15; else -> num(m[2]) }; w.time = LocalTime.of(h % 24, 0).let { if (m[3] == "nach") it.plusMinutes(x.toLong()) else it.minusMinutes(x.toLong()) } }
    }
    if (w.time == null) take("(half past|quarter past|quarter to) $N")?.let { val h = LocalTime.of(num(it[2]) % 24, 0); w.time = when (it[1]) { "half past" -> h.plusMinutes(30); "quarter past" -> h.plusMinutes(15); else -> h.minusMinutes(15) } }
    if (w.time == null) (take("(?:um|gegen|ab|auf|a las?|para las?|desde las?|sobre las?|at|for|around) $CLOCK") ?: take("$N(?::(\\d{2}))(?: uhr| hs| h| horas)?()(?: ($AMPM))?") ?: take("$N uhr (\\d{2})()()") ?: take("$N(?: ?[.:] ?(\\d{2}))? (?:uhr|hs|horas|o'?clock)()()") ?: take("$N(?::(\\d{2}))?() ?($AMPM)"))?.let { w.time = at(it, 1) }
    // "15 Uhr 30": die Minuten stehen hinter dem Wort
    if (w.time != null && w.time!!.minute == 0) take("(?<=\\s)(?:y |und )?(\\d{2})(?: minutos| minuten)(?! )")?.let { m -> m[1].toInt().takeIf { it < 60 }?.let { w.time = w.time!!.withMinute(it) } }
    take("(?:(?:am|in der|en la) )?($PARTS|morgen|nachmittag|al mediodia|mediodia|noon|mitternacht|medianoche|midnight)")?.let { if (it[1] in listOf("mitternacht", "medianoche", "midnight")) { if (w.time == null) w.time = LocalTime.MIDNIGHT; w.clear = true } else w.part = part(it[1]) ?: w.part }

    // Vor- oder nachmittags?
    fun fix(t: LocalTime): LocalTime = when (w.part) {
        Part.AFTERNOON, Part.EVENING -> if (t.hour in 1..11) t.plusHours(12) else t
        Part.NIGHT -> if (t.hour in 6..11) t.plusHours(12) else if (t.hour == 12) t.minusHours(12) else t
        Part.NOON -> if (t.hour in 1..3) t.plusHours(12) else t
        Part.EARLY, Part.MORNING -> t
        // Ein Termin "um 3" ist nachmittags, ein Wecker nicht
        null -> if (!night && !w.clear && t.hour in 1..6) t.plusHours(12) else t
    }
    w.time = w.time?.let(::fix); w.until = w.until?.let(::fix)?.let { u -> val s = w.time; if (s != null && u <= s && u.hour < 12) u.plusHours(12) else u }
    return w
}

private const val ART = "(?:der|die|das|den|dem|ein|eine|einen|el|la|los|las|un|una|the|a|an|mein|meine|meinen|mi|mis|my|neue|neuen|neues|nueva|nuevo|new)"
private const val DO = "trage?|schreibe?|setze?|mache?|erstelle?|lege?|stelle?|fuge?|notiere?|packe?|gib|pone?|ponme|agrega|agregame|agregar|anade|crea|creame|crear|haz|hazme|hacer|escribe|escribi|anota|anotame|agenda|agendame|agendar|programa|programame|add|put|create|make|set|write|schedule|new|neuer?|neues|nuevo|nueva|activa|quiero|ich mochte|ich will|ich habe|ich muss|tengo que|tengo|i have|kannst du|puedes"
/** Räumt die Bitte weg, übrig bleibt, worum es geht. */
private fun Rest.title(): String {
    var t = text.replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.:;!?])"), "$1").trim(' ', ',', '.', ':', ';', '!', '-')
    var again = true
    while (again) {
        again = false
        val p = plain(t)
        for (r in listOf("(?:$DO)(?: (?:mir|uns|me|dir|bitte|auch|noch|einen|eine|un|una|a|an|que))*", "bitte|por favor|please|mal|dass|daran|que|to|um|am|an|ab|den|de|del|el|la|on|at|for|fur|para|zu|zum|zur|in|im|en|ins|a|al|und|y|and", "[,.:;-]+")) {
            val m = Regex("^(?:$r)(?![\\p{L}\\d])\\s*").find(p)
            if (m != null && m.value.isNotEmpty() && m.value.length < t.length) { t = t.substring(m.value.length).trim(' ', ',', '.', ':', ';'); again = true; break }
        }
        if (again) continue
        Regex("\\s(?:ein|eintragen|an|hinzu|rein|auf|um|am|bitte|por favor|please|in|im|den|el|la|de|en|a|at|on|for|para|fur|y|und|and|von|vom)$").find(plain(t))?.let { t = t.take(it.range.first).trim(' ', ',', '.', ':', ';'); again = true }
    }
    return if (Regex("(?:$DO)?").matches(plain(t))) "" else t.replaceFirstChar { it.uppercase() }
}

private const val LISTS = "(?:[a-z-]+liste|liste|lista(?: de (?:la |las |los |el )?[a-z]+| del [a-z]+)?|(?:shopping |packing |grocery |to-?do |check ?)?list|checklist|to-?do)"
private val APPS = listOf(
    "kalender|calendario|calendar" to "com.xaytag.calendar", "notizen|notizbuch|notas|notes" to "com.xaytag.notes", "budget|presupuesto" to "com.xaytag.budget", "uhr|wecker|reloj|clock" to "com.xaytag.clock", "taschenrechner|rechner|calculadora|calculator" to "com.xaytag.calculator",
    "dateien|dateimanager|archivos|files|galerie|galeria|gallery" to "com.xaytag.files", "telefon|kontakte|telefono|contactos|phone" to "com.xaytag.phone", "nachrichten|sms|mensajes|messages" to "com.xaytag.messages", "mails?|e-?mails?|correos?" to "com.xaytag.mail",
)

/** [pieces]: was zwischen den Pausen gesagt wurde. */
fun understand(pieces: List<String>, now: LocalDateTime): Plan {
    val whole = Rest(pieces.joinToString(". ") { it.trim().trimEnd('.', ',') })
    whole.take("(?:(?:hey|hallo|hola|ok|okay|oye|hi) ?,? ?)?(?:klaus|claus|klaos|claos)"); whole.take("(?:hallo|hola) ")
    val said = whole.text.replace(Regex("\\s+"), " ").trim(' ', ',', '.', '!'); val r = Rest(said)
    if (said.none(Char::isLetterOrDigit)) return Plan(What.NOTE, sure = false)
    // Oft Gehörtes: "Time auf 10 Minuten" ist der Timer
    Regex("(?<!\\p{L})time(?= (?:auf|a|de|for|von) $N (?:$MIN|$HOUR|$SEC))").find(r.low)?.let { return understand(listOf(said.replaceRange(it.range, "Timer")), now) }
    val base = said.replaceFirstChar { it.uppercase() }

    Regex("^(?:offne|mach|offnen|zeige?|starte|abre|abri|abrir|muestra|muestrame|open|show|start)(?: mir| me)?(?: $ART)? ?(?:app |nfd )?(${APPS.joinToString("|") { it.first }})(?: app| auf| offnen)?$").find(plain(said))?.let { m ->
        return Plan(What.OPEN, app = APPS.first { Regex(it.first).matches(m[1]) }.second, text = base)
    }

    if (r.has("timer|taimer|temporizador|temporisador|kurzzeitwecker|eieruhr|countdown|cuenta regresiva") || r.has("(?:stelle?|stell mir|pon|set|starte?) $LENGTH")) {
        val l = r.take("(?:auf |fur |von |mit |de |por |para |of |for )?$LENGTH")
        r.take("(?:$ART )?(?:timer|taimer|temporizador|temporisador|kurzzeitwecker|eieruhr|countdown|cuenta regresiva)"); r.take("minuten|minutos|minutes")
        if (l != null) return Plan(What.TIMER, r.title().takeIf { plain(it) !in listOf("stelle", "stell", "start", "starte", "inicia") }.orEmpty(), seconds = seconds(l, 0), text = base)
        // "Timer 10"
        r.take(N)?.let { return Plan(What.TIMER, seconds = num(it[1]) * 60, text = base, sure = true) }
        return Plan(What.TIMER, text = base)
    }

    if (r.has("wecker|wecke? mich|weck uns|alarma|alarm|despertador|despiertame|despertame|despertarme|wake me(?: up)?")) {
        r.take("(?:$ART )?(?:wecker|wecke? mich|weck uns|alarma|alarm|despertador|despiertame|despertame|despertarme|wake me(?: up)?)")
        val w = r.whenever(now, true); val t = w.exact?.toLocalTime() ?: w.time?.let { if (w.part == null && !w.clear && w.date == now.toLocalDate() && it <= now.toLocalTime() && it.hour < 12) it.plusHours(12) else it } ?: w.part?.let { LocalTime.of(it.usual, 0) }
        // Nur an einem Tag: der nächste, an dem die Uhrzeit noch kommt
        if (w.repeat.isEmpty() && w.days.size == 1 && t != null) { val d = w.days.first(); w.date = generateSequence(now.toLocalDate()) { it.plusDays(1) }.first { it.dayOfWeek == d && it.atTime(t) > now }; w.days = emptySet() }
        return Plan(What.ALARM, r.title().takeIf { it.length > 2 && plain(it) !in listOf("stelle", "stell", "auf") }.orEmpty(), t?.let { (w.date ?: now.toLocalDate()).atTime(it) }, days = w.days, text = base)
    }

    val cal = "(?:(?:in|en|to|on|a) )?(?:$ART )?(?:kalender|calendario|agenda|calendar)"; val event = "termin|cita|reunion|evento|turno|appointment|meeting|event"
    if (!r.has("kalender|calendario|calendar")) Regex("(?<!\\p{L})(?:(?:(auf|in|zu|an|zur) (?:$ART )?|(a|en) (?:$ART )|(to|on) (?:$ART ))|(?:(?:$ART) )*)($LISTS)(?!\\p{L})").find(r.low)?.let { m ->
        val name = r.text.substring(m.groups[4]!!.range).trim(); val before = Rest(r.text.take(m.range.first).replace(Regex("^(\\s*)setz(?=\\p{Ll}{4})", RegexOption.IGNORE_CASE), "$1")).title(); var after = r.text.substring(m.range.last + 1).trim(' ', ',', '.', ':')
        val into = m[1].isNotEmpty() || m[2].isNotEmpty() || m[3].isNotEmpty()
        var title = name.replaceFirstChar { it.uppercase() }
        Regex("^(?:fur|para|for) (.+?)(?=[:,.]| mit | con | with |$)").find(plain(after))?.let { f -> title += " " + after.take(f.value.length); after = after.drop(f.value.length) }
        after = Regex("^[\\s:,.]*(?:(?:mit|con|with|hinzu|ein|namens|que diga)(?!\\p{L})[\\s:,.]*)?").replace(after, "")
        val verb = Regex("^(?:$DO)?(?: (?:mir|bitte|me))*$").matches(plain(before)); val source = if (into && !verb) before + ", " + after else after
        val items = source.split(Regex(",\\s+|;|\\.\\s+|\\n|\\s(?:und|y|and|e|sowie|más|mas|plus)\\s", RegexOption.IGNORE_CASE)).map { it.trim(' ', ',', '.', ':', '-').replace(Regex("^(?:und|y|and|noch|auch|también)\\s+", RegexOption.IGNORE_CASE), "") }.filter { it.any(Char::isLetterOrDigit) && plain(it) !in listOf("hinzu", "bitte", "por favor", "ein", "drauf") }.map { it.replaceFirstChar { c -> c.uppercase() } }
        return Plan(What.LIST, title, items = items, append = into, text = base)
    }

    val sum = Regex("(?<![\\d:.])(?:\\d{1,3}(?:[.,]\\d{3})+|\\d+(?:[.,]\\d+)? ?(?:mil|tausend|thousand|millon|millones|million|millionen)|\\d{4,}|\\d+[.,]\\d{2}|\\d+ ?(?:euros?|dollars?|dolares|reales|pesos|guaranies|gs)|(?:[a-z]+ )?mil|[a-z]+tausend[a-z]*)(?![\\d\\p{L}])").containsMatchIn(r.low)
    val paid = r.has("ausgegeben|bezahlt|gezahlt|gekauft|gekostet|gaste|gastamos|pague|compre|costo|spent|paid|bought|budget|presupuesto|ausgabe|ausgaben|gasto|gastos|expense|guaranies|gs")
    val noteWord = "notiz|notiere?|merke? dir|merk mal|schreibe? auf|toma nota|(?:una )?nota|anota|anotame|note|take a note"
    if (sum && (paid || !r.has("$noteWord|$event|erinnere?|recuerdame|remind|kalender|calendario|calendar") && !Rest(said).whenever(now, false).let { it.time != null || it.date != null && !r.has("gestern|ayer|yesterday|heute|hoy|today") })) {
        r.take("(?:(?:in|im|ins|en|to|al?) )?(?:$ART )?(?:budget|presupuesto|ausgaben?|gastos?|expenses?)(?: ein| hinzu)?"); r.take("trage?|schreibe?|anota|anotame|agrega|registra|add|notiere?")
        return Plan(What.MONEY, text = r.text.replace(Regex("\\s+"), " ").trim(' ', ',', '.', ':'))
    }

    val remind = "erinnere?(?: mich| uns)?(?: bitte)?(?: daran)?|recuerdame|recordame|haceme acordar|recordarme|remind me|(?:$ART )?(?:erinnerung|recordatorio|reminder)"; val task = "(?:$ART )?(?:aufgabe|tarea|task|pendiente)"
    val first = Regex("^(?:$DO|mir|me|bitte| )*(?:$ART )?(?:$noteWord)(?![\\p{L}\\d])").find(r.low)
    if (first != null && !r.has("$remind|$cal|$event")) {
        val t = said.drop(first.value.length).trim(' ', ',', '.', ':').replace(Regex("^(?:dass|que|that|auf|mit|con|sobre|über|:)\\s+", RegexOption.IGNORE_CASE), "")
        return Plan(What.NOTE, text = t.replaceFirstChar { it.uppercase() })
    }

    val isTask = r.has("$remind|$task"); val isEvent = r.has("$cal|$event"); val asked = r.has(remind)
    if (isTask) r.take("$remind|$task"); r.take(cal)
    val w = r.whenever(now, false)
    if (!isTask && !isEvent && !w.any) return Plan(What.NOTE, text = base, sure = false)
    val spanish = r.has("cita|reunion|turno|con|agenda|evento"); val english = r.has("appointment|meeting|with|event")
    // "Termin beim Zahnarzt": Das Wort Termin braucht es nur, wenn sonst nichts Sinnvolles übrig bleibt
    val kept = Rest(r.text); kept.take("(?:$ART )?(?:$event)(?: (?:fur|para|for|namens))?"); var name = kept.title()
    if (name.length < 2 || Regex("^(?:mit|beim?|con|with|at)(?!\\p{L}).*").matches(plain(name))) { val word = Regex("(?<!\\p{L})(?:$event)(?!\\p{L})").find(r.low)?.let { r.text.substring(it.range) } ?: if (isTask) "" else if (spanish) "Cita" else if (english) "Meeting" else "Termin"; name = (word + " " + name.replaceFirstChar { it.lowercase() }).trim().replaceFirstChar { it.uppercase() } }
    val time = w.time ?: w.part?.takeIf { w.date != null || w.repeat.isNotEmpty() || isEvent || isTask }?.let { LocalTime.of(it.usual, 0) }
    val today = now.toLocalDate()
    val day = w.date ?: w.days.takeIf { it.isNotEmpty() && w.repeat == "weekly" }?.let { d -> generateSequence(today) { it.plusDays(1) }.first { it.dayOfWeek in d } } ?: if (time != null && time <= now.toLocalTime()) today.plusDays(1) else today
    val start = w.exact ?: day.atTime(time ?: LocalTime.MIDNIGHT)
    val end = if (time != null && w.until != null) day.atTime(w.until).let { if (it <= start) it.plusDays(1) else it } else start.plusMinutes(w.length ?: 60)
    return Plan(if (isTask) What.TASK else What.EVENT, name, start, end, w.exact == null && time == null, w.repeat, if (w.repeat == "weekly") w.days else emptySet(), append = asked, text = base, sure = isTask || isEvent || w.date != null || w.time != null || w.exact != null)
}

/** Aus mehreren Lesarten die, mit der sich etwas anfangen lässt. Zurück kommt auch der gewählte Text je Stück. */
fun List<Said>.plan(now: LocalDateTime): Pair<Plan, List<Heard>> {
    if (isEmpty()) return Plan(What.NOTE, sure = false) to emptyList()
    val ways = flatMap { s -> s.heard.map { it.language } }.distinct().map { l -> map { s -> s.heard.firstOrNull { it.language == l } ?: s.best } } + listOf(map { it.best })
    return ways.distinct().map { h -> understand(h.map { it.text }, now) to h }.maxBy { (p, h) -> h.map { it.score }.average() + if (p.sure) 0.4 else 0.0 }
}

/** Beispiele für die Erkennung, in allen drei Sprachen. */
const val KLAUS_WORDS = "Klaus, morgen um 15 Uhr Zahnarzt in den Kalender. Klaus, agenda una reunión el viernes a las 10. Stell einen Timer auf 10 Minuten. Pon la alarma a las 6:30. Weck mich um 6 Uhr. Einkaufsliste: Milch, Brot, Eier. Lista de compras: pan, leche, yerba. Erinnere mich am Montag an die Miete. Recuérdame pagar la luz mañana. Notiz: Schlüssel ist bei Ana. 50.000 nafta, 25.000 Brot."
