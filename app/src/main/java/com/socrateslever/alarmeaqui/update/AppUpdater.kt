package com.socrateslever.alarmeaqui.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.socrateslever.alarmeaqui.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val notes: String,
)

enum class FailureKind { NO_RELEASE, CHECK_FAILED, DOWNLOAD_FAILED }

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val downloadedBytes: Long, val totalBytes: Long) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class Failed(val kind: FailureKind, val info: UpdateInfo? = null) : UpdateState
}

/**
 * Atualização automática a partir das Releases do GitHub.
 * Regra: avisa ANTES de baixar, mostra progresso e erro, e só instala
 * quando o usuário toca em instalar (por cima, sem desinstalar).
 */
object AppUpdater {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/socrateslever1/alarme-aqui/releases/latest"
    private const val PREFS = "app_updater"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    fun checkForUpdate(context: Context, manual: Boolean) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        // Automatic re-checks (rotation/recreation) must not throw away a
        // downloaded update or an error the user has not seen yet.
        if (!manual && (current is UpdateState.Available ||
                current is UpdateState.ReadyToInstall ||
                current is UpdateState.Failed)
        ) return
        checkJob?.cancel()
        _state.value = UpdateState.Checking(manual)
        val appContext = context.applicationContext
        checkJob = scope.launch {
            try {
                val info = withContext(Dispatchers.IO) { fetchLatestRelease() }
                when {
                    info == null -> {
                        _state.value = if (manual) {
                            UpdateState.Failed(FailureKind.NO_RELEASE)
                        } else {
                            UpdateState.Idle
                        }
                    }
                    !isNewerVersion(info.versionName, BuildConfig.VERSION_NAME) -> {
                        _state.value = if (manual) UpdateState.UpToDate else UpdateState.Idle
                    }
                    !manual && dismissedVersion(appContext) == info.versionName -> {
                        _state.value = UpdateState.Idle
                    }
                    else -> _state.value = UpdateState.Available(info)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = if (manual) {
                    UpdateState.Failed(FailureKind.CHECK_FAILED)
                } else {
                    // Sem internet na abertura: silêncio, sem atrapalhar o uso.
                    UpdateState.Idle
                }
            }
        }
    }

    fun startDownload(context: Context, info: UpdateInfo) {
        if (_state.value is UpdateState.Downloading) return
        val appContext = context.applicationContext
        _state.value = UpdateState.Downloading(info, 0L, info.sizeBytes)
        downloadJob = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    downloadApk(appContext, info) { downloaded, total ->
                        _state.value = UpdateState.Downloading(info, downloaded, total)
                    }
                }
                _state.value = UpdateState.ReadyToInstall(info, file)
            } catch (e: CancellationException) {
                _state.value = UpdateState.Available(info)
                throw e
            } catch (_: Exception) {
                _state.value = UpdateState.Failed(FailureKind.DOWNLOAD_FAILED, info)
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun dismiss(context: Context) {
        val current = _state.value
        if (current is UpdateState.Available) {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_DISMISSED_VERSION, current.info.versionName)
                .apply()
        }
        if (current is UpdateState.Downloading) cancelDownload()
        checkJob?.cancel()
        checkJob = null
        _state.value = UpdateState.Idle
    }

    /** Abre o instalador do Android por cima da versão atual. */
    fun install(context: Context, apkFile: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    private fun dismissedVersion(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DISMISSED_VERSION, null)

    private fun fetchLatestRelease(): UpdateInfo? {
        val connection = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AlarmeAqui/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub respondeu ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tag = json.optString("tag_name").trim()
            val version = tag.removePrefix("v").removePrefix("V")
            if (version.isBlank()) return null
            val assets = json.optJSONArray("assets") ?: return null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    return UpdateInfo(
                        versionName = version,
                        downloadUrl = asset.getString("browser_download_url"),
                        sizeBytes = asset.optLong("size", 0L),
                        notes = json.optString("body").trim(),
                    )
                }
            }
            return null
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun downloadApk(
        context: Context,
        info: UpdateInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "alarme-aqui-${info.versionName}.apk")
        val partial = File(dir, "alarme-aqui-${info.versionName}.apk.part")
        partial.delete()

        var url = URL(info.downloadUrl)
        var redirects = 0
        while (true) {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "AlarmeAqui/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirecionamento sem destino")
                    if (++redirects > 5) throw IOException("Redirecionamentos demais")
                    url = URL(url, location)
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IOException("Download respondeu $code")
                }
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: info.sizeBytes
                var downloaded = 0L
                var lastReported = 0L
                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (!kotlin.coroutines.coroutineContext.isActive) {
                                throw CancellationException("Download cancelado")
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (downloaded - lastReported >= 128 * 1024 || downloaded == total) {
                                lastReported = downloaded
                                onProgress(downloaded, total)
                            }
                        }
                    }
                }
                if (total > 0 && downloaded != total) {
                    throw IOException("Download incompleto: $downloaded de $total bytes")
                }
                if (downloaded == 0L) throw IOException("Arquivo vazio")
                target.delete()
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                onProgress(downloaded, total)
                return target
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Compara "1.5.5" com "1.5.4" número a número. */
    fun isNewerVersion(candidate: String, current: String): Boolean {
        fun parts(version: String): List<Int> =
            version.trim().removePrefix("v").removePrefix("V")
                .split(".", "-", "+")
                .map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
