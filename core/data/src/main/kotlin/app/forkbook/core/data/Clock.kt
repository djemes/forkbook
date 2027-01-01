package app.forkbook.core.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Wall-clock time in epoch ms. Injected, so tests control it. */
fun interface Clock {
    fun now(): Long
}

/** The day it is where the phone is: plans are kept by local date. */
fun Clock.today(zone: ZoneId = ZoneId.systemDefault()): LocalDate = dayOf(now(), zone)

fun dayOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
