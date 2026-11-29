package com.bcw.classeviva.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.theme.Theme

/** Un blocco delle note di rilascio (come `ReleaseNotesText` di iOS e `releaseNotesHTML` del web). */
sealed interface ReleaseBlock {
    data class Heading(val level: Int, val text: String) : ReleaseBlock
    data class Paragraph(val text: String) : ReleaseBlock
    /** `depth` 0 per le voci in cima, 1 per quelle rientrate sotto. */
    data class Bullet(val text: String, val depth: Int = 0) : ReleaseBlock
    data class Numbered(val number: String, val text: String) : ReleaseBlock
    data class Quote(val text: String) : ReleaseBlock
    /** Una riga vuota: un po' di spazio in più. */
    data object Gap : ReleaseBlock
}

/** Un pezzo di testo in riga con il suo stile (e l'indirizzo, se è un collegamento). */
data class InlineSpan(
    val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false, val url: String? = null,
)

private val headingLine = Regex("^(#+)\\s*(.*)$")
private val bulletLine = Regex("^[-*+]\\s+(.*)$")
private val numberedLine = Regex("^(\\d+)\\.\\s+(.*)$")

/**
 * Le note come blocchi: titoli, elenchi puntati (anche rientrati) e numerati, citazioni e paragrafi,
 * una riga per blocco e le righe vuote come spazi (il Markdown delle release di GitHub). Il primo
 * titolo di primo livello (es. "BCW v4.1") si salta: c'è già in cima al foglio. Immagini, HTML e
 * righe orizzontali no. Come iOS e il web.
 */
fun releaseBlocks(markdown: String): List<ReleaseBlock> {
    val blocks = mutableListOf<ReleaseBlock>()
    var skippedTitle = false
    for (raw in markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
        val indent = raw.takeWhile { it == ' ' || it == '\t' }.length
        val line = raw.trim()
        if (line.isEmpty()) {
            if (blocks.isNotEmpty() && blocks.last() != ReleaseBlock.Gap) blocks += ReleaseBlock.Gap
            continue
        }
        if (line.startsWith("<") || line.startsWith("![") || line.startsWith("---")) continue
        val heading = headingLine.matchEntire(line)
        val bullet = bulletLine.matchEntire(line)
        val numbered = numberedLine.matchEntire(line)
        when {
            heading != null -> {
                val level = heading.groupValues[1].length
                if (level == 1 && !skippedTitle && blocks.all { it == ReleaseBlock.Gap }) skippedTitle = true
                else blocks += ReleaseBlock.Heading(level, heading.groupValues[2])
            }
            bullet != null -> blocks += ReleaseBlock.Bullet(bullet.groupValues[1], indent / 2)
            numbered != null -> blocks += ReleaseBlock.Numbered(numbered.groupValues[1], numbered.groupValues[2])
            line.startsWith(">") -> blocks += ReleaseBlock.Quote(line.trimStart('>').trim())
            else -> blocks += ReleaseBlock.Paragraph(line)
        }
    }
    while (blocks.firstOrNull() == ReleaseBlock.Gap) blocks.removeAt(0)
    while (blocks.lastOrNull() == ReleaseBlock.Gap) blocks.removeAt(blocks.lastIndex)
    return blocks
}

/** Codice, collegamenti `[testo](https://…)`, grassetto, corsivo e indirizzi https lasciati così. */
private val inlineToken = Regex(
    "`([^`]+)`" +
        "|\\[([^\\]]+)]\\((https?://[^\\s)]+)\\)" +
        "|\\*\\*(.+?)\\*\\*|__(.+?)__" +
        "|(?<![*\\w])\\*(?![\\s*])(.+?)(?<![\\s*])\\*(?!\\*)" +
        "|(?<!\\w)_(?![\\s_])(.+?)(?<![\\s_])_(?!\\w)" +
        "|(https://[^\\s<)]+)",
)

/** Il testo di una riga con grassetto, corsivo, codice e collegamenti (anche uno dentro l'altro). */
fun inlineSpans(text: String, bold: Boolean = false, italic: Boolean = false): List<InlineSpan> {
    val spans = mutableListOf<InlineSpan>()
    var last = 0
    for (match in inlineToken.findAll(text)) {
        if (match.range.first > last) spans += InlineSpan(text.substring(last, match.range.first), bold, italic)
        val g = match.groups
        when {
            g[1] != null -> spans += InlineSpan(g[1]!!.value, bold, italic, code = true)
            g[2] != null -> spans += inlineSpans(g[2]!!.value, bold, italic).map { it.copy(url = g[3]!!.value) }
            g[4] != null || g[5] != null -> spans += inlineSpans((g[4] ?: g[5])!!.value, true, italic)
            g[6] != null || g[7] != null -> spans += inlineSpans((g[6] ?: g[7])!!.value, bold, true)
            g[8] != null -> {
                // La punteggiatura in fondo non fa parte dell'indirizzo; il testo mostrato è senza "https://".
                val full = g[8]!!.value
                val url = full.trimEnd('.', ',', ';', ':', '!', '?')
                spans += InlineSpan(url.removePrefix("https://"), bold, italic, url = url)
                if (url.length < full.length) spans += InlineSpan(full.substring(url.length), bold, italic)
            }
        }
        last = match.range.last + 1
    }
    if (last < text.length) spans += InlineSpan(text.substring(last), bold, italic)
    return spans
}

