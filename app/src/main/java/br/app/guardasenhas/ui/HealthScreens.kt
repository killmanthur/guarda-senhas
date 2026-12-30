package br.app.guardasenhas.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.Message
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
    message: Message?,
    list: EntryListState,
    onBack: () -> Unit,
    onCheck: () -> Unit,
    onIgnore: (Set<String>) -> Unit,
    onRestore: (Set<String>) -> Unit,
    onOpen: (Entry) -> Unit,
) {
    // Nulo fora do modo de seleção.
    var chosen by remember { mutableStateOf<Set<String>?>(null) }
    var showIgnored by remember { mutableStateOf(false) }
    val problems = health.leaked.keys + health.reused.keys + health.weak
    val query = list.query.trim()
    val found = entries.filter { it.matches(query) }
    // Uma senha pode ter mudado ou sumido pela sincronização durante a seleção.
    val selection = chosen?.intersect(problems + health.ignored)
    fun toggle(entry: Entry) {
        val current = selection.orEmpty()
        chosen = if (entry.id in current) current - entry.id else current + entry.id
    }
    BackHandler(enabled = selection != null) { chosen = null }
    val rows = Rows(selection, onOpen, ::toggle)
    Scaffold(
        // O botão da seleção fica acima do teclado durante a busca.
        Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selection != null) stringResource(R.string.selected_count, selection.size)
                        else stringResource(R.string.health_title),
                    )
                },
                navigationIcon = { BackButton { if (selection != null) chosen = null else onBack() } },
                actions = {
                    if (selection != null) TextButton(
                        // Só as que a busca mostra, sem perder as já marcadas.
                        { chosen = selection + found.map { it.id }.filter { it in problems } },
                    ) { Text(stringResource(R.string.select_all)) }
                    else if (problems.isNotEmpty()) TextButton({ chosen = emptySet() }) { Text(stringResource(R.string.select)) }
                },
            )
        },
        bottomBar = {
            if (selection != null) Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                // Só ignoradas na seleção: o que falta fazer com elas é o contrário.
                val restore = selection.isNotEmpty() && health.ignored.containsAll(selection)
                AppButton(
                    stringResource(if (restore) R.string.restore_alerts else R.string.ignore_alerts),
                    {
                        if (restore) onRestore(selection) else onIgnore(selection)
                        chosen = null
                    },
                    enabled = selection.isNotEmpty(),
                )
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), list.scroll, contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                    MessageText(message)
                    ScanPanel(health, scan, entries.isNotEmpty(), onCheck)
                    if (health.isClean && health.checkedAt != null) {
                        Text(stringResource(R.string.health_clean), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (problems.isNotEmpty() || health.ignored.isNotEmpty()) {
                searchBar(list)
                if (found.none { it.id in problems || it.id in health.ignored }) item { Notice(R.string.no_results) }
            }
            // Primeiro a que apareceu mais vezes.
            val leaked = found.filter { it.id in health.leaked }.sortedByDescending { health.leaked[it.id] }
            problems("leaked", R.string.leaked_title, R.string.leaked_body, leaked, rows) {
                leakedTimes(health.leaked.getValue(it.id))
            }
            // As iguais, uma embaixo da outra.
            val reused = found.filter { it.id in health.reused }.groupBy { it.password }.values.flatten()
            problems("reused", R.string.reused_title, R.string.reused_body, reused, rows) {
                samePassword(health.reused.getValue(it.id))
            }
            problems("weak", R.string.weak_title, R.string.weak_body, found.filter { it.id in health.weak }, rows)
            val ignored = found.filter { it.id in health.ignored }
            // Quem busca já vê as ignoradas, sem precisar abrir a lista.
            if (query.isNotEmpty()) problems("ignored", R.string.ignored_title, R.string.ignored_body, ignored, rows)
            else if (ignored.isNotEmpty()) item("ignored") {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
                    Expandable(stringResource(R.string.ignored_title, ignored.size), showIgnored) { showIgnored = !showIgnored }
                }
            }
            if (showIgnored && query.isEmpty()) problems("ignored", null, R.string.ignored_body, ignored, rows)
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

/** Como as linhas respondem ao toque: abrem a senha ou, com [selection], marcam. */
private class Rows(val selection: Set<String>?, val onOpen: (Entry) -> Unit, val onToggle: (Entry) -> Unit)

private fun LazyListScope.problems(
    key: String, title: Int?, body: Int, entries: List<Entry>, rows: Rows,
    note: (@Composable (Entry) -> String)? = null,
) {
    if (entries.isEmpty()) return
    item("$key:title") {
        val top = if (title != null) 24.dp else 0.dp
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 4.dp), Arrangement.spacedBy(4.dp)) {
            if (title != null) Text(stringResource(title, entries.size), style = MaterialTheme.typography.titleMedium)
            Muted(stringResource(body))
        }
    }
    items(entries, key = { "$key:${it.id}" }) {
        EntryRow(
            it, if (rows.selection != null) rows.onToggle else rows.onOpen, onCopy = null, isLast = it === entries.last(),
            note = note?.invoke(it), onLongClick = { rows.onToggle(it) }, selected = rows.selection?.contains(it.id),
        )
    }
}

/** O que há de errado com a senha aberta nos detalhes. */
@Composable
fun EntryProblems(entry: Entry, health: Health, onIgnore: (Boolean) -> Unit) {
    var allNames by remember { mutableStateOf(false) }
    var explaining by remember { mutableStateOf(false) }
    val times = health.leaked[entry.id]
    if (times != null) {
        Warning(leakedTimes(times) + ". " + stringResource(R.string.leaked_advice))
        TextButton({ explaining = true }) { Text(stringResource(R.string.how_title)) }
    }
    val same = health.reused[entry.id]
    if (same != null) {
        val short = samePassword(same)
        val full = samePassword(same, all = true)
        if (short == full) Hint(full)
        else Hint(if (allNames) full else short, { allNames = !allNames }, open = allNames)
    }
    if (entry.id in health.weak) Hint(stringResource(R.string.weak_note))
    if (times != null || same != null || entry.id in health.weak) {
        TextButton({ onIgnore(true) }) { Text(stringResource(R.string.ignore_alerts)) }
    }
    if (entry.id in health.ignored) {
        Hint(stringResource(R.string.ignored_note))
        TextButton({ onIgnore(false) }) { Text(stringResource(R.string.restore_alerts)) }
    }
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
private fun samePassword(others: List<Entry>, all: Boolean = false): String {
    val names = others.map { it.title }.distinct()
    // Com um nome só a mais, dizer "e mais 1" não economiza espaço.
    if (all || names.size <= SHOWN_NAMES + 1) return stringResource(R.string.same_password, names.joinToString(", "))
    return stringResource(
        R.string.same_password_more, names.take(SHOWN_NAMES).joinToString(", "), names.size - SHOWN_NAMES,
    )
}

private const val SHOWN_NAMES = 1

@Composable
private fun Expandable(title: String, open: Boolean, onToggle: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(
        onClickLabel = stringResource(if (open) R.string.hide else R.string.show), onClick = onToggle,
    ).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    Icon(
        painterResource(if (open) R.drawable.ic_collapse else R.drawable.ic_expand), null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
