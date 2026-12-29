package com.minimaltv.launcher.data.system

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.minimaltv.launcher.FonseTvApplication
import com.minimaltv.launcher.overlay.RemoteShortcutAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val active: Boolean = false,
    val totalMinutes: Int = 0,
    val remainingSeconds: Int = 0
) {
    val remainingMinutesRounded: Int
        get() = if (remainingSeconds <= 0) 0 else ((remainingSeconds + 59) / 60)
}

/**
 * Temporizador de apagado / suspensión del televisor (15, 30, 45, 60 o 90 min).
 * Al vencer, pausa la reproducción activa y suspende la pantalla vía AccessibilityService
 * (GLOBAL_ACTION_LOCK_SCREEN, API 28+) sin requerir root ni alterar drivers del TV.
 */
object SleepTimerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var timerJob: Job? = null

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    val presetMinutes = listOf(0, 15, 30, 45, 60, 90)

    fun setMinutes(context: Context, minutes: Int) {
        val appCtx = context.applicationContext
        timerJob?.cancel()
        timerJob = null

        if (minutes <= 0) {
            _state.value = SleepTimerState()
            return
        }

        val totalSec = minutes * 60
        _state.value = SleepTimerState(
            active = true,
            totalMinutes = minutes,
            remainingSeconds = totalSec
        )

        timerJob = scope.launch {
            var remaining = totalSec
            while (remaining > 0) {
                delay(1000L)
                remaining -= 1
                _state.value = SleepTimerState(
                    active = true,
                    totalMinutes = minutes,
                    remainingSeconds = remaining
                )
                if (remaining == 60) {
                    showToast(appCtx, "Fonse TV: el televisor se suspenderá en 1 minuto")
                }
            }

            _state.value = SleepTimerState()
            executeSleep(appCtx)
        }
    }

    fun cyclePreset(context: Context): Int {
        val current = if (_state.value.active) _state.value.totalMinutes else 0
        val next = when (current) {
            0 -> 15
            15 -> 30
            30 -> 60
            else -> 0
        }
        setMinutes(context, next)
        return next
    }

    private fun executeSleep(appCtx: Context) {
        mainHandler.post {
            // 1. Pausar música activa (ej. Spotify en segundo plano)
            runCatching {
                val app = appCtx as? FonseTvApplication
                val mon = app?.sharedNowPlayingMonitor
                if (mon?.state?.value?.isPlaying == true) {
                    mon.togglePlayPause()
                }
            }
            // 2. Suspender/bloquear pantalla mediante AccessibilityService (API 28+)
            val slept = RemoteShortcutAccessibilityService.requestSleepNow()
            if (!slept) {
                Toast.makeText(
                    appCtx,
                    "Temporizador finalizado · Activa Accesibilidad de Fonse TV para suspender la pantalla",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showToast(context: Context, message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
}
