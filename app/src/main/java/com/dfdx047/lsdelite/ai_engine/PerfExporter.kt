package com.dfdx047.lsdelite.ai_engine

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Grava o relatorio na pasta Downloads/LSD Elite (sem precisar de permissao nem de FileProvider). */
object PerfExporter {
    private const val DIR = "LSD Elite"

    /** Devolve o caminho amigavel (ex.: "Downloads/LSD Elite") ou null se falhou. */
    fun save(context: Context, base: String, txt: String, html: String): String? = runCatching {
        write(context, "$base.txt", "text/plain", txt)
        write(context, "$base.html", "text/html", html)
        "Downloads/$DIR"
    }.getOrNull()

    private fun write(context: Context, name: String, mime: String, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("insert failed")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("open failed")
        } else {
            // Android 9-: pasta propria do app (acessivel pelo gerenciador de arquivos em Android/data).
            val dir = File(context.getExternalFilesDir(null), "exports").apply { mkdirs() }
            File(dir, name).writeBytes(bytes)
        }
    }
}
