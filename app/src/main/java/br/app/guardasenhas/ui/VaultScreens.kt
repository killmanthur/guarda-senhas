package br.app.guardasenhas.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.crypto.MasterPassword

// Nas telas com segredo usa-se remember, e não rememberSaveable: este entregaria o texto digitado ao sistema.

/** Tipo "senha" para o teclado não aprender nem sugerir o que foi digitado. O texto continua visível. */
private val WordKeyboard = KeyboardOptions(
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Password,
    imeAction = ImeAction.Next,
)

@Composable
fun DamagedScreen() = Page(stringResource(R.string.damaged_title)) {
    Text(stringResource(R.string.damaged_body))
}

@Composable
fun WelcomeScreen(message: Message?, onRestore: () -> Unit, onCreate: (withPassword: Boolean, wordCount: Int?) -> Unit) =
    Page(stringResource(R.string.app_name)) {
        var withPassword by remember { mutableStateOf(true) }
        var withWords by remember { mutableStateOf(false) }
        var wordCount by remember { mutableIntStateOf(12) }
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineSmall)
        Muted(stringResource(R.string.welcome_body))
        Text(stringResource(R.string.recovery_question), style = MaterialTheme.typography.titleMedium)
        Panel {
            RecoveryOption(R.string.use_password, R.string.use_password_hint, withPassword) { withPassword = it }
            RecoveryOption(R.string.use_words, R.string.use_words_hint, withWords) { withWords = it }
            if (withWords) Column(Modifier.selectableGroup().padding(start = 36.dp)) {
                WordCountOption(R.string.words_12, R.string.words_12_hint, wordCount == 12) { wordCount = 12 }
                WordCountOption(R.string.words_24, R.string.words_24_hint, wordCount == 24) { wordCount = 24 }
            }
        }
        Warning(
            stringResource(when {
                withPassword && withWords -> R.string.warn_both
                withPassword -> R.string.warn_password_only
                withWords -> R.string.warn_words_only
                else -> R.string.warn_none
            }),
        )
        AppButton(
            stringResource(R.string.create_vault),
            { onCreate(withPassword, wordCount.takeIf { withWords }) },
            enabled = withPassword || withWords,
        )
        MessageText(message)
        AppButton(stringResource(R.string.restore_action), onRestore, kind = ButtonKind.SECONDARY, icon = R.drawable.ic_drive)
    }

@Composable
private fun RecoveryOption(title: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit) = OptionRow(
    title, hint, Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
) { Checkbox(checked, onCheckedChange = null) }

@Composable
private fun WordCountOption(title: Int, hint: Int, selected: Boolean, onClick: () -> Unit) = OptionRow(
    title, hint, Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
) { RadioButton(selected, onClick = null) }

