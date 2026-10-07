package com.dfdx047.lsdelite.data.repository

import android.content.Context
import android.util.Log
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/**
 * Aviso de "este modelo tem versao nova". Ao baixar um modelo guardamos a assinatura dos pesos
 * (hash dos .gguf no Hugging Face); depois comparamos com a assinatura atual do repositorio.
 * Modelos que ja estavam baixados antes desta funcao entram com a versao de hoje como base.
 * A consulta de rede e leve e acontece no maximo a cada 6 horas (ou quando o usuario pede).
 */
object ModelUpdates {
    private const val TAG = "ModelUpdates"
    private const val PREFS = "model_versions"
    private const val KEY_CHECKED_AT = "__checked_at"
    private const val INTERVAL_MS = 6L * 60 * 60 * 1000

    private fun installedKey(id: String) = "i:$id"
    private fun latestKey(id: String) = "l:$id"

    private val _available = MutableStateFlow<Set<String>>(emptySet())
    /** Ids dos modelos baixados que tem versao nova. */
    val available: StateFlow<Set<String>> = _available.asStateFlow()

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Repositorio remoto + revisao de onde o modelo vem; null = sem checagem (SD, AI Hub, QAIRT). */
    private fun remoteOf(model: AiModel): Pair<String, String>? = when (val s = model.source) {
        is ModelSource.GenieX ->
            if (s.runtimeId == "llama_cpp" && s.hub != "AIHUB" && s.modelName.count { it == '/' } == 1) {
                s.modelName to "main"
            } else {
                null
            }
        is ModelSource.HuggingFace -> s.repo to s.revision
        else -> null
    }

    private fun recompute(context: Context) {
        val p = prefs(context)
        _available.value = ModelCatalog.all
            .filter { ModelUpdateLogic.isUpdateAvailable(p.getString(installedKey(it.id), null), p.getString(latestKey(it.id), null)) }
            .map { it.id }
            .toSet()
    }

    /** Le o estado salvo (sem rede). */
    fun load(context: Context) = recompute(context)

    /** Chamado quando um download termina: grava a versao instalada. Falha de rede e ignorada. */
    suspend fun recordInstalled(context: Context, client: OkHttpClient, model: AiModel) = withContext(Dispatchers.IO) {
        val sig = runCatching { fetchSignature(client, model) }.getOrNull() ?: return@withContext
        prefs(context).edit().putString(installedKey(model.id), sig).putString(latestKey(model.id), sig).apply()
        recompute(context)
    }

    /** Consulta o Hugging Face para os modelos baixados e atualiza o aviso. */
    suspend fun check(context: Context, client: OkHttpClient, installed: List<AiModel>, force: Boolean) =
        withContext(Dispatchers.IO) {
            val p = prefs(context)
            recompute(context)
            val now = System.currentTimeMillis()
            if (!force && now - p.getLong(KEY_CHECKED_AT, 0L) < INTERVAL_MS) return@withContext
            if (!_checking.compareAndSet(false, true)) return@withContext
            try {
                val editor = p.edit()
                for (model in installed) {
                    val sig = runCatching { fetchSignature(client, model) }
                        .onFailure { Log.w(TAG, "Falha ao checar ${model.id}", it) }
                        .getOrNull() ?: continue
                    editor.putString(latestKey(model.id), sig)
                    // Primeira vez que vemos este modelo: a versao de hoje vira a base.
                    if (p.getString(installedKey(model.id), null) == null) editor.putString(installedKey(model.id), sig)
                }
                editor.putLong(KEY_CHECKED_AT, now).apply()
            } finally {
                _checking.value = false
            }
            recompute(context)
        }

    private fun fetchSignature(client: OkHttpClient, model: AiModel): String? {
        val (repo, revision) = remoteOf(model) ?: return null
        val request = Request.Builder()
            .url("https://huggingface.co/api/models/$repo/tree/$revision?recursive=true")
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string().orEmpty()
        }
        val array = JSONArray(body)
        val files = buildList {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                if (o.optString("type") != "file") continue
                add(RemoteWeight(o.getString("path"), o.optJSONObject("lfs")?.optString("oid").orEmpty()))
            }
        }
        val precision = (model.source as? ModelSource.GenieX)?.precision
        return ModelUpdateLogic.signature(files, precision)
    }
}
