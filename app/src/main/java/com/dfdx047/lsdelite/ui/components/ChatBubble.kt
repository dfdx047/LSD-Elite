package com.dfdx047.lsdelite.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.Attachment
import com.dfdx047.lsdelite.model.AttachmentKind
import com.dfdx047.lsdelite.model.ChatMessage
import com.dfdx047.lsdelite.model.Role
import com.dfdx047.lsdelite.model.splitThinking

private val UserBubbleShape = RoundedCornerShape(topStart = 22.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp)

/**
 * Mensagem do chat, no estilo Claude/Gemini: o usuário em balão à direita; a IA em texto corrido
 * ocupando a largura toda (sem balão), com botão de copiar e o raciocínio (Qwen3) recolhível.
 */
@Composable
fun ChatBubble(message: ChatMessage, modifier: Modifier = Modifier, onEdit: (() -> Unit)? = null) {
    if (message.role == Role.USER) UserMessage(message, modifier, onEdit) else AssistantMessage(message, modifier)
}

@Composable
private fun UserMessage(message: ChatMessage, modifier: Modifier, onEdit: (() -> Unit)?) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(
            Modifier
                .widthIn(max = 320.dp)
                .clip(UserBubbleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            message.attachment?.let { AttachmentPreview(it) }
            if (message.content.isNotBlank()) {
                SelectionContainer {
                    Text(message.content, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    if (onEdit != null) {
        IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = stringResource(R.string.action_edit_message),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    }
}

@Composable
private fun AssistantMessage(message: ChatMessage, modifier: Modifier) {
    val parts = remember(message.content) { splitThinking(message.content) }
    val clipboard = LocalClipboardManager.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (parts.thinking != null) {
            ThinkingBlock(parts.thinking, inProgress = message.isStreaming && parts.thinkingOpen)
        }
        when {
            parts.answer.isNotEmpty() -> SelectionContainer { MarkdownContent(parts.answer) }
            message.isStreaming && parts.thinking == null -> TypingDots()
        }
        if (!message.isStreaming && parts.answer.isNotBlank()) {
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(parts.answer)) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ThinkingBlock(text: String, inProgress: Boolean) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.clickable { expanded = !expanded }.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lightbulb, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(if (inProgress) R.string.thinking_in_progress else R.string.thinking_done),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
            AnimatedVisibility(expanded) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
fun AttachmentPreview(attachment: Attachment, onRemove: (() -> Unit)? = null) {
    val fg = MaterialTheme.colorScheme.onSurface
    when (attachment.kind) {
        AttachmentKind.IMAGE, AttachmentKind.VIDEO -> Box {
            AsyncImage(
                model = attachment.uri,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(width = 200.dp, height = 130.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
            if (attachment.kind == AttachmentKind.VIDEO) {
                Icon(
                    Icons.Rounded.PlayCircle,
                    contentDescription = stringResource(R.string.attachment_video),
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.Center).size(40.dp),
                )
            }
            if (onRemove != null) RemoveBadge(onRemove, Modifier.align(Alignment.TopEnd))
        }
        AttachmentKind.DOCUMENT -> Row(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(start = 12.dp, end = if (onRemove != null) 2.dp else 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Description, contentDescription = stringResource(R.string.attachment_document), tint = fg)
            Text(
                attachment.name.ifBlank { stringResource(R.string.attachment_document) },
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).widthIn(max = 200.dp),
            )
            if (onRemove != null) RemoveBadge(onRemove)
        }
    }
}

@Composable
private fun RemoveBadge(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(36.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Close, stringResource(R.string.action_remove_attachment), tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typing")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        repeat(3) { i ->
            val a by transition.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(500, delayMillis = i * 150), RepeatMode.Reverse),
                label = "dot$i",
            )
            Box(
                Modifier.size(8.dp).alpha(a).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface),
            )
        }
    }
}
