package br.app.guardasenhas

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.app.guardasenhas.sync.Drive
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** No aparelho, porque o org.json do Android escreve listas de um jeito diferente do que há no computador. */
@RunWith(AndroidJUnit4::class)
class DriveTest {
    @Test
    fun newFilesGoToTheHiddenFolder() {
        val parents = JSONObject(Drive.metadata("vault.json")).getJSONArray("parents")
        assertEquals(1, parents.length())
        assertEquals("appDataFolder", parents.getString(0))
    }

    @Test
    fun readsTheReasonForARefusal() {
        val answer = """{"error": {"code": 403, "errors": [{"reason": "accessNotConfigured"}], "message": "x"}}"""
        assertEquals("accessNotConfigured", Drive.reasonOf(answer))
        assertNull(Drive.reasonOf("<html>"))
        assertNull(Drive.reasonOf(""))
    }
}
