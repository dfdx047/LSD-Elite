package com.dfdx047.lsdelite.model

import android.net.Uri

enum class Role { USER, ASSISTANT, SYSTEM }

/** Tipo de conversa: define o system prompt. Segue o tipo do modelo escolhido na conversa. */
enum class ChatMode { GENERAL, CODER }

enum class AttachmentKind { IMAGE, VIDEO, DOCUMENT }

data class Attachment(
    val uri: Uri,
    val mimeType: String,
    val name: String,
) {
    val kind: AttachmentKind
        get() = when {
            mimeType.startsWith("image/") -> AttachmentKind.IMAGE
            mimeType.startsWith("video/") -> AttachmentKind.VIDEO
            else -> AttachmentKind.DOCUMENT
        }
}

data class ChatMessage(
    val id: Long,
    val role: Role,
    val content: String,
    val attachment: Attachment? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isStreaming: Boolean = false,
)

data class Conversation(
    val id: Long,
    val title: String,
    val mode: ChatMode,
    val updatedAt: Long,
    val folderId: Long? = null,
    val modelId: String? = null,
    /** Resumo da conversa para auto-compactação do histórico. */
    val summary: String? = null,
    /** ID da última mensagem incluída no resumo (antes dela o histórico original é mantido). */
    val summarizedThroughMessageId: Long? = null,
)

/** Pasta de projeto (como os Projetos do Claude): conversas agrupadas + instruções em comum. */
data class Folder(
    val id: Long,
    val name: String,
    val instructions: String,
)

/**
 * Separa o raciocínio (`<think>…</think>`, emitido pelo Qwen3 no modo pensar) da resposta.
 * Durante o streaming o bloco pode ainda estar aberto: [thinkingOpen] = true.
 */
data class ReplyParts(val thinking: String?, val answer: String, val thinkingOpen: Boolean)

fun splitThinking(raw: String): ReplyParts {
    val start = raw.indexOf("<think>")
    if (start < 0) return ReplyParts(null, raw, false)
    val end = raw.indexOf("</think>", start)
    return if (end < 0) {
        ReplyParts(raw.substring(start + 7).trim(), raw.substring(0, start).trim(), true)
    } else {
        val answer = (raw.substring(0, start) + raw.substring(end + 8)).trim()
        ReplyParts(raw.substring(start + 7, end).trim(), answer, false)
    }
}
