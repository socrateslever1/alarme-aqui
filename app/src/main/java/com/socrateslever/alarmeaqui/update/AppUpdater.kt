package com.socrateslever.alarmeaqui.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import java.security.MessageDigest

data class UpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val notes: String,
)

enum class FailureKind { NO_RELEASE, CHECK_FAILED, DOWNLOAD_FAILED, INVALID_APK }

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data object UpToDate : UpdateState
    /** Versão nova conhecida, esperando toque (dados móveis). */
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val downloadedBytes: Long, val totalBytes: Long) : UpdateState
    /** Já baixada e conferida; instalar continua sendo toque do usuário. */
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateState
    data class Failed(val kind: FailureKind, val info: UpdateInfo? = null) : UpdateState
}

enum class QueueAction { DOWNLOAD_CANDIDATE, KEEP_QUEUED, IGNORE }

/**
 * Atualização a partir das Releases do GitHub, do jeito que o usuário pediu:
 * a atualização já fica baixada. Ao abrir, se houver versão nova, baixa
 * sozinha em segundo plano (Wi-Fi; dados móveis só com toque ou opção
 * ligada). Se sair outra ainda mais nova, a da fila sai: cancela o
 * download, apaga o APK velho e baixa a mais nova. Nunca oferece instalar
 * versão que não é a mais nova conhecida. Instalar é sempre toque dele.
 */
object AppUpdater {
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/socrateslever1/alarme-aqui/releases/latest"
    private const val PREFS = "app_updater"
    private const val KEY_DISMISSED_VERSION = "dismissed_version"
    private const val KEY_QUEUED_VERSION = "queued_version"
    private const val KEY_QUEUED_URL = "queued_url"
    private const val KEY_QUEUED_SIZE = "queued_size"
    private const val KEY_AUTO_MOBILE = "auto_download_mobile"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var downloadingVersion: String? = null
    private var userCancelledVersion: String? = null

    fun autoDownloadOnMobile(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_MOBILE, false)

