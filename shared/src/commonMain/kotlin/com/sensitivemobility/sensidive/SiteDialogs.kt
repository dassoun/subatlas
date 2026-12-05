package com.sensitivemobility.sensidive

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Case « Partager ce site », avec ce qu'elle veut dire. */
@Composable
internal fun ShareSiteRow(shared: Boolean, onChange: (Boolean) -> Unit) {
    val s = LocalStrings.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!shared) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(shared, onChange)
        Column {
            Text(s.shareSite, style = MaterialTheme.typography.bodyLarge)
            Text(s.shareSiteHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Un site proposé aux autres sur Sensidive.com : partagé et localisé. */
private val DiveSite.isOffered: Boolean get() = isShared && latitude != null && longitude != null

/** « Remplacer par un autre de mes sites » : choix du site, puis confirmation. [onDone] reçoit le site gardé. */
@Composable
internal fun ReplaceSiteFlow(state: AppState, old: DiveSite, onExport: () -> Unit, onDone: (Long) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember(old.id) { mutableStateOf<DiveSite?>(null) }
    val kept = chosen
    if (kept == null) {
        PickSiteDialog(state, old, onPick = { chosen = it }, onDismiss = onDismiss)
    } else {
        ConfirmReplaceDialog(state, old, kept, onExport, onConfirm = { state.replaceSite(old.id, kept.id); onDone(kept.id) }, onDismiss = onDismiss)
    }
}

/**
 * Suppression d'un site. Un site utilisé laisse le choix : remplacer par un autre site, ou laisser les plongées sans site.
 * Un site proposé aux autres reste dans la recherche de Sensidive.com s'il n'est pas remplacé : la confirmation le dit.
 */
@Composable
internal fun DeleteSiteFlow(
    state: AppState,
    site: DiveSite,
    onExport: () -> Unit,
    onDeleted: () -> Unit,
    onReplaced: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    val dives = state.divesAt(site.id).size
    val canReplace = dives > 0 && state.sites.size > 1
    var replace by remember(site.id) { mutableStateOf(false) }
    var replacing by remember(site.id) { mutableStateOf(false) }
    if (replacing) {
        ReplaceSiteFlow(state, site, onExport, onReplaced, onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.deleteSiteTitle(site.name), color = MaterialTheme.colorScheme.error) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dives > 0) Text(s.deleteSiteDives(dives))
                if (canReplace) {
                    listOf(false to s.leaveDivesWithoutSite, true to s.replaceInstead).forEach { (value, label) ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = replace == value, role = Role.RadioButton) { replace = value },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(replace == value, onClick = null)
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                }
                // Remplacé, le site sort de la recherche : la mention ne vaut que pour une suppression simple.
                if (site.isOffered && !replace) Text(s.deleteSharedSite, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onExport) { Text(s.exportFirst) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (replace) {
                    replacing = true
                } else {
                    state.deleteSite(site.id)
                    onDeleted()
                }
            }) { Text(if (replace) s.chooseReplacement else s.delete, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

/** Choix d'un autre de mes sites : la saisie filtre, les plus proches de [old] d'abord. */
@Composable
private fun PickSiteDialog(state: AppState, old: DiveSite, onPick: (DiveSite) -> Unit, onDismiss: () -> Unit) {
    val s = LocalStrings.current
    var query by remember { mutableStateOf("") }
    val lat = old.latitude
    val lon = old.longitude
    val here = if (lat != null && lon != null) lat to lon else null
    val candidates = sitesByDistance(state.sites.filter { it.id != old.id && it.matchesSearch(query) }, here)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.replacePickTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.replacePickHelp(old.name), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(query, { query = it }, placeholder = { Text(s.searchSites) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (candidates.isEmpty()) Text(s.noSiteFound, style = MaterialTheme.typography.bodySmall)
                candidates.forEach { site ->
                    Card(
                        onClick = { onPick(site) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(site.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                listOfNotNull(
                                    site.countryText().takeIf { site.country.isNotBlank() },
                                    if (here != null) distanceFrom(site, here)?.let { s.distanceAway(LocalUnits.current.distance(it)) } else null,
                                    s.noPositionShort.takeIf { site.latitude == null || site.longitude == null },
                                    s.diveCount(state.divesAt(site.id).size),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}

/** Ce que fera le remplacement, avec la possibilité d'exporter d'abord. */
@Composable
private fun ConfirmReplaceDialog(
    state: AppState,
    old: DiveSite,
    kept: DiveSite,
    onExport: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Pictogram(Picto.WARNING, size = 28.dp, tint = StatusWarn) },
        title = { Text(s.replaceSiteTitle, color = MaterialTheme.colorScheme.error) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(s.replaceSiteMessage(old.name, kept.name, state.divesAt(old.id).size))
                TextButton(onClick = onExport) { Text(s.exportFirst) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(s.replaceConfirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(s.cancel) } },
    )
}
