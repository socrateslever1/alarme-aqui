package com.socrateslever.alarmeaqui.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun newerPatchIsDetected() {
        assertTrue(AppUpdater.isNewerVersion("1.5.5", "1.5.4"))
        assertTrue(AppUpdater.isNewerVersion("v1.6.0", "1.5.9"))
        assertTrue(AppUpdater.isNewerVersion("2.0.0", "1.9.9"))
    }

    @Test
    fun sameOrOlderIsNotNewer() {
        assertFalse(AppUpdater.isNewerVersion("1.5.5", "1.5.5"))
        assertFalse(AppUpdater.isNewerVersion("1.5.4", "1.5.5"))
        assertFalse(AppUpdater.isNewerVersion("v1.5.5", "1.5.5"))
    }

    @Test
    fun newerCandidateReplacesQueued() {
        // Fila com 1.5.11 baixada, sai 1.5.12: a da fila sai.
        assertEquals(
            QueueAction.DOWNLOAD_CANDIDATE,
            AppUpdater.queueAction("1.5.12", "1.5.11", "1.5.10"),
        )
        assertEquals(
            QueueAction.DOWNLOAD_CANDIDATE,
            AppUpdater.queueAction("1.5.11", null, "1.5.10"),
        )
    }

    @Test
    fun equalOrOlderCandidateKeepsQueued() {
        assertEquals(
            QueueAction.KEEP_QUEUED,
            AppUpdater.queueAction("1.5.11", "1.5.11", "1.5.10"),
        )
        assertEquals(
            QueueAction.KEEP_QUEUED,
            AppUpdater.queueAction("1.5.10", "1.5.11", "1.5.9"),
        )
    }

    @Test
    fun nothingNewerThanInstalledIsIgnored() {
        assertEquals(
            QueueAction.IGNORE,
            AppUpdater.queueAction("1.5.10", null, "1.5.10"),
        )
        assertEquals(
            QueueAction.IGNORE,
            AppUpdater.queueAction("1.5.9", "1.5.10", "1.5.10"),
        )
    }

    @Test
    fun apkMetadataMustMatchPackageVersionAndSigner() {
        val signer = setOf("abc123")
        assertTrue(
            AppUpdater.apkMetadataOk(
                archivePackage = "com.socrateslever.alarmeaqui",
                archiveVersion = "1.5.11",
                expectedVersion = "1.5.11",
                installedVersion = "1.5.10",
                archiveSigners = signer,
                installedSigners = signer,
                ownPackage = "com.socrateslever.alarmeaqui",
            )
        )
        // Assinatura errada descarta.
        assertFalse(
            AppUpdater.apkMetadataOk(
                archivePackage = "com.socrateslever.alarmeaqui",
                archiveVersion = "1.5.11",
                expectedVersion = "1.5.11",
                installedVersion = "1.5.10",
                archiveSigners = setOf("outra"),
                installedSigners = signer,
                ownPackage = "com.socrateslever.alarmeaqui",
            )
        )
        // Pacote errado descarta.
        assertFalse(
            AppUpdater.apkMetadataOk(
                archivePackage = "com.outro.app",
                archiveVersion = "1.5.11",
                expectedVersion = "1.5.11",
                installedVersion = "1.5.10",
                archiveSigners = signer,
                installedSigners = signer,
                ownPackage = "com.socrateslever.alarmeaqui",
            )
        )
        // Versão que não é a esperada ou não é mais nova descarta.
        assertFalse(
            AppUpdater.apkMetadataOk(
                archivePackage = "com.socrateslever.alarmeaqui",
                archiveVersion = "1.5.10",
                expectedVersion = "1.5.11",
                installedVersion = "1.5.10",
                archiveSigners = signer,
                installedSigners = signer,
                ownPackage = "com.socrateslever.alarmeaqui",
            )
        )
    }

    @Test
    fun laterIsSnoozeNotForever() {
        val dismissedAt = 1_000_000L
        // Dentro das 12h, a mesma versão fica em soneca.
        assertTrue(
            AppUpdater.isSnoozed(
                "1.9.2", "1.9.2", dismissedAt,
                dismissedAt + AppUpdater.SNOOZE_MS - 1,
            )
        )
        // Vencidas as 12h, volta a aparecer.
        assertFalse(
            AppUpdater.isSnoozed(
                "1.9.2", "1.9.2", dismissedAt,
                dismissedAt + AppUpdater.SNOOZE_MS,
            )
        )
        // Versão mais nova nunca herda a soneca da antiga.
        assertFalse(
            AppUpdater.isSnoozed("1.9.3", "1.9.2", dismissedAt, dismissedAt + 1)
        )
        // Dispensa antiga sem instante (escondia para sempre) está vencida.
        assertFalse(AppUpdater.isSnoozed("1.9.2", "1.9.2", 0L, dismissedAt))
        assertFalse(AppUpdater.isSnoozed("1.9.2", null, dismissedAt, dismissedAt))
    }

    @Test
    fun recheckThrottleOnlyAfterSuccess() {
        val successAt = 5_000_000L
        // Sucesso há menos de 30 min: pula a reverificação na volta.
        assertFalse(
            AppUpdater.shouldRecheck(
                successAt + AppUpdater.RECHECK_MIN_INTERVAL_MS - 1, successAt,
            )
        )
        // 30 min ou mais: reverifica.
        assertTrue(
            AppUpdater.shouldRecheck(
                successAt + AppUpdater.RECHECK_MIN_INTERVAL_MS, successAt,
            )
        )
        // Sem sucesso guardado (nunca verificou ou falhou): tenta de novo.
        assertTrue(AppUpdater.shouldRecheck(successAt, 0L))
    }

    @Test
    fun fallbackReadsTagFromRedirect() {
        assertEquals(
            "v1.9.2",
            AppUpdater.parseTagFromReleaseUrl(
                "https://github.com/socrateslever1/alarme-aqui/releases/tag/v1.9.2",
            ),
        )
        assertEquals(
            "v1.9.2",
            AppUpdater.parseTagFromReleaseUrl("/releases/tag/v1.9.2?foo=bar"),
        )
        assertNull(AppUpdater.parseTagFromReleaseUrl(null))
        assertNull(
            AppUpdater.parseTagFromReleaseUrl(
                "https://github.com/socrateslever1/alarme-aqui/releases/latest",
            )
        )
        assertNull(AppUpdater.parseTagFromReleaseUrl("https://example.com/tag/abc"))

        val info = AppUpdater.fallbackInfoFromLocation(
            "https://github.com/socrateslever1/alarme-aqui/releases/tag/v1.9.2",
        )
        assertEquals("1.9.2", info?.versionName)
        assertEquals(
            "https://github.com/socrateslever1/alarme-aqui/releases/download/" +
                "v1.9.2/app-release.apk",
            info?.downloadUrl,
        )
        // Tamanho desconhecido no plano B, tratado sem quebrar a tela.
        assertEquals(0L, info?.sizeBytes)
        assertNull(AppUpdater.fallbackInfoFromLocation(null))
    }

    @Test
    fun queueRegressionNewestWinsAndReadyStays() {
        // Pronta/baixada continua sendo oferecida enquanto for a mais nova.
        assertEquals(
            QueueAction.KEEP_QUEUED,
            AppUpdater.queueAction("1.9.2", "1.9.2", "1.9.1"),
        )
        // Saiu mais nova que a pronta: a pronta sai da fila.
        assertEquals(
            QueueAction.DOWNLOAD_CANDIDATE,
            AppUpdater.queueAction("1.9.3", "1.9.2", "1.9.1"),
        )
        // Nada mais novo que a instalada, mesmo com fila velha: ignora.
        assertEquals(
            QueueAction.IGNORE,
            AppUpdater.queueAction("1.9.2", "1.9.2", "1.9.2"),
        )
    }
}
