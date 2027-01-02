package com.socrateslever.alarmeaqui.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.media.RingtoneManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socrateslever.alarmeaqui.R
import com.socrateslever.alarmeaqui.data.AppTheme
import com.socrateslever.alarmeaqui.data.DistanceUnitPreference
import com.socrateslever.alarmeaqui.data.DistanceUnitSystem
import com.socrateslever.alarmeaqui.data.PaymentShortcut
import com.socrateslever.alarmeaqui.data.RingtoneSettings
import com.socrateslever.alarmeaqui.util.FullScreenIntentPermissionHelper
import com.socrateslever.alarmeaqui.util.PlayStoreListingLauncher
import com.socrateslever.alarmeaqui.util.SamsungNowBarGuide
import com.socrateslever.alarmeaqui.util.WebPageLauncher
import com.socrateslever.alarmeaqui.ui.viewmodel.SettingsAction
import com.socrateslever.alarmeaqui.ui.viewmodel.SettingsViewModel
import com.socrateslever.alarmeaqui.utils.AudioUtils
import com.socrateslever.alarmeaqui.utils.DistanceUnitResolver
import com.socrateslever.alarmeaqui.utils.PaymentShortcutAvailability
import com.socrateslever.alarmeaqui.utils.PaymentShortcutNotifier
import com.google.android.gms.oss.licenses.v2.OssLicensesMenuActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

