package com.dfdx047.lsdelite.ui.screens

import android.content.Intent
import android.content.pm.PackageManager.NameNotFoundException
import android.content.res.AssetManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import com.dfdx047.lsdelite.BuildConfig
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.model.AiModel
import com.dfdx047.lsdelite.model.ModelCatalog
import com.dfdx047.lsdelite.model.ModelLicenseInfo

import android.util.Log

// Qualcomm Terms of Use link — shown for the GenieX SDK row.
private const val QUALCOMM_TERMS_URL = "https://www.qualcomm.com/site/terms-of-use"
// Qualcomm QNN / QAIRT row links here (no asset file, no project URL).
private const val QUALCOMM_QNN_URL = "https://www.qualcomm.com/site/terms-of-use"

// ─── Software components for the "Software components" section ───

internal data class ComponentInfo(
    val name: String,
    val license: String,
    val projectUrl: String?,
    val assetFileName: String? = null,
    val extraLinks: List<String> = emptyList(),
)

internal val SOFTWARE_COMPONENTS: List<ComponentInfo> = listOf(
    ComponentInfo("GenieX SDK (Qualcomm AI Hub)", "BSD 3-Clause License", "https://github.com/qualcomm/GenieX", "bsd-3-clause.txt", listOf(QUALCOMM_TERMS_URL)),
    ComponentInfo("ggml (bundled in GenieX)", "MIT License", "https://github.com/ggml-org/llama.cpp", "mit.txt"),
    ComponentInfo("Qualcomm QNN / QAIRT runtime libraries", "Qualcomm proprietary license (redistributed with SDK)", QUALCOMM_QNN_URL, null),
    ComponentInfo("AndroidX / Jetpack Compose / Room / DataStore / Navigation", "Apache License 2.0", "https://developer.android.com/jetpack/androidx", "apache-2.0.txt"),
    ComponentInfo("Kotlin + kotlinx.coroutines", "Apache License 2.0", "https://kotlinlang.org", "apache-2.0.txt"),
    ComponentInfo("OkHttp", "Apache License 2.0", "https://square.github.io/okhttp/", "apache-2.0.txt"),
    ComponentInfo("Coil (coil-compose, coil-video)", "Apache License 2.0", "https://github.com/coil-kt/coil", "apache-2.0.txt"),
    ComponentInfo("CLIP tokenizer vocabulary (BPE)", "MIT License", "https://github.com/openai/CLIP", "mit.txt"),
)

// ─── Asset file reader for license text ───

private fun readAssetFile(assetManager: AssetManager, fileName: String): String {
    return try {
        assetManager.open("licenses/$fileName").bufferedReader().useLines { it.fold("") { acc, line -> "$acc\n$line" }.trimStart('\n') }
    } catch (e: Exception) {
        Log.w("Licenses", "Failed to read license asset: $fileName", e)
        ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit, onOpenUrl: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    var showFullText by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licenses_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    stringResource(R.string.licenses_ai_models_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            ModelCatalog.all.forEach { model ->
                val info = ModelLicenseInfo.forModel(model.id)
                item {
                    LicenseModelCard(
                        model = model,
                        info = info,
                        onOpenUrl = { url ->
                            val handler: (String) -> Unit = onOpenUrl ?: fun(url: String) {
                                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                                    Log.w("Licenses", "Not a URL: $url")
                                    return
                                }
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    Log.w("Licenses", "Failed to open URL: $url", e)
                                }
                            }
                            handler(url)
                        },
                    )
                }
            }

            if (!BuildConfig.COMMERCIAL_EDITION) {
                item {
                    Text(
                        stringResource(R.string.licenses_non_commercial_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val nonCommercialModels = ModelCatalog.all.filterNot { it.commercialUse }
                if (nonCommercialModels.isNotEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 8.dp))
                                    Text(
                                        stringResource(R.string.licenses_non_commercial_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                nonCommercialModels.forEach { m ->
                                    val info = ModelLicenseInfo.forModel(m.id)
                                    Text(
                                        text = "\u2022 ${m.shortName} \u2014 ${info?.licenseName ?: m.license}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 36.dp, top = 2.dp),
                                    )
                                }
                                Text(
                                    stringResource(R.string.licenses_non_commercial_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    stringResource(R.string.licenses_software_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            SOFTWARE_COMPONENTS.forEach { comp ->
                item {
                    LicenseComponentCard(
                        comp,
                        onOpenFullText = { fileName -> showFullText = fileName },
                        onOpenUrl = { url -> onOpenUrl?.invoke(url) },
                    )
                }
            }
        }

        if (showFullText != null) {
            val ctx = LocalContext.current
            val assetManager = ctx.assets
            val licenseText = remember(showFullText) {
                when (showFullText) {
                    "apache-2.0.txt" -> readAssetFile(assetManager, "apache-2.0.txt")
                    "bsd-3-clause.txt" -> readAssetFile(assetManager, "bsd-3-clause.txt")
                    "mit.txt" -> readAssetFile(assetManager, "mit.txt")
                    "notice.txt" -> readAssetFile(assetManager, "NOTICE.txt")
                    else -> {
                        Log.w("Licenses", "Unknown license asset: ${showFullText}")
                        ""
                    }
                }
            }
            // Map asset file names to their project URLs for the dialog button.
            val projectUrl = remember(showFullText) {
                when (showFullText) {
                    "apache-2.0.txt" -> "https://developer.android.com/jetpack/androidx"
                    "bsd-3-clause.txt" -> "https://github.com/qualcomm/GenieX"
                    "mit.txt" -> "https://github.com/ggml-org/llama.cpp"
                    else -> null
                }
            }
            val isEmpty = licenseText.isBlank()
            if (isEmpty) {
                Log.w("Licenses", "License text is empty for asset: ${showFullText}")
            }
            FullLicenseDialog(
                title = showFullText!!,
                text = licenseText,
                isEmpty = isEmpty,
                onDismiss = { showFullText = null },
                projectUrl = projectUrl,
                onOpenUrl = { url ->
                    (onOpenUrl ?: { externalUrl ->
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))
                            ctx.startActivity(intent)
                        } catch (e: Exception) {
                            Log.w("Licenses", "Failed to open URL from dialog: $externalUrl", e)
                        }
                    })(url)
                },
            )
        }
    }
}

@Composable
private fun LicenseModelCard(
    model: AiModel,
    info: ModelLicenseInfo?,
    onOpenUrl: (String) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(model.shortName, style = MaterialTheme.typography.titleSmall)
            Text(info?.licenseName ?: model.license, style = MaterialTheme.typography.bodyMedium)

            if (!BuildConfig.COMMERCIAL_EDITION) {
                val commercialLabel = if (model.commercialUse) {
                    stringResource(R.string.licenses_commercial_use_yes)
                } else {
                    stringResource(R.string.licenses_commercial_use_no)
                }
                Text(commercialLabel, style = MaterialTheme.typography.bodySmall)
            }

            info?.attribution?.let { attr ->
                Text(
                    text = attr,
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = TextDecoration.Underline,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        info?.licenseUrl?.let { onOpenUrl(it) }
                            ?: Log.w("Licenses", "No license URL for attribution: $attr")
                    },
                )
            }

            info?.licenseUrl?.let { url ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenUrl(url) }
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.licenses_open_license),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                    )
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.padding(4.dp))
                }
            }
        }
    }
}