@Composable
private fun OptionRow(title: Int, hint: Int, modifier: Modifier, control: @Composable () -> Unit) = Row(
    modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    control()
    Column {
        Text(stringResource(title))
        Text(
            stringResource(hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun NewPasswordScreen(
    hasWords: Boolean, message: Message?, onBack: () -> Unit, onDone: (password: String, repeated: String) -> Unit,
) = PasswordForm(
    R.string.new_password_title, hasWords, if (hasWords) R.string.next else R.string.confirm_finish, message, onBack, onDone,
)

@Composable
fun ChangePasswordScreen(
    hasWords: Boolean, message: Message?, onBack: () -> Unit, onDone: (password: String, repeated: String) -> Unit,
) = PasswordForm(R.string.new_master_password, hasWords, R.string.confirm_finish, message, onBack, onDone)

@Composable
private fun PasswordForm(
    title: Int,
    hasWords: Boolean,
    action: Int,
    message: Message?,
    onBack: () -> Unit,
    onDone: (password: String, repeated: String) -> Unit,
) = Page(stringResource(title), onBack) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    Text(stringResource(R.string.new_password_body, MasterPassword.MIN_LENGTH))
    if (!hasWords) Warning(stringResource(R.string.warn_password_only))
    PasswordField(R.string.master_password, password) { password = it }
    PasswordField(R.string.repeat_password, repeated) { repeated = it }
    MessageText(message)
    AppButton(
        stringResource(action),
        { onDone(password, repeated) },
        enabled = password.isNotEmpty() && repeated.isNotEmpty(),
    )
}

@Composable
fun EnterPasswordScreen(message: Message?, onBack: () -> Unit, onOpen: (String) -> Unit) =
    Page(stringResource(R.string.master_password), onBack) {
        var password by remember { mutableStateOf("") }
        PasswordField(R.string.master_password, password) { password = it }
        MessageText(message)
        AppButton(stringResource(R.string.open_vault), { onOpen(password) }, enabled = password.isNotEmpty())
    }

@Composable
fun ShowWordsScreen(words: List<String>, onBack: () -> Unit, onDone: () -> Unit) =
    Page(stringResource(R.string.words_title), onBack) {
        Text(stringResource(R.string.words_body))
        Panel {
            // Duas colunas, lidas de cima para baixo.
            Row {
                for (half in words.withIndex().chunked(words.size / 2)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((index, word) in half) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${index + 1}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(word, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        AppButton(stringResource(R.string.words_done), onDone)
    }

@Composable
fun ConfirmWordsScreen(
    positions: List<Int>,
    message: Message?,
    onBack: () -> Unit,
    onFinish: (List<String>) -> Unit,
) = Page(stringResource(R.string.confirm_title), onBack) {
    val typed = remember { mutableStateListOf(*Array(positions.size) { "" }) }
    Text(stringResource(R.string.confirm_body))
    positions.forEachIndexed { i, position ->
        OutlinedTextField(
            value = typed[i],
            onValueChange = { typed[i] = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.confirm_position, position + 1)) },
            singleLine = true,
            keyboardOptions = WordKeyboard,
        )
    }
    MessageText(message)
    AppButton(
        stringResource(R.string.confirm_finish), { onFinish(typed.toList()) }, enabled = typed.all { it.isNotBlank() },
    )
}

@Composable
fun LockedScreen(
    state: Screen.Locked,
    message: Message?,
    onUnlock: () -> Unit,
    onUsePassword: () -> Unit,
    onUseWords: () -> Unit,
) = Scaffold { padding ->
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // O Android recusa o pedido de digital se a tela ainda não estiver em primeiro plano.
    if (state.fingerprintWorks && state.askNow) LaunchedEffect(Unit) { lifecycle.withResumed(onUnlock) }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.locked_title), style = MaterialTheme.typography.titleLarge)
        if (state.fingerprintWorks) {
            Surface(
                onUnlock,
                Modifier.size(112.dp),
                shape = CircleShape,
                contentColor = MaterialTheme.colorScheme.primary,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_fingerprint), stringResource(R.string.unlock), Modifier.size(56.dp))
                }
            }
            Muted(stringResource(R.string.unlock_hint))
        } else {
            Warning(stringResource(R.string.locked_no_fingerprint))
        }
        MessageText(message)
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) {
            if (state.hasPassword) AppButton(
                stringResource(R.string.unlock_password), onUsePassword, kind = ButtonKind.SECONDARY, icon = R.drawable.ic_key,
            )
            if (state.hasWords) AppButton(
                stringResource(R.string.unlock_words), onUseWords, kind = ButtonKind.SECONDARY, icon = R.drawable.ic_key,
            )
        }
    }
}

@Composable
fun EnterWordsScreen(message: Message?, onBack: () -> Unit, onOpen: (String) -> Unit) =
    Page(stringResource(R.string.enter_words_title), onBack) {
        var text by remember { mutableStateOf("") }
        Text(stringResource(R.string.enter_words_body))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            keyboardOptions = WordKeyboard.copy(imeAction = ImeAction.Default),
        )
        MessageText(message)
        AppButton(stringResource(R.string.open_vault), { onOpen(text) }, enabled = text.isNotBlank())
    }
