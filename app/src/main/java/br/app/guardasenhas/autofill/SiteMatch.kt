package br.app.guardasenhas.autofill

import br.app.guardasenhas.vault.AppLink
import br.app.guardasenhas.vault.Entry
import java.net.IDN
import java.net.URI

/** Quem está pedindo a senha. */
class Requester(
    val packageName: String,
    /** Nome do app, para mostrar à pessoa. */
    val label: String,
    /** SHA-512 dos certificados que assinam o app, em base64, como nas senhas de app exportadas pelo Chrome. */
    val certificates: Set<String>,
    /** Endereço que o app diz estar mostrando; nulo se for uma tela do próprio app. */
    val host: String?,
    /** O endereço veio de um navegador conhecido e de uma página https. Qualquer app pode declarar um endereço falso. */
    val hostIsTrusted: Boolean,
) {
    fun matches(entry: Entry, links: List<AppLink>): Boolean = when {
        host != null -> hostIsTrusted && sameSite(entry.site, host)
        else -> isAppAddress(entry.site) || links.any {
            it.entryId == entry.id && it.packageName == packageName && it.certificate in certificates
        }
    }

    /** android://certificado@pacote/, o formato do Chrome para senhas de aplicativos. */
    private fun isAppAddress(site: String): Boolean {
        val match = APP_ADDRESS.matchEntire(site) ?: return false
        val (certificate, name) = match.destructured
        return name == packageName && certificate in certificates
    }
}

private val APP_ADDRESS = Regex("android://([^@]+)@([^/]+)/?")

/** Nome do pacote, se o endereço for de uma senha de aplicativo. */
fun appPackageOf(site: String): String? = APP_ADDRESS.matchEntire(site)?.groupValues?.get(2)

fun withScheme(site: String): String = if (site.isEmpty() || "://" in site) site else "https://$site"

/** O endereço para abrir no navegador. Nulo se for de um app ou não parecer um site. */
fun webAddress(site: String): String? {
    val address = withScheme(site.trim())
    val isWeb = address.startsWith("https://", ignoreCase = true) || address.startsWith("http://", ignoreCase = true)
    return address.takeIf { isWeb && hostOf(it)?.contains('.') == true }
}

fun hostOf(site: String): String? = try {
    // Sem URI.getHost: ele devolve nulo para endereços com acento ou sublinhado.
    val authority = URI(withScheme(site.trim()).substringBefore('?').substringBefore('#').replace(" ", "%20")).rawAuthority
    authority?.substringAfterLast('@')?.substringBefore(':')
        ?.let { IDN.toASCII(it).lowercase().trimEnd('.').removePrefix("www.") }
        ?.ifEmpty { null }
} catch (_: Exception) {
    null
}

/**
 * O próprio endereço salvo ou um subdomínio dele. O contrário não vale: uma senha de conta.exemplo.com não é
 * oferecida em exemplo.com nem em outro.exemplo.com, que podem ser de outra pessoa (como em blogs hospedados).
 */
fun sameSite(savedSite: String, host: String): Boolean {
    if (appPackageOf(savedSite) != null) return false
    val saved = hostOf(savedSite) ?: return false
    val page = hostOf(host) ?: return false
    return page == saved || ('.' in saved && page.endsWith(".$saved"))
}
