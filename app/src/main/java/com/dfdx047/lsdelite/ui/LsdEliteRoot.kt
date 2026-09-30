package com.dfdx047.lsdelite.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.dfdx047.lsdelite.BuildConfig
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.Conversation
import com.dfdx047.lsdelite.ui.components.ConfirmDialog
import com.dfdx047.lsdelite.ui.components.FolderEditDialog
import com.dfdx047.lsdelite.ui.components.MoveToFolderDialog
import com.dfdx047.lsdelite.ui.components.TextInputDialog
import com.dfdx047.lsdelite.ui.screens.ChatScreen
import com.dfdx047.lsdelite.ui.screens.FolderScreen
import com.dfdx047.lsdelite.ui.screens.ImageScreen
import com.dfdx047.lsdelite.ui.screens.LicensesScreen
import com.dfdx047.lsdelite.ui.screens.LiveScreen
import com.dfdx047.lsdelite.ui.screens.ModelsScreen
import com.dfdx047.lsdelite.ui.screens.OnboardingScreen
import com.dfdx047.lsdelite.ui.screens.SettingsScreen
import com.dfdx047.lsdelite.ui.theme.LsdEliteTheme
import com.dfdx047.lsdelite.viewmodel.ChatViewModel
import com.dfdx047.lsdelite.viewmodel.HomeViewModel
import kotlinx.coroutines.launch

object Routes {
    const val CHAT = "chat?${ChatViewModel.ARG_CONVERSATION}={${ChatViewModel.ARG_CONVERSATION}}&" +
        "${ChatViewModel.ARG_FOLDER}={${ChatViewModel.ARG_FOLDER}}"
    const val LIVE = "live?${ChatViewModel.ARG_CONVERSATION}={${ChatViewModel.ARG_CONVERSATION}}&" +
        "${ChatViewModel.ARG_FOLDER}={${ChatViewModel.ARG_FOLDER}}"
    const val IMAGES = "images"
    const val SETTINGS = "settings"
    const val MODELS = "models"
    const val FOLDER = "folder/{folderId}"
    const val LICENSES = "licenses"

    fun chat(conversationId: Long? = null, folderId: Long? = null) =
        "chat?${ChatViewModel.ARG_CONVERSATION}=${conversationId ?: -1}&${ChatViewModel.ARG_FOLDER}=${folderId ?: -1}"

    fun live(conversationId: Long?, folderId: Long?) =
        "live?${ChatViewModel.ARG_CONVERSATION}=${conversationId ?: -1}&${ChatViewModel.ARG_FOLDER}=${folderId ?: -1}"

    fun folder(id: Long) = "folder/$id"
}

/** Pedido vindo de fora (toque numa notificação). */
sealed interface OpenRequest {
    data class OpenConversation(val id: Long) : OpenRequest
    data object OpenImages : OpenRequest
}

@Composable
fun LsdEliteRoot(openRequest: OpenRequest?, onOpenRequestHandled: () -> Unit) {
    val home: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
    val prefs by home.preferences.collectAsStateWithLifecycle()
    val current = prefs

    LsdEliteTheme(amoled = current?.amoled ?: false) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                current == null -> Unit // DataStore ainda carregando (alguns ms)
                !current.onboarded -> {
                    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                    OnboardingScreen(onDone = { name, mode ->
                        home.completeOnboarding(name, mode)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    })
                }
                else -> MainContent(home, openRequest, onOpenRequestHandled)
            }
        }
    }
}