    fun setAutoDownloadOnMobile(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_MOBILE, enabled).apply()
        if (enabled) checkForUpdate(context, manual = false)
    }

    fun checkForUpdate(context: Context, manual: Boolean) {
        val appContext = context.applicationContext
        if (checkJob?.isActive == true) return
        // Restaura a fila persistida antes de qualquer rede: fechar e
        // reabrir não perde o APK baixado nem baixa de novo à toa.
        restoreQueue(appContext)
        val before = _state.value
        if (!manual && before is UpdateState.Downloading) {
            // Já baixando: mesmo assim verifica se saiu uma mais nova.
        } else if (manual && before !is UpdateState.Downloading &&
            before !is UpdateState.ReadyToInstall
        ) {
            _state.value = UpdateState.Checking(manual = true)
        }
        checkJob = scope.launch {
            try {
                val info = withContext(Dispatchers.IO) { fetchLatestRelease() }
                onLatestKnown(appContext, info, manual)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Sem internet: mantém a fila como está e tenta na
                // próxima abertura, sem travar o app.
                if (manual && _state.value is UpdateState.Checking) {
                    _state.value = UpdateState.Failed(FailureKind.CHECK_FAILED)
                } else if (_state.value is UpdateState.Checking) {
                    _state.value = UpdateState.Idle
                }
            }
        }
    }

    private fun onLatestKnown(context: Context, info: UpdateInfo?, manual: Boolean) {
        val queued = queuedInfo(context)
        if (info == null) {
            if (manual && queued == null) {
                _state.value = UpdateState.Failed(FailureKind.NO_RELEASE)
            }
            return
        }
        when (queueAction(info.versionName, queued?.versionName, BuildConfig.VERSION_NAME)) {
            QueueAction.KEEP_QUEUED, QueueAction.IGNORE -> {
                // A baixada continua sendo a mais nova conhecida.
                val current = _state.value
                when {
                    current is UpdateState.Downloading -> Unit
                    queued != null && queuedFile(context, queued).exists() -> {
                        if (manual || dismissedVersion(context) != queued.versionName) {
                            _state.value = UpdateState.ReadyToInstall(
                                queued, queuedFile(context, queued),
                            )
                        } else {
                            _state.value = UpdateState.Idle
                        }
                    }
                    manual -> _state.value = UpdateState.UpToDate
                    current is UpdateState.Checking -> _state.value = UpdateState.Idle
                    else -> Unit
                }
            }
            QueueAction.DOWNLOAD_CANDIDATE -> {
                // Saiu uma mais nova: a da fila sai e baixa a mais nova.
                if (downloadingVersion == info.versionName) return
                cancelDownloadInternal()
                clearQueue(context)
                prefs(context).edit().remove(KEY_DISMISSED_VERSION).apply()
                userCancelledVersion = null
                saveQueue(context, info)
                if (canAutoDownload(context) || manual) {
                    startDownload(context, info)
                } else {
                    _state.value = UpdateState.Available(info)
                }
            }
        }
    }

    /**
     * Decisão da fila: candidata mais nova que a instalada e que a da
     * fila substitui; igual/menor que a da fila mantém a baixada;
     * nada mais novo que a instalada é ignorado.
     */
    fun queueAction(
        candidateVersion: String,
        queuedVersion: String?,
        installedVersion: String,
    ): QueueAction = when {
        !isNewerVersion(candidateVersion, installedVersion) ->
            if (queuedVersion != null &&
                isNewerVersion(queuedVersion, installedVersion)
            ) {
                QueueAction.KEEP_QUEUED
            } else {
                QueueAction.IGNORE
            }
        queuedVersion == null -> QueueAction.DOWNLOAD_CANDIDATE
        isNewerVersion(candidateVersion, queuedVersion) ->
            QueueAction.DOWNLOAD_CANDIDATE
        else -> QueueAction.KEEP_QUEUED
    }

    fun startDownload(context: Context, info: UpdateInfo) {
        val appContext = context.applicationContext
        if (downloadingVersion == info.versionName && downloadJob?.isActive == true) return
        cancelDownloadInternal()
        saveQueue(appContext, info)
        downloadingVersion = info.versionName
        _state.value = UpdateState.Downloading(info, 0L, info.sizeBytes)
        downloadJob = scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    downloadApk(appContext, info) { downloaded, total ->
                        if (downloadingVersion == info.versionName) {
                            _state.value = UpdateState.Downloading(info, downloaded, total)
                        }
                    }
                }
                val verdict = withContext(Dispatchers.IO) {
                    verifyApk(appContext, file, info.versionName)
                }
                if (verdict) {
                    _state.value = if (dismissedVersion(appContext) == info.versionName) {
                        UpdateState.Idle
                    } else {
                        UpdateState.ReadyToInstall(info, file)
                    }
                } else {
                    // Não conferiu: apaga e avisa. Nunca fica na fila.
                    file.delete()
                    clearQueue(appContext)
                    _state.value = UpdateState.Failed(FailureKind.INVALID_APK, info)
                }
            } catch (e: CancellationException) {
                // Cancelado por versão mais nova ou pelo usuário; quem
                // cancelou já definiu o próximo estado.
                throw e
            } catch (_: Exception) {
                deletePartials(appContext, info.versionName)
                _state.value = UpdateState.Failed(FailureKind.DOWNLOAD_FAILED, info)
            } finally {
                if (downloadingVersion == info.versionName) downloadingVersion = null
            }
        }
    }

    fun cancelDownload() {
        val current = _state.value
        if (current is UpdateState.Downloading) {
            userCancelledVersion = current.info.versionName
            cancelDownloadInternal()
            _state.value = UpdateState.Available(current.info)
        }
    }

    private fun cancelDownloadInternal() {
        downloadJob?.cancel()
        downloadJob = null
        downloadingVersion = null
    }

    fun dismiss(context: Context) {
        val current = _state.value
        val version = when (current) {
            is UpdateState.Available -> current.info.versionName
            is UpdateState.ReadyToInstall -> current.info.versionName
            is UpdateState.Failed -> current.info?.versionName
            else -> null
        }
        if (version != null) {
            // "Depois" esconde o banner, mas a fila continua: se sair
            // versão mais nova, ela substitui e o banner volta.
            prefs(context).edit().putString(KEY_DISMISSED_VERSION, version).apply()
        }
        if (current is UpdateState.Downloading) {
            // Fechar durante o download não cancela: ele continua em
            // segundo plano e o banner volta quando estiver pronta.
            prefs(context).edit()
                .putString(KEY_DISMISSED_VERSION, current.info.versionName).apply()
        }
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

    // ---- fila persistida ----

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun dismissedVersion(context: Context): String? =
        prefs(context).getString(KEY_DISMISSED_VERSION, null)

    private fun queuedInfo(context: Context): UpdateInfo? {
        val version = prefs(context).getString(KEY_QUEUED_VERSION, null) ?: return null
        val url = prefs(context).getString(KEY_QUEUED_URL, null) ?: return null
        return UpdateInfo(
            versionName = version,
            downloadUrl = url,
            sizeBytes = prefs(context).getLong(KEY_QUEUED_SIZE, 0L),
            notes = "",
        )
    }

    private fun saveQueue(context: Context, info: UpdateInfo) {
        prefs(context).edit()
            .putString(KEY_QUEUED_VERSION, info.versionName)
            .putString(KEY_QUEUED_URL, info.downloadUrl)
            .putLong(KEY_QUEUED_SIZE, info.sizeBytes)
            .apply()
    }

    private fun clearQueue(context: Context) {
        val queued = queuedInfo(context)
        if (queued != null) {
            queuedFile(context, queued).delete()
            deletePartials(context, queued.versionName)
        }
        prefs(context).edit()
            .remove(KEY_QUEUED_VERSION)
            .remove(KEY_QUEUED_URL)
            .remove(KEY_QUEUED_SIZE)
            .apply()
    }

    private fun updatesDir(context: Context): File =
        File(context.applicationContext.filesDir, "updates").apply { mkdirs() }

    private fun queuedFile(context: Context, info: UpdateInfo): File =
        File(updatesDir(context), "alarme-aqui-${info.versionName}.apk")

    private fun deletePartials(context: Context, version: String) {
        File(updatesDir(context), "alarme-aqui-$version.apk.part").delete()
    }

    private fun restoreQueue(context: Context) {
        if (_state.value is UpdateState.Downloading) return
        val queued = queuedInfo(context) ?: return
        if (!isNewerVersion(queued.versionName, BuildConfig.VERSION_NAME)) {
            // Já instalada (ou mais velha): limpa a fila.
            clearQueue(context)
            return
        }
        val file = queuedFile(context, queued)
        if (file.exists() && file.length() > 0) {
            if (dismissedVersion(context) != queued.versionName) {
                _state.value = UpdateState.ReadyToInstall(queued, file)
            }
        } else if (canAutoDownload(context) &&
            userCancelledVersion != queued.versionName
        ) {
            // Fila conhecida mas arquivo sumiu/incompleto: baixa de novo.
            startDownload(context, queued)
        } else if (dismissedVersion(context) != queued.versionName) {
            _state.value = UpdateState.Available(queued)
        }
    }

    // ---- rede ----

    /** Automático só em rede não tarifada (Wi-Fi), salvo opção ligada. */
    fun canAutoDownload(context: Context): Boolean {
        if (autoDownloadOnMobile(context)) return true
        val manager = context.applicationContext
            .getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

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
        val dir = updatesDir(context)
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

    // ---- conferência de segurança ----

    /**
     * Só oferece instalar se o APK for deste app, versão maior que a
     * instalada e com a mesma assinatura do app instalado.
     */
    fun verifyApk(context: Context, apkFile: File, expectedVersion: String): Boolean {
        val archive = runCatching {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        }.getOrNull() ?: return false
        val archiveSigners = signerDigests(archive.signingInfo)
        val installed = runCatching {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        }.getOrNull() ?: return false
        return apkMetadataOk(
            archivePackage = archive.packageName,
            archiveVersion = archive.versionName ?: "",
            expectedVersion = expectedVersion,
            installedVersion = BuildConfig.VERSION_NAME,
            archiveSigners = archiveSigners,
            installedSigners = signerDigests(installed.signingInfo),
            ownPackage = context.packageName,
        )
    }

    fun apkMetadataOk(
        archivePackage: String?,
        archiveVersion: String,
        expectedVersion: String,
        installedVersion: String,
        archiveSigners: Set<String>,
        installedSigners: Set<String>,
        ownPackage: String,
    ): Boolean {
        if (archivePackage != ownPackage) return false
        if (archiveVersion != expectedVersion) return false
        if (!isNewerVersion(archiveVersion, installedVersion)) return false
        if (archiveSigners.isEmpty() || installedSigners.isEmpty()) return false
        return archiveSigners.intersect(installedSigners).isNotEmpty()
    }

    private fun signerDigests(signingInfo: android.content.pm.SigningInfo?): Set<String> {
        if (signingInfo == null) return emptySet()
        val signatures = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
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
