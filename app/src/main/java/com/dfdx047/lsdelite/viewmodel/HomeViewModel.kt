package com.dfdx047.lsdelite.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dfdx047.lsdelite.data.repository.AppPreferences
import com.dfdx047.lsdelite.di.AppContainer
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.model.Folder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DrawerState(
    val conversations: List<Conversation> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val generatingIds: Set<Long> = emptySet(),
    val query: String = "",
    val userName: String = "",
) {
    val folderNames: Map<Long, String> get() = folders.associate { it.id to it.name }
}

/** Estado global do app: preferências (boas-vindas/tema) + barra lateral (histórico e pastas). */
class HomeViewModel(private val container: AppContainer) : ViewModel() {
    private val chat = container.chatRepository
    private val query = MutableStateFlow("")

    /** null enquanto o DataStore ainda não respondeu (evita piscar as boas-vindas). */
    val preferences: StateFlow<AppPreferences?> = container.preferences.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val drawer: StateFlow<DrawerState> = combine(
        chat.conversations,
        chat.folders,
        container.generation.replies.map { it.keys },
        query,
        container.preferences.preferences.map { it.userName },
    ) { conversations, folders, generating, q, name ->
        val filtered = if (q.isBlank()) conversations else conversations.filter { it.title.contains(q.trim(), ignoreCase = true) }
        DrawerState(filtered, folders, generating, q, name)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DrawerState())

    /** Todas as conversas, sem o filtro da busca (usado pela tela da pasta). */
    val allConversations: StateFlow<List<Conversation>> = chat.conversations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val folders: StateFlow<List<Folder>> = chat.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(value: String) {
        query.value = value
    }

    fun completeOnboarding(name: String, mode: ChatMode) =
        viewModelScope.launch { container.preferences.completeOnboarding(name, mode) }

    fun renameConversation(id: Long, title: String) = viewModelScope.launch { chat.renameConversation(id, title) }
    fun moveConversation(id: Long, folderId: Long?) = viewModelScope.launch { chat.moveConversation(id, folderId) }
    fun deleteConversation(id: Long) = viewModelScope.launch {
        container.generation.stopChat(id)
        chat.deleteConversation(id)
    }

    fun createFolder(name: String, instructions: String, onCreated: (Long) -> Unit = {}) = viewModelScope.launch {
        onCreated(chat.createFolder(name, instructions))
    }

    fun updateFolder(id: Long, name: String, instructions: String) =
        viewModelScope.launch { chat.updateFolder(id, name, instructions) }

    fun deleteFolder(id: Long) = viewModelScope.launch { chat.deleteFolder(id) }

    companion object {
        val Factory = viewModelFactory {
            initializer { HomeViewModel(appContainer()) }
        }
    }
}
