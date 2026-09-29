package com.dfdx047.lsdelite.ai_engine

import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.system.ErrnoException
import android.util.Log
import java.io.File

/**
 * Verifica se o DSP Hexagon (CDSP) está acessível no dispositivo.
 *
 * O AYN Odin 3 (CQ8725S) crasha com SIGABRT ao carregar GGUF quando o CDSP não existe,
 * porque o backend ggml-hex tenta abrir /dev/cdsp e falha. Detectamos ANTES de chamar o SDK.
 */
object CdspProbe {

    @Volatile private var cached: Boolean? = null

    /** Lambda injetável para stat(path) — permite teste unitário sem acesso ao filesystem. */
    internal var statFn: (String) -> StatResult = { path ->
        try {
            Os.stat(path)
            StatResult.PRESENT
        } catch (e: ErrnoException) {
            when (e.errno) {
                OsConstants.ENOENT -> StatResult.ABSENT
                OsConstants.EACCES, OsConstants.EPERM -> StatResult.DENIED
                else -> StatResult.ABSENT // outros erros de errno → tratar como ausente
            }
        } catch (_: Exception) {
            StatResult.ABSENT
        }
    }

    /** Lambda injetável para verificar SoC — permite teste unitário sem Android. */
    internal var socModelFn: () -> String = { Build.SOC_MODEL.orEmpty() }
    /** Lambda injetável para log — evita stub estático de Log.i em testes JVM. */
    internal var logFn: (String, String) -> Unit = { tag, msg -> Log.i(tag, msg) }

    internal enum class StatResult { PRESENT, DENIED, ABSENT }

    /**
     * Retorna true se QUALQUER uma das condições for verdadeira:
     *  a) existe /dev/fastrpc-cdsp ou /dev/fastrpc-cdsp-secure
     *  b) existe /dev/adsprpc-smd ou /dev/adsprpc-smd-secure
     *  c) algum arquivo remoteprocN/name contém "cdsp"
     *
     * Regra de segurança: se TODAS as leituras falharem por SecurityException (SELinux),
     * retornamos true — negado não significa ausente. Só retornamos false quando tudo falha por
     * "file not found" (arquivo realmente não existe).
     */
    fun isAvailable(): Boolean {
        cached?.let { return it }

        // Passo 0: verificar SoC — só rodar probe em chips embarcados CQ*/QCS*.
        val socModel = socModelFn().orEmpty()
        val isEmbeddedSoc = socModel.startsWith("CQ", ignoreCase = true) ||
            socModel.startsWith("QCS", ignoreCase = true)

        if (!isEmbeddedSoc && socModel.isNotBlank()) {
            logFn(TAG, "SoC $socModel fora da lista de verificação — assumindo CDSP disponível")
            cached = true
            return true
        }

        // Se o SoC estiver vazio (dispositivo desconhecido), também assume disponível.
        if (socModel.isBlank()) {
            logFn(TAG, "SoC desconhecido — assumindo CDSP disponível")
            cached = true
            return true
        }

        val findings = mutableListOf<Pair<String, StatResult>>()
        var hasPresent = false
        var hasDenied = false

        // Caminhos de dispositivos: /dev/fastrpc-cdsp, /dev/fastrpc-cdsp-secure, /dev/adsprpc-smd, /dev/adsprpc-smd-secure.
        val devPaths = listOf(
            "/dev/fastrpc-cdsp",
            "/dev/fastrpc-cdsp-secure",
            "/dev/adsprpc-smd",
            "/dev/adsprpc-smd-secure",
        )

        for (path in devPaths) {
            val result = statFn(path)
            findings.add(path to result)
            when (result) {
                StatResult.PRESENT -> hasPresent = true
                StatResult.DENIED  -> hasDenied = true
                StatResult.ABSENT  -> Unit // continua
            }
        }

        // Remoteproc: ler /sys/class/remoteproc/remoteproc*/name — nome contendo "cdsp" conta como PRESENT.
        var remoteprocCdsp = false
        val base = "/sys/class/remoteproc"
        for (i in 0 until 32) {
            val nameFile = "$base/remoteproc$i/name"
            try {
                val name = File(nameFile).inputStream().bufferedReader().useLines { lines ->
                    lines.firstOrNull()?.trim() ?: ""
                }
                if (name.contains("cdsp", ignoreCase = true)) {
                    remoteprocCdsp = true
                    findings.add("$nameFile → cdsp name" to StatResult.PRESENT)
                    hasPresent = true
                    break
                }
            } catch (_: Exception) {
                // ENOENT, permissão negada etc. — não conta como ausente nem presente.
                continue
            }
        }

        // Decisão determinística:
        val result = if (hasPresent) {
            true
        } else if (hasDenied) {
            true // SELinux negou acesso — desconhecido, NÃO é ausente
        } else {
            false // todos ENOENT
        }

        // Log único com motivo e resultado final.
        val reason = when {
            hasPresent -> "device node PRESENT" + (if (remoteprocCdsp) " + remoteproc cdsp" else "")
            hasDenied  -> "SELinux DENIED em alguns paths — assumindo disponível"
            else       -> "todos os paths ABSENT"
        }
        val statusText = findings.joinToString("; ") { "${it.first}=${it.second}" }
        logFn(TAG, "CDSP $result ($reason) [$statusText]")

        cached = result
        return result
    }

    /** Limpa o cache (útil para testes). */
    internal fun resetCache() {
        cached = null
    }

    private const val TAG = "CdspProbe"
}