package br.app.guardasenhas.ui

import br.app.guardasenhas.autofill.appPackageOf
import br.app.guardasenhas.autofill.hostOf
import br.app.guardasenhas.vault.Entry

/** As contas do mesmo site. Nunca vazio. */
class EntryGroup(val site: String, val entries: List<Entry>) {
    /** O nome, se todas usam o mesmo; senão, o site. */
    val title = entries.first().title.takeIf { first -> entries.all { it.title.equals(first, ignoreCase = true) } } ?: site
}

/** Junta só para mostrar: a qual endereço cada senha pertence não muda. */
fun groupBySite(entries: List<Entry>): List<EntryGroup> = entries.groupBy(::siteOf)
    .map { (site, accounts) -> EntryGroup(site, accounts) }
    .sortedBy { it.title.lowercase() }

/** "google.com" para accounts.google.com e para o app com.google.android.gm. Sem endereço, vale o nome. */
private fun siteOf(entry: Entry): String {
    val parts = ownerParts(entry.site) ?: return entry.title.trim().lowercase()
    return parts.joinToString(".")
}

private val DOUBLE_ENDINGS = setOf("com", "co", "net", "org", "gov", "gob", "edu", "ac")

/** O domínio de quem é dono do endereço, como [github, com] em gist.github.com. Nulo sem endereço. */
fun ownerParts(site: String): List<String>? {
    // O pacote de um app é o domínio de quem o fez, ao contrário.
    val parts = appPackageOf(site)?.lowercase()?.split('.')?.reversed() ?: hostOf(site)?.split('.') ?: return null
    if (parts.last().toIntOrNull() != null) return parts // Endereço IP.
    // Terminações duplas, como .com.br e .co.uk.
    val isDouble = parts.size > 2 && parts.last().length == 2 && parts[parts.size - 2] in DOUBLE_ENDINGS
    return parts.takeLast(if (isDouble) 3 else 2)
}
