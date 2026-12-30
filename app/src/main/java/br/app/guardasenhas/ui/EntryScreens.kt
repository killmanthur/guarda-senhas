package br.app.guardasenhas.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import br.app.guardasenhas.Clipboard
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.autofill.appPackageOf
import br.app.guardasenhas.autofill.webAddress
import br.app.guardasenhas.crypto.PasswordGenerator
import br.app.guardasenhas.leaks.Health
import br.app.guardasenhas.vault.Entry
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntriesScreen(
    entries: List<Entry>?,
    message: Message?,
    syncStopped: Boolean,
    health: Health,
    list: EntryListState,
    onLock: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Entry) -> Unit,
    onHealth: () -> Unit,
    onSettings: () -> Unit,
) {
    val copied = stringResource(R.string.password_copied, Clipboard.CLEAR_SECONDS)
    val context = LocalContext.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.vault)) },
                actions = {
                    ActionIcon(R.drawable.ic_settings, R.string.settings, MaterialTheme.colorScheme.onSurfaceVariant, onSettings)
                    ActionIcon(R.drawable.ic_lock, R.string.lock_now, MaterialTheme.colorScheme.primary, onLock)
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onAdd, shape = CircleShape, elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp)) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (message != null) Column(Modifier.padding(horizontal = 16.dp)) { MessageText(message) }
            if (syncStopped) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onSettings)) {
                Warning(stringResource(R.string.sync_deleted_elsewhere))
            }
            when {
                entries == null -> Unit
                entries.isEmpty() -> Notice(R.string.empty)
                else -> EntryList(entries, onOpen, list, notice = {
                    Column(Modifier.padding(horizontal = 16.dp)) { HealthBanner(health, onHealth) }
                }, onCopy = {
                    Clipboard.copyPassword(context, it.password)
                    // Do Android 13 em diante, o próprio sistema mostra que copiou.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    }
                })
            }
        }
    }
}

private const val SEARCH = "search"

/** Busca, rolagem e sites abertos, para a lista estar igual quando a pessoa volta dos detalhes. */
class EntryListState {
    var query by mutableStateOf("")
    val expanded = mutableStateSetOf<String>()
    val scroll = LazyListState()
}

/** Só pelo site: o mesmo e-mail costuma estar em quase todas as senhas. */
fun Entry.matches(query: String) = listOf(title, displaySite(site)).any { it.contains(query, ignoreCase = true) }

