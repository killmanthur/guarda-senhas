package br.app.guardasenhas.ui

import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.app.guardasenhas.AppViewModel
import br.app.guardasenhas.Message
import br.app.guardasenhas.R
import br.app.guardasenhas.Screen
import br.app.guardasenhas.leaks.LeakScan
import br.app.guardasenhas.pc.PcRequest

@Composable
fun App(model: AppViewModel, onLeave: () -> Unit = {}) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val message by model.message.collectAsStateWithLifecycle()
    val entries by model.entries.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val sync by model.sync.collectAsStateWithLifecycle()
    val pcs by model.pcs.collectAsStateWithLifecycle()
    val health by model.health.collectAsStateWithLifecycle()
    val scan by LeakScan.state.collectAsStateWithLifecycle()
    val consent by model.consent.collectAsStateWithLifecycle()
    val activity = checkNotNull(LocalActivity.current)

    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        model.consentAnswered(it.data)
    }
    LaunchedEffect(consent) {
        consent?.let {
            model.consentShown()
            google.launch(IntentSenderRequest.Builder(it).build())
        }
    }

    val canGoBack = when (screen) {
        is Screen.NewPassword, is Screen.ShowWords, is Screen.ConfirmWords, is Screen.EnterPassword, is Screen.EnterWords,
        is Screen.Restore, is Screen.DeleteFromDrive, Screen.ChangePassword, is Screen.Check, is Screen.OpenPc, is Screen.ChangeFromPc,
        is Screen.Details, is Screen.Edit, Screen.Settings, is Screen.ImportPreview, is Screen.FileLeft -> true
        else -> false
    }
    // No preenchimento, a edição é a primeira tela depois da digital: voltar dela é desistir.
    val back = if (model.request != null && screen is Screen.Edit) onLeave else model::back
    BackHandler(enabled = canGoBack, onBack = back)

    // Fora do key abaixo, para sobreviver à ida aos detalhes. Trancar o cofre esquece a busca.
    val list = remember(screen is Screen.Locked) { EntryListState() }

    // O mesmo para quem corrige uma senha por vez na tela de segurança.
    val healthList = remember(screen is Screen.Entries || screen is Screen.Locked) { EntryListState() }

    // key: cada tela começa com os campos limpos, mesmo que seja do mesmo tipo que a anterior.
    key(screen) {
        when (val current = screen) {
            Screen.Loading -> Unit
            Screen.Damaged -> DamagedScreen()
            Screen.Welcome -> WelcomeScreen(message, { model.findInDrive(activity) }) { withPassword, wordCount ->
                model.startCreation(activity, withPassword, wordCount)
            }
            is Screen.NewPassword -> NewPasswordScreen(current.wordCount != null, message, model::back) { password, again ->
                model.choosePassword(activity, current, password, again)
            }
            is Screen.ShowWords -> ShowWordsScreen(current.words, model::back) { model.confirmWords(current.words) }
            is Screen.ConfirmWords -> ConfirmWordsScreen(current.positions, message, model::back) {
                model.finishCreation(activity, current, it)
            }
            is Screen.Locked -> LockedScreen(
                current, message, { model.unlock(activity) }, { model.openPasswordEntry() }, { model.openWordEntry() },
            )
            is Screen.Restore -> RestoreScreen(
                current, message, model::back, { model.openPasswordEntry(current.vault) }, { model.openWordEntry(current.vault) },
            )
            is Screen.EnterPassword -> EnterPasswordScreen(message, model::back) {
                model.unlockWithPassword(activity, it, current.remote)
            }
            is Screen.EnterWords -> EnterWordsScreen(message, model::back) {
                model.unlockWithWords(activity, it, current.remote)
            }
            Screen.Entries -> EntriesScreen(
                entries, message, sync.state?.deletedElsewhere == true, health, list,
                { model.lock() }, { model.openEditor(null) }, { model.openDetails(it.id) }, model::openCheck, model::openSettings,
            )
            is Screen.Details -> entries?.find { it.id == current.id }?.let { entry ->
                DetailsScreen(entry, health, message, model::back, { model.openEditor(entry) }, { model.delete(entry) }) { ignore ->
                    if (ignore) model.ignoreAlerts(setOf(entry.id)) else model.restoreAlerts(setOf(entry.id))
                }
            }
            is Screen.Check -> HealthScreen(
                entries.orEmpty(), health, scan, message, healthList, model::back, model::checkAllLeaks,
                model::ignoreAlerts, model::restoreAlerts,
            ) { model.openDetails(it.id) }
            is Screen.Edit -> EditScreen(
                current.entry, current.isNew, model.created, message, back, model::keepDraft, model::save,
            )
            is Screen.Pick -> PickScreen(
                current, entries.orEmpty(), message, onLeave, model::createForRequest, model::pick,
            )
            Screen.Settings -> SettingsScreen(
                message, model::back, model::readImport, { then -> model.approveExport(activity, then) }, model::export,
            ) {
                HealthSection(model::openCheck)
                ChangePasswordSection(model.hasPassword, model::openChangePassword)
                SyncSection(sync, model::turnOnSync, model::turnOffSync, model::openDeleteFromDrive)
                PcSection(pcs, sync.state?.enabled == true, model::readPcCode, model::removePc)
            }
            is Screen.OpenPc -> OpenPcScreen(
                current.request, message, model::back, { model.approvePc(activity, current, it) }, { model.refusePc(current) },
            )
            is Screen.ChangeFromPc -> {
                val id = when (val request = current.request) {
                    is PcRequest.Save -> request.entry.id
                    is PcRequest.Delete -> request.entryId
                    is PcRequest.Open -> null
                }
                ChangeFromPcScreen(current.request, entries?.find { it.id == id }, message, model::back) {
                    model.answerPcChange(current.request, it)
                }
            }
            Screen.ChangePassword -> ChangePasswordScreen(model.hasWords, message, model::back) { password, again ->
                model.changePassword(activity, password, again)
            }
            is Screen.DeleteFromDrive -> DeleteFromDriveScreen(current, message, model::back) { model.deleteFromDrive(activity) }
            is Screen.ImportPreview -> ImportPreviewScreen(current.plan, message, model::back) { model.confirmImport(current) }
            is Screen.FileLeft -> FileLeftScreen(current, message, model::back) { model.deleteFile(current) }
        }
    }
    if (busy) Dialog(onDismissRequest = {}) { CircularProgressIndicator() }
}

/** Moldura das telas: barra no topo e conteúdo que rola e desvia do teclado. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title) },
            navigationIcon = { if (onBack != null) BackButton(onBack) },
            actions = actions,
        )
    },
) { padding ->
    Column(
        Modifier
            .fillMaxSize()
            .padding(padding)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun BackButton(onBack: () -> Unit) = IconButton(onBack) {
    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
}

@Composable
fun MessageText(message: Message?) {
    if (message == null) return
    val text = when (message) {
        is Message.Resource -> stringResource(message.id, *message.args)
        is Message.Text -> message.text
        Message.NoFingerprintEnrolled -> stringResource(R.string.bio_none_enrolled)
    }
    Text(text, color = MaterialTheme.colorScheme.error)
    if (message == Message.NoFingerprintEnrolled) {
        val activity = checkNotNull(LocalActivity.current)
        TextButton({
            activity.startActivity(
                Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                    Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                    BiometricManager.Authenticators.BIOMETRIC_STRONG,
                ),
            )
        }) { Text(stringResource(R.string.bio_open_settings)) }
    }
}
