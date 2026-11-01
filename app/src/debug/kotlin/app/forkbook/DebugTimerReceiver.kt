package app.forkbook

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.forkbook.core.data.timer.TimerEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Debug builds only: starts a timer from adb, for the test matrix in planning/ARCHITECTURE.md §8.
 * `adb -s emulator-5554 shell am broadcast -n app.forkbook/.DebugTimerReceiver --el seconds 10 --es label Bake`
 * starts one; adding `--es stop <label>` instead stops the timer with that label, as the notification's Stop does.
 */
@AndroidEntryPoint
class DebugTimerReceiver : BroadcastReceiver() {
    @Inject lateinit var engine: TimerEngine

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val stop = intent.getStringExtra("stop")
                if (stop != null) {
                    engine.timers.first().firstOrNull { it.label == stop }?.let { engine.remove(it.id) }
                } else {
                    engine.start(intent.getStringExtra("label") ?: "Test", null, null, intent.getLongExtra("seconds", 10L) * 1000L)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
