package com.sensitivemobility.subatlas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.time.Instant

// ------------------------------------------------------------------ Outils

internal fun todayIso(): String = Clock.System.todayIn(TimeZone.currentSystemDefault()).toString()

private fun parseDate(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()

internal fun Strings.dateText(iso: String): String = parseDate(iso)?.let(::formatDate) ?: iso

private fun nowTime(): Pair<Int, Int> {
    val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    return t.hour to t.minute
}

private fun timeText(hour: Int, minute: Int) = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

/** Entier sans « .0 » ; sinon le nombre tel quel. */
internal fun formatNum(d: Double): String {
    // Arrondi à 2 décimales : écarte les artefacts de virgule flottante (9.900001) des données importées.
    val r = round(d * 100) / 100
    return if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()
}

/** Distance à vol d'oiseau en mètres (formule de haversine). */
internal fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    fun rad(d: Double) = d * PI / 180.0
    val dLat = rad(lat2 - lat1)
    val dLon = rad(lon2 - lon1)
    val a = sin(dLat / 2).let { it * it } + cos(rad(lat1)) * cos(rad(lat2)) * sin(dLon / 2).let { it * it }
    return 2 * 6_371_000.0 * asin(sqrt(a))
}

internal fun formatDistance(meters: Double): String = when {
    meters < 1000 -> "${round(meters).toLong()} m"
    meters < 100_000 -> round(meters / 100).toLong().let { "${it / 10}.${it % 10} km" }
    else -> "${round(meters / 1000).toLong()} km"
}

private fun Tank.gasLabel(s: Strings): String = gasLabel(o2Percent, hePercent, s)

internal fun gasLabel(o2Percent: Int, hePercent: Int, s: Strings): String = when {
    hePercent > 0 -> "${s.gasTrimix} $o2Percent/$hePercent"
    o2Percent == 21 -> s.gasAir
    else -> "${s.gasNitrox} $o2Percent"
}

private fun Tank.pressureText(u: Units): String? = when {
    pressureStartBar != null && pressureEndBar != null -> "${u.pressure.number(pressureStartBar.toDouble())} → ${u.pressure.text(pressureEndBar.toDouble())}"
    pressureStartBar != null -> u.pressure.text(pressureStartBar.toDouble())
    else -> null
}

internal fun Dive.timeRangeText(s: Strings): String? {
    val a = startTime
    val b = endTime
    val range = when {
        a != null && b != null -> "$a – $b"
        a != null -> a
        b != null -> "– $b"
        else -> return null
    }
    return durationMinutes?.let { "$range (${s.minutesShort(it)})" } ?: range
}

// ---------------------------------------------------------------- Liste

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun DiveList(
    state: AppState,
    pad: PaddingValues,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onShared: (SharedDive) -> Unit,
    actions: PlatformActions,
    listState: LazyListState,
    focusId: Long? = null,
    onFocused: () -> Unit = {},
) {
    val s = LocalStrings.current
    var pasting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var mergeAsk by remember { mutableStateOf<Pair<Dive, Dive>?>(null) }

    val sort = state.settings.diveSort
    val descending = state.settings.diveSortDescending
    Column(Modifier.fillMaxSize().padding(pad)) {
        if (state.dives.size > 1) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DiveSort.entries.forEach { option ->
                    val active = sort == option
                    FilterChip(
                        selected = active,
                        // Un critère inactif s'active ; s'il est déjà actif, un nouvel appui inverse le sens.
                        onClick = {
                            state.updateSettings {
                                it.copy(
                                    diveSort = option,
                                    diveSortDescending = if (active) !descending else option.defaultDescending(),
                                )
                            }
                        },
                        // Flèche vers le bas : décroissant ; vers le haut : croissant.
                        label = { Text(s.sortLabel(option) + if (active) (if (descending) " \u2193" else " \u2191") else "") },
                    )
                }
            }
        }
        // Numéro de la plongée : son rang dans l'ordre chronologique (1 = la plus ancienne).
        val numbers = state.dives.sortedWith(diveOrder).reversed().mapIndexed { i, d -> d.id to i + 1 }.toMap()
        val sortedDives = state.sortedDives(sort, descending)
        // Triées par date, les plongées sont regroupées par mois ; les autres tris n'ont pas de titres.
        val groups = remember(sortedDives, sort, s) { diveGroups(sortedDives, byMonth = sort == DiveSort.DATE, s) }
        // Retour de la fiche d'une plongée : la liste se replace sur celle qu'on regardait (une ligne de contexte au-dessus).
        LaunchedEffect(focusId) {
            if (focusId == null) return@LaunchedEffect
            var index = if (state.dives.isEmpty()) 1 else 0
            var found = -1
            for (g in groups) {
                if (g.label != null) index++
                val at = g.dives.indexOfFirst { it.id == focusId }
                if (at >= 0) { found = index + at; break }
                index += g.dives.size
            }
            if (found >= 0) listState.scrollToItem((found - 1).coerceAtLeast(0))
            onFocused()
        }
        LazyColumn(
            Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = if (groups.firstOrNull()?.label != null) 0.dp else 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.dives.isEmpty()) item(key = "empty") { EmptyState(Picto.MASK, s.noDives, Modifier.fillParentMaxSize()) }
            groups.forEachIndexed { index, group ->
                // Titre du mois : il reste en haut de la liste tant que les plongées du mois défilent.
                if (group.label != null) {
                    stickyHeader(key = "month-$index-${group.key}") { MonthHeader(group.label, s.diveCount(group.dives.size)) }
                }
                items(group.dives, key = { it.id }) { dive ->
                    Card(
                        onClick = { onOpen(dive.id) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = diveCardColor(dive.kind, state.settings)),
                    ) {
                        Row(Modifier.height(IntrinsicSize.Min).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1.4f)) {
                                val previous = if (dive.noMerge) null else state.mergeCandidate(dive)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("#${numbers[dive.id]} · " + s.dateText(dive.date), style = MaterialTheme.typography.titleMedium)
                                    if (previous != null) {
                                        Spacer(Modifier.width(10.dp))
                                        MergeMenuChip(
                                            onMerge = { mergeAsk = previous to dive },
                                            onNoMerge = { state.setNoMerge(dive.id) },
                                        )
                                    }
                                    // Globe à droite de la ligne (avant la courbe, jamais dessus) quand le site a une position GPS.
                                    val gpsSite = state.site(dive.siteId)
                                    if (gpsSite?.latitude != null && gpsSite.longitude != null) {
                                        Spacer(Modifier.weight(1f))
                                        Pictogram(Picto.GLOBE, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                val diveSite = state.site(dive.siteId)
                                if (diveSite != null) SiteLine(diveSite, MaterialTheme.typography.bodyMedium, maxLines = 1) else NoSiteLine()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(dive.listCompact(s, LocalUnits.current), style = MaterialTheme.typography.bodySmall)
                                    // Pastille « photos » : le pictogramme et leur nombre.
                                    if (dive.photos.isNotEmpty()) {
                                        Spacer(Modifier.width(10.dp))
                                        Pictogram(Picto.IMAGE, size = 15.dp, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(3.dp))
                                        Text(dive.photos.size.toString(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            // La moitié droite de la carte, sur toute sa hauteur.
                            dive.profile?.let { ProfileSparkline(it, Modifier.weight(1f).fillMaxHeight()) }
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text(s.addDive) }
            TextButton(onClick = { pasting = true }, modifier = Modifier.fillMaxWidth()) { Text(s.pasteSharedButton) }
        }
    }
    if (pasting) PasteSharedDialog(onDismiss = { pasting = false }) { pasting = false; onShared(it) }
    mergeAsk?.let { (earlier, later) -> MergeDialog(state, earlier, later) { mergeAsk = null } }
}

/**
 * Les imports de plongées depuis un fichier (export Shearwater Cloud, export Dive Logs Data de divelogs.de), dans les réglages :
 * on choisit le fichier, un aperçu dit ce qui sera ajouté ou fusionné, puis l'utilisateur confirme.
 */
@Composable
internal fun DiveImportButtons(state: AppState, actions: PlatformActions) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<List<ImportPlanItem>?>(null) }
    var planSkipped by remember { mutableStateOf(0) }
    var siteMatches by remember { mutableStateOf<List<Pair<String, DiveSite>>>(emptyList()) }
    var declined by remember { mutableStateOf<Set<String>>(emptySet()) }
    var reading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var bleOpen by remember { mutableStateOf(false) }

    // Import d'un export Shearwater Cloud : on lit le fichier, on prépare la fusion, puis l'utilisateur confirme.
    fun startShearwaterImport(divelogs: Boolean = false, uddf: Boolean = false) {
        scope.launch {
            try {
                val bytes = actions.openFileBytes() ?: return@launch
                reading = true
                // Un gros fichier se lit en quelques secondes : hors du fil principal pour ne pas figer l'écran.
                val file = try {
                    withContext(Dispatchers.Default) {
                        when {
                            uddf -> UddfImport.parse(bytes)
                            divelogs -> DivelogsImport.parse(bytes)
                            else -> ShearwaterImport.parse(bytes)
                        }
                    }
                } finally {
                    reading = false
                }
                if (file.dives.isEmpty()) {
                    message = s.shearwaterNone
                } else {
                    planSkipped = file.skipped
                    val newPlan = state.planImport(file.dives)
                    siteMatches = state.similarSiteMatches(newPlan)
                    declined = emptySet()
                    plan = newPlan
                }
            } catch (e: ShearwaterImport.NotShearwaterException) {
                message = s.shearwaterInvalid
            } catch (e: DivelogsImport.NotDivelogsException) {
                message = s.divelogsInvalid
            } catch (e: UddfImport.NotUddfException) {
                message = s.uddfInvalid
            } catch (e: Exception) {
                message = s.importFailed(e.message ?: s.unknownError)
            }
        }
    }

    OutlinedButton(onClick = { startShearwaterImport() }, modifier = Modifier.fillMaxWidth()) { Text(s.importShearwater) }
    OutlinedButton(onClick = { startShearwaterImport(divelogs = true) }, modifier = Modifier.fillMaxWidth()) { Text(s.importDivelogs) }
    OutlinedButton(onClick = { startShearwaterImport(uddf = true) }, modifier = Modifier.fillMaxWidth()) { Text(s.importUddf) }
    actions.ble?.let { ble ->
        OutlinedButton(onClick = { bleOpen = true }, modifier = Modifier.fillMaxWidth()) { Text(s.bleEntry) }
        if (bleOpen) {
            ShearwaterBleDialog(
                ble, actions, state,
                onDives = { list ->
                    bleOpen = false
                    planSkipped = 0
                    val newPlan = state.planImport(list)
                    siteMatches = state.similarSiteMatches(newPlan)
                    declined = emptySet()
                    plan = newPlan
                },
                onDismiss = { bleOpen = false },
            )
        }
    }
    if (reading) ReadingDialog()
    plan?.let { items ->
        ImportPlanDialog(
            items,
            planSkipped,
            siteMatches = siteMatches,
            declined = declined,
            onToggle = { declined = if (it in declined) declined - it else declined + it },
            onConfirm = {
                val (created, merged) = state.applyImport(items, declined)
                plan = null
                message = s.importDone(created, merged)
            },
            onDismiss = { plan = null },
        )
    }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(s.ok) } },
        )
    }
}

