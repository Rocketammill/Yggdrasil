package com.example.ui.workspace

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PdfPageRenderer
import com.example.domain.model.CitedFocus
import com.example.domain.model.DocumentType
import com.example.domain.model.SourceDocument
import com.example.ui.components.HighlightedPassageText
import com.example.ui.components.SourceTypeBadge
import com.example.ui.theme.YggdrasilThemeTokens

@Composable
fun DocumentViewerPane(
    sources: List<SourceDocument>,
    activeSource: SourceDocument?,
    activePageNumber: Int,
    activePageText: String,
    cookbookEntries: List<com.example.domain.model.CookbookEntry>,
    citedFocus: CitedFocus?,
    searchQuery: String,
    showPdfTextMode: Boolean,
    pdfPageRenderer: PdfPageRenderer,
    onSelectSource: (String) -> Unit,
    onPageChange: (Int) -> Unit,
    onTogglePdfTextMode: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNextSearchMatch: () -> Unit,
    onDismissCitation: () -> Unit,
    onGoToSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    var showSearchBar by remember { mutableStateOf(false) }
    var showCookbookIndex by remember { mutableStateOf(false) }

    if (sources.isEmpty() || activeSource == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "Document viewer",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Import PDF, DOCX, or TXT sources to read pages and inspect clickable citations alongside chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onGoToSources) {
                    Text("Go to Sources")
                }
            }
        }
        return
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(activeSource.id, activePageNumber, citedFocus?.triggerToken) {
        scrollState.scrollTo(0)
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Source selector strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(items = sources, key = { it.id }) { source ->
                FilterChip(
                    selected = source.id == activeSource.id,
                    onClick = { onSelectSource(source.id) },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SourceTypeBadge(type = source.type)
                            Text(
                                text = source.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(end = 2.dp)
                            )
                        }
                    },
                    modifier = Modifier.testTag("viewer_source_chip_${source.id}")
                )
            }
        }

        // Page Controls + Search + PDF Text Toggle
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onPageChange(activePageNumber - 1) },
                        enabled = activePageNumber > 1,
                        modifier = Modifier.testTag("viewer_prev_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                            contentDescription = "Previous page"
                        )
                    }
                    Text(
                        text = "Page $activePageNumber / ${activeSource.pageCount}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { onPageChange(activePageNumber + 1) },
                        enabled = activePageNumber < activeSource.pageCount,
                        modifier = Modifier.testTag("viewer_next_page_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                            contentDescription = "Next page"
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (cookbookEntries.isNotEmpty()) {
                        TextButton(
                            onClick = { showCookbookIndex = !showCookbookIndex },
                            modifier = Modifier.testTag("viewer_cookbook_index_toggle")
                        ) {
                            Text(
                                text = if (showCookbookIndex) "Hide index" else "Index (${cookbookEntries.size})",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                    if (activeSource.type == DocumentType.PDF) {
                        IconButton(
                            onClick = onTogglePdfTextMode,
                            modifier = Modifier.testTag("viewer_toggle_pdf_mode")
                        ) {
                            Icon(
                                imageVector = if (showPdfTextMode) Icons.Outlined.Image else Icons.Outlined.Article,
                                contentDescription = if (showPdfTextMode) "Show rendered PDF page" else "Show extracted text",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showSearchBar = !showSearchBar },
                        modifier = Modifier.testTag("viewer_search_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.hint_search_document),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showCookbookIndex && cookbookEntries.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                items(items = cookbookEntries) { entry ->
                    Surface(
                        onClick = {
                            onPageChange(entry.pageNumber)
                            showCookbookIndex = false
                        },
                        color = if (entry.pageNumber == activePageNumber) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.border(1.dp, extended.hairline, RoundedCornerShape(10.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Page ${entry.pageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Normal,
                                color = extended.subtleText
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.hint_search_document)) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = extended.hairline
                    ),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onNextSearchMatch) {
                    Text("Find")
                }
            }
        }

        HorizontalDivider(color = extended.hairline)

        // Viewer Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Cited Passage Callout Banner
            val activeCitation = citedFocus?.takeIf {
                it.sourceId == activeSource.id && it.pageNumber == activePageNumber
            }
            if (activeCitation != null) {
                Surface(
                    color = extended.citationHighlight,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .testTag("cited_passage_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FormatQuote,
                            contentDescription = null,
                            tint = extended.citationBadgeContent,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cited passage · Page ${activeCitation.pageNumber}",
                                style = MaterialTheme.typography.labelSmall,
                                color = extended.citationBadgeContent
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = activeCitation.passage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        IconButton(onClick = onDismissCitation) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Dismiss highlight",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Real PDF Page Bitmap vs Editorial Text Page
            if (activeSource.type == DocumentType.PDF && !showPdfTextMode) {
                PdfPageSheet(
                    filePath = activeSource.localPath,
                    pageIndex = (activePageNumber - 1).coerceAtLeast(0),
                    renderer = pdfPageRenderer
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, extended.hairline, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = activeSource.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.subtleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "p. $activePageNumber",
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.subtleText
                            )
                        }
                        HorizontalDivider(color = extended.hairline)
                        HighlightedPassageText(
                            fullText = activePageText.ifBlank { "No extracted text on this page." },
                            highlightedPassage = activeCitation?.passage,
                            searchQuery = searchQuery
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageSheet(
    filePath: String,
    pageIndex: Int,
    renderer: PdfPageRenderer
) {
    var bitmap by remember(filePath, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var error by remember(filePath, pageIndex) { mutableStateOf<String?>(null) }
    var isLoading by remember(filePath, pageIndex) { mutableStateOf(true) }

    LaunchedEffect(filePath, pageIndex) {
        isLoading = true
        error = null
        renderer.renderPage(filePath, pageIndex)
            .onSuccess { rendered ->
                bitmap = rendered
                isLoading = false
            }
            .onFailure { err ->
                error = err.localizedMessage ?: "Unable to render PDF page."
                isLoading = false
            }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, YggdrasilThemeTokens.extended.hairline, RoundedCornerShape(14.dp))
    ) {
        when {
            isLoading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(strokeWidth = 2.5.dp)
            }
            error != null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            bitmap != null -> Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "Rendered PDF page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
            )
        }
    }
}
