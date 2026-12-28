package com.socrateslever.alarmeaqui.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
