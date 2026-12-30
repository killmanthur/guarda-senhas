package br.app.guardasenhas.crypto

import com.google.crypto.tink.subtle.Random
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale

/** Uma das listas oficiais de 2048 palavras do BIP-39. */
class WordList(val words: List<String>) {
    init {
        require(words.size == 2048) { "Lista com ${words.size} palavras" }
    }

    private val indexes = words.withIndex().associate { (i, word) -> normalize(word) to i }

    fun indexOf(word: String): Int? = indexes[normalize(word)]

    companion object {
        /** Ignora acento e maiúscula: "Ábaco" e "abaco" são a mesma palavra em todas as listas usadas. */
        fun normalize(word: String): String =
            Normalizer.normalize(word.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
                .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
    }
}

sealed interface DecodedWords {
    class Ok(val entropy: ByteArray) : DecodedWords
    data class WrongCount(val count: Int) : DecodedWords
    data class UnknownWord(val word: String) : DecodedWords
    data object BadChecksum : DecodedWords
}

/**
 * Chave de recuperação em palavras, no formato BIP-39. Aqui não há criptografia: só a conversão entre
 * bytes sorteados e palavras, com uns bits de conferência que acusam palavra trocada ou fora de ordem.
 */
object Bip39 {
    val WORD_COUNTS = listOf(12, 24)

    /** 12 palavras guardam 128 bits; 24 guardam 256. */
    fun newEntropy(wordCount: Int): ByteArray {
        require(wordCount in WORD_COUNTS)
        return Random.randBytes(wordCount * 4 / 3)
    }

    fun encode(entropy: ByteArray, list: WordList): List<String> {
        require(entropy.size == 16 || entropy.size == 32)
        val bits = toBits(entropy) + checksum(entropy)
        return bits.chunked(11) { chunk -> list.words[chunk.fold(0) { acc, bit -> acc * 2 + bit }] }
    }

    /** Descobre o idioma sozinho: as listas não têm palavras em comum. */
    fun decode(text: String, lists: List<WordList>): DecodedWords {
        val words = text.split(Regex("[\\s,;]+")).filter { it.isNotBlank() }
        if (words.size !in WORD_COUNTS) return DecodedWords.WrongCount(words.size)

        val list = lists.maxBy { candidate -> words.count { candidate.indexOf(it) != null } }
        val bits = words.flatMap { word ->
            val index = list.indexOf(word) ?: return DecodedWords.UnknownWord(word)
            (10 downTo 0).map { (index shr it) and 1 }
        }
        val entropyBits = words.size * 32 / 3
        val entropy = ByteArray(entropyBits / 8) { i ->
            bits.subList(i * 8, i * 8 + 8).fold(0) { acc, bit -> acc * 2 + bit }.toByte()
        }
        if (bits.drop(entropyBits) != checksum(entropy)) return DecodedWords.BadChecksum
        return DecodedWords.Ok(entropy)
    }

    private fun toBits(bytes: ByteArray): List<Int> =
        bytes.flatMap { byte -> (7 downTo 0).map { (byte.toInt() shr it) and 1 } }

    private fun checksum(entropy: ByteArray): List<Int> =
        toBits(MessageDigest.getInstance("SHA-256").digest(entropy)).take(entropy.size / 4)
}
