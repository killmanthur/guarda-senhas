package br.app.guardasenhas.autofill

import android.app.assist.AssistStructure
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillContext
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import br.app.guardasenhas.R
import br.app.guardasenhas.vault.Vault

/**
 * Responde quando outro app mostra uma tela de login. Nunca abre o cofre: só oferece um botão "Guarda Senhas",
 * que leva à digital. Assim, a tela de bloqueio do cofre vale também aqui, e nada vaza na sugestão.
 */
class GuardaAutofillService : AutofillService() {

    @Suppress("DEPRECATION") // Os substitutos do RemoteViews direto só existem no Android 13+.
    override fun onFillRequest(request: FillRequest, cancel: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.last().structure
        val form = LoginForm.find(fields(structure))
        if (form == null || ignores(structure) || Vault(this).status() != Vault.Status.READY) {
            return callback.onSuccess(null)
        }

        val response = FillResponse.Builder()
        val fillable = listOfNotNull(form.username, form.password).map { it.id }
        // Em um cadastro (senha nova sem senha atual), não há o que preencher.
        val offersFill = form.password != null || form.newPassword == null
        if (offersFill && fillable.isNotEmpty()) {
            val label = RemoteViews(packageName, R.layout.autofill_suggestion)
            val intent = fillIntent(structure, form, create = false)
            val dataset = Dataset.Builder(label).setAuthentication(intent)
            fillable.forEach { dataset.setValue(it, null) }
            response.addDataset(dataset.build())
        }

        if (!offersFill && form.toCreate.isNotEmpty()) {
            val label = RemoteViews(packageName, R.layout.autofill_suggestion)
            label.setTextViewText(R.id.action, getString(R.string.autofill_create))
            val dataset = Dataset.Builder(label).setAuthentication(fillIntent(structure, form, create = true))
            form.toCreate.forEach { dataset.setValue(it.id, null) }
            response.addDataset(dataset.build())
        }

        val toSave = form.newPassword ?: form.password
        if (toSave != null) {
            val save = SaveInfo.Builder(
                SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME, arrayOf(toSave.id),
            )
            form.username?.let { save.setOptionalIds(arrayOf(it.id)) }
            // Páginas trocam o formulário sem fechar a tela: sumir com os campos já conta como envio.
            save.setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
            response.setSaveInfo(save.build())
        } else if (!offersFill || fillable.isEmpty()) {
            return callback.onSuccess(null)
        }
        callback.onSuccess(response.build())
    }

    private fun fillIntent(structure: AssistStructure, form: LoginForm<AutofillId>, create: Boolean) = AutofillActivity.fillIntent(
        this, structure.activityComponent.packageName, form.domain, schemeOf(structure),
        form.username?.id, form.password?.id, form.toCreate.map { it.id }, create,
    )

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val structure = request.fillContexts.last().structure
        val form = LoginForm.find(fields(structure))
        val password = (form?.newPassword ?: form?.password)?.value
        if (form == null || password.isNullOrEmpty()) return callback.onSuccess()

        // Login em duas telas: o usuário ficou na anterior.
        val username = form.username?.value?.ifEmpty { null } ?: earlierUsername(request.fillContexts, form.domain)
        val intent = AutofillActivity.saveIntent(
            this, structure.activityComponent.packageName, form.domain, schemeOf(structure), username.orEmpty(), password,
        )
        // Abrir daqui, antes de responder: o Android só deixa o serviço abrir telas enquanto está ligado a ele. O
        // caminho oficial, callback.onSuccess(intentSender), é bloqueado no Android 14 se o outro app for recente.
        startActivity(intent)
        callback.onSuccess()
    }

    private fun earlierUsername(contexts: List<FillContext>, domain: String?): String? =
        contexts.dropLast(1).asReversed().firstNotNullOfOrNull { context ->
            LoginForm.find(fields(context.structure))?.username?.takeIf { it.domain == domain }?.value?.ifEmpty { null }
        }

    private fun ignores(structure: AssistStructure) = structure.activityComponent.packageName == packageName

    /** "http" se qualquer parte da tela veio sem https. */
    private fun schemeOf(structure: AssistStructure): String? {
        fun schemes(node: AssistStructure.ViewNode): List<String> =
            listOfNotNull(node.webScheme) + (0 until node.childCount).flatMap { schemes(node.getChildAt(it)) }
        val all = nodes(structure).flatMap(::schemes)
        return if ("http" in all) "http" else all.firstOrNull()
    }
}

private fun nodes(structure: AssistStructure) =
    (0 until structure.windowNodeCount).map { structure.getWindowNodeAt(it).rootViewNode }

/** Os campos de texto visíveis, na ordem da tela. */
fun fields(structure: AssistStructure): List<FormField<AutofillId>> = buildList {
    fun visit(node: AssistStructure.ViewNode, parentDomain: String?) {
        val domain = node.webDomain?.ifEmpty { null } ?: parentDomain
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && node.visibility == View.VISIBLE) {
            val html = node.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to it.second.orEmpty() }
            add(
                FormField(
                    id = id,
                    hints = node.autofillHints.orEmpty().toList() + listOfNotNull(html["autocomplete"]),
                    htmlType = if (node.htmlInfo?.tag == "input") html["type"]?.lowercase() ?: "text" else null,
                    name = listOfNotNull(node.idEntry, html["name"], html["id"]).joinToString(" "),
                    inputType = node.inputType,
                    domain = domain,
                    value = node.autofillValue?.takeIf { it.isText }?.textValue?.toString(),
                ),
            )
        }
        for (i in 0 until node.childCount) visit(node.getChildAt(i), domain)
    }
    nodes(structure).forEach { visit(it, null) }
}
