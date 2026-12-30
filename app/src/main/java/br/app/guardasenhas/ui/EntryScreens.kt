package br.app.guardasenhas.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.Clipboard
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.autofill.appPackageOf
import br.app.guardasenhas.vault.Entry
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntriesScreen(
    entries: List<Entry>?,
    message: Message?,
    onLock: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Entry) -> Unit,
    onSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onSettings) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings))
                    }
                    IconButton(onLock) {
                        Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.lock_now))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onAdd) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add))
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (message != null) Column(Modifier.padding(horizontal = 16.dp)) { MessageText(message) }
            when {
                entries == null -> Unit
                entries.isEmpty() -> Notice(R.string.empty)
                else -> EntryList(entries, onOpen)
            }
        }
    }
}

/** Busca e lista. [header] rola junto, acima das senhas. */
@Composable
private fun EntryList(entries: List<Entry>, onOpen: (Entry) -> Unit, header: LazyListScope.() -> Unit = {}) {
    var query by remember { mutableStateOf("") }
    val found = entries.filter { entry ->
        listOf(entry.title, entry.site, entry.username).any { it.contains(query.trim(), ignoreCase = true) }
    }
    // Espaço no fim para o botão + não cobrir a última senha.
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        header()
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Text(stringResource(R.string.search)) },
                singleLine = true,
            )
        }
        if (found.isEmpty()) item { Notice(R.string.no_results) }
        items(found, key = { it.id }) { EntryRow(it, onOpen) }
    }
}

@Composable
private fun EntryRow(entry: Entry, onOpen: (Entry) -> Unit) = ListItem(
    headlineContent = { Text(entry.title) },
    supportingContent = { Text(entry.username.ifEmpty { displaySite(entry.site) }) },
    modifier = Modifier.clickable { onOpen(entry) },
)

/** Endereço de app do Chrome (android://certificado@pacote/) vira só o nome do pacote. */
private fun displaySite(site: String) = appPackageOf(site) ?: site

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickScreen(state: Screen.Pick, entries: List<Entry>, message: Message?, onLeave: () -> Unit, onPick: (Entry) -> Unit) =
    Scaffold(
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
            EntryList(others, onPick) {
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
                    }
                }
                items(state.matching, key = { it.id }) { EntryRow(it, onPick) }
                if (state.matching.isNotEmpty()) item {
                    Text(
                        stringResource(R.string.pick_others),
                        Modifier.padding(start = 16.dp, top = 16.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
        }
    }

@Composable
private fun Notice(text: Int) = Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun DetailsScreen(entry: Entry, message: Message?, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var passwordCopied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Page(entry.title, onBack, actions = { TextButton(onEdit) { Text(stringResource(R.string.edit)) } }) {
        Value(R.string.field_site, displaySite(entry.site))
        if (entry.username.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Value(R.string.field_username, entry.username) }
            CopyButton(R.string.copy_username) {
                Clipboard.copy(context, entry.username)
                passwordCopied = false
            }
        }
        Column {
            Label(R.string.field_password)
            // Tamanho fixo: a quantidade de pontos não revela o tamanho da senha.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (visible) entry.password else "••••••••", Modifier.weight(1f), fontFamily = FontFamily.Monospace)
                CopyButton(R.string.copy_password) {
                    Clipboard.copyPassword(context, entry.password)
                    passwordCopied = true
                }
            }
            if (passwordCopied) Text(
                stringResource(R.string.password_copied, Clipboard.CLEAR_SECONDS),
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton({ visible = !visible }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(if (visible) R.string.hide else R.string.show))
            }
        }
        Value(R.string.field_notes, entry.notes)
        MessageText(message)
        TextButton({ confirmDelete = true }, contentPadding = PaddingValues(0.dp)) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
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
private fun CopyButton(label: Int, onCopy: () -> Unit) = IconButton(onCopy) {
    Icon(painterResource(R.drawable.ic_copy), stringResource(label))
}

@Composable
private fun Value(label: Int, value: String) {
    if (value.isEmpty()) return
    Column {
        Label(label)
        Text(value)
    }
}

@Composable
private fun Label(label: Int) = Text(
    stringResource(label),
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun EditScreen(
    entry: Entry?,
    isNew: Boolean,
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
        PasswordField(R.string.field_password, password) { password = it }
        Field(R.string.field_notes, notes, singleLine = false) { notes = it }
    }
}

/** Campo de senha com botão de mostrar. */
@Composable
fun PasswordField(label: Int, value: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        trailingIcon = {
            TextButton({ visible = !visible }) {
                Text(stringResource(if (visible) R.string.hide else R.string.show))
            }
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
