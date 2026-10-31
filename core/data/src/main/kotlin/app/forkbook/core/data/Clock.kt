package app.forkbook.core.data

/** Wall-clock time in epoch ms. Injected, so tests control it. */
fun interface Clock {
    fun now(): Long
}
