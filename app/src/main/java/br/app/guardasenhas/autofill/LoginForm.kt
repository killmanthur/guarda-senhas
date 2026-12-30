package br.app.guardasenhas.autofill

/** Um campo da tela de outro app, já sem os tipos do Android, para a escolha poder ser testada no computador. */
class FormField<T>(
    val id: T,
    /** Dicas do app e, no navegador, os termos do atributo autocomplete. */
    val hints: List<String> = emptyList(),
    val htmlType: String? = null,
    /** Nome técnico do campo (id ou name). */
    val name: String = "",
    val inputType: Int = 0,
    /** Site a que o campo pertence. Um quadro (iframe) de outro site tem o próprio. */
    val domain: String? = null,
    val value: String? = null,
) {
    enum class Kind { USERNAME, PASSWORD, NEW_PASSWORD, TEXT, OTHER }

    private val terms = hints.flatMap { it.lowercase().split(' ') }

    /** Só classe e variação; o resto são opções, como "sem sugestões". */
    private val variation = inputType and 0xFFF

    /** O app ou site disse com todas as letras que é um usuário: vale mesmo sem campo de senha na tela. */
    val isExplicitUsername = terms.any { it == "username" || it == "newusername" }

    val kind: Kind = when {
        terms.any { it == "one-time-code" || it.startsWith("cc-") || it.startsWith("creditcard") || "otp" in it } -> Kind.OTHER
        terms.any { it == "new-password" || it == "newpassword" } -> Kind.NEW_PASSWORD
        terms.any { it == "password" || it == "current-password" } || htmlType == "password" -> Kind.PASSWORD
        isExplicitUsername || terms.any { it.startsWith("email") } || htmlType == "email" -> Kind.USERNAME
        htmlType != null && htmlType !in setOf("text", "tel") -> Kind.OTHER
        variation in PASSWORD_TYPES -> Kind.PASSWORD
        variation in EMAIL_TYPES || USERNAME_NAME.containsMatchIn(name) -> Kind.USERNAME
        htmlType != null || inputType and CLASS_MASK == CLASS_TEXT -> Kind.TEXT
        else -> Kind.OTHER
    }

    private companion object {
        // Valores de android.text.InputType: classe nos 4 bits baixos, variação nos seguintes.
        const val CLASS_MASK = 0xF
        const val CLASS_TEXT = 0x1
        val PASSWORD_TYPES = setOf(0x81, 0x91, 0xE1, 0x12)
        val EMAIL_TYPES = setOf(0x21, 0xD1)
        val USERNAME_NAME = Regex("user|login|e-?mail|usuario|cpf", RegexOption.IGNORE_CASE)
    }
}

/** O que há para preencher ou guardar em uma tela. */
class LoginForm<T>(
    val username: FormField<T>?,
    val password: FormField<T>?,
    /** Cadastro ou troca de senha: serve para guardar, nunca para preencher com a senha antiga. */
    val newPassword: FormField<T>?,
    /** Onde vai uma senha recém-criada: a senha e, se houver, o "repita a senha". */
    val toCreate: List<FormField<T>> = emptyList(),
) {
    val domain: String? get() = (password ?: newPassword ?: username)?.domain

    companion object {
        /** Nulo se a tela não parece de login. */
        fun <T> find(fields: List<FormField<T>>): LoginForm<T>? {
            val password = fields.find { it.kind == FormField.Kind.PASSWORD }
            val newPassword = fields.find { it.kind == FormField.Kind.NEW_PASSWORD }
            val anchor = password ?: newPassword
                ?: return fields.find { it.isExplicitUsername }?.let { LoginForm(it, null, null) }

            // Só campos do mesmo site que a senha: um anúncio embutido não pode receber o usuário.
            val before = fields.takeWhile { it !== anchor }.filter { it.domain == anchor.domain }
            val username = before.findLast { it.kind == FormField.Kind.USERNAME }
                ?: before.findLast { it.kind == FormField.Kind.TEXT }
            val sameSite = fields.filter { it.domain == anchor.domain }
            // Com a senha atual e a nova na tela, é uma troca: criar outra conta só confundiria.
            val toCreate = sameSite.filter { it.kind == FormField.Kind.NEW_PASSWORD }.takeIf { password == null }
                ?: sameSite.filter { it.kind == FormField.Kind.PASSWORD }.takeIf { newPassword == null }
            return LoginForm(username, password, newPassword?.takeIf { it.domain == anchor.domain }, toCreate.orEmpty())
        }
    }
}
