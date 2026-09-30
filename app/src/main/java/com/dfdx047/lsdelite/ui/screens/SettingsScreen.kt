package com.dfdx047.lsdelite.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Gavel
import com.dfdx047.lsdelite.model.ModelCatalog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dfdx047.lsdelite.BuildConfig
import com.dfdx047.lsdelite.LanguageUtils
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ai_engine.HardwareGuard
import com.dfdx047.lsdelite.findActivity
import com.dfdx047.lsdelite.model.ChatMode
import com.dfdx047.lsdelite.ui.components.TextInputDialog
import com.dfdx047.lsdelite.viewmodel.SettingsViewModel
import java.util.Locale

const val GITHUB_URL = "https://github.com/DFDX047"

/** Bibliotecas de terceiros embarcadas (atribuição exigida pelas licenças). */
private val THIRD_PARTY = listOf(
    "AndroidX / Jetpack Compose / Room / DataStore / Navigation — Apache-2.0 (Google)",
    "Kotlin e kotlinx.coroutines — Apache-2.0 (JetBrains)",
    "OkHttp — Apache-2.0 (Square)",
    "Coil — Apache-2.0",
    "GenieX SDK — termos da Qualcomm Technologies",
    "llama.cpp / ggml (via GenieX) — MIT",
    "Qualcomm AI Engine Direct (QNN / QAIRT) — termos da Qualcomm Technologies",
    "Tokenizer CLIP (vocab/merges, OpenAI) — MIT",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenModels: () -> Unit) {
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editName by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    var showCpuFallbackDialog by remember { mutableStateOf(false) }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    SubScreen(title = stringResource(R.string.settings_title), onBack = onBack) {
        section(R.string.settings_profile)
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_name)) },
                supportingContent = { Text(prefs.userName.ifBlank { stringResource(R.string.settings_name_empty) }) },
                leadingContent = { Icon(Icons.Rounded.Person, null) },
                modifier = Modifier.clickable { editName = true },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_primary)) },
                supportingContent = {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        SegmentedButton(
                            selected = prefs.primaryMode == ChatMode.GENERAL,
                            onClick = { vm.setPrimaryMode(ChatMode.GENERAL) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                        ) { Text(stringResource(R.string.goal_chat)) }
                        SegmentedButton(
                            selected = prefs.primaryMode == ChatMode.CODER,
                            onClick = { vm.setPrimaryMode(ChatMode.CODER) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                        ) { Text(stringResource(R.string.goal_code)) }
                    }
                },
                leadingContent = { Icon(Icons.Rounded.Code, null) },
            )
        }

        section(R.string.settings_appearance)
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_amoled)) },
                supportingContent = { Text(stringResource(R.string.settings_amoled_desc)) },
                leadingContent = { Icon(Icons.Rounded.Contrast, null) },
                trailingContent = { Switch(checked = prefs.amoled, onCheckedChange = vm::setAmoled) },
                modifier = Modifier.clickable { vm.setAmoled(!prefs.amoled) },
            )
        }
        item {
            val current = remember { currentLanguageIndex() }
            var expanded by remember { mutableStateOf(false) }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_language)) },
                supportingContent = {
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = LanguageUtils.availableLanguages.getOrElse(current) { LanguageUtils.availableLanguages[0] }.displayName,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true).fillMaxWidth(),
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            LanguageUtils.availableLanguages.forEachIndexed { _, languageInfo ->
                                DropdownMenuItem(
                                    text = { Text(languageInfo.displayName) },
                                    onClick = {
                                        vm.setLanguage(languageInfo.tag)
                                        expanded = false
                                        context.findActivity()?.recreate()
                                    },
                                )
                            }
                        }
                    }
                },
                leadingContent = { Icon(Icons.Rounded.Language, null) },
            )
        }

        section(R.string.settings_generation)
        item {
            val toggle = { enabled: Boolean ->
                vm.setBackgroundGeneration(enabled)
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_background)) },
                supportingContent = { Text(stringResource(R.string.settings_background_desc)) },
                leadingContent = { Icon(Icons.Rounded.NotificationsActive, null) },
                trailingContent = { Switch(checked = prefs.backgroundGeneration, onCheckedChange = { toggle(it) }) },
                modifier = Modifier.clickable { toggle(!prefs.backgroundGeneration) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_models)) },
                supportingContent = { Text(stringResource(R.string.settings_models_desc)) },
                leadingContent = { Icon(Icons.Rounded.Tune, null) },
                modifier = Modifier.clickable(onClick = onOpenModels),
            )
        }

        section(R.string.settings_hardware)
        val hw = vm.hardware.value
        item {
            ListItem(
                headlineContent = {
                    Text(
                        stringResource(if (hw.supported) R.string.hw_supported else R.string.hw_unsupported),
                        color = if (hw.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                },
                supportingContent = {
                    Column {
                        // Aviso de crash detectado + fallback CPU ativo
                        if (hw.cpuFallbackActive) {
                            Text(
                                stringResource(R.string.hw_crash_detected),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .padding(bottom = 8.dp)
                                    .fillMaxWidth()
                                    .clickable { showCpuFallbackDialog = true },
                            )
                        }
                        // Aviso fixo: CDSP ausente (hardware não suportado para LLM local)
                        if (!HardwareGuard.cdspAvailable) {
                            Card(
                                modifier = Modifier.padding(vertical = 8.dp).fillMaxWidth(),
                                colors = androidx.compose.material3.CardDefaults.cardColors().copy(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                ),
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(
                                        stringResource(R.string.llm_unsupported_device_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        stringResource(R.string.hw_cdsp_missing),
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                        val lines = buildList {
                            add(stringResource(R.string.hw_soc, hw.socName))
                            add(stringResource(if (hw.tested) R.string.hw_tested else R.string.hw_untested))
                            add(stringResource(R.string.hw_recommended, hw.recommendedModel))
                            if (BuildConfig.IMAGES_ENABLED) {
                                add(stringResource(if (hw.imagesSupported) R.string.hw_images_yes else R.string.hw_images_no))
                            }
                            add(stringResource(R.string.hw_ram, hw.ramGb))
                            add(stringResource(R.string.hw_backend, hw.llmBackend))
                            add(stringResource(R.string.hw_backend, hw.diffusionBackend))
                        }
                        Text(lines.joinToString("\n"))
                    }
                },
                leadingContent = { Icon(Icons.Rounded.Memory, null) },
            )
        }

        section(R.string.settings_about)
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.app_name)) },
                supportingContent = { Text(stringResource(R.string.about_dev)) },
                leadingContent = { Icon(Icons.Rounded.Badge, null) },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.about_github)) },
                supportingContent = { Text(GITHUB_URL) },
                leadingContent = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                modifier = Modifier.clickable {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL)))
                },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.licenses_title)) },
                supportingContent = { Text(stringResource(R.string.licenses_desc)) },
                leadingContent = { Icon(Icons.Rounded.Gavel, null) },
                modifier = Modifier.clickable { showLicenses = true },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.manifesto_title)) },
                supportingContent = { Text(stringResource(R.string.manifesto_body), modifier = Modifier.padding(top = 8.dp)) },
            )
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text(stringResource(R.string.licenses_title)) },
            text = {
                Text(
                    buildString {
                        append(stringResource(R.string.licenses_models)).append("\n")
                        ModelCatalog.all.forEach { append("• ").append(it.shortName).append(" — ").append(it.license).append("\n") }
                        append("\n").append(stringResource(R.string.licenses_libraries)).append("\n")
                        THIRD_PARTY.forEach { append("• ").append(it).append("\n") }
                    },
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = { TextButton(onClick = { showLicenses = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    if (showCpuFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showCpuFallbackDialog = false },
            title = { Text(stringResource(R.string.cpu_fallback_dialog_title)) },
            text = { Text(stringResource(R.string.cpu_fallback_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearCpuFallback()
                    showCpuFallbackDialog = false
                }) { Text(stringResource(R.string.cpu_fallback_dialog_retry)) }
            },
            dismissButton = {
                TextButton(onClick = { showCpuFallbackDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (editName) {
        TextInputDialog(
            title = stringResource(R.string.settings_name),
            initial = prefs.userName,
            label = stringResource(R.string.onboarding_name_label),
            onConfirm = {
                vm.setUserName(it)
                editName = false
            },
            onDismiss = { editName = false },
        )
    }
}

private fun currentLanguageIndex(): Int {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val lang = if (tags.isNotEmpty()) tags.substringBefore(',') else Locale.getDefault().toLanguageTag()
    return if (lang.startsWith("en")) 1 else 0
}

fun LazyListScope.section(titleRes: Int) {
    item {
        Text(
            stringResource(titleRes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
        )
    }
}

/** Estrutura das subtelas (Ajustes, Modelos, Pasta): barra superior com voltar + lista. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
                },
                actions = { actions() },
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().consumeWindowInsets(inner),
            contentPadding = PaddingValues(
                top = inner.calculateTopPadding(),
                bottom = inner.calculateBottomPadding() + 16.dp,
                start = 8.dp,
                end = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}