private const val PRIVACY_POLICY_URL = "https://socrateslever1.github.io/alarme-aqui/privacy-policy.html"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val ringtoneSettings by viewModel.ringtoneSettings.collectAsStateWithLifecycle()
    val paymentShortcut by viewModel.paymentShortcut.collectAsStateWithLifecycle()
    val distanceUnitPreference by viewModel.distanceUnitPreference.collectAsStateWithLifecycle()
    val appTheme by viewModel.appTheme.collectAsStateWithLifecycle()
    val currentLanguage = viewModel.currentLanguage
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val effectiveDistanceUnit = remember(configuration, distanceUnitPreference) {
        DistanceUnitResolver.resolve(context, distanceUnitPreference)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val languageSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ringtonePickerTitle = stringResource(R.string.ringtone_select)
    val openSourceLicensesTitle = stringResource(R.string.open_source_licenses)
    var canUseFullScreenIntent by remember {
        mutableStateOf(FullScreenIntentPermissionHelper.canUseFullScreenIntent(context))
    }
    var installedPaymentShortcuts by remember {
        mutableStateOf(PaymentShortcutAvailability.installedShortcuts(context))
    }
    val effectivePaymentShortcut = paymentShortcut?.takeIf {
        it in installedPaymentShortcuts
    }

    fun refreshFullScreenIntentState() {
        canUseFullScreenIntent = FullScreenIntentPermissionHelper.canUseFullScreenIntent(context)
    }

    fun refreshInstalledPaymentShortcuts() {
        installedPaymentShortcuts = PaymentShortcutAvailability.installedShortcuts(context)
    }

    fun openFullScreenIntentSettings() {
        val intent = FullScreenIntentPermissionHelper.createSettingsIntent(context)
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            context.startActivity(FullScreenIntentPermissionHelper.createAppDetailsIntent(context))
        }
    }

    fun openOpenSourceLicenses() {
        OssLicensesMenuActivity.setActivityTitle(openSourceLicensesTitle)
        context.startActivity(Intent(context, OssLicensesMenuActivity::class.java))
    }

    fun openPlayStoreListing() {
        PlayStoreListingLauncher.open(context)
    }

    fun openPrivacyPolicy() {
        WebPageLauncher.open(context, PRIVACY_POLICY_URL)
    }

    fun openSamsungNowBarGuide() {
        WebPageLauncher.open(context, SamsungNowBarGuide.url(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshFullScreenIntentState()
                refreshInstalledPaymentShortcuts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Ringtone picker launcher
    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.getParcelableExtra<android.net.Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val uriString = uri?.toString()
            val name = if (uriString != null) AudioUtils.getRingtoneName(context, uriString) else null
            viewModel.onAction(SettingsAction.RingtoneSelected(uriString, name))
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(top = innerPadding.calculateTopPadding())
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            val configuration = LocalConfiguration.current
            val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            if (isLandscape) {
                // LANDSCAPE: Two Columns
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Left Column: General
                    Column(
                        modifier = Modifier
                            .weight(1f)
                    ) {
                        SettingsGeneralSection(
                            currentLanguage = currentLanguage,
                            distanceUnitPreference = distanceUnitPreference,
                            effectiveDistanceUnit = effectiveDistanceUnit,
                            onLanguageClick = { viewModel.onAction(SettingsAction.LanguageSheetRequested) },
                            onDistanceUnitClick = {
                                viewModel.onAction(SettingsAction.DistanceUnitSheetRequested)
                            },
                            onClearPlaceHistoryClick = {
                                viewModel.onAction(SettingsAction.PlaceHistoryClearRequested)
                                android.widget.Toast.makeText(
                                    context,
                                    R.string.place_history_cleared,
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        SettingsAppearanceSection(
                            selectedTheme = appTheme,
                            onThemeSelected = { viewModel.onAction(SettingsAction.ThemeSelected(it)) },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        SettingsAlarmSection(
                            ringtoneSettings = ringtoneSettings,
                            paymentShortcut = effectivePaymentShortcut,
                            paymentShortcutAvailable = installedPaymentShortcuts.isNotEmpty(),
                            showFullScreenIntentSetting = FullScreenIntentPermissionHelper.isRequired(),
                            showSamsungNowBarGuide = SamsungNowBarGuide.isSupportedDevice(),
                            canUseFullScreenIntent = canUseFullScreenIntent,
                            onRingtoneClick = { viewModel.onAction(SettingsAction.RingtoneSheetRequested) },
                            onPaymentShortcutClick = {
                                viewModel.onAction(SettingsAction.PaymentShortcutSheetRequested)
                            },
                            onFullScreenIntentClick = {
                                viewModel.onAction(SettingsAction.FullScreenIntentSheetRequested)
                            },
                            onSamsungNowBarClick = ::openSamsungNowBarGuide,
                        )
                    }

                    // Right Column: About
                    Column(
                        modifier = Modifier
                            .weight(1f)
                    ) {
                        SettingsPrivacySection(
                            showAdPrivacyOptions = false,
                            onAdPrivacyOptionsClick = {
                                context.findActivity()?.let {
                                    viewModel.onAction(SettingsAction.AdPrivacyOptionsRequested(it))
                                }
                            },
                            onPrivacyPolicyClick = ::openPrivacyPolicy,
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        SettingsAboutSection(
                            currentVersion = viewModel.currentVersion,
                            onRateAppClick = ::openPlayStoreListing,
                            onOpenSourceLicensesClick = ::openOpenSourceLicenses,
                        )
                    }
                }
            } else {
                // PORTRAIT: Single Column
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(16.dp)
                        .padding(bottom = 100.dp),
                ) {
                    SettingsGeneralSection(
                        currentLanguage = currentLanguage,
                        distanceUnitPreference = distanceUnitPreference,
                        effectiveDistanceUnit = effectiveDistanceUnit,
                        onLanguageClick = { viewModel.onAction(SettingsAction.LanguageSheetRequested) },
                        onDistanceUnitClick = {
                            viewModel.onAction(SettingsAction.DistanceUnitSheetRequested)
                        },
                        onClearPlaceHistoryClick = {
                            viewModel.onAction(SettingsAction.PlaceHistoryClearRequested)
                            android.widget.Toast.makeText(
                                context,
                                R.string.place_history_cleared,
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsAppearanceSection(
                        selectedTheme = appTheme,
                        onThemeSelected = { viewModel.onAction(SettingsAction.ThemeSelected(it)) },
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsAlarmSection(
                        ringtoneSettings = ringtoneSettings,
                        paymentShortcut = effectivePaymentShortcut,
                        paymentShortcutAvailable = installedPaymentShortcuts.isNotEmpty(),
                        showFullScreenIntentSetting = FullScreenIntentPermissionHelper.isRequired(),
                        showSamsungNowBarGuide = SamsungNowBarGuide.isSupportedDevice(),
                        canUseFullScreenIntent = canUseFullScreenIntent,
                        onRingtoneClick = { viewModel.onAction(SettingsAction.RingtoneSheetRequested) },
                        onPaymentShortcutClick = {
                            viewModel.onAction(SettingsAction.PaymentShortcutSheetRequested)
                        },
                        onFullScreenIntentClick = {
                            viewModel.onAction(SettingsAction.FullScreenIntentSheetRequested)
                        },
                        onSamsungNowBarClick = ::openSamsungNowBarGuide,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsPrivacySection(
                        showAdPrivacyOptions = false,
                        onAdPrivacyOptionsClick = {
                            context.findActivity()?.let {
                                viewModel.onAction(SettingsAction.AdPrivacyOptionsRequested(it))
                            }
                        },
                        onPrivacyPolicyClick = ::openPrivacyPolicy,
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    SettingsAboutSection(
                        currentVersion = viewModel.currentVersion,
                        onRateAppClick = ::openPlayStoreListing,
                        onOpenSourceLicensesClick = ::openOpenSourceLicenses,
                    )
                }
            }
        }
    }

    // Language Bottom Sheet
    if (uiState.showLanguageSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.onAction(SettingsAction.LanguageSheetDismissed) },
            sheetState = languageSheetState,
        ) {
            Text(
                text = stringResource(R.string.language),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, bottom = 16.dp)
            )
            Column(
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                SettingsSelectionItem(
                    text = stringResource(R.string.locale_pt),
                    selected = currentLanguage == "pt",
                    enabled = true,
                    onClick = {
                        coroutineScope.launch {
                            languageSheetState.hide()
                            viewModel.onAction(SettingsAction.LocaleSelected("pt-BR"))
                        }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SettingsSelectionItem(
                    text = stringResource(R.string.locale_zh),
                    selected = currentLanguage == "zh",
                    enabled = true,
                    onClick = {
                        coroutineScope.launch {
                            languageSheetState.hide()
                            viewModel.onAction(SettingsAction.LocaleSelected("zh-TW"))
                        }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SettingsSelectionItem(
                    text = stringResource(R.string.locale_en),
                    selected = currentLanguage == "en",
                    enabled = true,
                    onClick = {
                        coroutineScope.launch {
                            languageSheetState.hide()
                            viewModel.onAction(SettingsAction.LocaleSelected("en"))
                        }
                    },
                )
            }
        }
    }

    if (uiState.showDistanceUnitSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                viewModel.onAction(SettingsAction.DistanceUnitSheetDismissed)
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Text(
                text = stringResource(R.string.distance_unit_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, bottom = 16.dp),
            )
            Column(
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                DistanceUnitPreference.entries.forEachIndexed { index, preference ->
                    SettingsSelectionItem(
                        text = distanceUnitPreferenceLabel(preference),
                        selected = distanceUnitPreference == preference,
                        enabled = true,
                        onClick = {
                            viewModel.onAction(SettingsAction.DistanceUnitSelected(preference))
                        },
                    )
                    if (index < DistanceUnitPreference.entries.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }

    // Ringtone Settings Bottom Sheet
    if (uiState.showRingtoneSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.onAction(SettingsAction.RingtoneSheetDismissed) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            // Header with Switch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.settings_ringtone),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = stringResource(R.string.ringtone_feature_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = ringtoneSettings.enabled,
                    onCheckedChange = { viewModel.onAction(SettingsAction.RingtoneEnabledChanged(it)) }
                )
            }

            Column(
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            ) {
                androidx.compose.material3.Button(
                    onClick = {
                        if (uiState.isPreviewPlaying) {
                            viewModel.onAction(SettingsAction.PreviewStopRequested(context))
                        } else {
                            viewModel.onAction(
                                SettingsAction.PreviewPlayRequested(
                                    context,
                                    ringtoneSettings.ringtoneUri,
                                    isDefault = ringtoneSettings.ringtoneUri == null,
                                )
                            )
                        }
                    },
                    enabled = ringtoneSettings.enabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.ringtone_test))
                }
                Text(
                    text = stringResource(R.string.ringtone_test_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // Ringtone selection
            Column(
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
            ) {
                // Default ringtone option with play button
                RingtoneSelectionItem(
                    text = stringResource(R.string.ringtone_default),
                    selected = ringtoneSettings.ringtoneUri == null,
                    enabled = ringtoneSettings.enabled,
                    isPlaying = uiState.isPreviewPlaying && uiState.isPreviewingDefault,
                    onPlayClick = {
                        if (uiState.isPreviewPlaying && uiState.isPreviewingDefault) {
                            viewModel.onAction(SettingsAction.PreviewStopRequested(context))
                        } else {
                            viewModel.onAction(
                                SettingsAction.PreviewPlayRequested(
                                    context,
                                    null,
                                    isDefault = true
                                )
                            )
                        }
                    },
                    onClick = { viewModel.onAction(SettingsAction.RingtoneSelected(null, null)) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                // Custom ringtone option with play button
                RingtoneSelectionItem(
                    text = ringtoneSettings.ringtoneName ?: stringResource(R.string.ringtone_select),
                    selected = ringtoneSettings.ringtoneUri != null,
                    enabled = ringtoneSettings.enabled,
                    isPlaying = uiState.isPreviewPlaying && !uiState.isPreviewingDefault,
                    onPlayClick = if (ringtoneSettings.ringtoneUri != null) {
                        {
                            if (uiState.isPreviewPlaying && !uiState.isPreviewingDefault) {
                                viewModel.onAction(SettingsAction.PreviewStopRequested(context))
                            } else {
                                viewModel.onAction(
                                    SettingsAction.PreviewPlayRequested(
                                        context,
                                        ringtoneSettings.ringtoneUri,
                                        isDefault = false
                                    )
                                )
                            }
                        }
                    } else null,
                    onClick = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, ringtonePickerTitle)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            if (ringtoneSettings.ringtoneUri != null) {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, android.net.Uri.parse(ringtoneSettings.ringtoneUri))
                            }
                        }
                        ringtonePickerLauncher.launch(intent)
                    },
                )
            }
        }
    }

    LaunchedEffect(uiState.showPaymentShortcutSheet, installedPaymentShortcuts) {
        if (uiState.showPaymentShortcutSheet && installedPaymentShortcuts.isEmpty()) {
            viewModel.onAction(SettingsAction.PaymentShortcutSheetDismissed)
        }
    }

    if (uiState.showPaymentShortcutSheet && installedPaymentShortcuts.isNotEmpty()) {
        PaymentShortcutBottomSheet(
            selectedShortcut = paymentShortcut,
            installedShortcuts = installedPaymentShortcuts,
            onSelected = { viewModel.onAction(SettingsAction.PaymentShortcutSelected(it)) },
            onPreview = { PaymentShortcutNotifier.show(context, it) },
            onDismiss = { viewModel.onAction(SettingsAction.PaymentShortcutSheetDismissed) },
        )
    }

    if (uiState.showFullScreenIntentSheet) {
        FullScreenIntentExplanationSheet(
            isEnabled = canUseFullScreenIntent,
            onDismissRequest = { viewModel.onAction(SettingsAction.FullScreenIntentSheetDismissed) },
            onOpenSettings = {
                openFullScreenIntentSettings()
            },
        )
    }

}

@Composable
private fun SettingsGeneralSection(
    currentLanguage: String,
    distanceUnitPreference: DistanceUnitPreference,
    effectiveDistanceUnit: DistanceUnitSystem,
    onLanguageClick: () -> Unit,
    onDistanceUnitClick: () -> Unit,
    onClearPlaceHistoryClick: () -> Unit = {},
) {
    SettingsSectionHeader(title = stringResource(R.string.settings_section_general))
    SettingsCard(
        title = stringResource(R.string.language),
        value = when (currentLanguage) {
            "pt" -> stringResource(R.string.locale_pt)
            "zh" -> stringResource(R.string.locale_zh)
            else -> stringResource(R.string.locale_en)
        },
        onClick = onLanguageClick,
    )
    Spacer(modifier = Modifier.height(8.dp))
    SettingsCard(
        title = stringResource(R.string.distance_unit_title),
        value = distanceUnitPreferenceSummary(
            preference = distanceUnitPreference,
            effectiveSystem = effectiveDistanceUnit,
        ),
        onClick = onDistanceUnitClick,
    )
    Spacer(modifier = Modifier.height(8.dp))
    SettingsCard(
        title = stringResource(R.string.place_history_clear),
        value = stringResource(R.string.place_history_clear_value),
        onClick = onClearPlaceHistoryClick,
    )
}

@Composable
private fun distanceUnitPreferenceLabel(preference: DistanceUnitPreference): String {
    return stringResource(
        when (preference) {
            DistanceUnitPreference.AUTO -> R.string.distance_unit_auto
            DistanceUnitPreference.METRIC -> R.string.distance_unit_metric
            DistanceUnitPreference.IMPERIAL -> R.string.distance_unit_imperial
        }
    )
}

@Composable
private fun distanceUnitPreferenceSummary(
    preference: DistanceUnitPreference,
    effectiveSystem: DistanceUnitSystem,
): String {
    return if (preference == DistanceUnitPreference.AUTO) {
        stringResource(
            R.string.distance_unit_auto_summary,
            stringResource(
                when (effectiveSystem) {
                    DistanceUnitSystem.METRIC -> R.string.distance_unit_metric_short
                    DistanceUnitSystem.IMPERIAL -> R.string.distance_unit_imperial_short
                }
            ),
        )
    } else {
        distanceUnitPreferenceLabel(preference)
    }
}

@Composable
private fun SettingsAlarmSection(
    ringtoneSettings: RingtoneSettings,
    paymentShortcut: PaymentShortcut?,
    paymentShortcutAvailable: Boolean,
    showFullScreenIntentSetting: Boolean,
    showSamsungNowBarGuide: Boolean,
    canUseFullScreenIntent: Boolean,
    onRingtoneClick: () -> Unit,
    onPaymentShortcutClick: () -> Unit,
    onFullScreenIntentClick: () -> Unit,
    onSamsungNowBarClick: () -> Unit,
) {
    SettingsSectionHeader(title = stringResource(R.string.settings_section_alarm))
    
    // Ringtone card
    SettingsCard(
        title = stringResource(R.string.settings_ringtone),
        value = if (ringtoneSettings.enabled) {
            ringtoneSettings.ringtoneName ?: stringResource(R.string.ringtone_default)
        } else {
            stringResource(R.string.ringtone_mode_none)
        },
        onClick = onRingtoneClick,
    )
    if (paymentShortcutAvailable) {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCard(
            title = stringResource(R.string.settings_payment_shortcut),
            value = paymentShortcut?.displayName ?: stringResource(R.string.payment_shortcut_off),
            onClick = onPaymentShortcutClick,
        )
    }
    if (showFullScreenIntentSetting) {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCard(
            title = stringResource(R.string.fullscreen_intent_settings_title),
            value = stringResource(
                if (canUseFullScreenIntent) {
                    R.string.fullscreen_intent_settings_on
                } else {
                    R.string.fullscreen_intent_settings_off
                }
            ),
            onClick = onFullScreenIntentClick,
        )
    }
    if (showSamsungNowBarGuide) {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCard(
            title = stringResource(R.string.samsung_now_bar_settings_title),
            value = stringResource(R.string.samsung_now_bar_settings_value),
            onClick = onSamsungNowBarClick,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentShortcutBottomSheet(
    selectedShortcut: PaymentShortcut?,
    installedShortcuts: List<PaymentShortcut>,
    onSelected: (PaymentShortcut?) -> Unit,
    onPreview: (PaymentShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        val context = LocalContext.current
        val effectiveShortcut = selectedShortcut?.takeIf { it in installedShortcuts }
        val enabled = effectiveShortcut != null

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_payment_shortcut),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = enabled,
                enabled = installedShortcuts.isNotEmpty(),
                onCheckedChange = { checked ->
                    onSelected(if (checked) effectiveShortcut ?: installedShortcuts.first() else null)
                },
            )
        }
        Text(
            text = stringResource(R.string.payment_shortcut_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
        )
        if (installedShortcuts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.payment_shortcut_no_installed_apps),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            ) {
                val columns = when {
                    maxWidth >= 420.dp -> 5
                    maxWidth >= 340.dp -> 3
                    else -> 2
                }
                val rows = remember(installedShortcuts, columns) { installedShortcuts.chunked(columns) }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rows.forEach { rowShortcuts ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(66.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowShortcuts.forEach { shortcut ->
                                Box(modifier = Modifier.weight(1f)) {
                                    PaymentShortcutGridCard(
                                        shortcut = shortcut,
                                        selected = effectiveShortcut == shortcut,
                                        enabled = true,
                                        onClick = { onSelected(shortcut) },
                                        loadIcon = {
                                            runCatching {
                                                context.packageManager
                                                    .getApplicationIcon(shortcut.packageName)
                                                    .toBitmap(width = 96, height = 96)
                                                    .asImageBitmap()
                                            }.getOrNull()
                                        },
                                    )
                                }
                            }
                            repeat(columns - rowShortcuts.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        Button(
            enabled = effectiveShortcut != null,
            onClick = { effectiveShortcut?.let(onPreview) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp)
                .height(52.dp),
            shape = RoundedCornerShape(percent = 50),
        ) {
            Text(stringResource(R.string.preview))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FullScreenIntentExplanationSheet(
    isEnabled: Boolean,
    onDismissRequest: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val configuration = LocalConfiguration.current
    val useSideBySideLayout =
        configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            configuration.screenHeightDp < 600
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.fullscreen_intent_settings_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (isEnabled) {
                        R.string.fullscreen_intent_settings_on
                    } else {
                        R.string.fullscreen_intent_settings_off
                    }
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val details: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier = modifier) {
                Text(
                    text = stringResource(R.string.fullscreen_intent_sheet_message),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 24.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(percent = 50),
                ) {
                    Text(stringResource(R.string.fullscreen_intent_open_settings))
                }
            }
        }

        if (useSideBySideLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FullScreenIntentAnimation(
                    modifier = Modifier.weight(0.42f),
                    containerHeight = 176.dp,
                    phoneWidth = 92.dp,
                    phoneHeight = 166.dp,
                    phoneCornerRadius = 18.dp,
                )
                details(Modifier.weight(0.58f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FullScreenIntentAnimation(
                    modifier = Modifier.padding(bottom = 20.dp),
                )
                details(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FullScreenIntentAnimation(
    modifier: Modifier = Modifier,
    containerHeight: Dp = 230.dp,
    phoneWidth: Dp = 116.dp,
    phoneHeight: Dp = 210.dp,
    phoneCornerRadius: Dp = 24.dp,
) {
    val transition = rememberInfiniteTransition(label = "fullscreenIntentCycle")
    val cycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fullscreenIntentProgress",
    )
    val arrivalAlpha = when {
        cycle < 0.10f -> 0f
        cycle < 0.16f -> ((cycle - 0.10f) / 0.06f).coerceIn(0f, 1f)
        cycle < 0.90f -> 1f
        cycle < 0.96f -> (1f - ((cycle - 0.90f) / 0.06f)).coerceIn(0f, 1f)
        else -> 0f
    }
    val arrivalProgress = ((cycle - 0.16f) / 0.74f).coerceIn(0f, 1f)
    val pulse = if (arrivalAlpha > 0f) {
        ((sin(arrivalProgress * 2.0 * PI * 3.0 - PI / 2.0) + 1.0) / 2.0).toFloat()
    } else {
        0f
    }
    val phoneScale = 1f + (0.055f * pulse * arrivalAlpha)
    val buttonScale = (0.90f + (0.10f * arrivalAlpha)) * (1f + 0.10f * pulse * arrivalAlpha)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = phoneWidth, height = phoneHeight)
                .graphicsLayer {
                    scaleX = phoneScale
                    scaleY = phoneScale
                }
                .clip(RoundedCornerShape(phoneCornerRadius))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f * arrivalAlpha))
                .border(
                    width = 2.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(phoneCornerRadius),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = arrivalAlpha
                        scaleX = buttonScale
                        scaleY = buttonScale
                    }
                    .size(width = 62.dp, height = 44.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun PaymentShortcutGridCard(
    shortcut: PaymentShortcut,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    loadIcon: () -> ImageBitmap?,
) {
    val haptic = LocalHapticFeedback.current
    val icon = remember(shortcut.packageName) { loadIcon() }
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxSize()
            .clip(shape)
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        colors = CardDefaults.cardColors(
            containerColor = when {
                !enabled -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.58f)
                selected -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
        ),
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        shape = shape,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Text(
                    text = shortcut.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsPrivacySection(
    showAdPrivacyOptions: Boolean,
    onAdPrivacyOptionsClick: () -> Unit,
    onPrivacyPolicyClick: () -> Unit,
) {
    SettingsSectionHeader(title = stringResource(R.string.settings_section_privacy))
    if (showAdPrivacyOptions) {
        Spacer(modifier = Modifier.height(8.dp))
        SettingsCard(
            title = stringResource(R.string.ad_privacy_options),
            value = stringResource(R.string.manage),
            onClick = onAdPrivacyOptionsClick,
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    SettingsCard(
        title = stringResource(R.string.privacy_policy),
        value = stringResource(R.string.view),
        onClick = onPrivacyPolicyClick,
    )
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
private fun SettingsAboutSection(
    currentVersion: String,
    onRateAppClick: () -> Unit,
    onOpenSourceLicensesClick: () -> Unit,
) {
    SettingsSectionHeader(title = stringResource(R.string.section_about))

    SettingsCard(
        title = stringResource(R.string.open_source_licenses),
        value = stringResource(R.string.view),
        onClick = onOpenSourceLicensesClick,
    )
    Spacer(modifier = Modifier.height(8.dp))
    SettingsCard(
        title = stringResource(R.string.section_about),
        value = stringResource(R.string.settings_version_label, currentVersion),
        onClick = {},
        enabled = false,
    )
    Spacer(modifier = Modifier.height(8.dp))
    val updateContext = LocalContext.current
    val lastFix = remember {
        com.socrateslever.alarmeaqui.service.LocationDiagnosticsStore.read(updateContext)
    }
    SettingsCard(
        title = stringResource(R.string.settings_gps_diagnostic_title),
        value = if (lastFix == null) {
            stringResource(R.string.settings_gps_diagnostic_none)
        } else {
            val ageMinutes = ((System.currentTimeMillis() - lastFix.timeMillis) / 60_000L)
                .coerceAtLeast(0)
            stringResource(
                R.string.settings_gps_diagnostic_value,
                "%.5f, %.5f".format(lastFix.latitude, lastFix.longitude),
                ageMinutes.toInt(),
                lastFix.provider ?: "-",
            )
        },
        onClick = {},
        enabled = false,
    )
    Spacer(modifier = Modifier.height(8.dp))
    // Atualização pendente visível aqui mesmo com o banner em soneca:
    // esperando Wi-Fi/toque, baixando, pronta ou com erro, sempre com ação.
    val updateState by com.socrateslever.alarmeaqui.update.AppUpdater.state
        .collectAsStateWithLifecycle()
    val pendingUpdate = remember(updateState) {
        com.socrateslever.alarmeaqui.update.AppUpdater.pendingUpdate(updateContext)
    }
    when (val currentUpdate = updateState) {
        is com.socrateslever.alarmeaqui.update.UpdateState.Downloading -> {
            SettingsCard(
                title = stringResource(
                    R.string.update_downloading_title,
                    currentUpdate.info.versionName,
                ),
                value = if (currentUpdate.totalBytes > 0) {
                    "${(currentUpdate.downloadedBytes * 100 / currentUpdate.totalBytes)}%"
                } else {
                    stringResource(R.string.update_checking_message)
                },
                onClick = {},
                enabled = false,
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        is com.socrateslever.alarmeaqui.update.UpdateState.Failed -> {
            SettingsCard(
                title = stringResource(R.string.update_failed_title),
                value = stringResource(R.string.update_pending_failed_value),
                onClick = {
                    val failedInfo = currentUpdate.info
                    if (failedInfo != null) {
                        com.socrateslever.alarmeaqui.update.AppUpdater
                            .startDownload(updateContext, failedInfo)
                    } else {
                        com.socrateslever.alarmeaqui.update.AppUpdater
                            .checkForUpdate(updateContext, manual = true)
                    }
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        else -> if (pendingUpdate != null) {
            if (pendingUpdate.downloaded) {
                SettingsCard(
                    title = stringResource(
                        R.string.update_ready_title,
                        pendingUpdate.info.versionName,
                    ),
                    value = stringResource(R.string.update_pending_ready_value),
                    onClick = {
                        com.socrateslever.alarmeaqui.update.AppUpdater
                            .install(updateContext, pendingUpdate.apkFile)
                    },
                )
            } else {
                SettingsCard(
                    title = stringResource(
                        R.string.update_available_title,
                        pendingUpdate.info.versionName,
                    ),
                    value = stringResource(R.string.update_pending_waiting_value),
                    onClick = {
                        com.socrateslever.alarmeaqui.update.AppUpdater
                            .startDownload(updateContext, pendingUpdate.info)
                    },
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
    SettingsCard(
        title = stringResource(R.string.update_check_title),
        value = stringResource(R.string.update_check_value),
        onClick = {
            com.socrateslever.alarmeaqui.update.AppUpdater
                .checkForUpdate(updateContext, manual = true)
        },
    )
    Spacer(modifier = Modifier.height(8.dp))
    var autoMobile by remember {
        mutableStateOf(
            com.socrateslever.alarmeaqui.update.AppUpdater
                .autoDownloadOnMobile(updateContext)
        )
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.update_auto_mobile_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(
                        if (autoMobile) {
                            R.string.update_auto_mobile_on
                        } else {
                            R.string.update_auto_mobile_value
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = autoMobile,
                onCheckedChange = { checked ->
                    autoMobile = checked
                    com.socrateslever.alarmeaqui.update.AppUpdater
                        .setAutoDownloadOnMobile(updateContext, checked)
                },
            )
        }
    }
}

@Composable
fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
    )
}

@Composable
fun SettingsCard(
    title: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null
) {
    val haptic = LocalHapticFeedback.current
    Card(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        enabled = enabled,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = 12.dp),
            )
        }
    }
}

@Composable
fun SettingsSelectionItem(
    text: String,
    description: String? = null,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
                enabled = enabled
            )
            .padding(vertical = 16.dp, horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
                modifier = Modifier.padding(start = 16.dp)
            )
        }
    }
}

@Composable
fun RingtoneSelectionItem(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    isPlaying: Boolean,
    onPlayClick: (() -> Unit)?,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
                enabled = enabled
            )
            .padding(start = 8.dp, end = 24.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Play button on the left
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                onPlayClick?.invoke()
            },
            enabled = enabled && onPlayClick != null
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null,
                tint = if (enabled && onPlayClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
                modifier = Modifier.padding(start = 16.dp)
            )
        }
    }
}

@Composable
private fun SettingsAppearanceSection(
    selectedTheme: AppTheme,
    onThemeSelected: (AppTheme) -> Unit,
) {
    SettingsSectionHeader(title = stringResource(R.string.settings_section_appearance))
    val options = listOf(
        Triple(AppTheme.AUTOMATICO, R.string.theme_automatico_name, R.string.theme_automatico_desc),
        Triple(AppTheme.NOITE, R.string.theme_noite_name, R.string.theme_noite_desc),
        Triple(AppTheme.AMANHECER, R.string.theme_amanhecer_name, R.string.theme_amanhecer_desc),
        Triple(AppTheme.MAPA_TOTAL, R.string.theme_mapa_total_name, R.string.theme_mapa_total_desc),
    )
    options.forEachIndexed { index, (theme, nameRes, descRes) ->
        if (index > 0) Spacer(modifier = Modifier.height(8.dp))
        val selected = theme == selectedTheme
        Card(
            onClick = { onThemeSelected(theme) },
            colors = CardDefaults.cardColors(
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                }
            ),
            border = if (selected) {
                BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
            },
            modifier = Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    role = Role.RadioButton,
                    onClick = { onThemeSelected(theme) },
                ),
        ) {
            Row(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Swatch in the theme's own colors: background + accent.
                val (bg, accent) = when (theme) {
                    AppTheme.AUTOMATICO -> androidx.compose.ui.graphics.Color(0xFFFAF6EF) to
                        androidx.compose.ui.graphics.Color(0xFF0B1226)
                    AppTheme.NOITE -> androidx.compose.ui.graphics.Color(0xFF0B1226) to
                        androidx.compose.ui.graphics.Color(0xFFFFB340)
                    AppTheme.AMANHECER -> androidx.compose.ui.graphics.Color(0xFFFAF6EF) to
                        androidx.compose.ui.graphics.Color(0xFF0E7C72)
                    AppTheme.MAPA_TOTAL -> androidx.compose.ui.graphics.Color(0xFFDCEAD9) to
                        androidx.compose.ui.graphics.Color(0xFF17302E)
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(50))
                            .background(accent)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(nameRes),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
