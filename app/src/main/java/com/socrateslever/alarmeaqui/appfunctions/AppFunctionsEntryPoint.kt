package com.socrateslever.alarmeaqui.appfunctions

import com.socrateslever.alarmeaqui.appactions.StartAlarmUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppFunctionsEntryPoint {
    fun startAlarmUseCase(): StartAlarmUseCase
}
