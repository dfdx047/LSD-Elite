package com.dfdx047.lsdelite.data.repository

import java.security.MessageDigest

/** Um arquivo do repositorio remoto: caminho e hash (sha256 do LFS). */
data class RemoteWeight(val path: String, val oid: String)

/** Regras puras da checagem de atualizacao de modelos (sem Android, para teste unitario). */
object ModelUpdateLogic {
    /**
     * "Assinatura" dos pesos: hash dos .gguf que casam com a quantizacao pedida. So muda quando
     * os pesos mudam de verdade (um commit que mexe so no README nao gera falso aviso).
     */
    fun signature(files: List<RemoteWeight>, precision: String?): String? {
        val ggufs = files.filter {
            it.path.endsWith(".gguf", ignoreCase = true) && !it.path.contains("mmproj", ignoreCase = true) && it.oid.isNotBlank()
        }
        if (ggufs.isEmpty()) return null
        val wanted = precision?.takeIf { it.isNotBlank() }
            ?.let { p -> ggufs.filter { it.path.contains(p, ignoreCase = true) } }
            ?.takeIf { it.isNotEmpty() }
            ?: ggufs
        val joined = wanted.map { it.oid }.sorted().joinToString(",")
        val digest = MessageDigest.getInstance("SHA-256").digest(joined.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }

    fun isUpdateAvailable(installed: String?, latest: String?): Boolean =
        installed != null && latest != null && installed != latest
}
