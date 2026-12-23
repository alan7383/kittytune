package dev.jeziellago.compose.markdowntext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/** Release notes: titles, lists, bold, italics and links. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default, color: Color = Color.Unspecified) {
    val link = MaterialTheme.colorScheme.primary; val title = MaterialTheme.typography.titleMedium
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        for (line in markdown.lines()) {
            val text = line.trim(); if (text.isEmpty() || text.all { it == '-' }) continue
            val level = text.takeWhile { it == '#' }.length
            when {
                level in 1..6 -> Text(inline(text.drop(level).trim(), link), color = color, style = title, fontWeight = FontWeight.Bold)
                text.startsWith("- ") || text.startsWith("* ") -> Row(Modifier.padding(start = (8 + (line.length - line.trimStart().length) * 6).dp), Arrangement.spacedBy(8.dp)) { Text("•", color = color, style = style); Text(inline(text.drop(2), link), color = color, style = style) }
                else -> Text(inline(text, link), color = color, style = style)
            }
        }
    }
}
private val marks = Regex("""\*\*(.+?)\*\*|\[([^\]]+)]\((\S+?)\)|(https?://\S+)|(?<!\w)[*_](.+?)[*_](?!\w)""")
private fun inline(text: String, link: Color): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in marks.findAll(text)) {
        append(text.substring(at, m.range.first)); at = m.range.last + 1
        val (bold, label, address, bare, italic) = m.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
            italic.isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
            else -> withLink(LinkAnnotation.Url(address.ifEmpty { bare }, TextLinkStyles(SpanStyle(color = link)))) { append(label.ifEmpty { bare }) }
        }
    }
    append(text.substring(at))
}
