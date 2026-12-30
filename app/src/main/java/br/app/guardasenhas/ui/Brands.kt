package br.app.guardasenhas.ui

import br.app.guardasenhas.R
import br.app.guardasenhas.autofill.appPackageOf
import br.app.guardasenhas.autofill.hostOf
import br.app.guardasenhas.vault.Entry

private val ICONS = mapOf(
    "airbnb" to R.drawable.ic_brand_airbnb,
    "amazon" to R.drawable.ic_brand_amazon,
    "apple" to R.drawable.ic_brand_apple,
    "chatgpt" to R.drawable.ic_brand_openai,
    "discord" to R.drawable.ic_brand_discord,
    "dropbox" to R.drawable.ic_brand_dropbox,
    "facebook" to R.drawable.ic_brand_facebook,
    "figma" to R.drawable.ic_brand_figma,
    "github" to R.drawable.ic_brand_github,
    "gitlab" to R.drawable.ic_brand_gitlab,
    "google" to R.drawable.ic_brand_google,
    "icloud" to R.drawable.ic_brand_apple,
    "instagram" to R.drawable.ic_brand_instagram,
    "linkedin" to R.drawable.ic_brand_linkedin,
    "live" to R.drawable.ic_brand_windows,
    "microsoft" to R.drawable.ic_brand_windows,
    "netflix" to R.drawable.ic_brand_netflix,
    "notion" to R.drawable.ic_brand_notion,
    "openai" to R.drawable.ic_brand_openai,
    "paypal" to R.drawable.ic_brand_paypal,
    "pinterest" to R.drawable.ic_brand_pinterest,
    "reddit" to R.drawable.ic_brand_reddit,
    "slack" to R.drawable.ic_brand_slack,
    "snapchat" to R.drawable.ic_brand_snapchat,
    "spotify" to R.drawable.ic_brand_spotify,
    "steampowered" to R.drawable.ic_brand_steam,
    "telegram" to R.drawable.ic_brand_telegram,
    "tiktok" to R.drawable.ic_brand_tiktok,
    "twitch" to R.drawable.ic_brand_twitch,
    "twitter" to R.drawable.ic_brand_x,
    "uber" to R.drawable.ic_brand_uber,
    "whatsapp" to R.drawable.ic_brand_whatsapp,
    "wordpress" to R.drawable.ic_brand_wordpress,
    "x" to R.drawable.ic_brand_x,
    "youtube" to R.drawable.ic_brand_youtube,
    "zoom" to R.drawable.ic_brand_zoom,
)

/** Os desenhos vêm no app: buscá-los na internet contaria a alguém quais contas a pessoa tem. */
fun iconOf(entry: Entry): Int = ICONS[brandOf(entry.site, entry.title)]
    ?: if (appPackageOf(entry.site) != null) R.drawable.ic_app else R.drawable.ic_site

/**
 * O nome que identifica o dono do endereço: "github" em gist.github.com, mas não em github.golpe.com. O título, que
 * a pessoa escreve, só vale sem endereço.
 */
fun brandOf(site: String, title: String): String {
    appPackageOf(site)?.let { return it.split('.').getOrElse(1) { "" } }
    val parts = (hostOf(site) ?: return title.trim().lowercase()).split('.')
    val owner = parts.size - 2
    // Terminações duplas, como .com.br e .co.uk.
    val isDouble = parts.size > 2 && parts.last().length == 2 && parts[owner] in setOf("com", "co", "net", "org")
    return parts.getOrElse(if (isDouble) owner - 1 else owner) { "" }
}