@Composable
private fun MainContent(home: HomeViewModel, openRequest: OpenRequest?, onOpenRequestHandled: () -> Unit) {
    val nav = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val drawer by home.drawer.collectAsStateWithLifecycle()
    val allConversations by home.allConversations.collectAsStateWithLifecycle()
    val folders by home.folders.collectAsStateWithLifecycle()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val activeFolder = if (route == Routes.FOLDER) entry?.arguments?.getLong("folderId") else null
    var activeConversation by remember { mutableStateOf<Long?>(null) }

    var renaming by remember { mutableStateOf<Conversation?>(null) }
    var moving by remember { mutableStateOf<Conversation?>(null) }
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var moveAfterCreate by remember { mutableStateOf<Conversation?>(null) }

    fun closeDrawer() {
        scope.launch { drawerState.close() }
    }

    /** Telas de "primeiro nível" (chat e imagens) zeram a pilha: voltar sai do app, como no Gemini. */
    fun NavHostController.openTopLevel(target: String) {
        navigate(target) { popUpTo(graph.id) { inclusive = true } }
        closeDrawer()
    }

    val actions = object : DrawerActions {
        override fun newChat() = nav.openTopLevel(Routes.chat())
        override fun openImages() = nav.openTopLevel(Routes.IMAGES)
        override fun openSettings() {
            nav.navigate(Routes.SETTINGS)
            closeDrawer()
        }
        override fun openConversation(id: Long) = nav.openTopLevel(Routes.chat(conversationId = id))
        override fun openFolder(id: Long) {
            nav.navigate(Routes.folder(id)) { launchSingleTop = true }
            closeDrawer()
        }
        override fun createFolder() {
            moveAfterCreate = null
            creatingFolder = true
        }
        override fun renameConversation(conversation: Conversation) {
            renaming = conversation
        }
        override fun moveConversation(conversation: Conversation) {
            moving = conversation
        }
        override fun deleteConversation(conversation: Conversation) {
            deleting = conversation
        }
        override fun setQuery(query: String) = home.setQuery(query)
    }

    LaunchedEffect(openRequest) {
        when (val request = openRequest) {
            is OpenRequest.OpenConversation -> nav.openTopLevel(Routes.chat(conversationId = request.id))
            OpenRequest.OpenImages -> if (BuildConfig.IMAGES_ENABLED) nav.openTopLevel(Routes.IMAGES)
            null -> return@LaunchedEffect
        }
        onOpenRequestHandled()
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen || route == Routes.CHAT || route == Routes.IMAGES,
        drawerContent = {
            AppDrawer(
                state = drawer,
                activeConversationId = if (route == Routes.CHAT) activeConversation else null,
                activeFolderId = activeFolder,
                imagesActive = route == Routes.IMAGES,
                actions = actions,
            )
        },
    ) {
        NavHost(navController = nav, startDestination = Routes.CHAT) {
            composable(
                Routes.CHAT,
                arguments = listOf(
                    navArgument(ChatViewModel.ARG_CONVERSATION) { type = NavType.LongType; defaultValue = -1L },
                    navArgument(ChatViewModel.ARG_FOLDER) { type = NavType.LongType; defaultValue = -1L },
                ),
            ) {
                ChatScreen(
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onNewChat = { folderId -> nav.openTopLevel(Routes.chat(folderId = folderId)) },
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    onActiveConversation = { activeConversation = it },
                    onOpenLive = { conversationId, folderId -> nav.navigate(Routes.live(conversationId, folderId)) },
                )
            }
            composable(
                Routes.LIVE,
                arguments = listOf(
                    navArgument(ChatViewModel.ARG_CONVERSATION) { type = NavType.LongType; defaultValue = -1L },
                    navArgument(ChatViewModel.ARG_FOLDER) { type = NavType.LongType; defaultValue = -1L },
                ),
            ) { backStack ->
                val folderId = backStack.arguments?.getLong(ChatViewModel.ARG_FOLDER)?.takeIf { it >= 0 }
                // Ao sair, reabre o chat na conversa usada no Live (ela pode ter nascido lá).
                LiveScreen(onClose = { conversationId -> nav.openTopLevel(Routes.chat(conversationId, folderId)) })
            }
            if (BuildConfig.IMAGES_ENABLED) composable(Routes.IMAGES) {
                ImageScreen(onOpenDrawer = { scope.launch { drawerState.open() } })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { nav.popBackStack() },
                    onOpenModels = { nav.navigate(Routes.MODELS) },
                    onOpenLicenses = { nav.navigate(Routes.LICENSES) },
                )
            }
            composable(Routes.MODELS) {
                ModelsScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.LICENSES) {
                LicensesScreen(
                    onBack = { nav.popBackStack() },
                )
            }
            composable(Routes.FOLDER, arguments = listOf(navArgument("folderId") { type = NavType.LongType })) { backStack ->
                val folderId = backStack.arguments?.getLong("folderId") ?: -1L
                FolderScreen(
                    folder = folders.firstOrNull { it.id == folderId },
                    conversations = allConversations.filter { it.folderId == folderId },
                    onBack = { nav.popBackStack() },
                    onNewChat = { nav.navigate(Routes.chat(folderId = folderId)) },
                    onOpenConversation = { nav.navigate(Routes.chat(conversationId = it)) },
                    onUpdate = { name, instructions -> home.updateFolder(folderId, name, instructions) },
                    onDelete = {
                        home.deleteFolder(folderId)
                        nav.popBackStack()
                    },
                )
            }
        }
    }

    // ---------- Diálogos da barra lateral ----------
    renaming?.let { conv ->
        TextInputDialog(
            title = stringResource(R.string.conversation_rename),
            initial = conv.title,
            label = stringResource(R.string.conversation_title),
            onConfirm = {
                home.renameConversation(conv.id, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    moving?.let { conv ->
        MoveToFolderDialog(
            folders = folders,
            currentFolderId = conv.folderId,
            onMove = { folderId ->
                home.moveConversation(conv.id, folderId)
                moving = null
            },
            onCreateFolder = {
                moveAfterCreate = conv
                moving = null
                creatingFolder = true
            },
            onDismiss = { moving = null },
        )
    }
    if (creatingFolder) {
        FolderEditDialog(
            folder = null,
            onConfirm = { name, instructions ->
                val target = moveAfterCreate
                creatingFolder = false
                moveAfterCreate = null
                home.createFolder(name, instructions) { newId ->
                    if (target != null) {
                        home.moveConversation(target.id, newId)
                    } else {
                        nav.navigate(Routes.folder(newId))
                        closeDrawer()
                    }
                }
            },
            onDismiss = {
                creatingFolder = false
                moveAfterCreate = null
            },
        )
    }
    deleting?.let { conv ->
        ConfirmDialog(
            title = stringResource(R.string.conversation_delete_title),
            body = stringResource(R.string.conversation_delete_body, conv.title),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                home.deleteConversation(conv.id)
                deleting = null
                if (conv.id == activeConversation && route == Routes.CHAT) nav.openTopLevel(Routes.chat())
            },
            onDismiss = { deleting = null },
        )
    }
}
