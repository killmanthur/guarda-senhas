package br.app.guardasenhas.crypto

import java.security.SecureRandom

/** Senhas para sites: a pessoa não precisa decorar, então são longas e sem padrão. */
object PasswordGenerator {
    const val LENGTH = 20

    // Símbolos que quase todo site aceita. Um de cada grupo, porque muitos exigem.
    private val GROUPS = listOf(('a'..'z'), ('A'..'Z'), ('0'..'9')).map { it.joinToString("") } + "!@#$%&*-_=+?"
    private val random = SecureRandom()

    fun generate(): String {
        val all = GROUPS.joinToString("")
        // Sorteia de novo a senha inteira, em vez de forçar um de cada, para não favorecer nenhuma posição.
        while (true) {
            val password = String(CharArray(LENGTH) { all[random.nextInt(all.length)] })
            if (GROUPS.all { group -> password.any { it in group } }) return password
        }
    }
}
