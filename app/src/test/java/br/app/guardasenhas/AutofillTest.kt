package br.app.guardasenhas

import br.app.guardasenhas.autofill.FormField
import br.app.guardasenhas.autofill.LoginForm
import br.app.guardasenhas.autofill.Requester
import br.app.guardasenhas.autofill.hostOf
import br.app.guardasenhas.autofill.sameSite
import br.app.guardasenhas.crypto.PasswordGenerator
import br.app.guardasenhas.vault.AppLink
import br.app.guardasenhas.vault.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import br.app.guardasenhas.autofill.webAddress
import org.junit.Test

class AutofillTest {
    private fun entry(site: String) =
        Entry(id = "1", title = "t", site = site, username = "u", password = "p", notes = "", createdAt = 0, updatedAt = 0)

    private fun form(vararg fields: FormField<String>) = LoginForm.find(fields.toList())

    @Test
    fun findsLoginFields() {
        val native = form(
            FormField("nome", inputType = 0x1),
            FormField("senha", inputType = 0x81 or 0x80000),
        )!!
        assertEquals("nome", native.username?.id)
        assertEquals("senha", native.password?.id)

        val web = form(
            FormField("busca", htmlType = "search", domain = "a.com"),
            FormField("email", htmlType = "email", domain = "a.com"),
            FormField("apelido", htmlType = "text", domain = "a.com"),
            FormField("senha", htmlType = "password", domain = "a.com"),
        )!!
        assertEquals("email", web.username?.id)
        assertEquals("a.com", web.domain)
    }

    @Test
    fun ignoresWhatIsNotLogin() {
        assertNull(form(FormField("q", htmlType = "search"), FormField("comentario", inputType = 0x1)))
        assertNull(form(FormField("codigo", hints = listOf("one-time-code"), inputType = 0x12)))
        assertNull(form(FormField("cartao", hints = listOf("cc-csc"), htmlType = "password")))
        // Só um e-mail, como em uma newsletter.
        assertNull(form(FormField("email", htmlType = "email")))
        assertEquals("u", form(FormField("u", hints = listOf("username webauthn"), htmlType = "email"))!!.username?.id)
    }

    @Test
    fun neverFillsNewPassword() {
        val signUp = form(
            FormField("u", hints = listOf("username")),
            FormField("nova", hints = listOf("new-password"), htmlType = "password"),
        )!!
        assertNull(signUp.password)
        assertEquals("nova", signUp.newPassword?.id)
    }

    @Test
    fun createsPasswordsOnlyWhereTheyBelong() {
        fun ids(vararg fields: FormField<String>) = form(*fields)!!.toCreate.map { it.id }
        fun new(id: String, domain: String = "a.com") =
            FormField(id, hints = listOf("new-password"), htmlType = "password", domain = domain)
        fun plain(id: String) = FormField(id, htmlType = "password", domain = "a.com")

        // O "repita a senha" recebe a mesma; o quadro de outro site, nada.
        assertEquals(listOf("nova", "repita"), ids(new("nova"), new("repita"), new("anuncio", "b.com")))
        assertEquals(listOf("senha", "repita"), ids(plain("senha"), plain("repita")))
        // Troca de senha: a atual não pode ser trocada pela nova.
        assertEquals(emptyList<String>(), ids(plain("atual"), new("nova")))
    }

    @Test
    fun generatedPasswordsHaveEveryKindOfCharacter() {
        val passwords = List(500) { PasswordGenerator.generate() }
        assertEquals(500, passwords.toSet().size)
        for (password in passwords) {
            assertEquals(PasswordGenerator.LENGTH, password.length)
            assertTrue(password.any { it.isLowerCase() } && password.any { it.isUpperCase() })
            assertTrue(password.any { it.isDigit() } && password.any { !it.isLetterOrDigit() })
        }
    }

    @Test
    fun doesNotMixSites() {
        val mixed = form(
            FormField("anuncio", htmlType = "email", domain = "anuncio.com"),
            FormField("senha", htmlType = "password", domain = "banco.com"),
        )!!
        assertNull(mixed.username)
        assertEquals("banco.com", mixed.domain)
    }

    @Test
    fun comparesSites() {
        assertEquals("exemplo.com", hostOf("https://www.Exemplo.com:443/login?a=b"))
        assertEquals("exemplo.com", hostOf("exemplo.com"))
        assertEquals("xn--caf-dma.com", hostOf("https://café.com/"))
        assertNull(hostOf(""))

        assertTrue(sameSite("https://www.exemplo.com/login", "exemplo.com"))
        assertTrue(sameSite("exemplo.com", "conta.exemplo.com"))
        assertFalse(sameSite("conta.exemplo.com", "exemplo.com"))
        assertFalse(sameSite("exemplo.com", "exemplo.com.golpe.net"))
        assertFalse(sameSite("exemplo.com", "falsoexemplo.com"))
        assertFalse(sameSite("https://exemplo.com@golpe.net/", "exemplo.com"))
        assertFalse(sameSite("com", "exemplo.com"))
        assertFalse(sameSite("", "exemplo.com"))
        assertFalse(sameSite("android://abc@com.exemplo/", "com.exemplo"))
    }

    @Test
    fun trustsOnlyConfirmedRequesters() {
        fun app(host: String?, trusted: Boolean, certificate: String = "certo") =
            Requester("com.exemplo", "Exemplo", setOf(certificate), host, trusted)

        val site = entry("exemplo.com")
        assertTrue(app("exemplo.com", trusted = true).matches(site, emptyList()))
        // Um app qualquer dizendo que mostra exemplo.com.
        assertFalse(app("exemplo.com", trusted = false).matches(site, emptyList()))

        val fromChrome = entry("android://certo@com.exemplo/")
        assertTrue(app(null, false).matches(fromChrome, emptyList()))
        assertFalse(app(null, false, certificate = "outro").matches(fromChrome, emptyList()))

        val links = listOf(AppLink("1", "com.exemplo", "certo"))
        assertTrue(app(null, false).matches(site, links))
        assertFalse(app(null, false, certificate = "outro").matches(site, links))
        assertFalse(app("golpe.net", trusted = false).matches(site, links))
    }

    @Test
    fun opensOnlyWebAddresses() {
        assertEquals("https://exemplo.com/entrar", webAddress(" exemplo.com/entrar "))
        assertEquals("http://exemplo.com", webAddress("http://exemplo.com"))
        listOf("", "meu banco", "android://cert@com.exemplo/", "javascript://exemplo.com/", "intent://exemplo.com", "file:///sdcard/a.html")
            .forEach { assertNull(it, webAddress(it)) }
    }
}
