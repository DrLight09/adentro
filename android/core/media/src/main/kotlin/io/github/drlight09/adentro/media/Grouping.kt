package io.github.drlight09.adentro.media

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Agrupa por mes conservando el orden recibido (más reciente primero). */
fun <T> groupByMonth(items: List<T>, zone: ZoneId, millis: (T) -> Long): List<Pair<YearMonth, List<T>>> =
    items.groupBy { YearMonth.from(Instant.ofEpochMilli(millis(it)).atZone(zone)) }.toList()
