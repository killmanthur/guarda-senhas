package br.app.guardasenhas.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.SyncView

@Composable
fun SyncSection(
    view: SyncView,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onDelete: () -> Unit,
) = Section(R.drawable.ic_drive, stringResource(R.string.sync_title), stringResource(R.string.sync_body)) {
    val state = view.state
    val on = state?.enabled == true
    if (state?.deletedElsewhere == true) Warning(stringResource(R.string.sync_deleted_elsewhere))
    if (view.problem != null) Warning(stringResource(view.problem.id, *view.problem.args))
    if (on) {
        val last = state.lastSyncAt
        Text(
            when {
                view.running -> stringResource(R.string.sync_running)
                last == 0L -> stringResource(R.string.sync_never)
                else -> stringResource(
                    R.string.sync_last, DateUtils.formatDateTime(
                        LocalContext.current, last,
                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                    ),
                )
            },
            color = MaterialTheme.colorScheme.primary,
        )
        AppButton(stringResource(R.string.sync_now), onTurnOn, enabled = !view.running)
        AppButton(stringResource(R.string.sync_turn_off), onTurnOff, kind = ButtonKind.SECONDARY)
    } else {
        Muted(stringResource(R.string.sync_password_strength))
        AppButton(stringResource(R.string.sync_turn_on), onTurnOn)
        if (state?.deletedElsewhere == true) {
            AppButton(stringResource(R.string.sync_leave_off), onTurnOff, kind = ButtonKind.SECONDARY)
        }
    }
    if (state != null) AppButton(
        stringResource(R.string.drive_delete), onDelete, kind = ButtonKind.DANGER, icon = R.drawable.ic_delete,
    )
}

@Composable
fun DeleteFromDriveScreen(state: Screen.DeleteFromDrive, message: Message?, onBack: () -> Unit, onDelete: () -> Unit) =
    Page(stringResource(R.string.drive_delete), onBack) {
        if (state.done) {
            Text(stringResource(R.string.drive_deleted))
            AppButton(stringResource(R.string.done), onBack)
            return@Page
        }
        val word = stringResource(R.string.drive_delete_word)
        var typed by remember { mutableStateOf("") }
        Column(
            Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(R.drawable.ic_drive), null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                stringResource(R.string.drive_delete_title),
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.drive_delete_body),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        OutlinedTextField(
            typed, { typed = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.drive_delete_type, word)) }, singleLine = true,
        )
        MessageText(message)
        AppButton(
            stringResource(R.string.drive_delete), onDelete,
            kind = ButtonKind.DANGER, icon = R.drawable.ic_delete, enabled = typed.trim().equals(word, ignoreCase = true),
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_fingerprint), null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Muted(stringResource(R.string.drive_delete_fingerprint))
        }
    }

@Composable
fun RestoreScreen(state: Screen.Restore, message: Message?, onBack: () -> Unit, onPassword: () -> Unit, onWords: () -> Unit) =
    Page(stringResource(R.string.restore_action), onBack) {
        Text(stringResource(R.string.restore_found), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.restore_body))
        MessageText(message)
        if (state.vault.keys.password != null) {
            AppButton(stringResource(R.string.unlock_password), onPassword, icon = R.drawable.ic_key)
        }
        if (state.vault.keys.recovery != null) {
            AppButton(stringResource(R.string.unlock_words), onWords, icon = R.drawable.ic_key)
        }
    }
