package com.bcw.classeviva.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.bcw.classeviva.ui.components.Card
import com.bcw.classeviva.ui.components.EmptyState
import com.bcw.classeviva.ui.components.Eyebrow
import com.bcw.classeviva.ui.components.PrimaryButton
import com.bcw.classeviva.ui.icons.Icon
import com.bcw.classeviva.ui.shell.LocalUi
import com.bcw.classeviva.ui.shell.ViewerFile
import com.bcw.classeviva.ui.theme.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Anteprima dei documenti d'ufficio (4.1.2): il contenuto letto da `OfficeDocument`, nei colori del
 * tema (anche scuro), con una nota in cima che è un'anteprima semplificata. Testi come pagina che
 * scorre, presentazioni una card per diapositiva, fogli in una griglia con lettere e numeri come in un
 * foglio di calcolo (una scheda per foglio).
 */
@Composable
internal fun OfficeContent(file: ViewerFile) {
    val ui = LocalUi.current
    var loaded by remember(file.file) { mutableStateOf(false) }
    var document by remember(file.file) { mutableStateOf<OfficeDocument?>(null) }
    LaunchedEffect(file.file) {
        document = withContext(Dispatchers.IO) { OfficeDocument.read(file.file, file.name, file.type) }
        loaded = true
    }
    val doc = document
    when {
        !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        doc == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState("Anteprima non disponibile", "file", "Il file non si riesce a leggere: aprilo con un'altra app.") {
                PrimaryButton(onClick = { ui.openExternally(file.file, file.type) }) { Text("Apri con…") }
            }
        }
        doc is OfficeDocument.Text -> if (doc.blocks.isEmpty()) EmptyDocument("Documento vuoto") else TextDocument(doc)
        doc is OfficeDocument.Slides -> if (doc.slides.isEmpty()) EmptyDocument("Presentazione vuota") else SlidesDocument(doc)
        doc is OfficeDocument.Sheets -> if (doc.sheets.isEmpty()) EmptyDocument("Foglio vuoto") else SheetsDocument(doc)
        doc is OfficeDocument.Picture -> PictureDocument(doc.data)
        doc is OfficeDocument.Pdf -> {
            // Il PDF d'anteprima di Pages, Numbers o Keynote: lo stesso visore dei PDF.
            var pdf by remember(file.file) { mutableStateOf<File?>(null) }
            LaunchedEffect(file.file) {
                pdf = withContext(Dispatchers.IO) { File(file.file.parentFile, file.file.name + ".anteprima.pdf").apply { writeBytes(doc.data) } }
            }
            pdf?.let { PdfContent(it) }
        }
    }
}

@Composable
private fun EmptyDocument(title: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { EmptyState(title, "fileText") }
}

/** La nota in cima: l'anteprima mostra il contenuto, non l'aspetto preciso. */
@Composable
private fun PreviewNote() {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Theme.radii.m)).background(Theme.scheme.surfaceContainerHigh).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon("info", size = 18.dp, tint = Theme.scheme.onSurfaceVariant)
        Text(
            "Anteprima semplificata: caratteri e impaginazione possono essere diversi dall'originale.",
            style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp),
        )
    }
}

// MARK: - Testo

