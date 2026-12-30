package br.app.guardasenhas.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import br.app.guardasenhas.Message
import br.app.guardasenhas.R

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
fun WelcomeScreen(message: Message?, onCreate: (wordCount: Int) -> Unit) = Page(stringResource(R.string.app_name)) {
    var wordCount by remember { mutableIntStateOf(12) }
    Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.welcome_body))
    Text(stringResource(R.string.words_how_many), style = MaterialTheme.typography.titleMedium)
    Column(Modifier.selectableGroup()) {
        WordCountOption(R.string.words_12, R.string.words_12_hint, wordCount == 12) { wordCount = 12 }
        WordCountOption(R.string.words_24, R.string.words_24_hint, wordCount == 24) { wordCount = 24 }
    }
    Button({ onCreate(wordCount) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.create_vault)) }
    MessageText(message)
}

@Composable
private fun WordCountOption(title: Int, hint: Int, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    RadioButton(selected, onClick = null)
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
fun ShowWordsScreen(words: List<String>, onBack: () -> Unit, onDone: () -> Unit) =
    Page(stringResource(R.string.words_title), onBack) {
        Text(stringResource(R.string.words_body))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
        ) {
            // Duas colunas, lidas de cima para baixo.
            Row(Modifier.fillMaxWidth().padding(16.dp)) {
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
        Button(onDone, Modifier.fillMaxWidth()) { Text(stringResource(R.string.words_done)) }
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
    Button({ onFinish(typed.toList()) }, Modifier.fillMaxWidth(), enabled = typed.all { it.isNotBlank() }) {
        Text(stringResource(R.string.confirm_finish))
    }
}

@Composable
fun LockedScreen(
    fingerprintWorks: Boolean,
    askNow: Boolean,
    message: Message?,
    onUnlock: () -> Unit,
    onUseWords: () -> Unit,
) = Page(stringResource(R.string.locked_title)) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // O Android recusa o pedido de digital se a tela ainda não estiver em primeiro plano.
    if (fingerprintWorks && askNow) LaunchedEffect(Unit) { lifecycle.withResumed(onUnlock) }

    if (fingerprintWorks) {
        Button(onUnlock, Modifier.fillMaxWidth()) { Text(stringResource(R.string.unlock)) }
        TextButton(onUseWords, Modifier.fillMaxWidth()) { Text(stringResource(R.string.unlock_words)) }
    } else {
        Text(stringResource(R.string.locked_need_words))
        Button(onUseWords, Modifier.fillMaxWidth()) { Text(stringResource(R.string.unlock_words)) }
    }
    MessageText(message)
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
        Button({ onOpen(text) }, Modifier.fillMaxWidth(), enabled = text.isNotBlank()) {
            Text(stringResource(R.string.open_vault))
        }
    }
