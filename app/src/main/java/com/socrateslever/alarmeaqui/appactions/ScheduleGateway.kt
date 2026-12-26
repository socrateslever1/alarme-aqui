package com.socrateslever.alarmeaqui.appactions

import com.socrateslever.alarmeaqui.data.AlarmSchedule

interface ScheduleGateway {
    suspend fun setSchedule(schedule: AlarmSchedule)
}
