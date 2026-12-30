package br.app.guardasenhas.csv

import br.app.guardasenhas.autofill.appPackageOf
import br.app.guardasenhas.autofill.hostOf
import br.app.guardasenhas.autofill.withScheme
import br.app.guardasenhas.vault.Entry

class ImportPlan(
    val new: List<Entry>,
    /** Já estavam no cofre, iguais. */
    val repeated: Int,
    /** Linhas sem senha, como as de sites em que o Chrome foi instruído a nunca salvar. */
    val withoutPassword: Int,
)

/** O arquivo que o Chrome exporta e importa: name,url,username,password,note. */
object ChromeCsv {
    private val HEADER = listOf("name", "url", "username", "password", "note")

    /**
     * Nulo se não for um CSV de senhas. Nada do cofre é alterado: uma conta que já existe com outra senha entra
     * como uma segunda, porque não há como saber qual das duas é a atual.
     */
    fun plan(text: String, existing: List<Entry>, now: Long): ImportPlan? {
        val rows = Csv.parse(text.removePrefix("\uFEFF"))
        val header = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return null
        val columns = HEADER.map { header.indexOf(it) }
        val (name, url, username, password, note) = columns
        if (url < 0 || username < 0 || password < 0) return null

        val known = existing.mapTo(mutableSetOf(), ::key)
        val new = mutableListOf<Entry>()
        var repeated = 0
        var withoutPassword = 0
        for (row in rows.drop(1)) {
            fun cell(column: Int) = row.getOrNull(column).orEmpty()
            val site = cell(url).trim()
            val entry = Entry(
                title = cell(name).trim().ifEmpty { appPackageOf(site) ?: hostOf(site) ?: site },
                site = site,
                username = cell(username),
                password = cell(password),
                notes = cell(note),
                createdAt = now,
                updatedAt = now,
            )
            when {
                entry.password.isEmpty() -> withoutPassword++
                known.add(key(entry)) -> new.add(entry)
                else -> repeated++
            }
        }
        return ImportPlan(new, repeated, withoutPassword)
    }

    fun write(entries: List<Entry>): String = Csv.write(
        listOf(HEADER) + entries.map { listOf(it.title, withScheme(it.site), it.username, it.password, it.notes) },
    )

    private fun key(entry: Entry) = Triple(withScheme(entry.site).trimEnd('/'), entry.username, entry.password)
}
