package com.dfdx047.lsdelite.data.repository

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class GeneratedImage(val file: File, val createdAt: Long)

/** Imagens geradas ficam no armazenamento interno; o usuário exporta para a galeria se quiser. */
class ImageRepository(private val context: Context) {
    private val dir = File(context.filesDir, "generated").apply { mkdirs() }

    private val _images = MutableStateFlow(scan())
    val images: StateFlow<List<GeneratedImage>> = _images.asStateFlow()

    suspend fun save(bitmap: Bitmap): GeneratedImage = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val file = File(dir, "lsd_$now.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        _images.value = scan()
        GeneratedImage(file, now)
    }

    suspend fun delete(image: GeneratedImage) = withContext(Dispatchers.IO) {
        image.file.delete()
        _images.value = scan()
    }

    suspend fun exportToGallery(image: GeneratedImage): Boolean = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, image.file.name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LSD Elite")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        resolver.openOutputStream(uri)?.use { out -> image.file.inputStream().use { it.copyTo(out) } } != null
    }

    private fun scan(): List<GeneratedImage> =
        dir.listFiles { f -> f.extension == "png" }
            ?.map { GeneratedImage(it, it.lastModified()) }
            ?.sortedByDescending { it.createdAt }
            .orEmpty()
}
