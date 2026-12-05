package com.sensitivemobility.sensidive

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lien reçu de l'extérieur (`sensidive://connect`) ; consommé par l'écran principal. */
object IncomingLink {
    var pending: String? by mutableStateOf(null)
}

/**
 * Les schémas d'ouverture de l'appli. Le site écrit `sensidive://` ; `subatlas://` (le nom d'avant le renommage) reste accepté
 * quelque temps pour les liens et les QR codes déjà partagés. Le même mot se déclare dans le manifeste Android (un filtre par
 * schéma) et dans l'Info.plist d'iOS (`CFBundleURLTypes`).
 */
object AppLinks {
    const val SCHEME = "sensidive"
    const val LEGACY_SCHEME = "subatlas"
    private val schemes = listOf(SCHEME, LEGACY_SCHEME)

    /** `true` si [scheme] (ou le début d'un lien) est l'un des schémas de l'appli. */
    fun isAppScheme(scheme: String?): Boolean = scheme != null && schemes.any { it.equals(scheme, ignoreCase = true) }

    /** `true` si [link] est un lien de connexion (`sensidive://connect…` ou, pour les anciens, `subatlas://connect…`). */
    fun isConnectLink(link: String): Boolean = schemes.any { link.startsWith("$it://connect", ignoreCase = true) }
}

/** Fichier reçu d'une autre appli (partage ou « Ouvrir avec ») ; consommé par l'écran principal. */
object IncomingFile {
    var pending: ByteArray? by mutableStateOf(null)
}
