package br.app.guardasenhas

import br.app.guardasenhas.ui.groupBySite
import br.app.guardasenhas.vault.Entry
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupsTest {
    private fun entry(title: String, site: String) =
        Entry(title = title, site = site, username = "", password = "", notes = "", createdAt = 0, updatedAt = 0)

    private fun groups(vararg entries: Entry) = groupBySite(entries.toList()).map { it.title to it.entries.size }

    @Test
    fun joinsAccountsOfTheSameSite() {
        assertEquals(
            listOf("Banco" to 1, "google.com" to 3),
            groups(
                entry("Gmail", "https://mail.google.com/"), entry("Banco", "banco.com.br"),
                entry("accounts.google.com", "https://accounts.google.com/signin"), entry("Gmail", "android://abc@com.google.android.gm/"),
            ),
        )
        assertEquals(listOf("Loja" to 2), groups(entry("Loja", "loja.com.br"), entry("loja", "www.loja.com.br")))
    }

    @Test
    fun keepsDifferentOwnersApart() {
        assertEquals(4, groups(entry("a", "um.com.br"), entry("b", "dois.com.br"), entry("c", "sp.gov.br"), entry("d", "rj.gov.br")).size)
        assertEquals(2, groups(entry("GitHub", "github.com"), entry("GitHub", "github.golpe.com")).size)
        assertEquals(2, groups(entry("a", "192.168.0.1"), entry("b", "10.0.0.1")).size)
        assertEquals(2, groups(entry("Wi-Fi", ""), entry("Cofre", "")).size)
    }
}
