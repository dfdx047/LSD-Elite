package com.dfdx047.lsdelite.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.data.repository.GeneratedImage
import com.dfdx047.lsdelite.data.repository.ImageSettings
import com.dfdx047.lsdelite.ui.components.Composer
import com.dfdx047.lsdelite.viewmodel.ImageViewModel
import kotlin.math.roundToInt

private val TileShape = RoundedCornerShape(16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageScreen(onOpenDrawer: () -> Unit) {
    val vm: ImageViewModel = viewModel(factory = ImageViewModel.Factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    var prompt by rememberSaveable { mutableStateOf("") }
    var viewing by remember { mutableStateOf<GeneratedImage?>(null) }
    var showSettings by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) { Icon(Icons.Rounded.Menu, stringResource(R.string.open_menu)) }
                },
                title = { Text(stringResource(R.string.images_title)) },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Tune, stringResource(R.string.image_settings))
                    }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).imePadding(),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.chipWarning) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(R.string.images_chip_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (state.isSimulated) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(R.string.engine_simulated_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (state.isGenerating) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        GenerationProgress(state.step, state.totalSteps, state.preview?.asImageBitmap(), onCancel = vm::cancel)
                    }
                }
                if (state.images.isEmpty() && !state.isGenerating) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            Modifier.fillMaxWidth().padding(top = 64.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Palette, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                            Text(stringResource(R.string.images_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(state.images, key = { it.file.path }) { image ->
                    AsyncImage(
                        model = image.file,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(TileShape)
                            .clickable { viewing = image },
                    )
                }
            }

            Column(
                Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.error?.let { ErrorCard(it, onDismiss = vm::dismissError) }
                if (state.needsModel) {
                    DownloadCard(
                        modelName = state.model.shortName,
                        status = state.modelStatus,
                        onDownload = vm::downloadModel,
                        onCancel = vm::cancelDownload,
                    )
                }
                Composer(
                    text = prompt,
                    onTextChange = { prompt = it },
                    placeholder = stringResource(R.string.images_hint),
                    onSend = { vm.generate(prompt) },
                    sendEnabled = prompt.isNotBlank() && !state.needsModel,
                    isGenerating = state.isGenerating,
                    onStop = vm::cancel,
                )
            }
        }
    }

    if (showSettings) {
        ImageSettingsSheet(
            settings = state.settings,
            lastSeed = state.lastSeed,
            onChange = vm::updateSettings,
            onDismiss = { showSettings = false },
        )
    }

    viewing?.let { image ->
        ImageViewer(
            image = image,
            onDismiss = { viewing = null },
            onDelete = {
                vm.delete(image)
                viewing = null
            },
            onExport = vm::exportToGallery,
        )
    }
}

@Composable
private fun GenerationProgress(step: Int, total: Int, preview: ImageBitmap?, onCancel: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = TileShape) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                if (preview != null) {
                    Image(preview, null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp).clip(TileShape))
                }
                CircularProgressIndicator(
                    progress = { if (total > 0) step.toFloat() / total else 0f },
                    modifier = Modifier.size(64.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.images_step, step, total), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.images_background_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.model_cancel)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageSettingsSheet(
    settings: ImageSettings,
    lastSeed: Long?,
    onChange: (ImageSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var negative by rememberSaveable { mutableStateOf(settings.negativePrompt) }
    var steps by remember { mutableStateOf(settings.steps.toFloat()) }
    var guidance by remember { mutableStateOf(settings.guidanceScale) }
    var fixedSeed by remember { mutableStateOf(settings.fixedSeed != null) }
    var seedText by rememberSaveable { mutableStateOf((settings.fixedSeed ?: lastSeed ?: 42L).toString()) }
    var vPrediction by remember { mutableStateOf(settings.vPrediction) }
    var vaeScaling by remember { mutableStateOf(settings.vaeScaling) }
    var translatePrompt by remember { mutableStateOf(settings.translatePrompt) }

    fun current() = ImageSettings(
        negativePrompt = negative,
        steps = steps.roundToInt(),
        guidanceScale = (guidance * 2).roundToInt() / 2f,
        fixedSeed = if (fixedSeed) seedText.toLongOrNull() ?: 42L else null,
        vPrediction = vPrediction,
        vaeScaling = vaeScaling,
        translatePrompt = translatePrompt,
    )

    ModalBottomSheet(
        onDismissRequest = {
            onChange(current())
            onDismiss()
        },
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.image_settings), style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = negative,
                onValueChange = { negative = it },
                label = { Text(stringResource(R.string.image_negative)) },
                supportingText = { Text(stringResource(R.string.image_negative_desc)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.image_steps, steps.roundToInt()), style = MaterialTheme.typography.titleSmall)
            Slider(value = steps, onValueChange = { steps = it }, valueRange = 10f..40f, steps = 29)
            Text(
                stringResource(R.string.image_steps_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                stringResource(R.string.image_guidance, "%.1f".format((guidance * 2).roundToInt() / 2f)),
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(value = guidance, onValueChange = { guidance = it }, valueRange = 1f..12f, steps = 21)
            Text(
                stringResource(R.string.image_guidance_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.image_fixed_seed), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.image_fixed_seed_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = fixedSeed, onCheckedChange = { fixedSeed = it })
            }
            if (fixedSeed) {
                OutlinedTextField(
                    value = seedText,
                    onValueChange = { v -> seedText = v.filter { it.isDigit() }.take(12) },
                    label = { Text(stringResource(R.string.image_seed)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            lastSeed?.let {
                Text(
                    stringResource(R.string.image_last_seed, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.image_translate), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.image_translate_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = translatePrompt, onCheckedChange = { translatePrompt = it })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    negative = ImageSettings.DEFAULT_NEGATIVE
                    steps = 20f
                    guidance = 7.5f
                    fixedSeed = false
                    vPrediction = false
                    vaeScaling = false
                    translatePrompt = true
                }) { Text(stringResource(R.string.action_reset)) }
                Box(Modifier.weight(1f))
                Button(onClick = {
                    onChange(current())
                    onDismiss()
                }) { Text(stringResource(R.string.action_save)) }
            }
        }
    }
}

@Composable
private fun ImageViewer(
    image: GeneratedImage,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onExport: (GeneratedImage, (Boolean) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.9f)).clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                AsyncImage(
                    model = image.file,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1f).clip(TileShape),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        onExport(image) { ok ->
                            Toast.makeText(context, if (ok) R.string.saved_gallery else R.string.save_failed, Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.action_save_gallery), Modifier.padding(start = 8.dp), textAlign = TextAlign.Center)
                    }
                    FilledTonalButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.action_delete), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}