/** Rola com a lista, mas para no topo. */
fun LazyListScope.searchBar(state: EntryListState) {
    stickyHeader(SEARCH) {
        // Com fundo, para as senhas passarem por baixo.
        Surface(color = MaterialTheme.colorScheme.background) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { typed ->
                    state.query = typed
                    // Os resultados começam logo abaixo da busca, mesmo se a lista já estava rolada.
                    state.scroll.layoutInfo.visibleItemsInfo.find { it.key == SEARCH }
                        ?.let { state.scroll.requestScrollToItem(it.index) }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text(stringResource(R.string.search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                singleLine = true,
            )
        }
    }
}

/** [header], busca e lista. Tudo rola, mas a busca para no topo, sempre à mão. [notice] some durante a busca. */
@Composable
private fun EntryList(
    entries: List<Entry>,
    onOpen: (Entry) -> Unit,
    state: EntryListState = remember { EntryListState() },
    onCopy: ((Entry) -> Unit)? = null,
    notice: @Composable () -> Unit = {},
    header: LazyListScope.() -> Unit = {},
) {
    val query = state.query.trim()
    val found = entries.filter { it.matches(query) }
    val groups = remember(entries) { groupBySite(entries) }
    // Espaço no fim para o botão + não cobrir a última senha.
    LazyColumn(state = state.scroll, contentPadding = PaddingValues(bottom = 88.dp)) {
        header()
        searchBar(state)
        if (query.isEmpty()) item { notice() }
        if (found.isEmpty()) item { Notice(R.string.no_results) }
        // Quem busca quer ver as contas, sem precisar abrir o site antes.
        if (query.isNotEmpty()) {
            items(found, key = { it.id }) { EntryRow(it, onOpen, onCopy, isLast = it === found.last()) }
        } else for (group in groups) {
            val isLast = group === groups.last()
            val single = group.entries.singleOrNull()
            if (single != null) {
                item(single.id) { EntryRow(single, onOpen, onCopy, isLast) }
                continue
            }
            val open = group.site in state.expanded
            item("site:${group.site}") {
                GroupRow(group, open, isLast) { if (!state.expanded.remove(group.site)) state.expanded.add(group.site) }
            }
            if (open) items(group.entries, key = { it.id }) {
                AccountRow(it, group, onOpen, onCopy, isLast = isLast && it === group.entries.last())
            }
        }
    }
}

@Composable
fun EntryRow(
    entry: Entry, onOpen: (Entry) -> Unit, onCopy: ((Entry) -> Unit)?, isLast: Boolean, note: String? = null,
    onLongClick: (() -> Unit)? = null,
    /** Nulo fora do modo de seleção. */
    selected: Boolean? = null,
) =
    Column(
        Modifier.combinedClickable(onLongClick = onLongClick) { onOpen(entry) }
            .then(if (selected != null) Modifier.semantics { this.selected = selected } else Modifier)
            .padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(iconOf(entry))
            Column(Modifier.weight(1f)) {
                Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val detail = entry.username.ifEmpty { displaySite(entry.site) }
                if (detail.isNotEmpty()) Text(
                    detail,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (note != null) Muted(note)
            }
            if (onCopy != null) ActionIcon(R.drawable.ic_copy, R.string.copy_password) { onCopy(entry) }
            if (selected != null) Checkbox(selected, onCheckedChange = null, Modifier.padding(12.dp))
        }
        if (!isLast) HorizontalDivider()
    }

@Composable
private fun GroupRow(group: EntryGroup, open: Boolean, isLast: Boolean, onToggle: () -> Unit) {
    val action = stringResource(if (open) R.string.hide else R.string.show)
    Column(Modifier.clickable(onClickLabel = action, onClick = onToggle).padding(horizontal = 16.dp)) {
        Row(
            Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(iconOf(group.entries.first()))
            Column(Modifier.weight(1f)) {
                Text(group.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(stringResource(R.string.accounts, group.entries.size))
            }
            Icon(
                painterResource(if (open) R.drawable.ic_collapse else R.drawable.ic_expand), null,
                Modifier.padding(12.dp), MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!isLast || open) HorizontalDivider()
    }
}

/** Uma conta dentro do site: o usuário vem primeiro, porque o nome do site já está acima. */
@Composable
private fun AccountRow(
    entry: Entry, group: EntryGroup, onOpen: (Entry) -> Unit, onCopy: ((Entry) -> Unit)?, isLast: Boolean,
) = Column(Modifier.clickable { onOpen(entry) }.padding(start = 72.dp, end = 16.dp)) {
    Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(entry.username.ifEmpty { entry.title }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.username.isNotEmpty() && entry.title != group.title) Muted(entry.title)
        }
        if (onCopy != null) ActionIcon(R.drawable.ic_copy, R.string.copy_password) { onCopy(entry) }
    }
    if (!isLast) HorizontalDivider()
}

/** Endereço de app do Chrome (android://certificado@pacote/) vira só o nome do pacote. */
private fun displaySite(site: String) = appPackageOf(site) ?: site

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(
    state: Screen.Pick,
    entries: List<Entry>,
    message: Message?,
    onLeave: () -> Unit,
    onCreate: () -> Unit,
    onPick: (Entry) -> Unit,
) = Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pick_title)) },
                actions = { TextButton(onLeave) { Text(stringResource(R.string.cancel)) } },
            )
        },
    ) { padding ->
        val requester = state.requester
        val others = entries.filter { entry -> state.matching.none { it.id == entry.id } }
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            EntryList(others, onPick, header = {
                item {
                    Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
                        MessageText(message)
                        val host = requester.host
                        if (host != null && !requester.hostIsTrusted) {
                            Warning(stringResource(R.string.pick_untrusted, requester.label, host))
                        } else if (state.matching.isEmpty()) {
                            Text(stringResource(R.string.pick_none, host ?: requester.label))
                            if (host == null) Text(stringResource(R.string.pick_remember, requester.packageName))
                        } else {
                            Text(stringResource(R.string.pick_some, host ?: requester.label))
                        }
                        if (state.matching.isEmpty() && (host == null || requester.hostIsTrusted)) AppButton(
                            stringResource(R.string.autofill_create), onCreate, icon = R.drawable.ic_key,
                        )
                    }
                }
                items(state.matching, key = { it.id }) { EntryRow(it, onPick, onCopy = null, isLast = it === state.matching.last()) }
                if (state.matching.isNotEmpty()) item {
                    Text(
                        stringResource(R.string.pick_others),
                        Modifier.padding(start = 16.dp, top = 16.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            })
        }
    }

@Composable
fun Notice(text: Int) = Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun DetailsScreen(
    entry: Entry, health: Health, message: Message?, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
    onIgnoreAlerts: (Boolean) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var passwordCopied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Page("", onBack, actions = { ActionIcon(R.drawable.ic_edit, R.string.edit, onClick = onEdit) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(iconOf(entry))
            Text(entry.title, style = MaterialTheme.typography.headlineSmall)
        }
        EntryProblems(entry, health, onIgnoreAlerts)
        Panel {
            if (entry.username.isNotEmpty()) {
                Value(R.string.field_username, entry.username) {
                    ActionIcon(R.drawable.ic_copy, R.string.copy_username) {
                        Clipboard.copy(context, entry.username)
                        passwordCopied = false
                    }
                }
                HorizontalDivider()
            }
            // Tamanho fixo: a quantidade de pontos não revela o tamanho da senha.
            Value(R.string.field_password, if (visible) entry.password else "••••••••", FontFamily.Monospace) {
                ActionIcon(
                    if (visible) R.drawable.ic_hide else R.drawable.ic_show, if (visible) R.string.hide else R.string.show,
                ) { visible = !visible }
                ActionIcon(R.drawable.ic_copy, R.string.copy_password) {
                    Clipboard.copyPassword(context, entry.password)
                    passwordCopied = true
                }
            }
            if (passwordCopied) Muted(stringResource(R.string.password_copied, Clipboard.CLEAR_SECONDS))
        }
        if (entry.site.isNotEmpty() || entry.notes.isNotEmpty()) Panel {
            val address = webAddress(entry.site)
            if (address != null) {
                val noBrowser = stringResource(R.string.no_browser)
                val open = {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, noBrowser, Toast.LENGTH_LONG).show()
                    }
                }
                Value(R.string.field_site, entry.site, onClick = open) {
                    ActionIcon(R.drawable.ic_open, R.string.open_site, onClick = open)
                }
            } else if (entry.site.isNotEmpty()) Value(R.string.field_site, displaySite(entry.site))
            if (entry.site.isNotEmpty() && entry.notes.isNotEmpty()) HorizontalDivider()
            if (entry.notes.isNotEmpty()) Value(R.string.field_notes, entry.notes)
        }
        MessageText(message)
        AppButton(
            stringResource(R.string.delete), { confirmDelete = true }, kind = ButtonKind.DANGER, icon = R.drawable.ic_delete,
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.delete_title, entry.title)) },
        text = { Text(stringResource(R.string.delete_body)) },
        confirmButton = {
            TextButton({
                confirmDelete = false
                onDelete()
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun Value(
    label: Int, value: String, font: FontFamily? = null, onClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) =
    Row(
        if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, fontFamily = font)
        }
        actions()
    }

@Composable
fun EditScreen(
    entry: Entry?,
    isNew: Boolean,
    /** A senha foi sorteada para um cadastro: salvar também a preenche lá. */
    suggested: Boolean,
    message: Message?,
    onBack: () -> Unit,
    onChange: (Entry, isNew: Boolean) -> Unit,
    onSave: (Entry) -> Unit,
) {
    val id = remember { entry?.id ?: UUID.randomUUID().toString() }
    var title by remember { mutableStateOf(entry?.title.orEmpty()) }
    var site by remember { mutableStateOf(entry?.site.orEmpty()) }
    var username by remember { mutableStateOf(entry?.username.orEmpty()) }
    var password by remember { mutableStateOf(entry?.password.orEmpty()) }
    var notes by remember { mutableStateOf(entry?.notes.orEmpty()) }
    var generated by remember { mutableIntStateOf(if (suggested) 1 else 0) }

    fun typed(): Entry {
        val now = System.currentTimeMillis()
        return Entry(
            id = id,
            title = title.trim(), site = site.trim(), username = username.trim(),
            // A senha vai como foi digitada: espaço pode fazer parte dela.
            password = password, notes = notes.trim(),
            createdAt = entry?.createdAt ?: now, updatedAt = now,
        )
    }
    LaunchedEffect(title, site, username, password, notes) { onChange(typed(), isNew) }

    Page(
        stringResource(if (isNew) R.string.add else R.string.edit),
        onBack,
        // Na barra, e não no fim do formulário, para o teclado aberto não esconder o botão.
        actions = {
            TextButton({ onSave(typed()) }, enabled = title.isNotBlank() && password.isNotEmpty()) {
                Text(stringResource(R.string.save))
            }
        },
    ) {
        MessageText(message)
        Field(R.string.field_title, title) { title = it }
        Field(R.string.field_site, site, KeyboardType.Uri) { site = it }
        Field(R.string.field_username, username, KeyboardType.Email) { username = it }
        key(generated) { PasswordField(R.string.field_password, password, startVisible = generated > 0) { password = it } }
        AppButton(
            stringResource(if (suggested) R.string.generate_again else R.string.generate),
            {
                password = PasswordGenerator.generate()
                generated++
            },
            kind = ButtonKind.SECONDARY, icon = R.drawable.ic_key,
        )
        if (suggested) AppButton(
            stringResource(R.string.save_and_fill), { onSave(typed()) }, enabled = title.isNotBlank() && password.isNotEmpty(),
        )
        Field(R.string.field_notes, notes, singleLine = false) { notes = it }
    }
}

/** Campo de senha com botão de mostrar. */
@Composable
fun PasswordField(label: Int, value: String, startVisible: Boolean = false, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(startVisible) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        trailingIcon = {
            ActionIcon(
                if (visible) R.drawable.ic_hide else R.drawable.ic_show, if (visible) R.string.hide else R.string.show,
            ) { visible = !visible }
        },
    )
}

@Composable
private fun Field(
    label: Int,
    value: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onChange: (String) -> Unit,
) = OutlinedTextField(
    value = value,
    onValueChange = onChange,
    modifier = Modifier.fillMaxWidth(),
    label = { Text(stringResource(label)) },
    singleLine = singleLine,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
)
