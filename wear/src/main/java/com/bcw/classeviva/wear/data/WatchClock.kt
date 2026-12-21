package com.bcw.classeviva.wear.data

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import com.bcw.classeviva.data.DebugOverrides
import com.bcw.classeviva.data.timetable.LivePlan
import com.bcw.classeviva.util.Dates
import kotlinx.coroutines.delay
import java.time.LocalDateTime

/**
 * L'ora di BCW Companion: quella vera o, dal menu di debug, un'ora simulata che va avanti da sola. Riquadri e
 * complicazioni usano sempre l'ora vera.
 */
object WatchClock {
    private var anchorMinute: Int? = null
    private var anchorTime = 0L

    fun millis(): Long {
        val minute = DebugOverrides.nowMinute
        if (minute == null) {
            anchorMinute = null
            return Dates.epochMillis(Dates.now())
        }
        val elapsed = SystemClock.elapsedRealtime()
        if (minute != anchorMinute) {
            anchorMinute = minute
            anchorTime = elapsed
        }
        return LivePlan.dayStart(Dates.today()) + minute * 60_000L + (elapsed - anchorTime)
    }

    fun now(): LocalDateTime = Dates.fromEpochMillis(millis())

    val isSimulated: Boolean get() = DebugOverrides.nowMinute != null
}

/** L'ora (millisecondi), aggiornata all'inizio di ogni minuto o, con `seconds`, di ogni secondo. */
@Composable
fun rememberClock(seconds: Boolean = false): State<Long> {
    val state = remember { mutableLongStateOf(WatchClock.millis()) }
    // L'ora simulata cambia subito, senza aspettare il passo successivo.
    val simulated = DebugOverrides.nowMinute
    LaunchedEffect(seconds, simulated) {
        val step = if (seconds) 1_000L else 60_000L
        while (true) {
            val now = WatchClock.millis()
            state.longValue = now
            delay(step - now % step)
        }
    }
    return state
}
