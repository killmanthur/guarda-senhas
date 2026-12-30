package br.app.guardasenhas.sync

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** O Google Play Services recusou, não existe ou não respondeu. [code] é o do Google; 10 indica app sem cadastro no Google Cloud. */
class GoogleException(val code: Int, private val detail: String? = null) : Exception("Google respondeu $code") {
    /** Para mostrar na tela: o código sozinho costuma ser vago demais para achar a causa. */
    val summary get() = if (detail.isNullOrBlank()) "$code" else "$code: $detail"
}

/** Pede ao Google acesso à pasta escondida deste app, e a nada mais do Drive da pessoa. */
class GoogleAccess(private val context: Context) {
    sealed interface Answer {
        class Token(val value: String) : Answer

        /** A pessoa precisa escolher a conta e autorizar nesta tela do Google. */
        class Ask(val screen: IntentSender) : Answer
    }

    private val client = Identity.getAuthorizationClient(context)

    suspend fun request(): Answer = translate({ "1" }) {
        // Sem o Play Services, o pedido abaixo ficaria sem resposta.
        val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        if (status != ConnectionResult.SUCCESS) throw GoogleException(status)
        val result = client.authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()).await()
        val screen = result.pendingIntent
        if (screen != null) Answer.Ask(screen.intentSender) else Answer.Token(tokenOf(result))
    }

    /** Lê a resposta da tela do Google. Nulo se a pessoa desistiu. */
    suspend fun read(answer: Intent?): String? =
        if (answer == null) null else translate({
            // Sem nenhum dado, o erro não veio do Google: a tela dele fechou sem responder.
            "2 " + answer.extras?.keySet().orEmpty().map { it.substringAfterLast('.') }
        }) { tokenOf(client.getAuthorizationResultFromIntent(answer)) }

    /** O Drive recusou o acesso guardado: o próximo pedido busca outro. */
    suspend fun forget(token: String) {
        translate({ "3" }) { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }

    private fun tokenOf(result: AuthorizationResult) = checkNotNull(result.accessToken)

    /** [step] diz em que etapa falhou: 1, pedir o acesso; 2, a resposta da tela do Google; 3, esquecer um acesso vencido. */
    private suspend fun <T> translate(step: () -> String, block: suspend () -> T): T = try {
        withTimeout(TIMEOUT_MILLIS) { block() }
    } catch (e: ApiException) {
        throw GoogleException(e.statusCode, "${step()} ${e.status.statusMessage.orEmpty()}".trim())
    } catch (_: TimeoutCancellationException) {
        throw GoogleException(CommonStatusCodes.TIMEOUT)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 30_000L
        const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    }
}