/** Confirmation de la fusion de [later] dans [earlier]. */
@Composable
internal fun MergeDialog(state: AppState, earlier: Dive, later: Dive, onDone: () -> Unit) {
    val s = LocalStrings.current
    fun label(d: Dive) = "${s.dateText(d.date)} ${d.timeRangeText(s).orEmpty()}".trim()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(s.mergeTitle) },
        text = { Text(s.mergeMessage(label(earlier), label(later))) },
        confirmButton = { TextButton(onClick = { state.mergeWithPrevious(later.id); onDone() }) { Text(s.mergeAction) } },
        dismissButton = { TextButton(onClick = onDone) { Text(s.cancel) } },
    )
}

/** Message d'attente pendant la lecture d'un gros fichier. */
@Composable
internal fun ReadingDialog() {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = {},
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator(Modifier.size(32.dp))
                Text(s.shearwaterReading)
            }
        },
        confirmButton = {},
    )
}

/** Numéro d'une plongée : son rang chronologique (1 = la plus ancienne). Toujours continu, même après une fusion ou une suppression. */
internal fun AppState.diveNumber(id: Long): Int = dives.sortedWith(diveOrder).reversed().indexOfFirst { it.id == id } + 1

/** Aperçu de l'import : ce qui sera ajouté et ce qui sera fusionné avec une plongée du carnet. */
@Composable
internal fun ImportPlanDialog(
    items: List<ImportPlanItem>,
    skipped: Int,
    siteMatches: List<Pair<String, DiveSite>>,
    declined: Set<String>,
    onToggle: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    // Les plongées déjà créées ou fusionnées à partir de cet export ne sont pas refaites : elles sont repliées sous un résumé.
    val (present, todo) = items.partition { it.alreadyDone }
    val merged = todo.count { it.mergeInto != null }
    var showPresent by remember { mutableStateOf(false) }

    @Composable
    fun PlanRow(item: ImportPlanItem, tag: String, color: androidx.compose.ui.graphics.Color) {
        val sw = item.dive
        Column {
            Text(
                listOf(s.dateText(sw.date), sw.startTime.orEmpty(), "·", sw.siteName.ifBlank { s.siteToSpecify }).filter { it.isNotEmpty() }.joinToString(" "),
                style = MaterialTheme.typography.titleSmall,
            )
            val details = listOfNotNull(
                sw.maxDepth?.let { "max ${LocalUnits.current.depth.text(it)}" },
                sw.durationSeconds?.let { s.minutesShort(it / 60) },
                tag.ifEmpty { null },
            )
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = color)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when { items.any { it.dive.fromDevice } -> s.bleImportTitle; items.any { it.dive.fromUddf } -> s.uddfTitle; items.any { it.dive.fromDivelogs } -> s.divelogsTitle; else -> s.shearwaterTitle }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (todo.isNotEmpty()) Text(s.shearwaterFound(todo.size, todo.size - merged, merged))
                // Sites de l'export au nom proche d'un site du carnet : rattachés à celui-ci si l'utilisateur le confirme.
                if (siteMatches.isNotEmpty()) {
                    Text(s.importAttachSimilar(siteMatches.size), style = MaterialTheme.typography.bodyMedium)
                    // Une case par site : chaque rattachement s'accepte ou se refuse s\u00e9par\u00e9ment.
                    siteMatches.forEach { (from, site) ->
                        val key = from.lowercase()
                        Row(
                            Modifier.fillMaxWidth().clickable { onToggle(key) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(key !in declined, { onToggle(key) })
                            Text("\u00ab $from \u00bb \u2192 \u00ab ${site.name} \u00bb", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                // Toutes les plongées à traiter sont listées.
                // Les nouvelles plongées d'abord, puis les fusions (dans chaque groupe, la plus récente en premier).
                todo.sortedBy { it.mergeInto != null }.forEach { item ->
                    PlanRow(item, if (item.mergeInto != null) s.shearwaterMergeTag else s.shearwaterNewTag, if (item.mergeInto != null) StatusWarn else StatusOk)
                }
                if (present.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { showPresent = !showPresent }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(s.shearwaterPresent(present.size), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Pictogram(if (showPresent) Picto.CHEVRON_UP else Picto.CHEVRON_DOWN, size = 22.dp)
                    }
                    if (showPresent) present.forEach { PlanRow(it, "", MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (skipped > 0) Text(s.shearwaterSkipped(skipped), style = MaterialTheme.typography.bodySmall, color = StatusWarn)
                if (merged > 0) Text(if (items.any { it.dive.fromLogbook }) s.divelogsMergeHelp else s.shearwaterMergeHelp, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = todo.isNotEmpty() || present.any { it.dive.fromLogbook && it.dive.latitude != null }) { Text(s.shearwaterConfirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

/**
 * Tri choisi pour la liste. Les plongées sans valeur pour le critère (pas de SAC, de durée…) restent à la fin quel que
 * soit le sens ; à égalité, la plus récente d'abord.
 */
private fun AppState.sortedDives(sort: DiveSort, descending: Boolean): List<Dive> {
    fun <K : Comparable<K>> by(key: (Dive) -> K?): List<Dive> {
        val (known, unknown) = dives.sortedWith(diveOrder).partition { key(it) != null }
        val ascending = compareBy<Dive> { key(it)!! }
        return known.sortedWith(if (descending) ascending.reversed() else ascending) + unknown
    }
    fun siteName(d: Dive) = site(d.siteId)?.name?.lowercase().orEmpty()
    fun country(d: Dive) = site(d.siteId)?.country?.lowercase().orEmpty()
    return when (sort) {
        DiveSort.DATE -> by { it.date + " " + it.startTime.orEmpty() }
        DiveSort.SITE -> by { siteName(it).takeIf { n -> n.isNotBlank() } }
        DiveSort.COUNTRY -> by { d -> country(d).takeIf { it.isNotBlank() }?.let { it + "|" + siteName(d) } }
        DiveSort.DEPTH -> by { it.maxDepth }
        DiveSort.DURATION -> by { it.durationMinutes }
        DiveSort.SAC -> by { it.sacLitersPerMin }
    }
}

private fun Dive.suitSummary(s: Strings): String? {
    val type = suitType
    return if (type != null) {
        listOfNotNull(s.suitType(type), suitThicknessMm?.let { "${formatNum(it)} mm" }).joinToString(" - ")
    } else {
        suit.takeIf { it.isNotBlank() }
    }
}

/** Ligne de résumé de la liste : horaires, profondeur max, eau, combinaison, volumes, lestage. */
/** Résumé de la liste : durée et profondeur seulement. */
internal fun Dive.listCompact(s: Strings, u: Units): String = listOfNotNull(
    durationMinutes?.let { s.minutesShort(it) },
    maxDepth?.let { "max ${u.depth.text(it)}" },
).joinToString(" · ")

private fun Dive.listSummary(s: Strings, u: Units): String {
    val volumes = tanks.mapNotNull { it.volumeLiters }.takeIf { it.isNotEmpty() }
        ?.joinToString(" + ") { u.tankVolume.number(it) }?.let { "$it\u00A0${u.tankVolume.unit}" }
    return listOfNotNull(
        timeRangeText(s),
        maxDepth?.let { "max\u00A0${u.depth.text(it, nbsp = true)}" },
        waterTempC?.let { u.temperature.text(it, nbsp = true) },
        suitSummary(s),
        volumes,
        weightKg?.let { u.weight.text(it, nbsp = true) },
        sacLitersPerMin?.let { "SAC\u00A0${u.sac.text(it, nbsp = true)}" },
    ).joinToString(" · ")
}

/** Plongées d'un site, pour la fiche du site. */
@Composable
internal fun SiteDivesSection(dives: List<Dive>, onOpen: (Long) -> Unit) {
    val s = LocalStrings.current
    if (dives.isEmpty()) return
    Text(
        "${s.siteDivesTitle} (${dives.size})",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    dives.forEach { d ->
        Card(
            onClick = { onOpen(d.id) },
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(s.dateText(d.date), style = MaterialTheme.typography.titleSmall)
                val details = listOfNotNull(
                    d.timeRangeText(s),
                    d.maxDepth?.let { "max ${LocalUnits.current.depth.text(it)}" },
                ).joinToString(" · ")
                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Des plongées consécutives d'un même mois (ou toutes, sans titre, quand le tri n'est pas par date). */
private class DiveGroup(val key: String, val label: String?, val dives: List<Dive>)

private fun diveGroups(sorted: List<Dive>, byMonth: Boolean, s: Strings): List<DiveGroup> {
    if (!byMonth) return listOf(DiveGroup("all", null, sorted))
    val groups = ArrayList<DiveGroup>()
    var currentKey: String? = null
    var currentLabel: String? = null
    var members = ArrayList<Dive>()
    for (dive in sorted) {
        val date = parseDate(dive.date)
        val key = date?.let { "${it.year}-${it.month.ordinal}" } ?: "?"
        if (key != currentKey) {
            if (currentKey != null) groups += DiveGroup(currentKey, currentLabel, members)
            currentKey = key
            currentLabel = date?.let(s::monthYear)
            members = ArrayList()
        }
        members += dive
    }
    if (currentKey != null) groups += DiveGroup(currentKey, currentLabel, members)
    return groups
}

/** Titre d'un mois dans la liste : le mois à gauche, le nombre de plongées à droite, sur le fond de l'écran (il reste en haut). */
@Composable
private fun MonthHeader(label: String, count: String) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(count, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --------------------------------------------------------------- Détail

@Composable
internal fun DiveDetailView(
    dive: Dive,
    state: AppState,
    pad: PaddingValues,
    actions: PlatformActions,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenSite: (Long) -> Unit,
    onOpenProcedure: () -> Unit = {},
) {
    val s = LocalStrings.current
    val u = LocalUnits.current
    var confirm by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var merging by remember { mutableStateOf(false) }
    var sharingImage by remember { mutableStateOf(false) }
    // Photos : rang de la photo ouverte dans la visionneuse, et attente pendant la lecture de celles qu'on vient de choisir.
    var photoViewer by remember { mutableStateOf<Int?>(null) }
    var addingPhotos by remember { mutableStateOf(false) }
    val photoScope = rememberCoroutineScope()
    fun addPhotos() {
        photoScope.launch {
            addingPhotos = true
            try {
                val picked = actions.pickPhotos()
                if (picked.isNotEmpty()) state.addPhotos(dive.id, picked)
            } finally {
                addingPhotos = false
            }
        }
    }
    val site = state.site(dive.siteId)
    val previousDive = state.mergeCandidate(dive)
    val recipients = dive.shareRecipients
    Column(
        Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // La couverture (première photo) en tête de la fiche.
        dive.photos.firstOrNull()?.let { cover ->
            PhotoCover(state, cover, s.photosTitle, onClick = { photoViewer = 0 })
        }
        if (site != null) {
            TextButton(onClick = { onOpenSite(site.id) }) {
                SiteLine(site, MaterialTheme.typography.titleMedium)
            }
        } else {
            NoSiteLine(MaterialTheme.typography.titleMedium)
            dive.importedPlace?.let { Text(s.fromFile(it.summary()), style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(s.specifySite) }
        }
        // Le site sur la carte, en bandeau (un appui ouvre sa fiche).
        val lat = site?.latitude
        val lon = site?.longitude
        if (site != null && lat != null && lon != null) {
            SiteBanner(lat, lon, site.name, actions, type = site.type) { onOpenSite(site.id) }
        }
        // Type de plongée juste sous le site.
        dive.kind?.let { k ->
            val txt = listOfNotNull(s.diveKind(k), dive.kindOther.takeIf { k == DiveKind.OTHER && it.isNotBlank() }).joinToString(" · ")
            // Pastille de la couleur du type, la même que celle de la carte dans la liste.
            androidx.compose.material3.Surface(
                color = diveCardColor(k, state.settings),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
            ) {
                Text(
                    txt,
                    Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        dive.timeRangeText(s)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        // Chiffres clés en tuiles : un pictogramme et le libellé en petit, la valeur en grand dessous.
        val tiles = listOfNotNull(
            dive.maxDepth?.let { Triple(Picto.ARROW_DOWN, s.depthLabel, u.depth.text(it)) },
            dive.avgDepthMeters?.let { Triple(Picto.DEPTH_SPAN, s.avgDepthLabel, u.depth.text(it)) },
            dive.durationMinutes?.let { Triple(Picto.STOPWATCH, s.durationLabel, s.minutesShort(it)) },
            dive.sacLitersPerMin?.let { Triple(Picto.GAUGE, s.sacLabel, u.sac.text(it)) },
            dive.waterTempC?.let { Triple(Picto.THERMOMETER, s.waterTemp, u.temperature.text(it)) },
            dive.visibilityMeters?.let { Triple(Picto.EYE, s.visibility, u.depth.text(it.toDouble())) },
        )
        tiles.chunked(2).forEach { rowTiles ->
            // Les tuiles d'une même rangée ont la même hauteur, même si l'une d'elles passe à la ligne (libellé ou valeur long).
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowTiles.forEach { (icon, label, value) -> DiveStatTile(icon, label, value, Modifier.weight(1f).fillMaxHeight()) }
                if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        dive.profile?.let { ProfileChart(it, Modifier.fillMaxWidth(), onFullscreen = { fullscreen = true }, onOpenProcedure = onOpenProcedure) }
        if (dive.photos.isNotEmpty()) {
            PhotoStrip(
                state, dive.photos, s.photosTitle,
                onOpen = { photoViewer = it },
                onAdd = if (actions.canPickPhotos) ::addPhotos else null,
                adding = addingPhotos,
            )
        }

        dive.tanks.forEachIndexed { i, tank ->
            FactCard("${s.tankTitle(i + 1)} · ${tank.gasLabel(s)}") {
                tank.volumeLiters?.let { Fact(s.volume, u.tankVolume.text(it)) }
                tank.pressureText(u)?.let { Fact(s.pressureLabel, it) }
                tank.avgDepthMeters?.let { Fact(s.avgDepthLabel, u.depth.text(it)) }
                tank.usedMinutes?.let { Fact(s.usedMinutesLabel, s.minutesShort(it)) }
                tank.consumedLiters?.let { Fact(s.consumedLabel, u.gas.text(it)) }
                // Avec plusieurs bouteilles, chacune a son SAC (si on connaît sa durée d'utilisation).
                if (dive.tanks.size > 1) {
                    tank.sacLitersPerMin(null, dive.avgDepthMeters)?.let { Fact(s.sacLabel, u.sac.text(it), highlight = true) }
                }
            }
        }

        val suitText = listOfNotNull(
            // « Humide - 5 mm » ; l'épaisseur n'est ajoutée que si elle est renseignée.
            listOfNotNull(dive.suitType?.let { s.suitType(it) }, dive.suitThicknessMm?.let { "${formatNum(it)} mm" })
                .joinToString(" - ").takeIf { it.isNotEmpty() },
            dive.suit.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        // La température et la visibilité sont déjà en tuiles, avec les chiffres clés.
        val hasFacts = suitText.isNotEmpty() || dive.weightKg != null ||
            dive.buddy.isNotBlank() || dive.group.isNotEmpty() || dive.computer.isNotBlank()
        if (hasFacts) {
            FactCard(s.conditionsSection) {
                if (suitText.isNotEmpty()) Fact(s.suit, suitText)
                dive.weightKg?.let { Fact(s.weight, u.weight.text(it)) }
                if (dive.buddy.isNotBlank()) Fact(s.buddy, dive.buddy)
                if (dive.group.isNotEmpty()) Fact(s.groupSection, dive.group.joinToString(", ") { it.name })
                if (dive.computer.isNotBlank()) Fact(s.computerLabel, dive.computer)
            }
        }
        if (dive.notes.isNotBlank()) {
            FactCard(s.notesLabel) { Text(dive.notes, style = MaterialTheme.typography.bodyLarge) }
        }

        if (site != null && lat != null && lon != null) {
            OutlinedButton(onClick = { actions.openMap(lat, lon, site.name) }, modifier = Modifier.fillMaxWidth()) {
                Text(s.openInMaps)
            }
        }
        // Sans photo, un bouton ; avec des photos, c'est la tuile « + » de leur rangée.
        if (dive.photos.isEmpty() && actions.canPickPhotos) {
            OutlinedButton(onClick = ::addPhotos, enabled = !addingPhotos, modifier = Modifier.fillMaxWidth()) {
                if (addingPhotos) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Pictogram(Picto.IMAGE, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(s.photosAdd)
            }
        }
        // La plongée ne s'envoie à un binôme qu'avec son site (l'appli qui la reçoit exige un nom) ; l'image, toujours.
        if (site != null) {
            OutlinedButton(onClick = { sharing = true }, modifier = Modifier.fillMaxWidth()) {
                Text(when (recipients.size) { 0 -> s.shareTitle; 1 -> s.shareButton(recipients[0].name); else -> s.shareWithPeople })
            }
        } else {
            Text(s.shareNeedsSite, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Une carte visuelle (site, courbe, chiffres clés) à envoyer ou à poster.
        OutlinedButton(onClick = { sharingImage = true }, modifier = Modifier.fillMaxWidth()) {
            Pictogram(Picto.IMAGE, size = 20.dp)
            Spacer(Modifier.width(8.dp))
            Text(s.shareImageButton)
        }
        // Dans la fiche, la fusion reste proposée même si on a refusé qu'elle le soit dans la liste.
        if (previousDive != null) {
            OutlinedButton(onClick = { merging = true }, modifier = Modifier.fillMaxWidth()) {
                MergeIcon(crossed = false)
                Spacer(Modifier.width(8.dp))
                Text(s.mergePrevious)
            }
        }
        Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(s.edit) }
        TextButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text(s.delete) }
    }
    if (sharing && site != null) ShareDiveDialog(dive, site, actions, recipients) { sharing = false }
    if (sharingImage) ShareImageDialog(dive, site, state.diveNumber(dive.id), actions) { sharingImage = false }
    if (merging && previousDive != null) MergeDialog(state, previousDive, dive) { merging = false }
    photoViewer?.let { start ->
        PhotoViewer(
            state, dive.photos, start, actions,
            onClose = { photoViewer = null },
            onMakeCover = { state.makeCover(dive.id, it.id) },
            onUnlink = { state.removePhoto(dive.id, it.id) },
            onDeleteFromPhone = { photo ->
                // Le système demande confirmation ; la photo n'est retirée de la plongée que si l'originale est bien supprimée.
                actions.deletePhotoOriginal(photo.source).also { deleted -> if (deleted) state.removePhoto(dive.id, photo.id) }
            },
        )
    }
    dive.profile?.let { if (fullscreen) ProfileFullscreen(it, actions) { fullscreen = false } }
    if (confirm) {
        ConfirmDialog(
            if (site != null) s.confirmDeleteDive(site.name, s.dateText(dive.date)) else s.confirmDeleteDiveWithoutSite(s.dateText(dive.date)),
            onConfirm = { confirm = false; onDelete() },
            onDismiss = { confirm = false },
        )
    }
}

/** Une tuile de chiffre clé : pictogramme et libellé en petit, la valeur en grand dessous. */
@Composable
private fun DiveStatTile(icon: Picto, label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pictogram(icon, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                value,
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Une carte à titre coloré qui regroupe des lignes libellé / valeur. */
@Composable
private fun FactCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** Une ligne : libellé discret à gauche, valeur en gras à droite. */
@Composable
private fun Fact(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ------------------------------------------------------------ Formulaire

/** Saisie d'une bouteille, sous forme de texte tant que le formulaire est ouvert. */
private data class TankForm(
    val volume: String = "",
    val o2: String = "21",
    val he: String = "0",
    val pStart: String = "",
    val pEnd: String = "",
    val avgDepth: String = "",
    val minutes: String = "",
) {
    private val o2Val get() = o2.trim().toIntOrNull()
    private val heVal get() = he.trim().toIntOrNull()

    val volumeOk get() = volume.isBlank() || volume.toDec() != null
    val o2Ok get() = o2Val?.let { it in 1..100 } == true
    val heOk get() = heVal?.let { it in 0..99 && it + (o2Val ?: 0) <= 100 } == true
    val pStartOk get() = pStart.isBlank() || pStart.trim().toIntOrNull() != null
    val pEndOk get() = pEnd.isBlank() || pEnd.trim().toIntOrNull() != null
    val avgDepthOk get() = avgDepth.isBlank() || avgDepth.toDec() != null
    val minutesOk get() = minutes.isBlank() || (minutes.trim().toIntOrNull() ?: 0) > 0
    val valid get() = volumeOk && o2Ok && heOk && pStartOk && pEndOk && avgDepthOk && minutesOk

    /** La bouteille en métrique ; [original] (la bouteille d'avant la saisie) garde sa valeur exacte quand le champ n'a pas été touché. */
    fun toTank(u: Units, original: Tank?) = Tank(
        volumeLiters = u.tankVolume.fromInput(volume, original?.volumeLiters),
        o2Percent = o2Val ?: 21,
        hePercent = heVal ?: 0,
        pressureStartBar = u.pressure.fromInput(pStart, original?.pressureStartBar?.toDouble())?.let { kotlin.math.round(it).toInt() },
        pressureEndBar = u.pressure.fromInput(pEnd, original?.pressureEndBar?.toDouble())?.let { kotlin.math.round(it).toInt() },
        avgDepthMeters = u.depth.fromInput(avgDepth, original?.avgDepthMeters),
        usedMinutes = minutes.trim().toIntOrNull(),
    )
}

private fun Tank.toForm(u: Units) = TankForm(
    volume = u.tankVolume.input(volumeLiters),
    o2 = o2Percent.toString(),
    he = hePercent.toString(),
    pStart = u.pressure.input(pressureStartBar?.toDouble()),
    pEnd = u.pressure.input(pressureEndBar?.toDouble()),
    avgDepth = u.depth.input(avgDepthMeters),
    minutes = usedMinutes?.toString() ?: "",
)

/** Saisie d'une personne de la palanquée. */
private data class PersonForm(
    val id: Long,
    val name: String = "",
    val fromContacts: Boolean = false,
    val phone: String = "",
    val email: String = "",
    /** Nom choisi dans les suggestions : s'il est modifié ensuite, le contact est détaché. */
    val picked: String? = null,
) {
    val canShare get() = name.isNotBlank() && fromContacts && (phone.isNotBlank() || email.isNotBlank())
    fun toPerson() = Person(name.trim(), fromContacts, phone, email)
}

private fun String.toDec(): Double? = trim().replace(',', '.').toDoubleOrNull()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun DiveForm(
    state: AppState,
    existing: Dive?,
    presetSiteId: Long?,
    location: LocationProvider,
    actions: PlatformActions,
    contacts: ContactsProvider,
    pad: PaddingValues,
    goRequest: Long? = null,
    onGo: (Long) -> Unit = {},
    onGoHandled: () -> Unit = {},
    onDone: () -> Unit,
) {
    val s = LocalStrings.current
    val u = LocalUnits.current
    val scope = rememberCoroutineScope()

    // 0 : site à préciser (la plongée s'enregistre sans site).
    var siteId by remember { mutableStateOf(existing?.siteId ?: presetSiteId ?: 0L) }
    var date by remember { mutableStateOf(existing?.date ?: todayIso()) }
    var startTime by remember { mutableStateOf(existing?.startTime) }
    var endTime by remember { mutableStateOf(existing?.endTime) }
    val tanks = remember {
        // Une nouvelle plongée reprend le volume et le mélange de la dernière bouteille utilisée.
        val last = state.dives.sortedWith(diveOrder).firstOrNull()?.tanks?.firstOrNull()
        mutableStateListOf<TankForm>().apply {
            val initial = existing?.tanks?.map { it.toForm(u) }?.takeIf { it.isNotEmpty() }
                ?: listOf(last?.let { TankForm(volume = u.tankVolume.input(it.volumeLiters), o2 = it.o2Percent.toString(), he = it.hePercent.toString()) } ?: TankForm(volume = u.tankVolume.input(12.0)))
            addAll(initial)
        }
    }
    var maxDepth by remember { mutableStateOf(u.depth.input(existing?.maxDepth)) }
    var avgDepth by remember { mutableStateOf(u.depth.input(existing?.avgDepthMeters)) }
    var kind by remember { mutableStateOf(existing?.kind) }
    var kindOther by remember { mutableStateOf(existing?.kindOther ?: "") }
    val group = remember {
        mutableStateListOf<PersonForm>().apply {
            existing?.group?.forEach { add(PersonForm(state.newId(), it.name, it.fromContacts, it.phone, it.email, it.name)) }
        }
    }
    var shareGroupAfter by remember { mutableStateOf(false) }
    var shareList by remember { mutableStateOf<List<Person>>(emptyList()) }
    var waterTemp by remember { mutableStateOf(u.temperature.input(existing?.waterTempC)) }
    var visibility by remember { mutableStateOf(u.depth.input(existing?.visibilityMeters?.toDouble())) }
    var weight by remember { mutableStateOf(u.weight.input(existing?.weightKg)) }
    var suitType by remember { mutableStateOf(existing?.suitType) }
    var thickness by remember { mutableStateOf(existing?.suitThicknessMm?.let(::formatNum) ?: "") }
    var buddy by remember { mutableStateOf(existing?.buddy ?: "") }
    var buddyFromContacts by remember { mutableStateOf(existing?.buddyFromContacts ?: false) }
    var buddyPhone by remember { mutableStateOf(existing?.buddyPhone ?: "") }
    var buddyEmail by remember { mutableStateOf(existing?.buddyEmail ?: "") }
    var pickedBuddy by remember { mutableStateOf(existing?.buddy) }
    var shareAfter by remember { mutableStateOf(false) }
    var sharedDive by remember { mutableStateOf<Dive?>(null) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }

    // Position GPS : sert à proposer les sites proches et à localiser un site créé ici.
    var position by remember { mutableStateOf<LocationResult?>(null) }
    var locating by remember { mutableStateOf(existing == null) }
    fun refreshPosition() {
        locating = true
        scope.launch {
            position = location.currentLocation()
            locating = false
        }
    }
    LaunchedEffect(Unit) {
        if (existing == null) {
            position = location.currentLocation()
            locating = false
        }
    }
    val here = position as? LocationResult.Success

    var siteMenu by remember { mutableStateOf(false) }
    var siteQuery by remember { mutableStateOf("") }
    var siteEditing by remember { mutableStateOf(false) }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var creatingSite by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf<Boolean?>(null) } // true : début, false : fin
    // « Enregistrer ma position » : `null` tant que l'utilisateur n'a pas touché la case.
    var attachChoice by remember { mutableStateOf<Boolean?>(null) }
    val herePosition = remember(here) { here?.toOrigin() }
    // Cochée d'office seulement pour un relevé fiable pris au moment de cette plongée.
    val hereReliable = herePosition?.isReliableFor(date, startTime, endTime, existing?.profile?.durationSeconds) == true
    val attachPosition = attachChoice ?: hereReliable
    val hereDetail = herePosition?.diveText(s, u, date, startTime, endTime, existing?.profile?.durationSeconds)

    val selectedSite = state.site(siteId)
    val sortedSites = state.sites.sortedWith(
        if (here != null) {
            compareBy<DiveSite> { site ->
                val la = site.latitude
                val lo = site.longitude
                if (la != null && lo != null) distanceMeters(here.latitude, here.longitude, la, lo) else Double.MAX_VALUE
            }.thenBy { it.name.lowercase() }
        } else {
            compareBy { it.name.lowercase() }
        },
    )

    val extrasOk = (maxDepth.isBlank() || maxDepth.toDec() != null) &&
        (avgDepth.isBlank() || avgDepth.toDec() != null) &&
        (waterTemp.isBlank() || waterTemp.toDec() != null) &&
        (visibility.isBlank() || visibility.toDec() != null) &&
        (weight.isBlank() || weight.toDec() != null) &&
        (thickness.isBlank() || thickness.toDec() != null)
    val valid = tanks.all { it.valid } && extrasOk

    // Enregistre la plongée du formulaire (et la position du site si demandé).
    fun persist(): Dive {
        val site = selectedSite
        if (attachPosition && herePosition != null && site != null && site.latitude == null) {
            state.saveSite(site.withPosition(herePosition))
        }
        val dive = Dive(
                id = existing?.id ?: state.newId(),
                siteId = site?.id ?: 0L,
                date = date,
                startTime = startTime,
                endTime = endTime,
                tanks = tanks.mapIndexed { i, f -> f.toTank(u, existing?.tanks?.getOrNull(i)) },
                maxDepthMeters = u.depth.fromInput(maxDepth, existing?.maxDepth),
                avgDepthMeters = u.depth.fromInput(avgDepth, existing?.avgDepthMeters),
                waterTempC = u.temperature.fromInput(waterTemp, existing?.waterTempC),
                visibilityMeters = u.depth.fromInput(visibility, existing?.visibilityMeters?.toDouble())?.let { kotlin.math.round(it).toInt() },
                weightKg = u.weight.fromInput(weight, existing?.weightKg),
                suit = existing?.suit.orEmpty(),
                suitType = suitType,
                suitThicknessMm = if (suitType?.hasThickness == true) thickness.toDec() else null,
                buddy = buddy.trim(),
                buddyFromContacts = buddyFromContacts,
                buddyPhone = buddyPhone,
                buddyEmail = buddyEmail,
                notes = notes.trim(),
                kind = kind,
                kindOther = if (kind == DiveKind.OTHER) kindOther.trim() else "",
                group = if (kind?.hasGroup == true) group.filter { it.name.isNotBlank() }.map { it.toPerson() } else emptyList(),
                // Ce que le formulaire ne montre pas (données de l'ordinateur de plongée) doit survivre à la modification.
                computer = existing?.computer.orEmpty(),
                importKey = existing?.importKey.orEmpty(),
                importModified = existing?.importModified.orEmpty(),
                noMerge = existing?.noMerge ?: false,
                profile = existing?.profile,
                photos = existing?.photos.orEmpty(),
                importedPlace = existing?.importedPlace,
            )
        state.saveDive(dive)
        return dive
    }


    // Modifications non enregistrées : on compare l'état des champs à celui d'ouverture.
    fun snapshot() = listOf(
        siteId, date, startTime, endTime, tanks.toList(), maxDepth, avgDepth, kind, kindOther, group.toList(), waterTemp,
        visibility, weight, suitType, thickness, buddy, buddyPhone, buddyEmail, notes, attachChoice,
    ).toString()
    val initialSnapshot = remember { snapshot() }
    val dirty = snapshot() != initialSnapshot
    var askGo by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(goRequest) {
        if (goRequest != null) {
            if (dirty) askGo = goRequest else onGo(goRequest)
            onGoHandled()
        }
    }
    askGo?.let { target ->
        AlertDialog(
            onDismissRequest = { askGo = null },
            title = { Text(s.unsavedTitle) },
            text = { Text(s.unsavedMessage) },
            confirmButton = {
                Row {
                    TextButton(onClick = { askGo = null }) { Text(s.cancel) }
                    TextButton(onClick = { askGo = null; onGo(target) }) { Text(s.unsavedDiscard) }
                    TextButton(enabled = valid, onClick = { persist(); askGo = null; onGo(target) }) { Text(s.save) }
                }
            },
        )
    }

    Column(
        Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // --- Site
        // Champ de saisie : le texte tapé filtre la liste des sites (nom ou pays).
        val query = siteQuery.trim()
        val shownSites = if (query.isEmpty()) sortedSites else sortedSites.filter {
            it.fullName().contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) ||
            it.otherNames.any { other -> other.contains(query, ignoreCase = true) }
        }
        ExposedDropdownMenuBox(expanded = siteMenu, onExpandedChange = { siteMenu = it }) {
            OutlinedTextField(
                // Au repos : le site choisi. Pendant la saisie : le texte tapé, le site choisi passe en indication.
                value = if (siteEditing) siteQuery else selectedSite?.fullName() ?: s.siteToSpecify,
                onValueChange = { siteQuery = it; siteEditing = true; siteMenu = true },
                singleLine = true,
                label = { Text(s.diveSite) },
                placeholder = { Text(selectedSite?.fullName() ?: s.chooseSite) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(siteMenu) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                    .fillMaxWidth()
                    .onFocusChanged { f ->
                        if (f.isFocused) {
                            if (!siteEditing) { siteQuery = ""; siteEditing = true }
                        } else if (siteEditing) {
                            siteEditing = false
                            siteQuery = ""
                        }
                    },
            )
            ExposedDropdownMenu(expanded = siteMenu, onDismissRequest = { siteMenu = false }) {
                DropdownMenuItem(
                    text = { Text(s.createSite, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) },
                    onClick = { siteMenu = false; creatingSite = true },
                )
                if (selectedSite != null && query.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text(s.noSiteChoice) },
                        onClick = { siteId = 0L; siteMenu = false; attachChoice = null; siteEditing = false; siteQuery = ""; focus.clearFocus() },
                    )
                }
                shownSites.forEach { site ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                val la = site.latitude
                                val lo = site.longitude
                                // Globe quand le site a une position GPS.
                                if (la != null && lo != null) PictoText(site.fullName(), Picto.GLOBE, iconAtEnd = true) else Text(site.fullName())
                                val sub = if (here != null && la != null && lo != null) {
                                    s.distanceAway(LocalUnits.current.distance(distanceMeters(here.latitude, here.longitude, la, lo)))
                                } else if (la == null || lo == null) {
                                    s.noPositionShort
                                } else {
                                    null
                                }
                                if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                        onClick = { siteId = site.id; siteMenu = false; attachChoice = null; siteEditing = false; siteQuery = ""; focus.clearFocus() },
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    locating -> s.searchingPosition
                    here != null -> s.nearbySites
                    existing != null -> s.sitesByName
                    else -> "${s.positionNotFound}. ${s.sitesByName}"
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            if (!locating && here == null) TextButton(onClick = { refreshPosition() }) { Text(s.retry) }
        }
        // Sans site : ce que le fichier importé disait du lieu.
        val place = existing?.importedPlace
        if (selectedSite == null && place != null) {
            Text(s.fromFile(place.summary()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (selectedSite != null && selectedSite.latitude == null && here != null) {
            PositionCheckRow(attachPosition, s.saveMyPosition, hereDetail) { attachChoice = it }
        }

        // --- Date et heures
        PickerField(s.diveDate, s.dateText(date), Modifier.fillMaxWidth()) { pickingDate = true }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerField(s.startTime, startTime ?: s.notSet, Modifier.weight(1f)) { pickingTime = true }
            PickerField(s.endTime, endTime ?: s.notSet, Modifier.weight(1f)) { pickingTime = false }
        }

        // --- Type de plongée (et palanquée pour l'encadrement et l'enseignement)
        Text(s.diveKindLabel, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DiveKind.entries.forEach { k ->
                FilterChip(
                    selected = kind == k,
                    // Re-toucher le choix en cours le retire.
                    onClick = { kind = if (kind == k) null else k },
                    label = { Text(s.diveKind(k)) },
                )
            }
        }
        if (kind == DiveKind.OTHER) {
            OutlinedTextField(kindOther, { kindOther = it }, label = { Text(s.kindOtherField) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (kind?.hasGroup == true) {
            Text(s.groupSection, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            group.forEachIndexed { i, person ->
                key(person.id) {
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.weight(1f)) {
                            BuddyField(
                                state = state,
                                contacts = contacts,
                                name = person.name,
                                label = s.personField,
                                onName = {
                                    // Retaper le nom après un choix dans le répertoire détache le contact.
                                    val same = it == person.picked
                                    group[i] = person.copy(
                                        name = it,
                                        fromContacts = same && person.fromContacts,
                                        phone = if (same) person.phone else "",
                                        email = if (same) person.email else "",
                                    )
                                },
                                onPick = { name, phone, email, fromContacts ->
                                    group[i] = person.copy(name = name, picked = name, fromContacts = fromContacts, phone = phone, email = email)
                                },
                            )
                        }
                        TextButton(onClick = { group.removeAt(i) }) { Text("\u2715") }
                    }
                }
            }
            OutlinedButton(onClick = { group.add(PersonForm(state.newId())) }, modifier = Modifier.fillMaxWidth()) {
                Text(s.addPerson)
            }
            // Une plongée sans site ne peut pas être envoyée : l'appli du binôme exige un nom de site.
            if (selectedSite != null && group.any { it.canShare }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(shareGroupAfter, { shareGroupAfter = it })
                    Text(s.shareGroupCheckbox, Modifier.clickable { shareGroupAfter = !shareGroupAfter })
                }
            }
        }

        // --- Profondeurs
        NumField(s.depthLabel, maxDepth, { maxDepth = it }, Modifier.fillMaxWidth(), error = maxDepth.isNotBlank() && maxDepth.toDec() == null, unit = u.depth.unit)
        NumField(s.avgDepthLabel, avgDepth, { avgDepth = it }, Modifier.fillMaxWidth(), error = avgDepth.isNotBlank() && avgDepth.toDec() == null, unit = u.depth.unit)
        Text(s.avgDepthHint, style = MaterialTheme.typography.bodySmall)

        // --- Bouteilles
        Text(s.tanksSection, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        tanks.forEachIndexed { i, t ->
            TankEditor(
                number = i + 1,
                tank = t,
                canRemove = tanks.size > 1,
                showMinutes = tanks.size > 1,
                onChange = { tanks[i] = it },
                onRemove = { tanks.removeAt(i) },
            )
        }
        OutlinedButton(
            onClick = {
                val prev = tanks.last()
                tanks.add(TankForm(volume = prev.volume, o2 = prev.o2, he = prev.he))
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(s.addTank) }

        // --- Conditions et matériel
        Text(s.conditionsSection, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        NumField(s.waterTemp, waterTemp, { waterTemp = it }, Modifier.fillMaxWidth(), error = waterTemp.isNotBlank() && waterTemp.toDec() == null, unit = u.temperature.unit)
        NumField(s.visibility, visibility, { visibility = it }, Modifier.fillMaxWidth(), decimal = false, error = visibility.isNotBlank() && visibility.toDec() == null, unit = u.depth.unit)
        Text(s.suit, style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SuitType.entries.forEach { type ->
                FilterChip(
                    selected = suitType == type,
                    // Re-toucher le choix en cours le retire.
                    onClick = { suitType = if (suitType == type) null else type },
                    label = { Text(s.suitType(type)) },
                )
            }
        }
        // Pas d'épaisseur à donner pour une combinaison étanche.
        if (suitType?.hasThickness == true) {
            NumField(s.thickness, thickness, { thickness = it }, Modifier.fillMaxWidth(), error = thickness.isNotBlank() && thickness.toDec() == null, unit = "mm")
        }
        // La combinaison avant le lestage, comme dans la fiche.
        NumField(s.weight, weight, { weight = it }, Modifier.fillMaxWidth(), error = weight.isNotBlank() && weight.toDec() == null, unit = u.weight.unit)
        BuddyField(
            state = state,
            contacts = contacts,
            name = buddy,
            onName = {
                buddy = it
                // Retaper le nom après un choix dans le répertoire détache le contact.
                if (it != pickedBuddy) {
                    buddyFromContacts = false
                    buddyPhone = ""
                    buddyEmail = ""
                    shareAfter = false
                }
            },
            onPick = { name, phone, email, fromContacts ->
                buddy = name
                pickedBuddy = name
                buddyFromContacts = fromContacts
                buddyPhone = phone
                buddyEmail = email
                shareAfter = false
            },
        )
        if (selectedSite != null && buddyFromContacts && buddy.isNotBlank() && (buddyPhone.isNotBlank() || buddyEmail.isNotBlank())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(shareAfter, { shareAfter = it })
                Text(s.shareWithCheckbox(buddy.trim()), Modifier.clickable { shareAfter = !shareAfter })
            }
        }
        OutlinedTextField(notes, { notes = it }, label = { Text(s.diveNotesField) }, minLines = 3, modifier = Modifier.fillMaxWidth())

        Button(
            enabled = valid,
            onClick = {
                val dive = persist()
                // Qui proposer de joindre : le binôme et/ou la palanquée, selon les cases cochées.
                val toShare = (if (shareAfter) dive.shareRecipients.filter { it.name == dive.buddy } else emptyList()) +
                    (if (shareGroupAfter) dive.group.filter { it.phone.isNotBlank() || it.email.isNotBlank() } else emptyList())
                if (toShare.isNotEmpty() && state.site(dive.siteId) != null) {
                    shareList = toShare
                    sharedDive = dive
                } else {
                    onDone()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(s.save) }
    }

    sharedDive?.let { d ->
        val diveSite = state.site(d.siteId)
        if (diveSite == null) onDone() else ShareDiveDialog(d, diveSite, actions, shareList) { sharedDive = null; onDone() }
    }
    if (creatingSite) {
        val place = existing?.importedPlace
        NewSiteDialog(
            here = herePosition,
            hereReliable = hereReliable,
            hereDetail = hereDetail,
            place = place,
            defaultCountry = place?.country?.takeIf { it.isNotBlank() }
                ?: state.sites.lastOrNull { it.country.isNotBlank() }?.country.orEmpty(),
            countries = state.sites.map { it.country }.filter { it.isNotBlank() }.distinct(),
            onDismiss = { creatingSite = false },
            onCreate = { name, country, type, position ->
                val site = DiveSite(id = state.newId(), name = name, country = country, type = type, notes = place?.notes.orEmpty())
                    .withPosition(position)
                state.saveSite(site)
                siteId = site.id
                attachChoice = null
                creatingSite = false
            },
        )
    }
    if (pickingDate) {
        DateDialog(date, onDismiss = { pickingDate = false }) { date = it.toString(); pickingDate = false }
    }
    pickingTime?.let { isStart ->
        val current = if (isStart) startTime else endTime
        TimeDialog(
            initial = current,
            onDismiss = { pickingTime = null },
            onClear = { if (isStart) startTime = null else endTime = null; pickingTime = null },
        ) { h, m ->
            if (isStart) startTime = timeText(h, m) else endTime = timeText(h, m)
            pickingTime = null
        }
    }
}

@Composable
private fun PickerField(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier) {
        OutlinedTextField(value, {}, readOnly = true, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        // Un champ en lecture seule absorbe les appuis : on pose une zone cliquable par-dessus.
        Box(Modifier.matchParentSize().clickable(onClick = onClick))
    }
}

@Composable
private fun NumField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    decimal: Boolean = true,
    error: Boolean = false,
    unit: String? = null,
) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label, maxLines = 1) },
        suffix = unit?.let { { Text(it) } },
        singleLine = true,
        isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun TankEditor(
    number: Int,
    tank: TankForm,
    canRemove: Boolean,
    showMinutes: Boolean,
    onChange: (TankForm) -> Unit,
    onRemove: () -> Unit,
) {
    val s = LocalStrings.current
    val u = LocalUnits.current
    val kind = when {
        (tank.he.trim().toIntOrNull() ?: 0) > 0 -> 2
        (tank.o2.trim().toIntOrNull() ?: 21) != 21 -> 1
        else -> 0
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.tankTitle(number), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                if (canRemove) TextButton(onClick = onRemove) { Text(s.removeTank, color = MaterialTheme.colorScheme.error) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(s.volume, tank.volume, { onChange(tank.copy(volume = it)) }, Modifier.weight(1f), error = !tank.volumeOk, unit = u.tankVolume.unit)
                NumField(s.avgDepthShort, tank.avgDepth, { onChange(tank.copy(avgDepth = it)) }, Modifier.weight(1f), error = !tank.avgDepthOk, unit = u.depth.unit)
            }
            if (showMinutes) {
                NumField(
                    s.usedMinutesLabel, tank.minutes, { onChange(tank.copy(minutes = it.filter(Char::isDigit))) },
                    Modifier.fillMaxWidth(), decimal = false, error = !tank.minutesOk, unit = "min",
                )
            }
            Text(s.gas, style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(kind == 0, { onChange(tank.copy(o2 = "21", he = "0")) }, label = { Text(s.gasAir) })
                FilterChip(
                    kind == 1,
                    { onChange(tank.copy(o2 = if (tank.o2.trim() == "21") "32" else tank.o2, he = "0")) },
                    label = { Text(s.gasNitrox) },
                )
                FilterChip(
                    kind == 2,
                    { onChange(tank.copy(he = if ((tank.he.trim().toIntOrNull() ?: 0) > 0) tank.he else "35")) },
                    label = { Text(s.gasTrimix) },
                )
            }
            if (kind >= 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField(s.o2Field, tank.o2, { onChange(tank.copy(o2 = it.filter(Char::isDigit))) }, Modifier.weight(1f), decimal = false, error = !tank.o2Ok)
                    if (kind == 2) {
                        NumField(s.heField, tank.he, { onChange(tank.copy(he = it.filter(Char::isDigit))) }, Modifier.weight(1f), decimal = false, error = !tank.heOk)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(s.pressureStart, tank.pStart, { onChange(tank.copy(pStart = it.filter(Char::isDigit))) }, Modifier.weight(1f), decimal = false, error = !tank.pStartOk, unit = u.pressure.unit)
                NumField(s.pressureEnd, tank.pEnd, { onChange(tank.copy(pEnd = it.filter(Char::isDigit))) }, Modifier.weight(1f), decimal = false, error = !tank.pEndOk, unit = u.pressure.unit)
            }
        }
    }
}

/** La position à donner au nouveau site : aucune, celle du téléphone, ou celle du fichier importé. */
private enum class SitePositionChoice { NONE, HERE, FILE }

/** Une case « enregistrer cette position », avec en dessous ce que vaut le relevé. */
@Composable
private fun PositionCheckRow(checked: Boolean, label: String, detail: String?, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Column {
            Text(label)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NewSiteDialog(
    here: PositionOrigin?,
    hereReliable: Boolean,
    hereDetail: String?,
    place: ImportedPlace?,
    defaultCountry: String,
    countries: List<String>,
    onDismiss: () -> Unit,
    onCreate: (String, String, SiteType?, PositionOrigin?) -> Unit,
) {
    val s = LocalStrings.current
    var name by remember { mutableStateOf("") }
    var country by remember { mutableStateOf(defaultCountry) }
    var type by remember { mutableStateOf<SiteType?>(null) }
    val filePosition = positionFrom(place?.latitude, place?.longitude, PositionMethod.FILE_IMPORT)
    var choice by remember { mutableStateOf<SitePositionChoice?>(null) }
    // Par défaut : ma position si elle est fiable pour cette plongée, sinon celle du fichier, sinon aucune.
    val selected = choice ?: when {
        here != null && hereReliable -> SitePositionChoice.HERE
        filePosition != null -> SitePositionChoice.FILE
        else -> SitePositionChoice.NONE
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.newSite) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(s.siteName) }, singleLine = true)
                if (place != null) Text(s.fromFile(place.summary()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                CountryField(country, { country = it }, countries)
                SiteTypeChips(type) { type = it }
                if (here != null) {
                    PositionCheckRow(selected == SitePositionChoice.HERE, s.saveMyPosition, hereDetail) {
                        choice = if (it) SitePositionChoice.HERE else SitePositionChoice.NONE
                    }
                }
                if (filePosition != null) {
                    PositionCheckRow(selected == SitePositionChoice.FILE, s.saveFilePosition, formatCoords(filePosition.latitude, filePosition.longitude)) {
                        choice = if (it) SitePositionChoice.FILE else SitePositionChoice.NONE
                    }
                }
                Text(s.positionOptionalHint, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val position = when (selected) {
                        SitePositionChoice.HERE -> here
                        SitePositionChoice.FILE -> filePosition
                        SitePositionChoice.NONE -> null
                    }
                    onCreate(name.trim(), country.trim(), type, position)
                },
            ) { Text(s.ok) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(iso: String, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val s = LocalStrings.current
    val initial = parseDate(iso) ?: Clock.System.todayIn(TimeZone.currentSystemDefault())
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let {
                    onPick(Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.UTC).date)
                } ?: onDismiss()
            }) { Text(s.ok) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    ) { DatePicker(pickerState) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: String?, onDismiss: () -> Unit, onClear: () -> Unit, onPick: (Int, Int) -> Unit) {
    val s = LocalStrings.current
    val minutes = minutesOfDay(initial)
    val (nowH, nowM) = remember { nowTime() }
    val pickerState = rememberTimePickerState(
        initialHour = minutes?.div(60) ?: nowH,
        initialMinute = minutes?.rem(60) ?: nowM,
        is24Hour = true,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(pickerState) },
        confirmButton = { TextButton(onClick = { onPick(pickerState.hour, pickerState.minute) }) { Text(s.ok) } },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onClear) { Text(s.clear) }
                TextButton(onClick = onDismiss) { Text(s.cancel) }
            }
        },
    )
}

// ------------------------------------------------------------------ Pays

/**
 * Champ pays : le drapeau s'affiche dès que le pays est reconnu, et des suggestions (pays déjà utilisés, puis liste
 * des pays) apparaissent sous le champ pendant la saisie.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CountryField(value: String, onChange: (String) -> Unit, known: List<String>) {
    val s = LocalStrings.current
    val q = value.trim()
    val flag = countryFlag(q)
    val fromUsed = known
        .filter { it.contains(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }
        .map { it to countryFlag(it).orEmpty() }
    val fromTable = countrySuggestions(q, s.languageCode == "fr", 4).filter { !it.first.equals(q, ignoreCase = true) }
    val matches = (fromUsed + fromTable).distinctBy { it.first.lowercase() }.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value, onChange,
            label = { Text(s.country) },
            leadingIcon = flag?.let { { Text(it) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (q.isNotEmpty() && matches.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                matches.forEach { (name, f) ->
                    FilterChip(selected = false, onClick = { onChange(name) }, label = { Text("$f $name".trim()) })
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Binôme

private data class BuddySuggestion(val name: String, val phone: String, val email: String, val fromContacts: Boolean)

/**
 * Champ binôme : propose les binômes déjà saisis et, dès la première lettre, les contacts du répertoire (repérés par
 * une icône). La permission d'accès aux contacts n'est demandée qu'à ce moment-là.
 */
@Composable
private fun BuddyField(
    state: AppState,
    contacts: ContactsProvider,
    name: String,
    onName: (String) -> Unit,
    onPick: (name: String, phone: String, email: String, fromContacts: Boolean) -> Unit,
    label: String? = null,
) {
    val s = LocalStrings.current
    var results by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }
    var denied by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<String?>(null) } // nom choisi : plus de suggestions pour ce texte
    val scope = rememberCoroutineScope()
    val q = name.trim()

    LaunchedEffect(q) {
        if (q.isEmpty() || q == picked || denied) {
            results = emptyList()
            return@LaunchedEffect
        }
        delay(300) // laisse finir la frappe avant d'interroger le répertoire
        when (val r = contacts.search(q)) {
            is ContactSearch.Found -> results = r.contacts
            ContactSearch.PermissionDenied -> { denied = true; results = emptyList() }
        }
    }

    val active = q.isNotEmpty() && q != picked
    val fromContacts = if (active) results.filter { !it.name.equals(q, ignoreCase = true) } else emptyList()
    val contactKeys = fromContacts.map { it.name.lowercase() }.toSet()
    // Personnes déjà saisies (binômes et palanquées), la plus récente d'abord, sans doublon de nom.
    val previous = if (!active) emptyList() else state.dives.sortedWith(diveOrder)
        .flatMap { d ->
            listOfNotNull(
                d.buddy.takeIf { it.isNotBlank() }?.let { BuddySuggestion(it, d.buddyPhone, d.buddyEmail, d.buddyFromContacts) },
            ) + d.group.filter { it.name.isNotBlank() }.map { BuddySuggestion(it.name, it.phone, it.email, it.fromContacts) }
        }
        .distinctBy { it.name.trim().lowercase() }
        .filter { it.name.contains(q, ignoreCase = true) && !it.name.equals(q, ignoreCase = true) && it.name.trim().lowercase() !in contactKeys }
        .take(4)
    val suggestions = previous + fromContacts.map { BuddySuggestion(it.name, it.phone, it.email, true) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            name, { picked = null; onName(it) },
            label = { Text(label ?: s.buddy) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        if (contacts.canPick) {
            TextButton(onClick = {
                scope.launch {
                    contacts.pick()?.let { c ->
                        picked = c.name
                        onPick(c.name, c.phone, c.email, true)
                    }
                }
            }) { PictoText(s.pickContact, Picto.PERSON) }
        }
        if (denied && q.isNotEmpty()) Text(s.contactsDenied, style = MaterialTheme.typography.bodySmall)
        if (suggestions.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column {
                    suggestions.forEach { sug ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { picked = sug.name; onPick(sug.name, sug.phone, sug.email, sug.fromContacts) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Icône seulement pour les contacts du répertoire (pas pour les binômes déjà saisis).
                            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                                if (sug.fromContacts && results.any { it.name == sug.name }) Pictogram(Picto.PERSON, size = 18.dp)
                            }
                            Column {
                                Text(sug.name)
                                val sub = sug.phone.ifBlank { sug.email }
                                if (sub.isNotBlank() && sug.fromContacts) Text(sub, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------- Partage

/**
 * Propose d'envoyer la plongée sous forme de fichier (toutes ses données, courbe comprise) : la feuille de partage du
 * système laisse choisir WhatsApp, la messagerie, l'e-mail… Le binôme ouvre le fichier avec SubAtlas pour l'ajouter.
 */
@Composable
private fun ShareDiveDialog(
    dive: Dive,
    site: DiveSite,
    actions: PlatformActions,
    recipients: List<Person>,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.shareTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when (recipients.size) {
                        0 -> s.shareFileIntroNone
                        1 -> s.shareIntro(recipients[0].name)
                        else -> s.shareIntroMany
                    },
                )
                Button(
                    onClick = {
                        val name = DiveFileCodec.fileName(dive, site)
                        val text = DiveFileCodec.encode(dive, site)
                        if (!actions.shareFile(name, "application/json", text.encodeToByteArray())) {
                            // Pas de partage de fichier sur cette plateforme : on propose de l'enregistrer.
                            scope.launch { runCatching { actions.saveTextFile(name, text) } }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(s.shareFileButton) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(s.shareLater) } },
    )
}

/** Plongée reçue d'un binôme : résumé et ajout en un appui. */
@Composable
internal fun SharedDiveDialog(shared: SharedDive, onAdd: () -> Unit, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    val siteLine = listOf(shared.site.country, shared.site.name).filter { it.isNotBlank() }.joinToString(" · ")
    val times = listOfNotNull(shared.start, shared.end).joinToString(" – ")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.sharedTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(s.sharedLead)
                Text(siteLine, style = MaterialTheme.typography.titleMedium)
                Text(parseDate(shared.date)?.let(s::formatDate) ?: shared.date)
                if (times.isNotEmpty()) Text(times)
                shared.depth?.let { Text(s.labelled(s.depthLabel, LocalUnits.current.depth.text(it))) }
                shared.tempC?.let { Text(s.labelled(s.waterTemp, LocalUnits.current.temperature.text(it))) }
            }
        },
        confirmButton = { Button(onClick = onAdd) { Text(s.sharedAdd) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.sharedIgnore) } },
    )
}

/** Secours quand le lien reçu n'est pas cliquable : on colle le message reçu. */
@Composable
private fun PasteSharedDialog(onDismiss: () -> Unit, onShared: (SharedDive) -> Unit) {
    val s = LocalStrings.current
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.pasteSharedTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it; invalid = false }, label = { Text(s.pasteSharedHint) }, minLines = 3)
                if (invalid) Text(s.sharedInvalid, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                val shared = DiveLink.decode(text)
                if (shared == null) invalid = true else onShared(shared)
            }) { Text(s.ok) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}
