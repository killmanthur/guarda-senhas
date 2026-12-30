package br.app.guardasenhas.sync

import br.app.guardasenhas.crypto.VaultCrypto
import br.app.guardasenhas.vault.KeyFile
import com.google.crypto.tink.subtle.AesGcmJce
import org.json.JSONObject
import java.util.Base64

/** Um arquivo no Drive: o cofre como um aparelho o vê. Aberto, só leva o que serve para cifrar e decifrar. */
class SyncFile(
    /** De qual cofre é. Vem da chave mestra, e não a revela. */
    val vaultId: String,
    /** As cópias cifradas da chave mestra, para outro celular abrir com a senha mestra ou as palavras. */
    val keys: KeyFile,
    val data: ByteArray,
) {
    fun toJson(): String = JSONObject().put("version", VERSION).put("vault", vaultId)
        .put("keys", JSONObject(keys.toJson())).put("data", Base64.getEncoder().encodeToString(data)).toString()

    companion object {
        private const val VERSION = 1

        fun parse(json: String): SyncFile {
            val root = JSONObject(json)
            require(root.getInt("version") == VERSION) { "Versão desconhecida" }
            return SyncFile(
                root.getString("vault"),
                KeyFile.parse(root.getJSONObject("keys").toString()).withBiometric(null),
                Base64.getDecoder().decode(root.getString("data")),
            )
        }
    }
}

/** O que um cofre aberto precisa para ler e escrever os arquivos dele no Drive. */
class SyncCrypto(masterKey: ByteArray) {
    val vaultId = VaultCrypto.vaultId(masterKey)
    private val aead = VaultCrypto.syncKey(masterKey).let { key -> AesGcmJce(key).also { key.fill(0) } }
    private val context get() = "${VaultCrypto.SYNC}|$vaultId".toByteArray()

    fun fileName(deviceId: String) = "$PREFIX$vaultId-$deviceId.json"
    fun isOurs(fileName: String) = fileName.startsWith("$PREFIX$vaultId-")

    /** A digital fica de fora: ela só vale neste aparelho. */
    fun seal(snapshot: Snapshot, keys: KeyFile) =
        SyncFile(vaultId, keys.withBiometric(null), aead.encrypt(snapshot.toJson().toByteArray(), context))

    /** Lança GeneralSecurityException se o arquivo foi alterado ou é de outro cofre. */
    fun open(file: SyncFile): Snapshot = Snapshot.parse(aead.decrypt(file.data, context).decodeToString())

    private companion object {
        const val PREFIX = "vault-"
    }
}
