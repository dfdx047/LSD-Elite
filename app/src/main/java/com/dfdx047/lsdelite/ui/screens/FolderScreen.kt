package com.dfdx047.lsdelite.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.model.Folder
import com.dfdx047.lsdelite.ui.components.ConfirmDialog
import com.dfdx047.lsdelite.ui.components.FolderEditDialog
import java.text.DateFormat
import java.util.Date

/** Pasta de projeto: instruções em comum + só as conversas dela. */
@Composable
fun FolderScreen(
    folder: Folder?,
    conversations: List<Conversation>,
    onBack: () -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (Long) -> Unit,
    onUpdate: (name: String, instructions: String) -> Unit,
    onDelete: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    SubScreen(
        title = folder?.name.orEmpty(),
        onBack = onBack,
        actions = {
            IconButton(onClick = { editing = true }) { Icon(Icons.Rounded.Edit, stringResource(R.string.folder_edit)) }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.Delete, stringResource(R.string.folder_delete)) }
        },
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                onClick = { editing = true },
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.folder_instructions), style = MaterialTheme.typography.titleSmall)
                    Text(
                        folder?.instructions?.takeIf { it.isNotBlank() } ?: stringResource(R.string.folder_instructions_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        item {
            Button(onClick = onNewChat, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                Icon(Icons.Rounded.AddComment, null)
                Text(stringResource(R.string.folder_new_chat), Modifier.padding(start = 8.dp))
            }
        }
        section(R.string.drawer_chats)
        if (conversations.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.folder_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
        items(conversations, key = { it.id }) { conv ->
            ListItem(
                headlineContent = { Text(conv.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(formatter.format(Date(conv.updatedAt))) },
                leadingContent = { Icon(Icons.Rounded.ChatBubbleOutline, null) },
                modifier = Modifier.clickable { onOpenConversation(conv.id) },
            )
        }
    }

    if (editing && folder != null) {
        FolderEditDialog(
            folder = folder,
            onConfirm = { name, instructions ->
                onUpdate(name, instructions)
                editing = false
            },
            onDismiss = { editing = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.folder_delete),
            body = stringResource(R.string.folder_delete_body),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}
