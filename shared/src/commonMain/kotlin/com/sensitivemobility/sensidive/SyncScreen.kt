package com.sensitivemobility.sensidive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Le contenu du groupe « Synchronisation » des réglages (le titre est celui du groupe). Les boîtes de dialogue (aperçu,
 * progression, rapport) sont à part, [SyncDialogs] : elles doivent rester là même quand le groupe est replié.
 */
@Composable
internal fun SyncSection(sync: SyncController) {
    if (!sync.available) return
    val t = LocalStrings.current.sync
    Text(t.hint, style = MaterialTheme.typography.bodyMedium)

    if (sync.connected) {
        val account = sync.sync.account
        Text(t.connectedAs(account), style = MaterialTheme.typography.titleSmall)
        Text(
            sync.sync.lastSync.takeIf { it.isNotBlank() }?.let { t.lastSync(localDateTime(it)) } ?: t.neverSynced,
            style = MaterialTheme.typography.bodySmall,
        )
        Button(onClick = sync::start, enabled = sync.ui !is SyncUi.Working, modifier = Modifier.fillMaxWidth()) { Text(t.syncNow) }
    } else {
        if (sync.sync.reconnectNeeded) Text(t.reconnectNeeded, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(
            sync.serverDraft, { sync.serverDraft = it }, label = { Text(t.serverLabel) }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (sync.debugBuild) {
            TextButton(onClick = { sync.serverDraft = "http://10.0.2.2:8080" }) { Text(t.useEmulator) }
        }
        OutlinedTextField(
            sync.codeDraft, { sync.codeDraft = it }, label = { Text(t.codeLabel) }, singleLine = true,
            supportingText = { Text(t.codeHelp) }, modifier = Modifier.fillMaxWidth(),
        )
        if (sync.linkReceived) Text(t.linkReceived, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        sync.connectError?.let { e ->
            val text = when (e) {
                ConnectError.INVALID_SERVER -> t.errInvalidServer
                ConnectError.INSECURE -> t.errInsecure
                ConnectError.INVALID_CODE -> t.errInvalidCode
                ConnectError.NETWORK -> t.errNetwork
                ConnectError.RATE_LIMITED -> t.errRateLimited(60)
                ConnectError.OTHER -> t.errApi("", sync.connectMessage)
            }
            Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            onClick = sync::connect, enabled = sync.codeDraft.isNotBlank() && !sync.connecting,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (sync.connecting) t.connecting else t.connect) }
    }

    // Les réglages sont ceux de l'appareil, pas du compte : on les règle avant de se connecter comme après.
    SyncPrefsPanel(sync)

    if (sync.connected) {
        var confirmDisconnect by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { confirmDisconnect = true }, modifier = Modifier.fillMaxWidth()) { Text(t.disconnect) }
        if (confirmDisconnect) {
            AlertDialog(
                onDismissRequest = { confirmDisconnect = false },
                title = { Text(t.disconnectTitle) },
                text = { Text(t.disconnectMessage) },
                confirmButton = { TextButton(onClick = { confirmDisconnect = false; sync.disconnect() }) { Text(t.disconnect) } },
                dismissButton = { TextButton(onClick = { confirmDisconnect = false }) { Text(LocalStrings.current.cancel) } },
            )
        }
    }
}

private fun localDateTime(iso: String): String {
    val instant = parseInstant(iso) ?: return iso
    val d = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    fun two(n: Int) = n.toString().padStart(2, '0')
    return "${d.year}-${two((d.month.ordinal + 1))}-${two(d.day)} ${two(d.hour)}:${two(d.minute)}"
}

/** Les boîtes de dialogue de la synchro : progression, aperçu à confirmer, rapport, erreur. */
@Composable
internal fun SyncDialogs(sync: SyncController) {
    val t = LocalStrings.current.sync
    when (val ui = sync.ui) {
        is SyncUi.Working -> {
            val p = ui.progress
            AlertDialog(
                onDismissRequest = {},
                title = { Text(t.title) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(phaseText(p.phase), style = MaterialTheme.typography.titleSmall)
                        if (p.total > 0) {
                            LinearProgressIndicator(progress = { (p.done.toFloat() / p.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(t.progress(p.done, p.total), style = MaterialTheme.typography.bodySmall)
                        if (p.waitSeconds > 0) Text(t.waiting(p.waitSeconds), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                },
                confirmButton = { TextButton(onClick = sync::cancel) { Text(t.cancelSync) } },
            )
        }
        is SyncUi.Preview -> PreviewDialog(sync, ui.plan)
        is SyncUi.Done -> ReportDialog(ui.report, onClose = sync::dismiss)
        is SyncUi.Failed -> AlertDialog(
            onDismissRequest = sync::dismiss,
            title = { Text(t.title) },
            text = { Text(failureText(ui.failure), color = MaterialTheme.colorScheme.error) },
            confirmButton = { TextButton(onClick = sync::dismiss) { Text(t.close) } },
        )
        else -> {}
    }
}

@Composable
private fun phaseText(phase: SyncPhase): String {
    val t = LocalStrings.current.sync
    return when (phase) {
        SyncPhase.READING -> t.phaseReading
        SyncPhase.SITE_DETAILS -> t.phaseSites
        SyncPhase.APPLYING -> t.phaseApplying
        SyncPhase.SENDING_SITES -> t.phaseSendingSites
        SyncPhase.SENDING_DIVES -> t.phaseSendingDives
        SyncPhase.PROFILES -> t.phaseProfiles
        SyncPhase.PHOTOS -> t.phasePhotos
        SyncPhase.DELETING -> t.phaseDeleting
    }
}

@Composable
private fun failureText(f: SyncFailure): String {
    val t = LocalStrings.current.sync
    return when (f) {
        SyncFailure.Unauthenticated -> t.errExpired
        is SyncFailure.RateLimited -> t.errRateLimited(f.seconds)
        SyncFailure.Network -> t.errNetwork
        SyncFailure.Insecure -> t.errInsecure
        is SyncFailure.Api -> t.errApi(f.code, f.message)
    }
}

@Composable
private fun CheckRow(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = checked, role = Role.Checkbox) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Les réglages de synchro de cet appareil : photos reçues et envoyées, ce que devient une suppression faite d'un seul côté. */
@Composable
private fun SyncPrefsPanel(sync: SyncController) {
    val t = LocalStrings.current.sync
    val prefs = sync.sync.prefs
    Text(t.prefsTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
    Text(t.prefsHint, style = MaterialTheme.typography.bodySmall)
    SwitchRow(t.prefReceivePhotos, t.prefReceivePhotosHint, prefs.receivePhotos) { on -> sync.updatePrefs { it.copy(receivePhotos = on) } }
    SwitchRow(t.prefSendPhotos, t.prefSendPhotosHint, prefs.sendPhotos) { on -> sync.updatePrefs { it.copy(sendPhotos = on) } }
    RuleRow(t.prefPhotoDeletedHere, prefs.photoDeletedHere, t::ruleName, t::ruleHere) { rule -> sync.updatePrefs { it.copy(photoDeletedHere = rule) } }
    RuleRow(t.prefDiveDeletedHere, prefs.diveDeletedHere, t::ruleName, t::ruleHere) { rule -> sync.updatePrefs { it.copy(diveDeletedHere = rule) } }
    RuleRow(t.prefDiveDeletedThere, prefs.diveDeletedThere, t::ruleName, t::ruleThere) { rule -> sync.updatePrefs { it.copy(diveDeletedThere = rule) } }
}

@Composable
private fun SwitchRow(label: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = checked, role = Role.Switch) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 8.dp))
    }
}

/**
 * Un réglage à trois choix : les trois boutons côte à côte, celui qui est choisi est plein et coché, et une phrase dit ce que ce
 * choix produit. Les libellés des boutons sont courts pour tenir sur une ligne : la phrase du dessus donne le contexte.
 */
@Composable
private fun RuleRow(label: String, current: SyncRule, name: (SyncRule) -> String, effect: (SyncRule) -> String, onChange: (SyncRule) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SyncRule.entries.forEachIndexed { index, rule ->
                SegmentedButton(
                    selected = rule == current,
                    onClick = { onChange(rule) },
                    shape = SegmentedButtonDefaults.itemShape(index, SyncRule.entries.size),
                    label = { Text(name(rule), maxLines = 1, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge) },
                )
            }
        }
        Text(effect(current), style = MaterialTheme.typography.bodySmall)
    }
}

/** Un élément proposé à l'aperçu : [keys] sont les identifiants que la case coche ou décoche d'un coup. */
private class DeletionItem(val label: String, val keys: List<String>)

/**
 * Les suppressions faites d'un seul côté, selon le réglage : [SyncRule.KEEP] et [SyncRule.APPLY] se résument en une phrase,
 * [SyncRule.ASK] liste les éléments à cocher (décochés : ils restent de l'autre côté, pour de bon).
 */
@Composable
private fun DeletionSection(
    title: String,
    rule: SyncRule,
    notes: Triple<String, String, String>,
    items: List<DeletionItem>,
    selected: Set<String>,
    onChange: (Set<String>) -> Unit,
) {
    val t = LocalStrings.current.sync
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
    Text(
        when (rule) { SyncRule.KEEP -> notes.first; SyncRule.APPLY -> notes.second; SyncRule.ASK -> notes.third },
        style = MaterialTheme.typography.bodySmall,
    )
    if (rule != SyncRule.ASK) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { onChange(emptySet()) }) { Text(t.keepAll) }
        TextButton(onClick = { onChange(items.flatMapTo(HashSet()) { it.keys }) }) { Text(t.deleteAll) }
    }
    for (item in items) {
        val on = item.keys.all { it in selected }
        CheckRow(on, item.label) { checked -> onChange(if (checked) selected + item.keys else selected - item.keys.toSet()) }
    }
}