@Composable
private fun annotated(text: String): AnnotatedString {
    val ui = LocalUi.current
    val primary = Theme.scheme.primary
    val codeBackground = Theme.scheme.surfaceContainerHighest
    val links = TextLinkStyles(style = SpanStyle(color = primary, textDecoration = TextDecoration.Underline))
    return remember(text, primary, codeBackground) {
        buildAnnotatedString {
            for (span in inlineSpans(text)) {
                val style = SpanStyle(
                    fontWeight = if (span.bold) FontWeight.SemiBold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    // Il codice su un fondo, come `<code>` del web.
                    fontFamily = if (span.code) FontFamily.Monospace else null,
                    fontSize = if (span.code) 14.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                    background = if (span.code) codeBackground else androidx.compose.ui.graphics.Color.Unspecified,
                )
                val url = span.url
                if (url != null) {
                    // In una scheda del browser, come gli altri collegamenti di BCW.
                    withLink(LinkAnnotation.Url(url, links) { ui.openUrl(url) }) { withStyle(style) { append(span.text) } }
                } else if (style == SpanStyle()) append(span.text) else withStyle(style) { append(span.text) }
            }
        }
    }
}

/**
 * Le note di una release, con il loro ritmo (come iOS e il web): in un contenitore, titoli nel colore
 * primario, elenchi con un biscotto per punto, numeri nel primario, citazioni con la barra a sinistra.
 * Il testo si può selezionare.
 */
@Composable
fun ReleaseNotesText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { releaseBlocks(markdown) }
    val body = Theme.type.style(16, lineHeight = 22.sp)
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.xl)).background(Theme.scheme.surfaceContainer).padding(18.dp)) {
        if (blocks.isEmpty()) {
            Text("Nessuna nota per questa versione.", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
            return@Box
        }
        SelectionContainer {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (block in blocks) ReleaseBlockView(block, body)
            }
        }
    }
}

@Composable
private fun ReleaseBlockView(block: ReleaseBlock, body: TextStyle) {
    val s = Theme.scheme
    when (block) {
        is ReleaseBlock.Heading -> {
            val size = when { block.level <= 2 -> 20; block.level == 3 -> 17; else -> 15 }
            Text(
                annotated(block.text), style = Theme.type.style(size, 650, rounded = block.level <= 3, lineHeight = (size + 6).sp),
                color = if (block.level <= 3) s.primary else s.onSurface, modifier = Modifier.padding(top = 4.dp),
            )
        }
        is ReleaseBlock.Paragraph -> Text(annotated(block.text), style = body, color = s.onSurface)
        is ReleaseBlock.Bullet -> Row(Modifier.padding(start = 18.dp * minOf(block.depth, 3)), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            // Il punto è un biscotto nel primario (nelle voci rientrate un cerchio), centrato sulla prima riga.
            BulletDot(block.depth, body)
            Text(annotated(block.text), style = body, color = s.onSurface, modifier = Modifier.weight(1f))
        }
        is ReleaseBlock.Numbered -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${block.number}.", style = Theme.type.numeral(15, 650).copy(lineHeight = body.lineHeight), color = s.primary)
            Text(annotated(block.text), style = body, color = s.onSurface, modifier = Modifier.weight(1f))
        }
        is ReleaseBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(s.outlineVariant))
            Text(annotated(block.text), style = Theme.type.style(14, lineHeight = 20.sp), color = s.onSurfaceVariant, modifier = Modifier.weight(1f))
        }
        ReleaseBlock.Gap -> Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun BulletDot(depth: Int, body: TextStyle) {
    val dot: Dp = 8.dp
    val line = with(LocalDensity.current) { body.lineHeight.toDp() }
    Box(Modifier.height(line), contentAlignment = Alignment.Center) {
        Shaped(if (depth == 0) "cookie4Sided" else "circle", if (depth == 0) Theme.scheme.primary else Theme.scheme.onSurfaceVariant, dot) {}
    }
}
