package com.dfdx047.lsdelite.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R

/**
 * Caixa de mensagem presa na parte de baixo (como no Gemini/Claude): texto em cima, ações
 * embaixo. O [text] é estado LOCAL da tela — nunca faz ida e volta por um StateFlow do
 * ViewModel enquanto se digita (era isso que fazia o cursor pular/voltar no meio da palavra).
 */
@Composable
fun Composer(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    onSend: () -> Unit,
    sendEnabled: Boolean,
    modifier: Modifier = Modifier,
    isGenerating: Boolean = false,
    onStop: () -> Unit = {},
    isListening: Boolean = false,
    onMic: (() -> Unit)? = null,
    onAttachMedia: (() -> Unit)? = null,
    onAttachFile: (() -> Unit)? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    enabled: Boolean = true,
    header: (@Composable () -> Unit)? = null,
) {
    var attachMenu by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 6.dp)) {
            if (header != null) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) { header() }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (text.isEmpty()) {
                    Text(
                        if (isListening) stringResource(R.string.listening) else placeholder,
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    enabled = enabled,
                    textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 8,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onAttachMedia != null || onAttachFile != null) {
                    Box {
                        IconButton(onClick = { attachMenu = true }, enabled = enabled) {
                            Icon(Icons.Rounded.Add, stringResource(R.string.action_attach))
                        }
                        DropdownMenu(expanded = attachMenu, onDismissRequest = { attachMenu = false }) {
                            onAttachMedia?.let { pick ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.attach_media)) },
                                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                    onClick = { attachMenu = false; pick() },
                                )
                            }
                            onAttachFile?.let { pick ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.attach_file)) },
                                    leadingIcon = { Icon(Icons.Rounded.Description, null) },
                                    onClick = { attachMenu = false; pick() },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (onMic != null && !isGenerating) {
                    IconButton(
                        onClick = onMic,
                        enabled = enabled,
                        colors = if (isListening) {
                            IconButtonDefaults.filledIconButtonColors()
                        } else {
                            IconButtonDefaults.iconButtonColors()
                        },
                    ) {
                        Icon(
                            Icons.Rounded.Mic,
                            stringResource(if (isListening) R.string.action_stop_listening else R.string.action_mic),
                        )
                    }
                }
                Spacer(Modifier.size(4.dp))
                if (isGenerating) {
                    FilledIconButton(onClick = onStop) {
                        Icon(Icons.Rounded.Stop, stringResource(R.string.action_stop))
                    }
                } else {
                    FilledIconButton(onClick = onSend, enabled = enabled && sendEnabled) {
                        Icon(Icons.AutoMirrored.Rounded.Send, stringResource(R.string.action_send))
                    }
                }
            }
        }
    }
}
