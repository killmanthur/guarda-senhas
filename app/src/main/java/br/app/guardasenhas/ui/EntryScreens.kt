package br.app.guardasenhas.ui

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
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
    syncStopped: Boolean,
    onLock: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (Entry) -> Unit,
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
                else -> EntryList(entries, onOpen, onCopy = {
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

/** Busca e lista. [header] rola junto, acima das senhas. */
@Composable
private fun EntryList(
    entries: List<Entry>,
    onOpen: (Entry) -> Unit,
    onCopy: ((Entry) -> Unit)? = null,
    header: LazyListScope.() -> Unit = {},
) {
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
                placeholder = { Text(stringResource(R.string.search)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                singleLine = true,
            )
        }
        if (found.isEmpty()) item { Notice(R.string.no_results) }
        items(found, key = { it.id }) { EntryRow(it, onOpen, onCopy, isLast = it === found.last()) }
    }
}

@Composable
private fun EntryRow(entry: Entry, onOpen: (Entry) -> Unit, onCopy: ((Entry) -> Unit)?, isLast: Boolean) =
    Column(Modifier.clickable { onOpen(entry) }.padding(horizontal = 16.dp)) {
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
            }
            if (onCopy != null) ActionIcon(R.drawable.ic_copy, R.string.copy_password) { onCopy(entry) }
        }
        if (!isLast) HorizontalDivider()
    }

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
private fun Notice(text: Int) = Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun DetailsScreen(entry: Entry, message: Message?, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var passwordCopied by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Page("", onBack, actions = { ActionIcon(R.drawable.ic_edit, R.string.edit, onClick = onEdit) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(iconOf(entry))
            Text(entry.title, style = MaterialTheme.typography.headlineSmall)
        }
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
            if (entry.site.isNotEmpty()) Value(R.string.field_site, displaySite(entry.site))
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
private fun Value(label: Int, value: String, font: FontFamily? = null, actions: @Composable RowScope.() -> Unit = {}) =
    Row(verticalAlignment = Alignment.CenterVertically) {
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
