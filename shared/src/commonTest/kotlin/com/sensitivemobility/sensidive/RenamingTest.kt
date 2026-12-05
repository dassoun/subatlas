package com.sensitivemobility.sensidive

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Le renommage SubAtlas -> Sensidive : l'appli écrit les nouveaux noms (formats de fichier, schéma de lien) et lit toujours les
 * anciens, car des fichiers et des liens d'avant existent chez les plongeurs.
 */
class RenamingTest {
    @Test
    fun backupIsWrittenWithTheNewFormatName() {
        val text = BackupCodec.encode(emptyList(), emptyList(), emptyList(), emptyList(), "2026-12-05")
        assertTrue("\"sensidive-backup\"" in text)
        assertFalse("subatlas" in text)
    }

    @Test
    fun backupIsReadUnderBothNames() {
        val fresh = BackupCodec.encode(emptyList(), emptyList(), emptyList(), emptyList(), "2026-12-05")
        assertEquals("2026-12-05", BackupCodec.decode(fresh).exportedAt)
        val old = fresh.replace("sensidive-backup", "subatlas-backup")
        assertEquals("2026-12-05", BackupCodec.decode(old).exportedAt)
        val other = fresh.replace("sensidive-backup", "autre-backup")
        assertEquals(BackupError.NOT_A_BACKUP, assertFailsWith<BackupException> { BackupCodec.decode(other) }.error)
    }

    @Test
    fun sitesFileIsWrittenWithTheNewNameAndReadUnderBoth() {
        val text = SitesExchange.encode(emptyList(), "2026-12-05")
        assertTrue("\"sensidive-sites\"" in text)
        assertFalse("subatlas" in text)
        assertNotNull(SitesExchange.decode(text))
        assertNotNull(SitesExchange.decode(text.replace("sensidive-sites", "subatlas-sites")))
        assertNull(SitesExchange.decode(text.replace("sensidive-sites", "autre-sites")))
    }

    @Test
    fun connectLinkWorksWithBothSchemes() {
        val query = "?server=http%3A%2F%2Flocalhost%3A8080&code=ABCDE23456"
        val expected = "http://localhost:8080" to "ABCDE23456"
        assertEquals(expected, parseConnectLink("sensidive://connect$query"))
        assertEquals(expected, parseConnectLink("Sensidive://Connect$query"))
        assertEquals(expected, parseConnectLink("subatlas://connect$query"))
        // Un lien de plongée n'est pas un lien de connexion, sous aucun des deux schémas.
        assertNull(parseConnectLink("sensidive://dive?d=x"))
        assertNull(parseConnectLink("subatlas://dive?d=x"))
        assertNull(parseConnectLink("sensidive://connect?server=https%3A%2F%2Fa.b"))
        assertNull(parseConnectLink("autre://connect$query"))
    }

    @Test
    fun appSchemes() {
        assertTrue(AppLinks.isAppScheme("sensidive"))
        assertTrue(AppLinks.isAppScheme("subatlas"))
        assertFalse(AppLinks.isAppScheme("content"))
        assertFalse(AppLinks.isAppScheme(null))
        assertTrue(AppLinks.isConnectLink("sensidive://connect?code=X"))
        assertTrue(AppLinks.isConnectLink("subatlas://connect?code=X"))
        assertFalse(AppLinks.isConnectLink("sensidive://dive"))
    }
}
