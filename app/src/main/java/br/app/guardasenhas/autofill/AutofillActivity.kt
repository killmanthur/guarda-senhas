package br.app.guardasenhas.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import androidx.activity.compose.setContent
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import br.app.guardasenhas.VaultActivity
import br.app.guardasenhas.ui.App
import br.app.guardasenhas.ui.AppTheme
import br.app.guardasenhas.ui.Overlay
import br.app.guardasenhas.vault.Entry
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

sealed interface AutofillRequest {
    val requester: Requester

    /** [create]: a pessoa pediu uma senha nova. */
    class Fill(override val requester: Requester, val create: Boolean) : AutofillRequest
    class Save(override val requester: Requester, val username: String, val password: String) : AutofillRequest
}

/** Abre o cofre sobre o app que pediu a senha, e devolve só a senha escolhida. */
class AutofillActivity : VaultActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (model.request == null) model.request = readRequest() ?: return finish()
        lifecycleScope.launch {
            val entry = model.outcome.filterNotNull().first()
            if (model.request is AutofillRequest.Fill) returnEntry(entry)
            finish()
        }
        setContent { AppTheme { Overlay(model) { App(model, onLeave = ::finish) } } }
    }

    private fun readRequest(): AutofillRequest? {
        val requester = requester(
            this, intent.getStringExtra(PACKAGE) ?: return null, intent.getStringExtra(HOST), intent.getStringExtra(SCHEME),
        )
        val saveToken = intent.getStringExtra(SAVE) ?: return AutofillRequest.Fill(
            requester, intent.getBooleanExtra(CREATE, false),
        )
        val (_, username, password) = pendingSave?.takeIf { it.token == saveToken } ?: return null
        pendingSave = null
        return AutofillRequest.Save(requester, username, password)
    }

    @Suppress("DEPRECATION") // Vale para a resposta autenticada; o substituto só existe no Android 13+.
    private fun returnEntry(entry: Entry) {
        val dataset = Dataset.Builder()
        // Vazio, apagaria o que a pessoa já digitou.
        if (entry.username.isNotEmpty()) id(USERNAME)?.let { dataset.setValue(it, AutofillValue.forText(entry.username)) }
        val passwords = if (model.created) {
            IntentCompat.getParcelableArrayListExtra(intent, NEW_PASSWORDS, AutofillId::class.java).orEmpty()
        } else {
            listOfNotNull(id(PASSWORD))
        }
        passwords.forEach { dataset.setValue(it, AutofillValue.forText(entry.password)) }
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build()))
    }

    private fun id(extra: String) = IntentCompat.getParcelableExtra(intent, extra, AutofillId::class.java)

    private data class PendingSave(val token: String, val username: String, val password: String)

    companion object {
        private const val PACKAGE = "package"
        private const val HOST = "host"
        private const val SCHEME = "scheme"
        private const val USERNAME = "username"
        private const val PASSWORD = "password"
        private const val NEW_PASSWORDS = "new_passwords"
        private const val CREATE = "create"
        private const val SAVE = "save"
        private val requestCodes = AtomicInteger()

        /** A senha a guardar espera aqui, na memória do app, e não no Intent, que passa pelo sistema. */
        private var pendingSave: PendingSave? = null

        fun fillIntent(
            context: Context, packageName: String, host: String?, scheme: String?, username: AutofillId?, password: AutofillId?,
            newPasswords: List<AutofillId>, create: Boolean,
        ): IntentSender = sender(
            context,
            intent(context, packageName, host, scheme).putExtra(USERNAME, username).putExtra(PASSWORD, password)
                .putParcelableArrayListExtra(NEW_PASSWORDS, ArrayList(newPasswords))
                .putExtra(CREATE, create),
        )

        fun saveIntent(
            context: Context, packageName: String, host: String?, scheme: String?, username: String, password: String,
        ): Intent {
            val token = UUID.randomUUID().toString()
            pendingSave = PendingSave(token, username, password)
            return intent(context, packageName, host, scheme).putExtra(SAVE, token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        private fun intent(context: Context, packageName: String, host: String?, scheme: String?) =
            Intent(context, AutofillActivity::class.java)
                .putExtra(PACKAGE, packageName).putExtra(HOST, host).putExtra(SCHEME, scheme)

        private fun sender(context: Context, intent: Intent): IntentSender = PendingIntent.getActivity(
            context, requestCodes.incrementAndGet(), intent, PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ).intentSender
    }
}
