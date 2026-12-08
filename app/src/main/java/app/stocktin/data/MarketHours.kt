package app.stocktin.data

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Horario de la bolsa de EE.UU. (hora de Nueva York). Desde diciembre de 2026 Nasdaq y NYSE Arca
 * operan 23 horas los días hábiles: pre-apertura desde las 4:00, rueda de 9:30 a 16:00,
 * post-cierre hasta las 20:00, una hora de pausa y la sesión nocturna de 21:00 a 4:00 (empieza
 * el domingo a la noche y termina el viernes a las 20:00).
 */
object MarketHours {

    private val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
    private val PRE_OPEN = LocalTime.of(4, 0)
    private val OPEN = LocalTime.of(9, 30)
    private val CLOSE = LocalTime.of(16, 0)
    private val POST_CLOSE = LocalTime.of(20, 0)
    private val OVERNIGHT = LocalTime.of(21, 0)

    enum class Phase { PRE, OPEN, POST, BREAK, OVERNIGHT, CLOSED }

    /** En qué parte del día está la bolsa y cuándo es el próximo cambio (apertura o cierre de la rueda). */
    data class Status(val phase: Phase, val next: ZonedDateTime) {
        val opensNext: Boolean get() = phase != Phase.OPEN
    }

    /**
     * Si hay precios para mirar: pre-apertura, rueda o post-cierre. La sesión nocturna no cuenta
     * porque Yahoo todavía no publica sus precios.
     */
    fun isUsActive(now: ZonedDateTime = ZonedDateTime.now(NEW_YORK)): Boolean =
        status(now).phase in setOf(Phase.PRE, Phase.OPEN, Phase.POST)

    /** No cuenta los feriados de EE.UU. (para eso está el estado que manda Yahoo). */
    fun status(now: ZonedDateTime = ZonedDateTime.now(NEW_YORK)): Status {
        val ny = now.withZoneSameInstant(NEW_YORK)
        val weekday = ny.dayOfWeek != DayOfWeek.SATURDAY && ny.dayOfWeek != DayOfWeek.SUNDAY
        val time = ny.toLocalTime()
        val phase = when {
            // La sesión nocturna del lunes arranca el domingo a las 21:00.
            ny.dayOfWeek == DayOfWeek.SUNDAY -> if (time >= OVERNIGHT) Phase.OVERNIGHT else Phase.CLOSED
            !weekday -> Phase.CLOSED
            time < PRE_OPEN -> Phase.OVERNIGHT
            time < OPEN -> Phase.PRE
            time < CLOSE -> Phase.OPEN
            time < POST_CLOSE -> Phase.POST
            // El viernes no hay sesión nocturna: sigue el domingo.
            ny.dayOfWeek == DayOfWeek.FRIDAY -> Phase.CLOSED
            time < OVERNIGHT -> Phase.BREAK
            else -> Phase.OVERNIGHT
        }
        val next = if (phase == Phase.OPEN) {
            ny.with(CLOSE)
        } else {
            // La próxima apertura: hoy si todavía no abrió, si no el siguiente día hábil.
            var day = if (weekday && time < OPEN) ny.toLocalDate() else ny.toLocalDate().plusDays(1)
            while (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) day = day.plusDays(1)
            day.atTime(OPEN).atZone(NEW_YORK)
        }
        return Status(phase, next.withSecond(0).withNano(0))
    }

    /** Cuándo arranca la próxima sesión nocturna (21:00 de Nueva York; el viernes no hay, sigue el domingo). */
    fun nextOvernight(now: ZonedDateTime): ZonedDateTime {
        val ny = now.withZoneSameInstant(NEW_YORK)
        var day = if (ny.toLocalTime() < OVERNIGHT) ny.toLocalDate() else ny.toLocalDate().plusDays(1)
        while (day.dayOfWeek == DayOfWeek.FRIDAY || day.dayOfWeek == DayOfWeek.SATURDAY) day = day.plusDays(1)
        return day.atTime(OVERNIGHT).atZone(NEW_YORK)
    }

