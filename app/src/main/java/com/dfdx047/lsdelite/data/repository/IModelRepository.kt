package com.dfdx047.lsdelite.data.repository

import com.dfdx047.lsdelite.model.AiModel
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Interface para gerenciamento de modelos de IA: download, cancelamento, exclusão e consulta de status.
 */
interface IModelRepository {

    /** Fluxo imutável com o status atual de todos os modelos do catálogo. */
    val status: StateFlow<Map<String, ModelStatus>>

    /** Reconsulta a cache do GenieX (sem bloquear a UI) e marca como prontos os modelos já baixados. */
    suspend fun refreshGenieX()

    /** O modelo já está pronto para uso agora? */
    fun isReadyNow(model: AiModel): Boolean

    /** Diretório onde os pesos do modelo ficam armazenados. */
    fun dirFor(model: AiModel): File

    /** Tamanho total em bytes ocupado por todos os modelos baixados. */
    fun storageUsedBytes(): Long

    /** Inicia o download do modelo (assíncrono, não bloqueante). */
    fun download(model: AiModel)

    /** Cancela o download em andamento e limpa o status. Retorna sucesso mesmo se já estava parado. */
    fun cancel(model: AiModel): Result<Unit>

    /** Exclui todos os arquivos do modelo. Se o SDK GenieX estiver ativo, remove também do gerenciador dele. */
    suspend fun delete(model: AiModel): Result<Unit>
}
