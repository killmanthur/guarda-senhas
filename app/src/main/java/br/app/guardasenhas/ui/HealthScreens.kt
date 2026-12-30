package br.app.guardasenhas.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.R
import br.app.guardasenhas.leaks.Health
import br.app.guardasenhas.leaks.LeakScan
import br.app.guardasenhas.vault.Entry

/** Aviso no topo da lista. Âmbar só para senha vazada: as outras podem esperar. */
@Composable
fun HealthBanner(health: Health, onOpen: () -> Unit) {
    val leaked = health.leaked.size
    val others = (health.weak + health.reused.keys).size
    if (leaked > 0) Warning(pluralStringResource(R.plurals.leaked_count, leaked, leaked), onOpen)
    else if (others > 0) Hint(pluralStringResource(R.plurals.risky_count, others, others), onOpen)
}

@Composable
fun HealthSection(onOpen: () -> Unit) =
    Section(R.drawable.ic_health, stringResource(R.string.health_title), stringResource(R.string.health_body)) {
        AppButton(stringResource(R.string.health_open), onOpen)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    entries: List<Entry>,
    health: Health,
    scan: LeakScan.State,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onOpen: (Entry) -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(title = { Text(stringResource(R.string.health_title)) }, navigationIcon = { BackButton(onBack) })
    },
) { padding ->
    LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                ScanPanel(health, scan, entries.isNotEmpty(), onCheck)
                if (health.isClean && health.checkedAt != null) {
                    Text(stringResource(R.string.health_clean), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        // Primeiro a que apareceu mais vezes.
        val leaked = entries.filter { it.id in health.leaked }.sortedByDescending { health.leaked[it.id] }
        problems("leaked", R.string.leaked_title, R.string.leaked_body, leaked, onOpen) {
            leakedTimes(health.leaked.getValue(it.id))
        }
        // As iguais, uma embaixo da outra.
        val reused = entries.filter { it.id in health.reused }.groupBy { it.password }.values.flatten()
        problems("reused", R.string.reused_title, R.string.reused_body, reused, onOpen) {
            samePassword(health.reused.getValue(it.id))
        }
        problems("weak", R.string.weak_title, R.string.weak_body, entries.filter { it.id in health.weak }, onOpen)
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                Panel {
                    Text(stringResource(R.string.how_title), style = MaterialTheme.typography.titleMedium)
                    Muted(stringResource(R.string.how_body))
                }
            }
        }
    }
}

@Composable
private fun ScanPanel(health: Health, scan: LeakScan.State, canCheck: Boolean, onCheck: () -> Unit) = Panel {
    if (scan.failed) Warning(stringResource(R.string.check_failed))
    Text(
        when {
            scan.running -> stringResource(R.string.check_running)
            health.checkedAt == null -> stringResource(R.string.check_never)
            else -> stringResource(
                R.string.check_last, DateUtils.formatDateTime(
                    LocalContext.current, health.checkedAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                ),
            )
        },
    )
    AppButton(stringResource(R.string.check_now), onCheck, enabled = canCheck && !scan.running)
}

private fun LazyListScope.problems(
    key: String, title: Int, body: Int, entries: List<Entry>, onOpen: (Entry) -> Unit,
    note: (@Composable (Entry) -> String)? = null,
) {
    if (entries.isEmpty()) return
    item(key) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp), Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title, entries.size), style = MaterialTheme.typography.titleMedium)
            Muted(stringResource(body))
        }
    }
    items(entries, key = { "$key:${it.id}" }) {
        EntryRow(it, onOpen, onCopy = null, isLast = it === entries.last(), note = note?.invoke(it))
    }
}

/** O que há de errado com a senha aberta nos detalhes. */
@Composable
fun EntryProblems(entry: Entry, health: Health) {
    var explaining by remember { mutableStateOf(false) }
    val times = health.leaked[entry.id]
    if (times != null) {
        Warning(leakedTimes(times) + ". " + stringResource(R.string.leaked_advice))
        TextButton({ explaining = true }) { Text(stringResource(R.string.how_title)) }
    }
    val same = health.reused[entry.id]
    if (same != null) Hint(samePassword(same))
    if (entry.id in health.weak) Hint(stringResource(R.string.weak_note))
    if (explaining) AlertDialog(
        onDismissRequest = { explaining = false },
        title = { Text(stringResource(R.string.how_title)) },
        text = { Text(stringResource(R.string.how_body)) },
        confirmButton = { TextButton({ explaining = false }) { Text(stringResource(R.string.done)) } },
    )
}

@Composable
private fun leakedTimes(times: Int) = pluralStringResource(R.plurals.leaked_times, times, times)

@Composable
private fun samePassword(others: List<Entry>) =
    stringResource(R.string.same_password, others.map { it.title }.distinct().joinToString(", "))
