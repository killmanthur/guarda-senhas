package br.app.guardasenhas

import br.app.guardasenhas.csv.ChromeCsv
import br.app.guardasenhas.csv.Csv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChromeCsvTest {
    private val file = "\uFEFFname,url,username,password,note\r\n" +
        "exemplo.com,https://exemplo.com/login,maria,\"a,\"\"b\"\"\",\"linha 1\nlinha 2\"\r\n" +
        ",android://abc@com.exemplo/,joao, com espaço ,\r\n" +
        "nunca.com,https://nunca.com/,,,\r\n"

    @Test
    fun readsChromeFile() {
        val plan = ChromeCsv.plan(file, emptyList(), now = 5)!!
        assertEquals(1, plan.withoutPassword)
        val (first, second) = plan.new
        assertEquals("a,\"b\"", first.password)
        assertEquals("linha 1\nlinha 2", first.notes)
        assertEquals("com.exemplo", second.title)
        assertEquals(" com espaço ", second.password)
    }

    @Test
    fun exportedFileComesBackIdentical() {
        val saved = ChromeCsv.plan(file, emptyList(), now = 5)!!.new +
            ChromeCsv.plan("url,username,password\nsem-esquema.com,ana,=1+1", emptyList(), now = 5)!!.new
        val exported = ChromeCsv.write(saved)
        val again = ChromeCsv.plan(exported, emptyList(), now = 6)!!.new
        assertEquals(
            saved.map { listOf(it.title, it.username, it.password, it.notes) },
            again.map { listOf(it.title, it.username, it.password, it.notes) },
        )
        // Importar de volta no mesmo cofre não duplica nada.
        val repeated = ChromeCsv.plan(exported, saved, now = 6)!!
        assertEquals(0, repeated.new.size)
        assertEquals(3, repeated.repeated)
    }

    @Test
    fun differentPasswordIsKeptApart() {
        val saved = ChromeCsv.plan("url,username,password\na.com,ana,antiga", emptyList(), now = 1)!!.new
        val plan = ChromeCsv.plan("url,username,password\na.com,ana,nova", saved, now = 2)!!
        assertEquals(listOf("nova"), plan.new.map { it.password })
    }

    @Test
    fun refusesOtherFiles() {
        assertNull(ChromeCsv.plan("", emptyList(), now = 1))
        assertNull(ChromeCsv.plan("data,valor\n1,2", emptyList(), now = 1))
        assertEquals(listOf(listOf("a", "", "c")), Csv.parse("a,,c"))
    }
}
