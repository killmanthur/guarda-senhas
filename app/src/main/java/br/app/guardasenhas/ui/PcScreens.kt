package br.app.guardasenhas.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.pc.PC_TRUST_DAYS
import br.app.guardasenhas.pc.PcRequest
import br.app.guardasenhas.vault.Entry
import br.app.guardasenhas.vault.Pc
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
fun PcSection(pcs: List<Pc>, syncOn: Boolean, onScanned: (String) -> Unit, onRemove: (Pc) -> Unit) {
    val hint = stringResource(R.string.pc_scan_hint)
    val scan = rememberLauncherForActivityResult(ScanContract()) { result -> result.contents?.let(onScanned) }
    var removing by remember { mutableStateOf<Pc?>(null) }
    Section(R.drawable.ic_pc, stringResource(R.string.pc_title), stringResource(R.string.pc_body, PC_TRUST_DAYS)) {
        for (pc in pcs) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(pc.name)
                Muted(
                    if (pc.vaultKey == null) stringResource(R.string.pc_expired)
                    else stringResource(
                        R.string.pc_until,
                        DateUtils.formatDateTime(LocalContext.current, pc.expiresAt, DateUtils.FORMAT_SHOW_DATE),
                    ),
                )
            }
            TextButton({ removing = pc }) { Text(stringResource(R.string.pc_remove)) }
        }
        if (syncOn) AppButton(
            stringResource(R.string.pc_connect),
            {
                scan.launch(
                    ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)
                        .setOrientationLocked(false).setPrompt(hint),
                )
            },
        ) else Muted(stringResource(R.string.pc_needs_sync))
    }
    removing?.let { pc ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.pc_remove_title, pc.name)) },
            text = { Text(stringResource(R.string.pc_remove_body)) },
            confirmButton = {
                TextButton({
                    removing = null
                    onRemove(pc)
                }) { Text(stringResource(R.string.pc_remove)) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** A pessoa digita aqui o número que está na tela do PC: um pedido de outro lugar não tem como mostrá-lo a ela. */
@Composable
fun OpenPcScreen(
    request: PcRequest.Open, message: Message?, onBack: () -> Unit, onApprove: (String) -> Unit, onRefuse: () -> Unit,
) = Page("", onBack) {
    var typed by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Icon(painterResource(R.drawable.ic_pc), null, Modifier.size(40.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            stringResource(R.string.pc_open_title, request.name),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
        )
        Muted(stringResource(R.string.pc_open_body))
        OutlinedTextField(
            typed, { typed = it.filter { digit -> digit in '0'..'9' }.take(request.number.length) },
            Modifier.width(160.dp).focusRequester(field),
            textStyle = MaterialTheme.typography.displaySmall.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true,
        )
        MessageText(message)
        val ready = typed.length == request.number.length
        Surface(
            { onApprove(typed) }, Modifier.size(112.dp).alpha(if (ready) 1f else 0.4f), enabled = ready, shape = CircleShape,
            contentColor = MaterialTheme.colorScheme.primary,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_fingerprint), stringResource(R.string.pc_approve), Modifier.size(56.dp))
            }
        }
        Muted(stringResource(R.string.pc_open_trust, PC_TRUST_DAYS))
    }
    AppButton(stringResource(R.string.pc_refuse), onRefuse, kind = ButtonKind.DANGER)
}

/** [current]: a senha como está no celular; nula se ela é nova ou não existe mais. */
@Composable
fun ChangeFromPcScreen(
    request: PcRequest, current: Entry?, message: Message?, onBack: () -> Unit, onAnswer: (Boolean) -> Unit,
) {
    val deleting = request is PcRequest.Delete
    val pcName = when (request) {
        is PcRequest.Save -> request.pcName
        is PcRequest.Delete -> request.pcName
        is PcRequest.Open -> request.name
    }
    val title = when {
        deleting -> R.string.pc_wants_delete
        current == null -> R.string.pc_wants_add
        else -> R.string.pc_wants_edit
    }
    Page("", onBack) {
        Text(stringResource(title, pcName), style = MaterialTheme.typography.titleLarge)
        val shown = (request as? PcRequest.Save)?.entry ?: current
        if (shown == null) Text(stringResource(R.string.pc_already_deleted)) else Panel {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                IconTile(iconOf(shown))
                Column {
                    Text((current ?: shown).title, style = MaterialTheme.typography.titleMedium)
                    Muted((current ?: shown).username)
                }
            }
            if (!deleting) {
                Change(R.string.field_title, current?.title, shown.title)
                Change(R.string.field_site, current?.site, shown.site)
                Change(R.string.field_username, current?.username, shown.username)
                // A senha em si fica de fora: alguém pode estar olhando.
                if (current?.password != shown.password) Muted(stringResource(R.string.pc_new_password))
                if (current?.notes.orEmpty() != shown.notes) Change(R.string.field_notes, current?.notes, shown.notes)
            }
        }
        MessageText(message)
        AppButton(
            stringResource(if (deleting) R.string.delete else R.string.pc_approve), { onAnswer(true) },
            kind = if (deleting) ButtonKind.DANGER else ButtonKind.MAIN,
        )
        AppButton(stringResource(R.string.pc_refuse), { onAnswer(false) }, kind = ButtonKind.SECONDARY)
    }
}

@Composable
private fun Change(label: Int, old: String?, new: String) {
    if (old.orEmpty() == new) return
    Column {
        Muted(stringResource(label))
        Text(new.ifEmpty { "—" })
    }
}
