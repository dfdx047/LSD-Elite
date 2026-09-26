package com.dfdx047.lsdelite.ai_engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.util.Base64
import com.dfdx047.lsdelite.model.Attachment
import com.dfdx047.lsdelite.model.AttachmentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Converte um anexo (imagem, vídeo ou documento) em partes de conteúdo para a inferência.
 * - Modelos com visão recebem imagens/frames em Base64.
 * - Modelos só-texto recebem o texto do documento ou uma descrição estruturada da mídia.
 */
class MultimodalContextBuilder(private val context: Context) {

    suspend fun build(userText: String, attachment: Attachment?, supportsVision: Boolean): List<ContentPart> =
        withContext(Dispatchers.IO) {
            buildList {
                if (attachment != null) addAll(runCatching { partsFor(attachment, supportsVision) }
                    .getOrElse { listOf(ContentPart.Text("[Anexo ${attachment.name} ilegível: ${it.message}]")) })
                if (userText.isNotBlank()) add(ContentPart.Text(userText))
            }
        }

    private fun partsFor(att: Attachment, vision: Boolean): List<ContentPart> = when (att.kind) {
        AttachmentKind.IMAGE -> {
            val bitmap = decodeImage(att)
            if (vision) listOf(ContentPart.Image(bitmap.toBase64Jpeg()))
            else listOf(ContentPart.Text("[Imagem anexada: ${att.name}, ${bitmap.width}x${bitmap.height}px. O modelo atual é só-texto.]"))
        }
        AttachmentKind.VIDEO -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, att.uri)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                if (vision && durationMs > 0) {
                    // 4 frames distribuídos ao longo do vídeo
                    (1..4).mapNotNull { i ->
                        retriever.getScaledFrameAtTime(
                            durationMs * 1000L * i / 5,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            VISION_SIZE, VISION_SIZE,
                        )?.let { ContentPart.Image(it.toBase64Jpeg()) }
                    } + ContentPart.Text("[Frames do vídeo ${att.name}, ${durationMs / 1000}s]")
                } else {
                    listOf(ContentPart.Text("[Vídeo anexado: ${att.name}, duração ${durationMs / 1000}s. O modelo atual é só-texto.]"))
                }
            } finally {
                retriever.release()
            }
        }
        AttachmentKind.DOCUMENT -> {
            if (isTextual(att)) {
                val text = context.contentResolver.openInputStream(att.uri)?.bufferedReader()?.use { reader ->
                    val buf = CharArray(MAX_DOC_CHARS)
                    var total = 0
                    while (total < MAX_DOC_CHARS) {
                        val n = reader.read(buf, total, MAX_DOC_CHARS - total)
                        if (n < 0) break
                        total += n
                    }
                    String(buf, 0, total)
                }.orEmpty()
                val truncated = if (text.length >= MAX_DOC_CHARS) "\n[…conteúdo truncado…]" else ""
                listOf(ContentPart.Text("[Arquivo: ${att.name}]\n```\n$text$truncated\n```"))
            } else {
                val size = context.contentResolver.openAssetFileDescriptor(att.uri, "r")?.use { it.length } ?: -1
                listOf(ContentPart.Text("[Arquivo binário anexado: ${att.name} (${att.mimeType}, ${size / 1024} KB)]"))
            }
        }
    }

    private fun decodeImage(att: Attachment): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, att.uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = VISION_SIZE.toFloat() / maxOf(info.size.width, info.size.height)
            if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    private fun Bitmap.toBase64Jpeg(): String {
        val out = ByteArrayOutputStream()
        compress(Bitmap.CompressFormat.JPEG, 90, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun isTextual(att: Attachment): Boolean {
        val mime = att.mimeType
        if (mime.startsWith("text/")) return true
        if (mime in TEXT_MIMES) return true
        val ext = att.name.substringAfterLast('.', "").lowercase()
        return ext in TEXT_EXTENSIONS
    }

    private companion object {
        const val VISION_SIZE = 448
        const val MAX_DOC_CHARS = 24_000
        val TEXT_MIMES = setOf("application/json", "application/xml", "application/javascript", "application/x-sh", "application/x-yaml")
        val TEXT_EXTENSIONS = setOf(
            "txt", "md", "csv", "json", "xml", "yml", "yaml", "kt", "kts", "java", "py", "js", "ts", "tsx",
            "c", "h", "cpp", "hpp", "rs", "go", "swift", "sh", "gradle", "toml", "ini", "html", "css", "sql",
        )
    }
}
