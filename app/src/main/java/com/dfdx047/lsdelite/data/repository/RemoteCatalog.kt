package com.dfdx047.lsdelite.data.repository

import android.content.Context
import android.util.Base64
import android.util.Log
import com.dfdx047.lsdelite.BuildConfig
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelChannel
import com.dfdx047.lsdelite.model.ModelKind
import com.dfdx047.lsdelite.model.ModelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Catálogo remoto de modelos: um `catalog.json` + `catalog.json.sig` (ECDSA P-256 / SHA-256)
 * hospedados por você (ex.: repositório no GitHub). Deixa lançar modelos novos (canal "latest")
 * sem publicar atualização do app.
 *
 * Segurança: o app só aceita o arquivo se a assinatura bater com [PUBLIC_KEY] — ninguém consegue
 * injetar um link malicioso sem a sua chave privada. Sem chave configurada, o remoto fica desligado.
 * Modelos novos entram na PRÓXIMA abertura do app (o download de hoje fica em cache).
 * Ferramenta para gerar a chave e assinar: `tools/catalog/sign_catalog.py`.
 */
object RemoteCatalog {
    private const val TAG = "RemoteCatalog"

    /** Onde o catálogo fica hospedado. Troque pelo seu repositório. */
    const val CATALOG_URL = "https://raw.githubusercontent.com/DFDX047/lsdelite-catalog/main/catalog.json"

    /**
     * Chave pública (X.509/SubjectPublicKeyInfo em Base64) gerada pelo `sign_catalog.py keygen`.
     * Vazia = catálogo remoto desligado.
     */
    const val PUBLIC_KEY = ""

    private fun dir(context: Context) = File(context.filesDir, "catalog").apply { mkdirs() }

    /** Lê o catálogo em cache (rápido, síncrono) — chamado no início do app. */
    fun loadCached(context: Context): List<AiModel> = runCatching {
        val json = File(dir(context), "catalog.json")
        val sig = File(dir(context), "catalog.json.sig")
        if (!json.exists() || !sig.exists()) return emptyList()
        val bytes = json.readBytes()
        if (!verify(bytes, sig.readText())) return emptyList()
        parse(String(bytes))
    }.getOrElse {
        Log.w(TAG, "Catálogo em cache inválido", it)
        emptyList()
    }

    /** Baixa a versão mais recente e guarda em cache se a assinatura for válida. */
    suspend fun refresh(context: Context, client: OkHttpClient): Unit = withContext(Dispatchers.IO) {
        if (PUBLIC_KEY.isBlank()) return@withContext
        runCatching {
            val body = fetch(client, CATALOG_URL)
            val sig = String(fetch(client, "$CATALOG_URL.sig")).trim()
            if (!verify(body, sig)) {
                Log.w(TAG, "Assinatura do catálogo remoto inválida — ignorado")
                return@withContext
            }
            parse(String(body)) // valida o formato antes de gravar
            File(dir(context), "catalog.json").writeBytes(body)
            File(dir(context), "catalog.json.sig").writeText(sig)
        }.onFailure { Log.w(TAG, "Falha ao atualizar o catálogo", it) }
        Unit
    }

    private fun fetch(client: OkHttpClient, url: String): ByteArray =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body?.bytes() ?: ByteArray(0)
        }

    private fun verify(data: ByteArray, signatureBase64: String): Boolean {
        if (PUBLIC_KEY.isBlank()) return false
        return runCatching {
            val key = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(Base64.decode(PUBLIC_KEY, Base64.DEFAULT)))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(data)
                verify(Base64.decode(signatureBase64, Base64.DEFAULT))
            }
        }.getOrDefault(false)
    }

    /** Formato: ver tools/catalog/catalog.example.json. Só modelos de texto (GenieX). */
    private fun parse(text: String): List<AiModel> {
        val root = JSONObject(text)
        val array = root.getJSONArray("models")
        val appVersion = BuildConfig.VERSION_CODE
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                // Arquitetura nova que esta versão do app ainda não roda: esconde.
                if (o.optInt("minAppVersion", 1) > appVersion) continue
                val kind = runCatching { ModelKind.valueOf(o.getString("kind")) }.getOrNull() ?: continue
                if (kind == ModelKind.DIFFUSION) continue
                val id = o.getString("id")
                add(
                    AiModel(
                        id = id,
                        displayName = o.optString("displayName", id),
                        shortName = o.optString("shortName", id.substringAfter('/')),
                        tagline = o.optString("tagline", ""),
                        kind = kind,
                        source = ModelSource.GenieX(
                            modelName = o.optString("geniexModel", id),
                            runtimeId = o.optString("runtime", "llama_cpp"),
                            precision = o.optString("precision").ifBlank { null },
                        ),
                        approxSizeBytes = o.optLong("sizeMb", 0) * 1024 * 1024,
                        supportsThinking = o.optBoolean("supportsThinking", false),
                        license = o.optString("license", "?"),
                        commercialUse = o.optBoolean("commercialUse", false),
                        channel = if (o.optString("channel") == "latest") ModelChannel.LATEST else ModelChannel.STABLE,
                    ),
                )
            }
        }
    }
}
