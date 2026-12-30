package br.app.guardasenhas

import br.app.guardasenhas.ui.brandOf
import org.junit.Assert.assertEquals
import org.junit.Test

class BrandsTest {
    @Test
    fun recognizesTheOwnerOfTheSite() {
        assertEquals("github", brandOf("https://gist.github.com/login", ""))
        assertEquals("amazon", brandOf("www.amazon.com.br", ""))
        assertEquals("google", brandOf("android://abc@com.google.android.gm/", ""))
        assertEquals("github", brandOf("", " GitHub "))
        // O ícone não pode dar cara de verdadeiro a um endereço falso.
        assertEquals("golpe", brandOf("https://github.golpe.com", "GitHub"))
    }
}
