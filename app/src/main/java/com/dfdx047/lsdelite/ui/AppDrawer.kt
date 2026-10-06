package com.dfdx047.lsdelite.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.ui.components.HardwareChatsDialog
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.viewmodel.DrawerState

/** Ações da barra lateral (implementadas no LsdEliteRoot). */
interface DrawerActions {
    fun newChat()
    fun openImages()
    fun openSettings()
    fun openConversation(id: Long)
    fun openFolder(id: Long)
    fun createFolder()
    fun renameConversation(conversation: Conversation)
    fun moveConversation(conversation: Conversation)
    fun deleteConversation(conversation: Conversation)
    fun setQuery(query: String)
}

/**
 * Barra lateral no estilo Claude/Gemini: nova conversa, imagens, busca, pastas de projeto e
 * todas as conversas (cada uma é uma sessão com histórico próprio).
 */
@Composable
fun AppDrawer(
    state: DrawerState,
    activeConversationId: Long?,
    activeFolderId: Long?,
    imagesActive: Boolean,
    actions: DrawerActions,
) {
    val itemPadding = NavigationDrawerItemDefaults.ItemPadding
    var showHardware by remember { mutableStateOf(false) }
    if (showHardware) HardwareChatsDialog(state.conversations, onDismiss = { showHardware = false })
    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
            if (state.userName.isNotBlank()) {
                Text(
                    stringResource(R.string.greeting_name, state.userName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.action_new_chat)) },
            icon = { Icon(Icons.Rounded.EditNote, null) },
            selected = false,
            onClick = actions::newChat,
            modifier = Modifier.padding(itemPadding),
        )
        if (ModelCatalog.imagesAvailable) NavigationDrawerItem(
            label = { Text(stringResource(R.string.drawer_images)) },
            icon = { Icon(Icons.Rounded.Palette, null) },
            selected = imagesActive,
            onClick = actions::openImages,
            modifier = Modifier.padding(itemPadding),
        )

        TextField(
            value = state.query,
            onValueChange = actions::setQuery,
            placeholder = { Text(stringResource(R.string.drawer_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { actions.setQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.action_close)) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )

        LazyColumn(Modifier.weight(1f)) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle(stringResource(R.string.drawer_folders), Modifier.weight(1f))
                    IconButton(onClick = actions::createFolder) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.folder_new))
                    }
                }
            }
            if (state.folders.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.drawer_folders_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                    )
                }
            }
            items(state.folders, key = { "f${it.id}" }) { folder ->
                NavigationDrawerItem(
                    label = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.Rounded.Folder, null) },
                    selected = folder.id == activeFolderId,
                    onClick = { actions.openFolder(folder.id) },
                    modifier = Modifier.padding(itemPadding),
                )
            }

            item {
                SectionTitle(
                    stringResource(R.string.drawer_chats),
                    Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            if (state.conversations.isEmpty()) {
                item {
                    Text(
                        stringResource(if (state.query.isBlank()) R.string.history_empty else R.string.drawer_search_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp),
                    )
                }
            }
            items(state.conversations, key = { "c${it.id}" }) { conv ->
                ConversationItem(
                    conversation = conv,
                    folderName = conv.folderId?.let { state.folderNames[it] },
                    generating = conv.id in state.generatingIds,
                    selected = conv.id == activeConversationId,
                    actions = actions,
                )
            }
        }

        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.drawer_hardware)) },
            icon = { Icon(Icons.Rounded.Memory, null) },
            selected = false,
            onClick = { showHardware = true },
            modifier = Modifier.padding(itemPadding).padding(top = 8.dp),
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.settings_title)) },
            icon = { Icon(Icons.Rounded.Settings, null) },
            selected = false,
            onClick = actions::openSettings,
            modifier = Modifier.padding(itemPadding).padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = modifier)
}

@Composable
private fun ConversationItem(
    conversation: Conversation,
    folderName: String?,
    generating: Boolean,
    selected: Boolean,
    actions: DrawerActions,
) {
    var menu by remember { mutableStateOf(false) }
    NavigationDrawerItem(
        label = {
            Column {
                Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (folderName != null) {
                    Text(
                        folderName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        icon = {
            if (generating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.ChatBubbleOutline, null)
            }
        },
        badge = {
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, stringResource(R.string.conversation_options), Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.conversation_rename)) },
                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; actions.renameConversation(conversation) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.conversation_move)) },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                        onClick = { menu = false; actions.moveConversation(conversation) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; actions.deleteConversation(conversation) },
                    )
                }
            }
        },
        selected = selected,
        onClick = { actions.openConversation(conversation.id) },
        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
    )
}
