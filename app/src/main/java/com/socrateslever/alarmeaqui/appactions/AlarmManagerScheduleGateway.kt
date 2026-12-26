package com.socrateslever.alarmeaqui.appactions

import android.content.Context
import com.socrateslever.alarmeaqui.data.AlarmSchedule
import com.socrateslever.alarmeaqui.service.ScheduleManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class AlarmManagerScheduleGateway @Inject constructor(
    @ApplicationContext context: Context
) : ScheduleGateway {
    private val scheduleManager = ScheduleManager(context)

    override suspend fun setSchedule(schedule: AlarmSchedule) {
        scheduleManager.setSchedule(schedule)
    }
}
