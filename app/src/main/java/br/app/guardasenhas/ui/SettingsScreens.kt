package br.app.guardasenhas.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    security: @Composable () -> Unit,
) = Page(stringResource(R.string.settings), onBack) {
    MessageText(message)
    AutofillSection()
    security()

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) onImport(it) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), onExport)
    var confirmExport by remember { mutableStateOf(false) }

    Section(R.drawable.ic_file, stringResource(R.string.csv_title), stringResource(R.string.import_body)) {
        // Cada app de arquivos dá um tipo diferente ao mesmo CSV; o conteúdo é conferido depois.
        AppButton(stringResource(R.string.import_action), { open.launch(arrayOf("*/*")) })
        AppButton(stringResource(R.string.export_action), { confirmExport = true }, kind = ButtonKind.SECONDARY)
    }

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
fun ChangePasswordSection(hasPassword: Boolean, onChange: () -> Unit) =
    Section(R.drawable.ic_key, stringResource(R.string.master_password), stringResource(R.string.change_password_body)) {
        AppButton(stringResource(if (hasPassword) R.string.change_password else R.string.new_password_title), onChange)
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
    Section(R.drawable.ic_autofill, stringResource(R.string.autofill_title), stringResource(R.string.autofill_body)) {
        if (enabled) {
            Text(stringResource(R.string.autofill_on), color = MaterialTheme.colorScheme.primary)
        } else {
            AppButton(stringResource(R.string.autofill_enable), {
                activity.startActivity(
                    Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, "package:${activity.packageName}".toUri()),
                )
            })
        }
        Muted(stringResource(R.string.autofill_chrome))
    }
}

@Composable
fun ImportPreviewScreen(plan: ImportPlan, message: Message?, onBack: () -> Unit, onConfirm: () -> Unit) =
    Page(stringResource(R.string.import_action), onBack) {
        Text(stringResource(R.string.import_new, plan.new.size), style = MaterialTheme.typography.titleMedium)
        if (plan.repeated > 0) Text(stringResource(R.string.import_repeated, plan.repeated))
        if (plan.withoutPassword > 0) Text(stringResource(R.string.import_without_password, plan.withoutPassword))
        Text(stringResource(R.string.import_keep))
        MessageText(message)
        AppButton(stringResource(R.string.import_confirm), onConfirm, enabled = plan.new.isNotEmpty())
    }

@Composable
fun FileLeftScreen(state: Screen.FileLeft, message: Message?, onBack: () -> Unit, onDelete: () -> Unit) = Page(
    stringResource(if (state.exported) R.string.exported_title else R.string.imported_title, state.count), onBack,
) {
    if (state.deleted) {
        Text(stringResource(R.string.file_deleted))
        AppButton(stringResource(R.string.done), onBack)
    } else {
        Warning(stringResource(if (state.exported) R.string.exported_body else R.string.imported_body))
        MessageText(message)
        AppButton(stringResource(R.string.file_delete), onDelete, kind = ButtonKind.DANGER, icon = R.drawable.ic_delete)
        AppButton(stringResource(R.string.done), onBack, kind = ButtonKind.SECONDARY)
    }
}
