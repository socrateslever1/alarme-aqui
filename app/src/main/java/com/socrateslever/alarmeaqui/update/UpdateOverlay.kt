package com.socrateslever.alarmeaqui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.socrateslever.alarmeaqui.BuildConfig
import com.socrateslever.alarmeaqui.R
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Banner de atualização: a versão nova já baixa sozinha no Wi-Fi e o
 * banner mostra o progresso e, quando pronta, o botão Instalar.
 * Nos dados móveis, espera o toque em Baixar.
 */
@Composable
fun UpdateOverlay(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state by AppUpdater.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        delay(1_500)
        AppUpdater.checkOnResume(context)
    }

    // App aberto/em segundo plano quando a versão saiu: ao voltar para
    // a frente reverifica (com freio de 30 min no AppUpdater), em vez
    // de só verificar na abertura fria. A primeira volta é a abertura,
    // já coberta pelo atraso acima.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        var firstResume = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (firstResume) {
                    firstResume = false
                } else {
                    AppUpdater.checkOnResume(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    when (val current = state) {
        UpdateState.Idle -> Unit
        is UpdateState.Checking -> {
            if (current.manual) {
                AlertDialog(
                    onDismissRequest = { AppUpdater.dismiss(context) },
                    title = { Text(stringResource(R.string.update_checking_title)) },
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(stringResource(R.string.update_checking_message))
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(onClick = { AppUpdater.dismiss(context) }) {
                            Text(stringResource(R.string.update_close))
                        }
                    },
                )
            }
        }
        UpdateState.UpToDate -> {
            AlertDialog(
                onDismissRequest = { AppUpdater.dismiss(context) },
                title = { Text(stringResource(R.string.update_up_to_date_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.update_up_to_date_message,
                            BuildConfig.VERSION_NAME,
                        )
                    )
                },
                confirmButton = {
                    Button(onClick = { AppUpdater.dismiss(context) }) {
                        Text(stringResource(R.string.update_close))
                    }
                },
            )
        }
        is UpdateState.Available -> UpdateBanner(
            modifier = modifier,
            title = stringResource(R.string.update_available_title, current.info.versionName),
            message = if (current.info.sizeBytes > 0) {
                stringResource(
                    if (AppUpdater.canAutoDownload(context)) {
                        R.string.update_available_message
                    } else {
                        R.string.update_available_mobile_message
                    },
                    BuildConfig.VERSION_NAME,
                    formatMegabytes(current.info.sizeBytes),
                )
            } else {
                // Plano B sem API: tamanho desconhecido, sem inventar MB.
                stringResource(
                    if (AppUpdater.canAutoDownload(context)) {
                        R.string.update_available_message_unknown_size
                    } else {
                        R.string.update_available_mobile_message_unknown_size
                    },
                    BuildConfig.VERSION_NAME,
                )
            },
            primaryLabel = stringResource(R.string.update_download_now),
            onPrimary = { AppUpdater.startDownload(context, current.info) },
            secondaryLabel = stringResource(R.string.update_later),
            onSecondary = { AppUpdater.dismiss(context) },
        )
        is UpdateState.Downloading -> {
            val fraction = if (current.totalBytes > 0) {
                (current.downloadedBytes.toFloat() / current.totalBytes).coerceIn(0f, 1f)
            } else {
                0f
            }
            UpdateBanner(
                modifier = modifier,
                title = stringResource(R.string.update_downloading_title, current.info.versionName),
                message = if (current.totalBytes > 0) {
                    stringResource(
                        R.string.update_downloading_message,
                        (fraction * 100).toInt(),
                        formatMegabytes(current.downloadedBytes),
                        formatMegabytes(current.totalBytes),
                    )
                } else {
                    stringResource(
                        R.string.update_downloading_message_unknown_size,
                        formatMegabytes(current.downloadedBytes),
                    )
                },
                progress = if (current.totalBytes > 0) fraction else null,
                indeterminateProgress = current.totalBytes <= 0,
                secondaryLabel = stringResource(R.string.update_cancel),
                onSecondary = { AppUpdater.cancelDownload() },
            )
        }
        is UpdateState.ReadyToInstall -> UpdateBanner(
            modifier = modifier,
            title = stringResource(R.string.update_ready_title, current.info.versionName),
            message = stringResource(R.string.update_ready_message),
            primaryLabel = stringResource(R.string.update_install_now),
            onPrimary = { AppUpdater.install(context, current.apkFile) },
            secondaryLabel = stringResource(R.string.update_later),
            onSecondary = { AppUpdater.dismiss(context) },
        )
        is UpdateState.Failed -> UpdateBanner(
            modifier = modifier,
            title = stringResource(R.string.update_failed_title),
            message = stringResource(
                when (current.kind) {
                    FailureKind.NO_RELEASE -> R.string.update_failed_no_release
                    FailureKind.CHECK_FAILED -> R.string.update_failed_check
                    FailureKind.DOWNLOAD_FAILED -> R.string.update_failed_download
                    FailureKind.INVALID_APK -> R.string.update_failed_invalid
                }
            ),
            primaryLabel = stringResource(R.string.update_retry),
            onPrimary = {
                val info = current.info
                if (info != null) {
                    AppUpdater.startDownload(context, info)
                } else {
                    AppUpdater.checkForUpdate(context, manual = true)
                }
            },
            secondaryLabel = stringResource(R.string.update_close),
            onSecondary = { AppUpdater.dismiss(context) },
            isError = true,
        )
    }
}

@Composable
private fun UpdateBanner(
    modifier: Modifier = Modifier,
    title: String,
    message: String,
    primaryLabel: String? = null,
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    progress: Float? = null,
    indeterminateProgress: Boolean = false,
    isError: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (progress != null || indeterminateProgress) {
                            Icons.Filled.SystemUpdate
                        } else {
                            Icons.Filled.Notifications
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.size(10.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (onSecondary != null && progress == null && !indeterminateProgress) {
                        IconButton(onClick = onSecondary, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.update_close),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = message, style = MaterialTheme.typography.bodyMedium)
                if (progress != null || indeterminateProgress) {
                    Spacer(modifier = Modifier.height(12.dp))
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                    }
                    if (primaryLabel != null && onPrimary != null) {
                        Spacer(modifier = Modifier.size(8.dp))
                        Button(onClick = onPrimary) { Text(primaryLabel) }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return String.format(locale, "%.1f MB", bytes / 1_000_000.0)
}
