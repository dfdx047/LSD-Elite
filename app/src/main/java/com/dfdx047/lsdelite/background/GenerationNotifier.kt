package com.dfdx047.lsdelite.background

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.dfdx047.lsdelite.MainActivity
import com.dfdx047.lsdelite.R

/** Notificações de geração: a fixa (enquanto gera) e o aviso "pronto" (quando o app está fechado). */
class GenerationNotifier(context: Context) {
    private val context = context.applicationContext
    private val manager = NotificationManagerCompat.from(this.context)

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.notif_channel_progress), NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DONE, context.getString(R.string.notif_channel_done), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ongoing(text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openIntent(REQUEST_ONGOING) {})
            .build()

    fun updateOngoing(text: String) {
        if (!canNotify()) return
        runCatching { manager.notify(ONGOING_ID, ongoing(text)) }
    }

    fun notifyReplyReady(conversationId: Long, title: String, answer: String) {
        if (!canNotify()) return
        val preview = answer.trim().take(300)
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.notif_reply_ready, title))
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setContentIntent(openIntent(conversationId.toInt()) { putExtra(EXTRA_CONVERSATION_ID, conversationId) })
            .build()
        runCatching { manager.notify(REPLY_ID_BASE + conversationId.toInt(), notification) }
    }

    fun notifyImageReady() {
        if (!canNotify()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.notif_image_ready))
            .setContentText(context.getString(R.string.notif_image_ready_body))
            .setAutoCancel(true)
            .setContentIntent(openIntent(REQUEST_IMAGES) { putExtra(EXTRA_OPEN_IMAGES, true) })
            .build()
        runCatching { manager.notify(IMAGE_DONE_ID, notification) }
    }

    /** Some com o aviso de "resposta pronta" quando o usuário abre a conversa pelo app. */
    fun cancelReply(conversationId: Long) = manager.cancel(REPLY_ID_BASE + conversationId.toInt())

    private fun openIntent(requestCode: Int, extras: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            extras()
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CHANNEL_PROGRESS = "generation_progress"
        const val CHANNEL_DONE = "generation_done"
        const val ONGOING_ID = 1001
        const val IMAGE_DONE_ID = 1002
        private const val REPLY_ID_BASE = 10_000
        private const val REQUEST_ONGOING = -1
        private const val REQUEST_IMAGES = -2
        const val EXTRA_CONVERSATION_ID = "open_conversation"
        const val EXTRA_OPEN_IMAGES = "open_images"
    }
}