@Composable
private fun PreviewDialog(sync: SyncController, plan: SyncPlan) {
    val t = LocalStrings.current.sync
    val prefs = sync.sync.prefs
    // Les réglages décident d'avance : « supprimer aussi » coche tout, « garder » ne coche rien, « me demander » laisse cocher.
    val initial = remember(plan) { SyncDecisions.fromPrefs(plan, prefs) }
    var removeFromApp by remember(plan) { mutableStateOf(initial.removeFromApp) }
    var deleteOnSite by remember(plan) { mutableStateOf(initial.deleteOnSite) }
    var removePhotos by remember(plan) { mutableStateOf(initial.removePhotosFromSite) }
    var askPublication by remember(plan) { mutableStateOf(false) }

    fun run(publish: Boolean) = sync.confirm(
        plan,
        SyncDecisions(publish = publish, removeFromApp = removeFromApp, deleteOnSite = deleteOnSite, removePhotosFromSite = removePhotos),
    )

    // La question de la publication, une seule fois et avant tout envoi ; la fermer ramène au bilan.
    if (askPublication) {
        AlertDialog(
            onDismissRequest = { askPublication = false },
            title = { Text(t.publicationTitle) },
            text = { Text(t.publicationMessage(plan.publication.size)) },
            confirmButton = { TextButton(onClick = { run(publish = true) }) { Text(t.publicationYes) } },
            dismissButton = { TextButton(onClick = { run(publish = false) }) { Text(t.publicationNo) } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = sync::dismiss,
        title = { Text(t.previewTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t.previewIntro, style = MaterialTheme.typography.bodySmall)
                if (plan.fullResync) Text(t.fullSyncNote, style = MaterialTheme.typography.bodySmall)
                if (plan.isEmpty) {
                    Text(t.upToDate, style = MaterialTheme.typography.titleSmall)
                } else {
                    Text(t.toSend(plan.toSendDives, plan.sitesToSend.size))
                    // Les sites se résument en nombres : ils se confirment tous avec la synchro.
                    val shared = plan.sitesToSend.count { it.isShared && it.latitude != null && it.longitude != null }
                    if (shared > 0) Text(t.sharedLine(shared), style = MaterialTheme.typography.bodySmall)
                    Text(t.toReceive(plan.toReceive))
                    if (plan.incomingSites.isNotEmpty()) {
                        fun count(kind: SiteChangeKind) = plan.incomingSites.count { it.kind == kind }
                        Text(t.sitesReceivedLine(count(SiteChangeKind.NEW), count(SiteChangeKind.UPDATE), count(SiteChangeKind.DELETE)))
                    }
                    if (plan.siteDeletions.isNotEmpty()) {
                        Text(t.sitesDeletedLine(plan.siteDeletions.size, plan.siteDeletions.count { it.replacedBy.isNotBlank() }))
                    }
                    if (plan.siteMoves.isNotEmpty()) Text(t.movedLine(plan.siteMoves.size))
                    Text(t.matchedLine(plan.matched.size))
                    val both = plan.conflicts.filter { it.kind == ConflictKind.BOTH_EDITED }
                    if (both.isNotEmpty()) Text(t.conflictsLine(both.count { it.appWins }, both.count { !it.appWins }))
                    val back = plan.conflicts.size - both.size
                    if (back > 0) Text(t.restoredLine(back))
                    if (plan.remoteDeletedKept.isNotEmpty()) Text(t.keptLine(plan.remoteDeletedKept.size))
                    if (plan.profilesToSend + plan.profilesToReceive > 0) Text(t.profilesLine(plan.profilesToSend, plan.profilesToReceive), style = MaterialTheme.typography.bodySmall)
                    if (plan.photosToSend + plan.photosToReceive + plan.photosToRemove.size > 0) {
                        Text(t.photosLine(plan.photosToSend, plan.photosToReceive, plan.photosToRemove.size), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (plan.photosHeldBack > 0) Text(t.photosHeldBackLine(plan.photosHeldBack), style = MaterialTheme.typography.bodySmall)
                if (plan.photosLeftOnSite > 0) Text(t.photosLeftOnSiteLine(plan.photosLeftOnSite), style = MaterialTheme.typography.bodySmall)

                if (plan.localDeleted.isNotEmpty()) {
                    DeletionSection(
                        t.deletedHereTitle(plan.localDeleted.size), prefs.diveDeletedHere,
                        Triple(t.keepOnSiteNote, t.applyOnSiteNote, t.askOnSiteNote),
                        plan.localDeleted.map { DeletionItem(it.label, listOf(it.uuid)) }, deleteOnSite, { deleteOnSite = it },
                    )
                }
                if (plan.remoteDeletedItems.isNotEmpty()) {
                    DeletionSection(
                        t.deletedThereTitle(plan.remoteDeletedItems.size), prefs.diveDeletedThere,
                        Triple(t.keepInAppNote, t.applyInAppNote, t.askInAppNote),
                        plan.remoteDeletedItems.map { DeletionItem(it.label, listOf(it.uuid)) }, removeFromApp, { removeFromApp = it },
                    )
                }
                if (plan.photoRemovals.isNotEmpty()) {
                    DeletionSection(
                        t.photosRemovedTitle(plan.photosToRemove.size), prefs.photoDeletedHere,
                        Triple(t.keepOnSiteNote, t.applyPhotosNote, t.askPhotosNote),
                        plan.photoRemovals.map { DeletionItem(t.photoGroup(it.label, it.photoIds.size), it.photoIds) }, removePhotos, { removePhotos = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (plan.publication.isEmpty()) run(publish = false) else askPublication = true }) { Text(t.runSync) }
        },
        dismissButton = { TextButton(onClick = sync::dismiss) { Text(LocalStrings.current.cancel) } },
    )
}

@Composable
private fun Section(title: String, hint: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
    Text(hint, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun ReportDialog(report: SyncReport, onClose: () -> Unit) {
    val t = LocalStrings.current.sync
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(t.reportTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                report.failure?.let {
                    Text(failureText(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
                    Text(t.reportInterrupted, style = MaterialTheme.typography.bodySmall)
                } ?: Text(t.reportDone, style = MaterialTheme.typography.titleSmall)
                if (report.fullResync) Text(t.reportFullSync, style = MaterialTheme.typography.bodySmall)
                Text(t.reportSent(report.sentDives, report.sentSites))
                if (report.receivedSites + report.removedSites + report.deletedSites > 0) {
                    Text(t.reportSites(report.receivedSites, report.removedSites, report.deletedSites))
                }
                Text(t.reportReceived(report.receivedDives))
                Text(t.reportMatched(report.matchedDives))
                Text(t.reportRemoved(report.removedFromApp, report.deletedFromSite))
                Text(t.reportProfiles(report.profilesSent, report.profilesReceived))
                Text(t.reportPhotos(report.photosSent, report.photosReceived, report.photosRemoved))
                if (report.photosKeptPrivate > 0) Text(t.reportKeptPrivate(report.photosKeptPrivate))
                if (report.photosToAsk > 0) Text(t.reportToAsk(report.photosToAsk))
                Text(t.reportConflicts(report.conflictsResolved, report.conflictsPending))
                if (report.keptDeletedOnSite > 0) Text(t.reportKept(report.keptDeletedOnSite))
                if (report.keptOnSite > 0) Text(t.reportKeptOnSite(report.keptOnSite))
                if (report.photosKeptOnSite > 0) Text(t.reportPhotosKeptOnSite(report.photosKeptOnSite))
                if (report.rejected.isNotEmpty()) {
                    Text(t.reportRejected(report.rejected.size), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                    report.rejected.forEach { r ->
                        val reason = if (r.code == "replacement_gone") t.replacementGone else r.code
                        Text(r.label + " : " + reason, style = MaterialTheme.typography.bodyMedium)
                        r.errors.forEach { (field, messages) -> Text("   $field : ${messages.joinToString(" ; ")}", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(t.close) } },
    )
}