@Composable
private fun TextDocument(doc: OfficeDocument.Text) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        SelectionContainer {
            LazyColumn(
                Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item("note") { PreviewNote() }
                itemsIndexed(doc.blocks) { _, block -> BlockView(block) }
                item("end") { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

@Composable
private fun BlockView(block: OfficeBlock, compact: Boolean = false) {
    when (block) {
        is OfficeBlock.Paragraph -> ParagraphView(block, compact)
        is OfficeBlock.Table -> TableView(block)
        is OfficeBlock.Image -> ImageView(block.data)
    }
}

@Composable
private fun ParagraphView(p: OfficeBlock.Paragraph, compact: Boolean = false) {
    if (p.isEmpty) {
        Spacer(Modifier.height(if (compact) 2.dp else 4.dp))
        return
    }
    val base = if (compact) 15 else 16
    val (size, weight) = when (p.heading) {
        1 -> 26 to 600
        2 -> 22 to 600
        3 -> 19 to 600
        0 -> base to 400
        else -> 17 to 650
    }
    val style = Theme.type.style(size, weight, rounded = p.heading in 1..3)
    val align = when (p.align) {
        OfficeAlign.start -> TextAlign.Start
        OfficeAlign.center -> TextAlign.Center
        OfficeAlign.end -> TextAlign.End
        OfficeAlign.justify -> TextAlign.Justify
    }
    val text = annotated(p.runs)
    Row(Modifier.fillMaxWidth().padding(start = (p.level * 20).dp, top = if (p.heading > 0) 6.dp else 0.dp)) {
        p.bullet?.let { mark ->
            Text(mark, style = style, color = Theme.scheme.onSurfaceVariant, modifier = Modifier.widthIn(min = 24.dp).padding(end = 6.dp))
        }
        Text(
            text, style = style, color = Theme.scheme.onSurface, textAlign = align,
            modifier = Modifier.weight(1f).then(if (p.heading > 0) Modifier.semantics { heading() } else Modifier),
        )
    }
}

/** Il testo con grassetto, corsivo, sottolineato, barrato, apici e collegamenti (che si aprono). */
@Composable
private fun annotated(runs: List<OfficeRun>): AnnotatedString {
    val link = Theme.scheme.primary
    return remember(runs, link) {
        buildAnnotatedString {
            for (r in runs) {
                val span = SpanStyle(
                    fontWeight = if (r.bold) FontWeight.Bold else null,
                    fontStyle = if (r.italic) FontStyle.Italic else null,
                    textDecoration = TextDecoration.combine(listOfNotNull(
                        TextDecoration.Underline.takeIf { r.underline },
                        TextDecoration.LineThrough.takeIf { r.strike },
                    )).takeIf { r.underline || r.strike },
                    baselineShift = when (r.baseline) { 1 -> BaselineShift.Superscript; -1 -> BaselineShift.Subscript; else -> null },
                    fontSize = if (r.baseline != 0) 0.75.em else androidx.compose.ui.unit.TextUnit.Unspecified,
                )
                // Le tabulazioni come spazio largo: Compose non le allinea.
                val text = r.text.replace("\t", "\u2003")
                val url = r.link?.takeIf { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("mailto:") }
                if (url != null) {
                    withLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) {
                        withStyle(span) { append(text) }
                    }
                } else withStyle(span) { append(text) }
            }
        }
    }
}

@Composable
private fun TableView(table: OfficeBlock.Table) {
    val columns = table.columns
    if (columns == 0) return
    val line = Theme.scheme.outlineVariant
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxOf(120.dp, (maxWidth - 1.dp) / columns)
        val shape = RoundedCornerShape(Theme.radii.m)
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Column(Modifier.clip(shape).border(1.dp, line, shape)) {
                table.rows.forEachIndexed { index, row ->
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        for (c in 0 until columns) {
                            val cell = row.getOrNull(c) ?: emptyList()
                            Column(
                                Modifier.width(width).fillMaxHeight()
                                    .background(if (index == 0) Theme.scheme.surfaceContainerHigh else Theme.scheme.surfaceContainerLow)
                                    .border(0.5.dp, line).padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                for (p in cell) ParagraphView(p, compact = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImageView(data: ByteArray) {
    var bitmap by remember(data) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(data) { bitmap = withContext(Dispatchers.IO) { runCatching { decodeBytes(data, 2048) }.getOrNull() } }
    // Le immagini che Android non sa leggere (EMF, WMF) non si vedono.
    val b = bitmap ?: return
    Image(
        b.asImageBitmap(), contentDescription = "Immagine", contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(Theme.radii.s)),
    )
}

private fun decodeBytes(data: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
    return BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

@Composable
private fun PictureDocument(data: ByteArray) {
    var bitmap by remember(data) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(data) { mutableStateOf(false) }
    LaunchedEffect(data) {
        bitmap = withContext(Dispatchers.IO) { runCatching { decodeBytes(data, 4096) }.getOrNull() }
        failed = bitmap == null
    }
    val b = bitmap
    when {
        b != null -> Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { PreviewNote() }
            Box(Modifier.weight(1f)) {
                Zoomable { m -> Image(b.asImageBitmap(), contentDescription = "Anteprima del documento", contentScale = ContentScale.Fit, modifier = m.fillMaxSize()) }
            }
        }
        failed -> EmptyDocument("Anteprima non disponibile")
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
    }
}

// MARK: - Presentazioni

@Composable
private fun SlidesDocument(doc: OfficeDocument.Slides) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        SelectionContainer {
            LazyColumn(
                Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("note") { PreviewNote() }
                itemsIndexed(doc.slides, key = { _, s -> s.number }) { _, slide ->
                    Card(Modifier.heightIn(min = 160.dp), padding = 18.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Eyebrow("Diapositiva ${slide.number} di ${doc.slides.size}")
                            if (slide.blocks.isEmpty()) Text("Nessun testo", style = Theme.type.style(14), color = Theme.scheme.onSurfaceVariant)
                            for (b in slide.blocks) BlockView(b, compact = true)
                        }
                    }
                }
                item("end") { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}

// MARK: - Fogli

@Composable
private fun SheetsDocument(doc: OfficeDocument.Sheets) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val index = selected.coerceIn(0, doc.sheets.lastIndex)
    Column(Modifier.fillMaxSize()) {
        if (doc.sheets.size > 1) {
            PrimaryScrollableTabRow(selectedTabIndex = index, containerColor = Theme.scheme.surfaceContainerLowest, edgePadding = 12.dp) {
                doc.sheets.forEachIndexed { i, sheet ->
                    Tab(i == index, onClick = { selected = i }, text = { Text(sheet.name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                }
            }
        }
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { PreviewNote() }
        SheetGrid(doc.sheets[index])
    }
}

/**
 * Un foglio come griglia: in cima le lettere delle colonne (ferme scorrendo in giù), a sinistra i
 * numeri delle righe (fermi scorrendo di lato). Ogni colonna è larga quanto serve al suo testo più lungo,
 * entro un limite.
 */
@Composable
private fun SheetGrid(sheet: OfficeDocument.Sheet) {
    if (sheet.rows.isEmpty() || sheet.columns == 0) {
        EmptyDocument("Foglio vuoto")
        return
    }
    val widths: List<Dp> = remember(sheet) {
        (0 until sheet.columns).map { c ->
            val longest = sheet.rows.maxOf { r -> r.getOrNull(c)?.lines()?.maxOfOrNull { it.length } ?: 0 }
            (longest * 8 + 20).coerceIn(56, 260).dp
        }
    }
    val horizontal = remember(sheet) { ScrollState(0) }
    val line = Theme.scheme.outlineVariant
    val numbers = 44.dp
    @Composable
    fun Cell(text: String, width: Dp, header: Boolean, end: Boolean = false) {
        Box(
            Modifier.width(width).fillMaxHeight().background(if (header) Theme.scheme.surfaceContainerHigh else Theme.scheme.surfaceContainerLowest)
                .border(0.5.dp, line).padding(horizontal = 6.dp, vertical = 5.dp),
            contentAlignment = if (header) Alignment.Center else if (end) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Text(
                text, style = if (header) Theme.type.style(12, 600) else Theme.type.style(14),
                color = if (header) Theme.scheme.onSurfaceVariant else Theme.scheme.onSurface, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    fun numeric(text: String) = text.isNotEmpty() && text.all { it.isDigit() || it in ",.-%€ /:" } && text.any { it.isDigit() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        stickyHeader("columns") {
            Row(Modifier.height(IntrinsicSize.Min)) {
                Cell("", numbers, header = true)
                Row(Modifier.horizontalScroll(horizontal)) {
                    for (c in 0 until sheet.columns) Cell(columnName(c), widths[c], header = true)
                }
            }
        }
        itemsIndexed(sheet.rows) { r, row ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                Cell((r + 1).toString(), numbers, header = true)
                Row(Modifier.horizontalScroll(horizontal)) {
                    for (c in 0 until sheet.columns) {
                        val text = row.getOrNull(c) ?: ""
                        Cell(text, widths[c], header = false, end = numeric(text))
                    }
                }
            }
        }
        if (sheet.truncated) item("truncated") {
            Text(
                "Il foglio continua: qui ci sono le prime ${OfficeDocument.MAX_ROWS} righe e ${OfficeDocument.MAX_COLUMNS} colonne. Aprilo con un'altra app per vederlo tutto.",
                style = Theme.type.style(13), color = Theme.scheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
            )
        }
        item("end") { Spacer(Modifier.navigationBarsPadding()) }
    }
}
