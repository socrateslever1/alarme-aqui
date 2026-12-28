package com.socrateslever.alarmeaqui.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.ui.theme.GeoAlarmTheme

enum class NavTab(
    @StringRes val labelRes: Int, val iconVec: ImageVector
) {
    HOME(R.string.tab_alarms, Icons.Filled.Alarm),
    TIME(R.string.tab_time, Icons.Filled.Timer),
    REMINDERS(R.string.tab_reminders, Icons.Filled.Notifications),
    PRESENCE(R.string.tab_presence, Icons.Filled.Sensors),
    // Rótulo curto na barra: com 5 abas, "Configurações" estourava 360dp.
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BottomNavBar(
    modifier: Modifier = Modifier,
    currentTab: NavTab,
    onHomeClick: () -> Unit,
    onTimeClick: () -> Unit = {},
    onRemindersClick: () -> Unit,
    onPresenceClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    showRemindersBadge: Boolean = false,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors().copy(
            toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            toolbarContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        expandedShadowElevation = 6.dp,
        collapsedShadowElevation = 6.dp,
    ) {
        val tabs = NavTab.entries.toTypedArray()
        val haptic = LocalHapticFeedback.current
        tabs.forEach { tab ->
            val selected = currentTab == tab
            val onClick = when (tab) {
                NavTab.HOME -> onHomeClick
                NavTab.TIME -> onTimeClick
                NavTab.REMINDERS -> onRemindersClick
                NavTab.PRESENCE -> onPresenceClick
                NavTab.SETTINGS -> onSettingsClick
            }

            Box {
                if (selected) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClick()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.animateContentSize()
                        ) {
                            Icon(
                                tab.iconVec,
                                contentDescription = stringResource(tab.labelRes),
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = stringResource(tab.labelRes),
                                modifier = Modifier.padding(start = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    // Unselected tabs are icon-only so long PT labels
                    // ("Configurações") never squeeze the bar.
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClick()
                        },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            tab.iconVec,
                            contentDescription = stringResource(tab.labelRes),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                if (tab == NavTab.REMINDERS && showRemindersBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.error,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(8.dp)
                    ) {}
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppNavigationRail(
    modifier: Modifier = Modifier,
    currentTab: NavTab,
    onHomeClick: () -> Unit,
    onTimeClick: () -> Unit = {},
    onRemindersClick: () -> Unit,
    onPresenceClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    showRemindersBadge: Boolean = false,
) {
    VerticalFloatingToolbar(
        expanded = true,
        modifier = modifier.padding(16.dp),
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors().copy(
            toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            toolbarContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        val haptic = LocalHapticFeedback.current
        val tabs = NavTab.entries.toTypedArray()

        tabs.forEach { tab ->
            val selected = currentTab == tab
            val onClick = when (tab) {
                NavTab.HOME -> onHomeClick
                NavTab.TIME -> onTimeClick
                NavTab.REMINDERS -> onRemindersClick
                NavTab.PRESENCE -> onPresenceClick
                NavTab.SETTINGS -> onSettingsClick
            }

            Box {
                if (selected) {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClick()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        Icon(
                            tab.iconVec,
                            contentDescription = stringResource(tab.labelRes),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                } else {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onClick()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(
                            horizontal = 16.dp, vertical = 16.dp
                        ),
                    ) {
                        Icon(
                            tab.iconVec,
                            contentDescription = stringResource(tab.labelRes),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                if (tab == NavTab.REMINDERS && showRemindersBadge) {
                    Surface(
                        color = MaterialTheme.colorScheme.error,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(8.dp)
                    ) {}
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun BottomNavBarPreview() {
    GeoAlarmTheme {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            BottomNavBar(
                currentTab = NavTab.HOME,
                onHomeClick = {},
                onRemindersClick = {},
                onSettingsClick = {},
                showRemindersBadge = true,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NavigationRailPreview() {
    GeoAlarmTheme {
        AppNavigationRail(
            currentTab = NavTab.HOME,
            onHomeClick = {},
            onRemindersClick = {},
            onSettingsClick = {},
            showRemindersBadge = true,
        )
    }
}
