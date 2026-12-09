package com.sensitivemobility.sensidive

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.activity.compose.BackHandler as ActivityBackHandler
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) = ActivityBackHandler(enabled, onBack)

class AndroidStorage(context: Context) : Storage {
    private val dir = context.filesDir
    private val noBackupDir = context.noBackupFilesDir

    /** Les noms « nobackup/… » (état de synchro) vont dans un dossier que les sauvegardes automatiques d'Android ignorent. */
    private fun file(name: String): File =
        if (name.startsWith(NO_BACKUP)) File(noBackupDir, name.removePrefix(NO_BACKUP)) else File(dir, name)

    override fun read(name: String): String? = file(name).takeIf { it.exists() }?.readText()
    override fun write(name: String, text: String) {
        // Écriture dans un fichier voisin puis renommage : une coupure en plein enregistrement laisse l'ancien fichier intact.
        val target = file(name)
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) { target.writeText(text); tmp.delete() }
    }

    // Photos : « photos/123.jpg » est rangé dans un sous-dossier des fichiers privés de l'appli (invisible des autres applis).
    override fun readBytes(name: String): ByteArray? = runCatching { file(name).takeIf { it.isFile }?.readBytes() }.getOrNull()
    override val keepsFiles: Boolean get() = true
    override fun exists(name: String): Boolean = runCatching { file(name).isFile }.getOrDefault(false)
    override fun writeBytes(name: String, bytes: ByteArray): Boolean = runCatching {
        file(name).also { it.parentFile?.mkdirs() }.writeBytes(bytes)
        true
    }.getOrDefault(false)
    override fun delete(name: String) {
        runCatching { file(name).delete() }
    }

    private companion object {
        const val NO_BACKUP = "nobackup/"
    }
}

/**
 * @param pickSaveUri ouvre le sélecteur « Enregistrer sous » du système (fourni par l'Activity) ; `null` si annulé.
 * @param pickOpenUri ouvre le sélecteur de fichier du système (fourni par l'Activity) ; `null` si annulé.
 * @param pickPhotoUris ouvre la galerie du système en sélection multiple (fournie par l'Activity) ; liste vide si annulé.
 * @param requestDelete lance la demande de suppression du système (confirmation de l'utilisateur) ; `true` s'il accepte.
 * @param requestBlePermissions demande les permissions Bluetooth (voir [blePermissions]) ; `true` si elles sont accordées.
 */