    /** "3 h 12 min", "45 min" o "1 min". */
    fun countdown(from: ZonedDateTime, to: ZonedDateTime): String {
        val minutes = Duration.between(from, to).toMinutes().coerceAtLeast(1)
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "$m min"
            m == 0L -> "$h h"
            else -> "$h h $m min"
        }
    }
}

/** Horario de BYMA para acciones y CEDEARs (T+1): de 10:30 a 18:00 en Buenos Aires desde noviembre de 2026. */
object BymaHours {

    private val BUENOS_AIRES: ZoneId = ZoneId.of("America/Argentina/Buenos_Aires")
    private val OPEN = LocalTime.of(10, 30)
    private val CLOSE = LocalTime.of(18, 0)
    /** Yahoo sigue con el horario viejo (de 11:00 a 17:00): después no publica más precios. */
    private val YAHOO_CLOSE = LocalTime.of(17, 0)

    /** La próxima apertura de BYMA (hoy si todavía no abrió; no cuenta feriados). */
    fun nextOpen(now: ZonedDateTime): ZonedDateTime {
        val ba = now.withZoneSameInstant(BUENOS_AIRES)
        var day = if (ba.toLocalTime() < OPEN) ba.toLocalDate() else ba.toLocalDate().plusDays(1)
        while (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) day = day.plusDays(1)
        return day.atTime(OPEN).atZone(BUENOS_AIRES)
    }

    /** El cierre de la rueda de hoy. */
    fun close(now: ZonedDateTime): ZonedDateTime = now.withZoneSameInstant(BUENOS_AIRES).with(CLOSE).withSecond(0).withNano(0)

    /** Si BYMA está en horario de rueda (no cuenta los feriados). */
    fun isOpen(now: ZonedDateTime = ZonedDateTime.now(BUENOS_AIRES)): Boolean {
        val ba = now.withZoneSameInstant(BUENOS_AIRES)
        if (ba.dayOfWeek == DayOfWeek.SATURDAY || ba.dayOfWeek == DayOfWeek.SUNDAY) return false
        val time = ba.toLocalTime()
        return time >= OPEN && time < CLOSE
    }

    /**
     * Feriado en BYMA: en horario de rueda el Merval no tiene precios de hoy. Se mira desde las
     * 11:15, porque Yahoo empieza a publicar a las 11.
     */
    fun holiday(merval: Quote?, now: ZonedDateTime = ZonedDateTime.now(BUENOS_AIRES)): Boolean {
        if (merval == null || merval.time <= 0 || !isOpen(now)) return false
        val ba = now.withZoneSameInstant(BUENOS_AIRES)
        if (ba.toLocalTime() < LocalTime.of(11, 15)) return false
        return java.time.Instant.ofEpochSecond(merval.time).atZone(BUENOS_AIRES).toLocalDate() != ba.toLocalDate()
    }

    /** La última hora de la rueda: BYMA sigue operando pero el precio de Yahoo quedó en el de las 17. */
    fun yahooFrozen(now: ZonedDateTime = ZonedDateTime.now(BUENOS_AIRES)): Boolean =
        isOpen(now) && now.withZoneSameInstant(BUENOS_AIRES).toLocalTime() >= YAHOO_CLOSE

    /**
     * El estado de un símbolo de BYMA (.BA): Yahoo lo da por cerrado a las 17, pero la rueda sigue
     * hasta las 18. Null si no es de BYMA o si no hace falta corregir lo que dice Yahoo.
     */
    fun label(quote: Quote, now: ZonedDateTime = ZonedDateTime.now(BUENOS_AIRES)): String? {
        if (!quote.symbol.endsWith(".BA") || !yahooFrozen(now) || quote.marketState == "REGULAR") return null
        // Si el último precio no es de hoy, BYMA no abrió (feriado): no se corrige.
        val today = now.withZoneSameInstant(BUENOS_AIRES).toLocalDate()
        val last = java.time.Instant.ofEpochSecond(quote.time).atZone(BUENOS_AIRES).toLocalDate()
        if (quote.time <= 0 || last != today) return null
        return "Abierto hasta las 18 · precio de las 17"
    }
}
