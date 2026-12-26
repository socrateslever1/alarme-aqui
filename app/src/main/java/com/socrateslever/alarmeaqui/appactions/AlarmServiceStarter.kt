package com.socrateslever.alarmeaqui.appactions

import com.socrateslever.alarmeaqui.data.Alarm

interface AlarmServiceStarter {
    suspend fun stopCurrentAlarm(alarmId: String): Boolean
    fun startAlarm(alarm: Alarm)
}
