package com.socrateslever.alarmeaqui.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socrateslever.alarmeaqui.ui.components.LanguageSwitchingOverlay
import com.socrateslever.alarmeaqui.ui.components.LocationOnboardingScene
import com.socrateslever.alarmeaqui.ui.viewmodel.OnboardingAction
import com.socrateslever.alarmeaqui.ui.viewmodel.OnboardingEffect
import com.socrateslever.alarmeaqui.ui.viewmodel.OnboardingViewModel

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinished: () -> Unit,
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                OnboardingEffect.Completed -> onFinished()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LocationOnboardingScene(
            modifier = Modifier.fillMaxSize(),
            isDarkMode = com.socrateslever.alarmeaqui.ui.theme.LocalAppDark.current,
            currentLanguage = uiState.value.currentLanguage,
            onToggleLanguage = { viewModel.onAction(OnboardingAction.LanguageToggled) },
            onAnimationFinished = {
                viewModel.onAction(OnboardingAction.Completed)
            },
        )
        LanguageSwitchingOverlay(
            visible = uiState.value.isLocaleSwitching,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
