package com.socrateslever.alarmeaqui.time

import java.util.Calendar

/**
 * Regras puras do lote tempo/esquecimento: próximo disparo do alarme de
 * horário, soneca, escalada do temporizador e saída do raio de casa.
 * Dias da semana no padrão do app: 1 = domingo … 7 = sábado
 * (Calendar.DAY_OF_WEEK), máscara com bit (dia - 1).
 */
object TimeLogic {

    fun daysMask(days: Set<Int>): Int =
        days.filter { it in 1..7 }.fold(0) { acc, day -> acc or (1 shl (day - 1)) }

    fun daysFromMask(mask: Int): Set<Int> =
        (1..7).filter { day -> mask and (1 shl (day - 1)) != 0 }.toSet()

    /**
     * Próximo disparo do alarme de horário depois de [nowMillis].
     * Sem dias marcados = uma vez só, no próximo horário (hoje ou amanhã).
     * Null só se o horário for inválido.
     */
    fun nextClockTriggerMillis(
        hour: Int,
        minute: Int,
        daysMask: Int,
        nowMillis: Long,
    ): Long? {
        if (hour !in 0..23 || minute !in 0..59) return null
        val days = daysFromMask(daysMask)
        for (offset in 0..7) {
            val candidate = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, offset)
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (candidate.timeInMillis <= nowMillis) continue
            if (days.isEmpty()) return candidate.timeInMillis
            if (candidate.get(Calendar.DAY_OF_WEEK) in days) {
                return candidate.timeInMillis
            }
        }
        return null
    }

    /** Soneca: novo disparo daqui a [snoozeMinutes] (padrão 10). */
    fun snoozeTriggerMillis(nowMillis: Long, snoozeMinutes: Int): Long =
        nowMillis + snoozeMinutes.coerceIn(1, 60) * 60_000L

    /** Depois de tocar, o alarme de uma vez só desliga; o semanal continua. */
    fun staysEnabledAfterRing(daysMask: Int): Boolean = daysMask != 0

    /**
     * Escalada do temporizador (comida no fogo): se ninguém desligar,
     * o toque repete mais forte a cada degrau. Degrau 0 é o toque inicial.
     */
    fun timerEscalationStep(elapsedRingingMillis: Long): Int = when {
        elapsedRingingMillis < 30_000L -> 0
        elapsedRingingMillis < 90_000L -> 1
        elapsedRingingMillis < 180_000L -> 2
        else -> 3
    }

    /** Teto do toque do temporizador para não drenar a bateria a noite toda. */
    const val TIMER_RING_MAX_MILLIS = 15 * 60_000L

    fun timerRingExpired(elapsedRingingMillis: Long): Boolean =
        elapsedRingingMillis >= TIMER_RING_MAX_MILLIS

    /** Padrão de vibração por degrau (espera, vibra, pausa, vibra…). */
    fun vibrationPatternForStep(step: Int): LongArray = when (step) {
        0 -> longArrayOf(0, 400, 250, 400)
        1 -> longArrayOf(0, 600, 200, 600, 200, 600)
        2 -> longArrayOf(0, 800, 150, 800, 150, 800)
        else -> longArrayOf(0, 1000, 100, 1000, 100, 1000)
    }

    /** Vibração do perigo: três pulsos curtos e secos, distinta da chegada. */
    val DANGER_VIBRATION = longArrayOf(0, 180, 120, 180, 120, 500)

    /** Vibração da chegada (a mesma de sempre, não mexer). */
    val ARRIVAL_VIBRATION = longArrayOf(0, 500, 200, 500)

    /**
     * "Esqueci ligado": avisa ao sair do raio de casa com o item ligado.
     * Histerese: só considera saída além do raio + margem, para o GPS
     * tremendo na porta não disparar.
     */
    fun hasLeftHome(
        distanceFromHomeMeters: Double,
        exitRadiusMeters: Double,
        marginMeters: Double = 30.0,
    ): Boolean = distanceFromHomeMeters > exitRadiusMeters + marginMeters

    /** Temporizador nomeado do item esquecido: 0 = sem temporizador. */
    fun forgotTimerEndsAt(armedAtMillis: Long, timerMinutes: Int): Long? =
        if (timerMinutes > 0) armedAtMillis + timerMinutes * 60_000L else null

    /** Texto curto de contagem regressiva: "04:59" ou "1:04:59". */
    fun countdownText(remainingMillis: Long): String {
        val totalSeconds = (remainingMillis.coerceAtLeast(0) + 999) / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }
}
