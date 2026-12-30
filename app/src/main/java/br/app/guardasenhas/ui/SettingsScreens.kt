package br.app.guardasenhas.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.csv.ImportPlan

@Composable
fun SettingsScreen(
    message: Message?,
    onBack: () -> Unit,
    onImport: (Uri) -> Unit,
    onApproveExport: (then: () -> Unit) -> Unit,
    onExport: (Uri?) -> Unit,
) = Page(stringResource(R.string.settings), onBack) {
    MessageText(message)
    AutofillSection()

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) onImport(it) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), onExport)
    var confirmExport by remember { mutableStateOf(false) }

    Text(stringResource(R.string.csv_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.import_body))
    // Cada app de arquivos dá um tipo diferente ao mesmo CSV; o conteúdo é conferido depois.
    OutlinedButton({ open.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_action)) }
    OutlinedButton({ confirmExport = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_action)) }

    if (confirmExport) AlertDialog(
        onDismissRequest = { confirmExport = false },
        title = { Text(stringResource(R.string.export_warn_title)) },
        text = { Text(stringResource(R.string.export_warn_body)) },
        confirmButton = {
            TextButton({
                confirmExport = false
                onApproveExport { create.launch("guarda-senhas.csv") }
            }) { Text(stringResource(R.string.next)) }
        },
        dismissButton = { TextButton({ confirmExport = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun AutofillSection() {
    val activity = checkNotNull(LocalActivity.current)
    val manager = remember { activity.getSystemService(AutofillManager::class.java) }
    var enabled by remember { mutableStateOf(manager.hasEnabledAutofillServices()) }
    LifecycleResumeEffect(Unit) {
        enabled = manager.hasEnabledAutofillServices()
        onPauseOrDispose { }
    }
    Text(stringResource(R.string.autofill_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.autofill_body))
    if (enabled) {
        Text(stringResource(R.string.autofill_on))
    } else {
        Button({
            activity.startActivity(
                Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, "package:${activity.packageName}".toUri()),
            )
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.autofill_enable)) }
    }
    Text(
        stringResource(R.string.autofill_chrome),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ImportPreviewScreen(plan: ImportPlan, message: Message?, onBack: () -> Unit, onConfirm: () -> Unit) =
    Page(stringResource(R.string.import_action), onBack) {
        Text(stringResource(R.string.import_new, plan.new.size), style = MaterialTheme.typography.titleMedium)
        if (plan.repeated > 0) Text(stringResource(R.string.import_repeated, plan.repeated))
        if (plan.withoutPassword > 0) Text(stringResource(R.string.import_without_password, plan.withoutPassword))
        Text(stringResource(R.string.import_keep))
        MessageText(message)
        Button(onConfirm, Modifier.fillMaxWidth(), enabled = plan.new.isNotEmpty()) {
            Text(stringResource(R.string.import_confirm))
        }
    }

@Composable
fun FileLeftScreen(state: Screen.FileLeft, message: Message?, onBack: () -> Unit, onDelete: () -> Unit) = Page(
    stringResource(if (state.exported) R.string.exported_title else R.string.imported_title, state.count), onBack,
) {
    if (state.deleted) {
        Text(stringResource(R.string.file_deleted))
        Button(onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
    } else {
        Warning(stringResource(if (state.exported) R.string.exported_body else R.string.imported_body))
        MessageText(message)
        Button(onDelete, Modifier.fillMaxWidth()) { Text(stringResource(R.string.file_delete)) }
        TextButton(onBack, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
    }
}