@Composable
private fun LicenseComponentCard(comp: ComponentInfo, onOpenFullText: (String) -> Unit, onOpenUrl: (String) -> Unit) {
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        onClick = {
            Log.d("Licenses", "click component=${comp.name} action=" + when {
                comp.assetFileName != null -> "dialog"
                comp.projectUrl != null -> "url"
                else -> "none"
            })
            when {
                comp.assetFileName != null -> onOpenFullText(comp.assetFileName!!)
                comp.projectUrl != null -> onOpenUrl(comp.projectUrl!!)
            }
        },
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(comp.name, style = MaterialTheme.typography.titleSmall)
            Text(comp.license, style = MaterialTheme.typography.bodyMedium)

            if (comp.assetFileName != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = {
                        Log.d("Licenses", "click component=${comp.name} action=dialog")
                        onOpenFullText(comp.assetFileName!!)
                    }) {
                        Text(
                            stringResource(R.string.licenses_view_full_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                        )
                        Icon(Icons.Rounded.Info, null, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            comp.projectUrl?.let { url ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = {
                        Log.d("Licenses", "click component=${comp.name} action=url")
                        safeOpenUrl(context, url, onOpenUrl)
                    }) {
                        Text(
                            stringResource(R.string.licenses_project_page),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                        )
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }

            for (extraUrl in comp.extraLinks) {
                val label = when (extraUrl) {
                    QUALCOMM_TERMS_URL -> stringResource(R.string.licenses_qualcomm_terms)
                    else -> extraUrl
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TextButton(onClick = {
                        Log.d("Licenses", "click component=${comp.name} action=extra_url")
                        safeOpenUrl(context, extraUrl, onOpenUrl)
                    }) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textDecoration = TextDecoration.Underline,
                        )
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    }
}

/**
 * Opens a URL safely: only http/https schemes, try/catch ActivityNotFoundException, Log.w on failure.
 * Falls back to the existing [onOpenUrl] callback if provided.
 */
private fun safeOpenUrl(context: android.content.Context, url: String, onOpenUrl: (String) -> Unit) {
    val uri = Uri.parse(url)
    if (uri.scheme != "http" && uri.scheme != "https") {
        Log.w("Licenses", "Refusing to open non-http(s) URL: $url")
        return
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
        Log.d("Licenses", "click component=<unknown> action=url (external)")
    } catch (e: android.content.ActivityNotFoundException) {
        Log.w("Licenses", "No activity to open URL: $url", e)
    } catch (e: Exception) {
        Log.w("Licenses", "Failed to open URL: $url", e)
    }
}

@Composable
private fun FullLicenseDialog(
    title: String,
    text: String,
    isEmpty: Boolean,
    onDismiss: () -> Unit,
    projectUrl: String?,
    onOpenUrl: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (isEmpty) {
                    Text(
                        text = stringResource(R.string.licenses_asset_read_error, title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        text = text,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Column {
                projectUrl?.let { url ->
                    TextButton(onClick = { onOpenUrl(url) }) {
                        Text(stringResource(R.string.licenses_project_page))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.padding(start = 4.dp))
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
        },
    )
}
