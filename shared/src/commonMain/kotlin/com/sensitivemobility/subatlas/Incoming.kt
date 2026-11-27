package com.sensitivemobility.subatlas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lien reçu de l'extérieur (`subatlas://connect`) ; consommé par l'écran principal. */
object IncomingLink {
    var pending: String? by mutableStateOf(null)
}

/** Fichier reçu d'une autre appli (partage ou « Ouvrir avec ») ; consommé par l'écran principal. */
object IncomingFile {
    var pending: ByteArray? by mutableStateOf(null)
}
