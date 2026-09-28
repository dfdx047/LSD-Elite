package com.dfdx047.lsdelite.data.repository

/**
 * Representação do estado atual de um modelo de IA no dispositivo.
 */
sealed interface ModelStatus {
    /** Modelo ainda não foi baixado. */
    object NotDownloaded : ModelStatus {
        override val progress: Float = 0f
        override val downloadedBytes: Long = 0L
        override val totalBytes: Long = 0L
    }

    /** Modelo pronto para uso (pesos verificados e marcados como completos). */
    object Ready : ModelStatus {
        override val progress: Float = 0f
        override val downloadedBytes: Long = 0L
        override val totalBytes: Long = 0L
    }

    /** Download em andamento. */
    class Downloading(
        private val _downloadedBytes: Long,
        private val _totalBytes: Long,
    ) : ModelStatus {
        override val progress: Float = if (_totalBytes > 0) _downloadedBytes.toFloat() / _totalBytes.toFloat() else 0f
        override val downloadedBytes: Long = _downloadedBytes
        override val totalBytes: Long = _totalBytes
    }

    /** Falha durante o download ou instalação. */
    class Failed(
        val message: String,
        private val _downloadedBytes: Long = 0L,
        private val _totalBytes: Long = 0L,
    ) : ModelStatus {
        override val progress: Float = if (_totalBytes > 0) _downloadedBytes.toFloat() / _totalBytes.toFloat() else 0f
        override val downloadedBytes: Long = _downloadedBytes
        override val totalBytes: Long = _totalBytes
    }

    /** Fração do download concluída, entre 0f e 1f. */
    val progress: Float

    /** Bytes já transferidos. */
    val downloadedBytes: Long

    /** Tamanho total esperado em bytes. */
    val totalBytes: Long
}