class AndroidPlatformActions(
    private val context: Context,
    private val pickSaveUri: suspend (suggestedName: String) -> Uri?,
    private val pickOpenUri: suspend () -> Uri?,
    private val pickPhotoUris: suspend () -> List<Uri>,
    private val requestDelete: suspend (IntentSender) -> Boolean,
    requestBlePermissions: suspend () -> Boolean,
) : PlatformActions {
    override val ble: BleTransport = AndroidBle(context, requestBlePermissions)

    override val secretStore: SecretStore = AndroidSecretStore(context)

    override fun deviceName(): String = "Sensidive (" + Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL + ")"

    private val foreground = kotlinx.coroutines.flow.MutableStateFlow(true)
    override val appInForeground: kotlinx.coroutines.flow.StateFlow<Boolean> get() = foreground

    init {
        // L'appli est « au premier plan » entre ON_RESUME et ON_PAUSE de son activité.
        (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.addObserver(
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> foreground.value = true
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> foreground.value = false
                    else -> {}
                }
            },
        )
    }

    override val canPickPhotos: Boolean get() = true

    override suspend fun pickPhotos(): List<PreparedPhoto> {
        val uris = pickPhotoUris()
        // Une photo à la fois : l'image d'origine, lourde, n'est jamais gardée en mémoire en plusieurs exemplaires.
        return withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                // L'accès à la photo d'origine est gardé au-delà de cette séance : il servira à la supprimer de la galerie plus tard.
                runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                preparePhoto(context, uri)?.let { PreparedPhoto(it.full, it.thumb, it.width, it.height, uri.toString()) }
            }
        }
    }

    override suspend fun deletePhotoOriginal(source: String): Boolean {
        // La suppression avec confirmation du système existe depuis Android 11 ; avant, il faudrait l'accès à tous les fichiers.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || source.isBlank()) return false
        val uri = mediaStoreUri(Uri.parse(source)) ?: return false
        return runCatching {
            requestDelete(MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender)
        }.getOrDefault(false)
    }

    /**
     * L'adresse, dans la médiathèque d'Android (MediaStore), de la photo choisie dans la galerie : le sélecteur de photos et le
     * sélecteur de documents donnent chacun une adresse à eux, dont le dernier élément est l'identifiant de la photo.
     */
    private fun mediaStoreUri(picked: Uri): Uri? {
        val id = when (picked.authority) {
            "media" -> picked.lastPathSegment?.toLongOrNull()
            "com.android.providers.media.documents" -> picked.lastPathSegment?.substringAfter(':')?.toLongOrNull()
            else -> null
        } ?: return null
        return ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), id)
    }

    override fun openLink(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    override fun systemLanguage(): String = java.util.Locale.getDefault().language

    override fun isOnline(): Boolean = runCatching {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return@runCatching false
        // « validé » : Android a vérifié que ce réseau atteint vraiment internet (pas un portail captif, par exemple).
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    override fun shareFile(name: String, mimeType: String, bytes: ByteArray): Boolean = runCatching {
        // Fichier temporaire du cache, exposé au temps du partage par le FileProvider de l'appli.
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, name).apply { writeBytes(bytes) }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(name, uri)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    override suspend fun saveTextFile(suggestedName: String, text: String): Boolean {
        val uri = pickSaveUri(suggestedName) ?: return false
        withContext(Dispatchers.IO) {
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("impossible d'écrire le fichier")
            out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        }
        return true
    }

    override suspend fun openTextFile(): String? {
        val uri = pickOpenUri() ?: return null
        return withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: error("impossible de lire le fichier")
            input.use { it.readBytes().toString(Charsets.UTF_8) }
        }
    }

    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }

    override suspend fun httpGet(url: String, userAgent: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", userAgent)
                connection.setRequestProperty("Accept", "application/json")
                if (connection.responseCode == 200) connection.inputStream.use { it.readBytes().decodeToString() } else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    override val allowsCleartextHttp: Boolean
        get() = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    override suspend fun httpRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        contentType: String?,
        timeoutMillis: Int,
    ): HttpResponse = withContext(Dispatchers.IO) {
        try {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = timeoutMillis
                connection.readTimeout = timeoutMillis
                // HttpURLConnection refuse la méthode PATCH : on envoie un POST que le serveur lit comme un PATCH.
                if (method == "PATCH") {
                    connection.requestMethod = "POST"
                    connection.setRequestProperty("X-HTTP-Method-Override", "PATCH")
                } else {
                    connection.requestMethod = method
                }
                headers.forEach { (k, v) -> connection.setRequestProperty(k, v) }
                if (body != null) {
                    connection.doOutput = true
                    if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
                    // Pas de mode « flux » : sur une réponse 401, il ferait lever HttpRetryException au lieu de rendre la réponse.
                    connection.outputStream.use { it.write(body) }
                }
                val status = connection.responseCode
                val stream = if (status >= 400) connection.errorStream else connection.inputStream
                val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
                val responseHeaders = connection.headerFields
                    .filterKeys { it != null }
                    .entries.associate { (k, v) -> k.lowercase() to v.joinToString(", ") }
                HttpResponse(status, responseHeaders, bytes)
            } finally {
                connection.disconnect()
            }
        } catch (e: java.io.IOException) {
            throw NetworkException(e.javaClass.simpleName)
        }
    }

    override suspend fun httpGetBytes(url: String, userAgent: String): ByteArray? = withContext(Dispatchers.IO) {
        // Cache HTTP du système (respecte les durées de validité du serveur) : les tuiles déjà vues ne sont pas retéléchargées.
        runCatching { android.net.http.HttpResponseCache.install(File(context.cacheDir, "http"), 30L * 1024 * 1024) }
        runCatching {
            val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", userAgent)
                if (connection.responseCode == 200) connection.inputStream.use { it.readBytes() } else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    override suspend fun openFileBytes(): ByteArray? {
        val uri = pickOpenUri() ?: return null
        return withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: error("impossible de lire le fichier")
            input.use { it.readBytes() }
        }
    }

    override fun setKeepScreenOn(on: Boolean) {
        val activity = context as? android.app.Activity ?: return
        activity.runOnUiThread {
            if (on) activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun setLandscape(landscape: Boolean): Boolean {
        val activity = context as? android.app.Activity ?: return false
        activity.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        return true
    }

    override fun openMap(latitude: Double, longitude: Double, label: String) {
        val uri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(label)})")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}

/**
 * @param requestPermission suspend: demande ACCESS_FINE_LOCATION à l'utilisateur
 *        (fournie par l'Activity) et renvoie true si accordée.
 */
class AndroidLocationProvider(
    private val context: Context,
    private val requestPermission: suspend () -> Boolean,
) : LocationProvider {

    override suspend fun locationIfAllowed(): LocationResult =
        if (hasPermission()) currentLocation() else LocationResult.PermissionDenied

    override suspend fun currentLocation(): LocationResult {
        if (!hasPermission() && !requestPermission()) return LocationResult.PermissionDenied
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
            ?: return LocationResult.Unavailable
        val location = fetch(manager, provider) ?: return LocationResult.Unavailable
        // L'âge du relevé est compté sur l'horloge du téléphone : c'est elle qui donne aussi l'heure des plongées saisies.
        val ageMillis = ((SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000).coerceAtLeast(0)
        return LocationResult.Success(
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = if (location.hasAccuracy()) location.accuracy.toDouble() else null,
            speedMps = if (location.hasSpeed()) location.speed.toDouble() else null,
            timeMillis = System.currentTimeMillis() - ageMillis,
            mock = isMock(location),
            network = provider == LocationManager.NETWORK_PROVIDER,
        )
    }

    @Suppress("DEPRECATION")
    private fun isMock(location: Location): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) location.isMock else location.isFromMockProvider

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private suspend fun fetch(manager: LocationManager, provider: String): Location? =
        suspendCancellableCoroutine { cont ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancel = android.os.CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                manager.getCurrentLocation(provider, cancel, ContextCompat.getMainExecutor(context)) {
                    if (cont.isActive) cont.resume(it)
                }
            } else {
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        manager.removeUpdates(this)
                        if (cont.isActive) cont.resume(location)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cont.invokeOnCancellation { manager.removeUpdates(listener) }
                manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            }
        }
}

/**
 * Recherche dans le répertoire. La permission READ_CONTACTS n'est demandée qu'à la première recherche.
 *
 * @param requestPermission suspend : demande READ_CONTACTS (fournie par l'Activity) et renvoie true si accordée.
 */
class AndroidContactsProvider(
    private val context: Context,
    private val requestPermission: suspend () -> Boolean,
    private val pickPhone: suspend () -> Uri? = { null },
) : ContactsProvider {

    override val canPick: Boolean = true

    /** Sélecteur de contacts du système : l'utilisateur cherche, voit tous ses contacts et choisit le bon numéro. */
    override suspend fun pick(): PhoneContact? {
        val uri = pickPhone() ?: return null
        return withContext(Dispatchers.IO) {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val name = c.getString(0).orEmpty()
                if (name.isBlank()) return@use null
                val id = c.getString(2).orEmpty()
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED
                val email = if (granted && id.isNotEmpty()) {
                    runCatching {
                        firstValue(
                            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                            ContactsContract.CommonDataKinds.Email.ADDRESS,
                            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                            id,
                        )
                    }.getOrDefault("")
                } else ""
                PhoneContact(name, c.getString(1).orEmpty(), email)
            }
        }
    }

    override suspend fun search(query: String): ContactSearch {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && !requestPermission()) return ContactSearch.PermissionDenied
        return ContactSearch.Found(withContext(Dispatchers.IO) { find(query.trim()) })
    }

    private fun find(query: String): List<PhoneContact> {
        if (query.isEmpty()) return emptyList()
        val resolver = context.contentResolver
        val out = mutableListOf<PhoneContact>()
        val projection = arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
        resolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            projection,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} LIKE ?",
            arrayOf("%$query%"),
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 15) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val email = firstValue(
                    ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                    ContactsContract.CommonDataKinds.Email.ADDRESS,
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    id,
                )
                // Un résultat par numéro : deux contacts de même nom (ou une personne à deux numéros) restent distinguables.
                val phones = allValues(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    id,
                ).distinctBy { p -> p.filter { it.isDigit() } }.take(3)
                if (phones.isEmpty()) out += PhoneContact(name, "", email)
                else phones.forEach { out += PhoneContact(name, it, email) }
            }
        }
        return out
    }

    private fun allValues(uri: Uri, column: String, idColumn: String, id: String): List<String> {
        val values = mutableListOf<String>()
        context.contentResolver.query(uri, arrayOf(column), "$idColumn = ?", arrayOf(id), null)?.use {
            while (it.moveToNext()) it.getString(0)?.takeIf { v -> v.isNotBlank() }?.let(values::add)
        }
        return values
    }

    private fun firstValue(uri: Uri, column: String, idColumn: String, id: String): String =
        context.contentResolver.query(uri, arrayOf(column), "$idColumn = ?", arrayOf(id), null)?.use {
            if (it.moveToFirst()) it.getString(0).orEmpty() else ""
        }.orEmpty()
}

