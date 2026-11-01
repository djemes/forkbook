package app.forkbook.core.data.timer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TimerEntryPoint {
    fun engine(): TimerEngine
}

/** The database work outlives `onReceive`, so it holds the broadcast open with `goAsync`. */
private fun BroadcastReceiver.engineWork(context: Context, work: suspend (TimerEngine) -> Unit) {
    val pending = goAsync()
    val engine = EntryPointAccessors.fromApplication(context.applicationContext, TimerEntryPoint::class.java).engine()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            work(engine)
        } finally {
            pending.finish()
        }
    }
}

/** Alarms and the buttons on timer notifications. Private to the app: everything arrives through [pending]. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart ?: return
        engineWork(context) { engine ->
            when (intent.action) {
                ACTION_END -> engine.alarmFired(id)
                ACTION_RING_OUT -> engine.ringOut(id)
                ACTION_PAUSE -> engine.pause(id)
                ACTION_RESUME -> engine.resume(id)
                ACTION_ADD_MINUTE -> engine.addMinute(id)
                ACTION_CANCEL -> engine.remove(id)
            }
        }
    }

    companion object {
        const val ACTION_END = "app.forkbook.timer.END"
        const val ACTION_RING_OUT = "app.forkbook.timer.RING_OUT"
        const val ACTION_PAUSE = "app.forkbook.timer.PAUSE"
        const val ACTION_RESUME = "app.forkbook.timer.RESUME"
        const val ACTION_ADD_MINUTE = "app.forkbook.timer.ADD_MINUTE"
        const val ACTION_CANCEL = "app.forkbook.timer.CANCEL"

        /** The action and the timer's id make each intent unique, so timers never replace each other's alarms. */
        fun pending(context: Context, action: String, id: String): PendingIntent {
            val intent = Intent(context, TimerReceiver::class.java).setAction(action).setData("timer:$id".toUri())
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

/** What can leave running timers out of step with Android's alarms (planning/ARCHITECTURE.md §8). */
class TimerRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val restarted = intent.action == Intent.ACTION_BOOT_COMPLETED
        engineWork(context) { it.recover(restarted) }
    }
}
