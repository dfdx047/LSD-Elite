package com.dfdx047.lsdelite.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.dfdx047.lsdelite.R
import com.dfdx047.lsdelite.ui.theme.MonoStyle
import kotlinx.coroutines.delay

/** Segmento de uma resposta em Markdown: texto corrido ou bloco de código cercado (```). */
sealed interface MdSegment {
    data class Prose(val text: String) : MdSegment
    data class Code(val language: String, val code: String, val closed: Boolean) : MdSegment
}

/** Separa blocos ``` ``` do texto. Tolera bloco ainda aberto durante o streaming. */
fun parseMarkdownSegments(source: String): List<MdSegment> {
    val out = mutableListOf<MdSegment>()
    var cursor = 0
    while (cursor < source.length) {
        val open = source.indexOf("```", cursor)
        if (open < 0) {
            out += MdSegment.Prose(source.substring(cursor))
            break
        }
        if (open > cursor) out += MdSegment.Prose(source.substring(cursor, open))
        val langEnd = source.indexOf('\n', open + 3).let { if (it < 0) source.length else it }
        val lang = source.substring(open + 3, langEnd).trim()
        val codeStart = (langEnd + 1).coerceAtMost(source.length)
        val close = source.indexOf("```", codeStart)
        if (close < 0) {
            out += MdSegment.Code(lang, source.substring(codeStart), closed = false)
            break
        }
        out += MdSegment.Code(lang, source.substring(codeStart, close).trimEnd('\n'), closed = true)
        cursor = close + 3
    }
    return out.filterNot { it is MdSegment.Prose && it.text.isBlank() }
}

/** Markdown inline simples: **negrito**, *itálico* e `código`. */
fun inlineMarkdown(text: String, codeBackground: Color): AnnotatedString = buildAnnotatedString {
    val regex = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`|\\*(.+?)\\*")
    var last = 0
    for (m in regex.findAll(text)) {
        append(text.substring(last, m.range.first))
        when {
            m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            m.groups[2] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                append(" ${m.groupValues[2]} ")
            }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[3]) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

@Composable
fun MarkdownContent(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val segments = remember(text) { parseMarkdownSegments(text) }
    val codeBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        segments.forEach { seg ->
            when (seg) {
                is MdSegment.Prose -> Text(
                    inlineMarkdown(seg.text.trim('\n'), codeBg),
                    style = MaterialTheme.typography.bodyLarge,
                    color = color,
                )
                is MdSegment.Code -> CodeBlock(seg.language, seg.code)
            }
        }
    }
}

// ---------------- Code block ----------------

private object CodeColors {
    val background = Color(0xFF0D1117)
    val header = Color(0xFF161B22)
    val text = Color(0xFFE6EDF3)
    val keyword = Color(0xFFFF7B72)
    val string = Color(0xFFA5D6FF)
    val comment = Color(0xFF8B949E)
    val number = Color(0xFF79C0FF)
    val type = Color(0xFFD2A8FF)
    val label = Color(0xFF8B949E)
}

private val KEYWORDS = setOf(
    // Kotlin / Java
    "fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum", "when", "if", "else", "for",
    "while", "do", "return", "import", "package", "private", "public", "protected", "internal", "override",
    "suspend", "try", "catch", "finally", "throw", "null", "true", "false", "this", "super", "is", "in", "as",
    "static", "final", "new", "void", "int", "boolean", "companion", "lateinit", "const", "break", "continue",
    // Python
    "def", "lambda", "None", "True", "False", "from", "with", "yield", "async", "await", "pass", "elif",
    "and", "or", "not", "self",
    // JS / TS
    "function", "let", "const", "export", "default", "typeof", "undefined", "extends", "implements",
    // C / Rust / Go
    "struct", "impl", "pub", "mut", "match", "use", "go", "func", "chan", "defer", "auto", "unsigned",
)

private val TOKEN_REGEX = Regex(
    "(//[^\\n]*|#(?![a-zA-Z_]*include)[^\\n]*|/\\*[\\s\\S]*?\\*/)" + // 1 comentários
        "|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')" + // 2 strings
        "|(\\b\\d+(?:\\.\\d+)?[fFLl]?\\b)" + // 3 números
        "|(\\b[A-Za-z_][A-Za-z0-9_]*\\b)", // 4 identificadores
)

/** Syntax highlighting básico e agnóstico de linguagem. */
fun highlightCode(code: String, language: String): AnnotatedString = buildAnnotatedString {
    val hashIsComment = language.lowercase() in setOf("python", "py", "bash", "sh", "shell", "yaml", "yml", "ruby", "toml", "")
    var last = 0
    for (m in TOKEN_REGEX.findAll(code)) {
        append(code.substring(last, m.range.first))
        val token = m.value
        val style = when {
            m.groups[1] != null -> if (token.startsWith("#") && !hashIsComment) null else SpanStyle(color = CodeColors.comment, fontStyle = FontStyle.Italic)
            m.groups[2] != null -> SpanStyle(color = CodeColors.string)
            m.groups[3] != null -> SpanStyle(color = CodeColors.number)
            token in KEYWORDS -> SpanStyle(color = CodeColors.keyword, fontWeight = FontWeight.SemiBold)
            token.first().isUpperCase() -> SpanStyle(color = CodeColors.type)
            else -> null
        }
        if (style != null) withStyle(style) { append(token) } else append(token)
        last = m.range.last + 1
    }
    append(code.substring(last))
}

@Composable
fun CodeBlock(language: String, code: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val highlighted = remember(code, language) { highlightCode(code, language) }
    val shape = RoundedCornerShape(24.dp)

    Column(
        modifier
            .fillMaxWidth()
            .background(CodeColors.background, shape),
    ) {
        // Cabeçalho com o botão Copiar (Pill) ancorado no topo
        Row(
            Modifier
                .fillMaxWidth()
                .background(CodeColors.header, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                language.ifBlank { "code" },
                style = MonoStyle,
                color = CodeColors.label,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Icon(
                    if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Box(Modifier.size(6.dp))
                Text(stringResource(if (copied) R.string.action_copied else R.string.action_copy))
            }
        }
        SelectionContainer {
            Text(
                highlighted,
                style = MonoStyle,
                color = CodeColors.text,
                softWrap = false,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            )
        }
    }
}
