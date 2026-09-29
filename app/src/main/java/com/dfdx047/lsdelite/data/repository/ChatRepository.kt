package com.dfdx047.lsdelite.data.repository

import android.net.Uri
import com.dfdx047.lsdelite.data.local.ChatDao
import com.dfdx047.lsdelite.data.local.ConversationEntity
import com.dfdx047.lsdelite.data.local.FolderEntity
import com.dfdx047.lsdelite.data.local.MessageEntity
import com.dfdx047.lsdelite.model.Attachment
import com.dfdx047.lsdelite.model.ChatMessage
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.model.Folder
import com.dfdx047.lsdelite.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ChatRepository(private val dao: ChatDao) {

    // ---------- Conversas ----------

    val conversations: Flow<List<Conversation>> =
        dao.observeConversations().map { list -> list.map { it.toDomain() } }

    fun observeConversation(id: Long): Flow<Conversation?> = dao.observeConversation(id).map { it?.toDomain() }

    fun messages(conversationId: Long): Flow<List<ChatMessage>> =
        dao.observeMessages(conversationId).map { list -> list.map { it.toDomain() } }

    suspend fun conversation(id: Long): Conversation? = dao.conversation(id)?.toDomain()

    suspend fun history(conversationId: Long): List<ChatMessage> = dao.messages(conversationId).map { it.toDomain() }

    suspend fun createConversation(mode: ChatMode, firstPrompt: String, folderId: Long?, modelId: String?): Long {
        val now = System.currentTimeMillis()
        return dao.insertConversation(
            ConversationEntity(
                title = titleFrom(firstPrompt),
                mode = mode.name,
                createdAt = now,
                updatedAt = now,
                folderId = folderId,
                modelId = modelId,
            ),
        )
    }

    suspend fun addMessage(conversationId: Long, role: Role, content: String, attachment: Attachment? = null): Long {
        val now = System.currentTimeMillis()
        val id = dao.insertMessage(
            MessageEntity(
                conversationId = conversationId,
                role = role.name,
                content = content,
                attachmentUri = attachment?.uri?.toString(),
                attachmentMime = attachment?.mimeType,
                attachmentName = attachment?.name,
                createdAt = now,
            ),
        )
        dao.touch(conversationId, now)
        return id
    }

    suspend fun deleteMessagesFrom(conversationId: Long, fromMessageId: Long) =
        dao.deleteMessagesFrom(conversationId, fromMessageId)

    suspend fun renameConversation(id: Long, title: String) = dao.rename(id, title.trim().ifBlank { "…" })

    suspend fun moveConversation(id: Long, folderId: Long?) = dao.moveToFolder(id, folderId)

    suspend fun setConversationModel(id: Long, modelId: String, mode: ChatMode) = dao.setModel(id, modelId, mode.name)

    suspend fun deleteConversation(id: Long) = dao.deleteConversation(id)

    /** Define o resumo de compactação da conversa (auto-compact). */
    suspend fun setSummary(conversationId: Long, summary: String, throughMessageId: Long) =
        dao.setSummary(conversationId, summary, throughMessageId)

    // ---------- Pastas ----------

    val folders: Flow<List<Folder>> = dao.observeFolders().map { list -> list.map { it.toDomain() } }

    suspend fun folder(id: Long): Folder? = dao.folder(id)?.toDomain()

    suspend fun createFolder(name: String, instructions: String = ""): Long =
        dao.insertFolder(FolderEntity(name = name.trim(), instructions = instructions.trim(), createdAt = System.currentTimeMillis()))

    suspend fun updateFolder(id: Long, name: String, instructions: String) =
        dao.updateFolder(id, name.trim(), instructions.trim())

    /** Apaga só a pasta: as conversas dela voltam para "Recentes" (nada é perdido). */
    suspend fun deleteFolder(id: Long) {
        dao.releaseFolderConversations(id)
        dao.deleteFolder(id)
    }

    // ---------- Mapeamento ----------

    private fun titleFrom(prompt: String) =
        prompt.lineSequence().firstOrNull().orEmpty().trim().take(60).ifBlank { "…" }

    private fun ConversationEntity.toDomain() = Conversation(
        id = id,
        title = title,
        mode = runCatching { ChatMode.valueOf(mode) }.getOrDefault(ChatMode.GENERAL),
        updatedAt = updatedAt,
        folderId = folderId,
        modelId = modelId,
        summary = summary,
        summarizedThroughMessageId = summarizedThroughMessageId,
    )

    private fun FolderEntity.toDomain() = Folder(id = id, name = name, instructions = instructions)

    private fun MessageEntity.toDomain() = ChatMessage(
        id = id,
        role = runCatching { Role.valueOf(role) }.getOrDefault(Role.ASSISTANT),
        content = content,
        attachment = attachmentUri?.let {
            Attachment(Uri.parse(it), attachmentMime ?: "application/octet-stream", attachmentName ?: "")
        },
        createdAt = createdAt,
    )
}
