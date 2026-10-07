package com.dfdx047.lsdelite.data.repository

import android.content.Context
import android.util.Log
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelKind
import com.dfdx047.lsdelite.model.ModelSource

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import com.dfdx047.lsdelite.ai_engine.GenieXLlmEngine
import com.geniex.sdk.ModelManagerWrapper
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream


/**
 * Gerenciador de modelos. Dois caminhos:
 *  - Stable Diffusion (HuggingFace / .zip do Qualcomm AI Hub): baixado aqui mesmo, via OkHttp
 *    com retomada por HTTP Range, para `filesDir/models/<id>` (marcado pronto com um arquivo `.complete`).
 *  - Chat/Coder ([ModelSource.GenieX]): delega o download para o próprio GenieX
 *    (`ModelManagerWrapper`) — SDK disponível em ambos os flavors.
 */
class ModelRepository(
    context: Context,
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
) : IModelRepository {
    private val appContext = context.applicationContext
    private val root = File(appContext.filesDir, "models").apply { mkdirs() }
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    // Arquivos locais (Stable Diffusion) são checados na hora; os do GenieX dependem do SDK
    // estar inicializado, então são conferidos em background logo em seguida (refreshGenieX).
    private val _status = MutableStateFlow(
        ModelCatalog.all.associate { model ->
            model.id to when {
                model.source is ModelSource.GenieX -> ModelStatus.NotDownloaded
                File(dirFor(model), MARKER).exists() -> ModelStatus.Ready
                else -> ModelStatus.NotDownloaded
            }
        },
    )
    override val status: StateFlow<Map<String, ModelStatus>> = _status.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) { refreshGenieX() }
    }

    /** Reconsulta a cache do GenieX (sem bloquear a UI) e marca como prontos os modelos já baixados. */
    override suspend fun refreshGenieX() = withContext(Dispatchers.IO) {
        runCatching { GenieXLlmEngine.ensureSdkInitialized(appContext) }
        for (model in ModelCatalog.all) {
            if (model.source !is ModelSource.GenieX) continue
            if (jobs[model.id]?.isActive == true) continue
            val ready = runCatching { ModelManagerWrapper.getPaths(model.id) != null }.getOrDefault(false)
            if (ready) setStatus(model, ModelStatus.Ready)
        }
    }

    override fun isReadyNow(model: AiModel): Boolean = _status.value[model.id] == ModelStatus.Ready

    override fun dirFor(model: AiModel): File = File(root, model.id)

    override fun storageUsedBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Inicia o download (HuggingFace, ZIP ou GenieX). */
    override fun download(model: AiModel) {
        if (jobs[model.id]?.isActive == true) return
        setStatus(model, ModelStatus.Downloading(0, model.approxSizeBytes))
        val job = scope.launch(Dispatchers.IO) {
            runCatching { downloadPrivate(model) }
        }
        jobs[model.id] = job
        job.invokeOnCompletion { jobs.remove(model.id) }
    }

    private suspend fun downloadPrivate(model: AiModel) {
        try {
            when (val src = model.source) {
                is ModelSource.HuggingFace -> {
                    val dir = dirFor(model).apply { mkdirs() }
                    downloadHuggingFace(model, src, dir)
                    File(dir, MARKER).writeText(System.currentTimeMillis().toString())
                }
                is ModelSource.ZipUrl -> {
                    val dir = dirFor(model).apply { mkdirs() }
                    downloadZip(model, src, dir)
                    File(dir, MARKER).writeText(System.currentTimeMillis().toString())
                }
                is ModelSource.GenieX -> downloadGenieX(model, src)
            }
        } catch (e: Throwable) {
            setStatus(model, ModelStatus.Failed(e.message ?: "Erro desconhecido"))
            throw e
        }
        setStatus(model, ModelStatus.Ready)
        // Guarda a versao dos pesos para avisar quando sair uma nova (falha de rede e ignorada).
        runCatching { ModelUpdates.recordInstalled(appContext, client, model) }
    }

    private suspend fun downloadGenieX(model: AiModel, src: ModelSource.GenieX) {
        GenieXLlmEngine.ensureSdkInitialized(appContext)
        com.geniex.sdk.ModelManagerWrapper.pullFlow(
            com.geniex.sdk.bean.ModelPullInput(
                model_name = src.modelName,
                precision = src.precision ?: "",
                hub = com.geniex.sdk.bean.HubSource.valueOf(src.hub),
                local_path = dirFor(model).absolutePath,
                hf_token = null,
                chipset = src.chipset,
                display_name = model.displayName,
                model_type = when (model.kind) {
                    ModelKind.DIFFUSION -> com.geniex.sdk.bean.ModelType.VLM
                    else -> com.geniex.sdk.bean.ModelType.LLM
                },
            )
        ).collect { event ->
            when (event) {
                is com.geniex.sdk.ModelManagerWrapper.PullEvent.Progress -> {
                    var downloaded = 0L
                    var total = 0L
                    for (fp in event.files) {
                        downloaded += fp.downloaded_bytes
                        total += fp.total_bytes
                    }
                    setStatus(model, ModelStatus.Downloading(downloaded, if (total > 0) total else model.approxSizeBytes))
                }
                is com.geniex.sdk.ModelManagerWrapper.PullEvent.Completed -> {
                    setStatus(model, ModelStatus.Ready)
                }
                is com.geniex.sdk.ModelManagerWrapper.PullEvent.Error -> {
                    val msg = "GenieX download error [code=${event.code}]: ${event.message}"
                    Log.e("ModelRepository", msg)
                    setStatus(model, ModelStatus.Failed(msg))
                    throw IllegalStateException(msg)
                }
            }
        }
    }

    /** Cancela o download e limpa o status. */
    override fun cancel(model: AiModel): Result<Unit> = runCatching {
        jobs.remove(model.id)?.cancel()
        setStatus(model, ModelStatus.NotDownloaded)
    }

    override suspend fun delete(model: AiModel): Result<Unit> = runCatching {
        jobs.remove(model.id)?.cancel()
        com.dfdx047.lsdelite.ai_engine.GenieXLlmEngine.ensureSdkInitialized(appContext)
        when (model.source) {
            is ModelSource.GenieX -> {
                val result = com.geniex.sdk.ModelManagerWrapper.remove(model.id) as? Int ?: 0
                if (result != 0) {
                    throw IllegalStateException("ModelManagerWrapper.remove retornou code=$result para modelo ${model.id}")
                }
            }
            else -> {
                dirFor(model).deleteRecursively()
            }
        }
        setStatus(model, ModelStatus.NotDownloaded)
    }.onFailure {
        Log.e("ModelRepository", "Falha ao excluir modelo ${model.id}", it)
    }

    // ---------- HuggingFace ----------

    private data class RemoteFile(val path: String, val size: Long)

    private suspend fun downloadHuggingFace(model: AiModel, src: ModelSource.HuggingFace, dir: File) {
        val files = listHuggingFaceFiles(src)
        val total = files.sumOf { it.size }.takeIf { it > 0 } ?: model.approxSizeBytes
        var doneBytes = 0L
        for (file in files) {
            currentCoroutineContext().ensureActive()
            val target = File(dir, file.path)
            if (target.exists() && target.length() == file.size) {
                doneBytes += file.size
                setStatus(model, ModelStatus.Downloading(doneBytes, total))
                continue
            }
            val url = "https://huggingface.co/${src.repo}/resolve/${src.revision}/${file.path}"
            val base = doneBytes
            fetchResumable(url, target) { written -> setStatus(model, ModelStatus.Downloading(base + written, total)) }
            doneBytes += target.length()
        }
    }

    private fun listHuggingFaceFiles(src: ModelSource.HuggingFace): List<RemoteFile> {
        val request = Request.Builder()
            .url("https://huggingface.co/api/models/${src.repo}/tree/${src.revision}?recursive=true")
            .build()
        val body = client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} (${src.repo})")
            response.body?.string().orEmpty()
        }
        val array = JSONArray(body)
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                if (obj.optString("type") != "file") continue
                val path = obj.getString("path")
                if (path.startsWith(".") || path.equals("README.md", ignoreCase = true)) continue
                val size = obj.optJSONObject("lfs")?.optLong("size") ?: obj.optLong("size")
                add(RemoteFile(path, size))
            }
        }
    }

    // ---------- ZIP (Qualcomm AI Hub) ----------

    private suspend fun downloadZip(model: AiModel, src: ModelSource.ZipUrl, dir: File) {
        val zip = File(dir, "package.zip")
        fetchResumable(src.url, zip) { written -> setStatus(model, ModelStatus.Downloading(written, model.approxSizeBytes)) }
        unzip(zip, dir)
        zip.delete()
    }

    private suspend fun unzip(zip: File, dest: File) {
        val canonicalDest = dest.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                currentCoroutineContext().ensureActive()
                val out = File(dest, entry.name)
                // Proteção contra Zip Slip
                if (!out.canonicalPath.startsWith(canonicalDest)) throw IOException("Entrada inválida: ${entry.name}")
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    // ---------- HTTP com retomada ----------

    private suspend fun fetchResumable(url: String, target: File, onProgress: (Long) -> Unit) {
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        val existing = if (part.exists()) part.length() else 0L

        val request = Request.Builder().url(url).apply {
            if (existing > 0) header("Range", "bytes=$existing-")
        }.build()

        val call = client.newCall(request)
        val ctx = currentCoroutineContext()
        ctx[Job]?.invokeOnCompletion { if (it != null) call.cancel() }

        call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}: $url")
            val append = response.code == 206
            var written = if (append) existing else 0L
            val body = response.body ?: throw IOException("Resposta vazia: $url")
            FileOutputStream(part, append).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(256 * 1024)
                    var lastReport = 0L
                    while (true) {
                        ctx.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 250) {
                            lastReport = now
                            onProgress(written)
                        }
                    }
                }
            }
            onProgress(written)
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw IOException("Falha ao salvar ${target.name}")
    }

    private fun setStatus(model: AiModel, status: ModelStatus) {
        _status.update { it + (model.id to status) }
    }

    private companion object {
        const val MARKER = ".complete"
    }
}
