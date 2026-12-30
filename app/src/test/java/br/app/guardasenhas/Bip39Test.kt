package br.app.guardasenhas

import br.app.guardasenhas.crypto.Bip39
import br.app.guardasenhas.crypto.DecodedWords
import br.app.guardasenhas.crypto.WordList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Bip39Test {
    private fun list(name: String) = WordList(File("src/main/assets/bip39/$name.txt").readLines().filter { it.isNotBlank() })
    private val portuguese = list("portuguese")
    private val english = list("english")
    private val spanish = list("spanish")
    private val lists = listOf(portuguese, english, spanish)

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    /** Vetores oficiais do BIP-39 (github.com/trezor/python-mnemonic/blob/master/vectors.json). */
    @Test
    fun officialVectors() {
        val vectors = mapOf(
            "00000000000000000000000000000000" to
                "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about",
            "7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f7f" to
                "legal winner thank year wave sausage worth useful legal winner thank yellow",
            "ffffffffffffffffffffffffffffffff" to "zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo zoo wrong",
            "0000000000000000000000000000000000000000000000000000000000000000" to "abandon ".repeat(23) + "art",
            "f585c11aec520db57dd353c69554b21a89b20fb0650966fa0a9d6f74fd989d8f" to
                "void come effort suffer camp survey warrior heavy shoot primary clutch crush open amazing screen " +
                "patrol group space point ten exist slush involve unfold",
        )
        for ((entropy, words) in vectors) {
            assertEquals(words, Bip39.encode(hex(entropy), english).joinToString(" "))
            assertArrayEquals(hex(entropy), (Bip39.decode(words, lists) as DecodedWords.Ok).entropy)
        }
    }

    @Test
    fun roundTripInEveryLanguageAndSize() {
        for (list in lists) for (count in Bip39.WORD_COUNTS) repeat(50) {
            val entropy = Bip39.newEntropy(count)
            val words = Bip39.encode(entropy, list)
            assertEquals(count, words.size)
            assertArrayEquals(entropy, (Bip39.decode(words.joinToString(" "), lists) as DecodedWords.Ok).entropy)
        }
    }

    @Test
    fun acceptsMessyTyping() {
        val entropy = ByteArray(16) { (it * 13).toByte() }
        val typed = Bip39.encode(entropy, spanish)
            .joinToString(",\n  ", prefix = " ", postfix = "\n") { WordList.normalize(it).uppercase() }
        assertArrayEquals(entropy, (Bip39.decode(typed, lists) as DecodedWords.Ok).entropy)
    }

    @Test
    fun explainsWhatIsWrong() {
        val words = Bip39.encode(ByteArray(16) { it.toByte() }, portuguese)
        assertEquals(DecodedWords.WrongCount(11), Bip39.decode(words.drop(1).joinToString(" "), lists))
        assertEquals(DecodedWords.WrongCount(0), Bip39.decode("  ", lists))
        assertEquals(
            DecodedWords.UnknownWord("xyz"),
            Bip39.decode((words.dropLast(1) + "xyz").joinToString(" "), lists),
        )
        assertTrue(Bip39.decode("abandon ".repeat(12), lists) is DecodedWords.BadChecksum)
    }
}
