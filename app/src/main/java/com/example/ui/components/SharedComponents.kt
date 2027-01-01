package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.Citation
import com.example.domain.model.DocumentType
import com.example.domain.model.EngineMode
import com.example.ui.theme.YggdrasilThemeTokens

@Composable
fun EngineStatusPill(
    mode: EngineMode,
    hasRemoteUrl: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    val (dotColor, label, containerColor, contentColor) = when {
        mode == EngineMode.ODYSSEUS_REMOTE && hasRemoteUrl -> Quadruple(
            extended.verifiedContent,
            "Odysseus",
            extended.verifiedContainer,
            extended.verifiedContent
        )
        mode == EngineMode.ODYSSEUS_REMOTE -> Quadruple(
            MaterialTheme.colorScheme.error,
            "Setup server",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        mode == EngineMode.ON_DEVICE -> Quadruple(
            MaterialTheme.colorScheme.primary,
            "On-device",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        else -> Quadruple(
            extended.citationBadgeContent,
            "Preview",
            extended.citationBadgeContainer,
            extended.citationBadgeContent
        )
    }

    val icon = when (mode) {
        EngineMode.ODYSSEUS_REMOTE -> Icons.Outlined.CloudDone
        EngineMode.ON_DEVICE -> Icons.Outlined.Memory
        EngineMode.PREVIEW -> Icons.Outlined.Tune
    }

    Surface(
        onClick = onClick,
        color = containerColor,
        shape = RoundedCornerShape(50),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("engine_status_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
fun SourceTypeBadge(
    type: DocumentType,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    val (bg, fg) = when (type) {
        DocumentType.PDF -> extended.citationBadgeContainer to extended.citationBadgeContent
        DocumentType.DOCX -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        DocumentType.TXT -> extended.verifiedContainer to extended.verifiedContent
        DocumentType.MD -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        DocumentType.JSON -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = type.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun CookbookBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "COOKBOOK",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1
        )
    }
}

@Composable
fun PreviewModeBanner(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = extended.citationBadgeContainer.copy(alpha = 0.65f),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = extended.citationBadgeContent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Preview mode · AI answers require Firebase or your Odysseus server",
                style = MaterialTheme.typography.bodySmall,
                color = extended.citationBadgeContent,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("preview_banner_settings_button")
            ) {
                Text(
                    text = "Server",
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.citationBadgeContent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun CitationChip(
    citation: Citation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .border(1.dp, extended.hairline, RoundedCornerShape(10.dp))
            .testTag("citation_chip_${citation.index}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(extended.citationBadgeContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = citation.index.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.citationBadgeContent
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = citation.sourceTitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Page ${citation.pageNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Normal,
                    color = extended.subtleText,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Outlined.MenuBook,
                contentDescription = "Open cited page",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun FormattedAnswerText(
    content: String,
    citations: List<Citation>,
    isStreaming: Boolean,
    onCitationClick: (Citation) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = YggdrasilThemeTokens.extended
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val citationMap = remember(citations) { citations.associateBy { it.index } }

    val annotated: AnnotatedString = remember(content, citationMap, primaryColor, extended.citationBadgeContent, extended.citationBadgeContainer, onSurface) {
        buildAnnotatedString {
            val tokenRegex = Regex("""(\*\*(.+?)\*\*)|(\[(\d+)])""")
            var lastIndex = 0
            for (match in tokenRegex.findAll(content)) {
                if (match.range.first > lastIndex) {
                    append(content.substring(lastIndex, match.range.first))
                }
                val boldText = match.groups[2]?.value
                val citationNum = match.groups[4]?.value?.toIntOrNull()
                when {
                    boldText != null -> {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = onSurface)) {
                            append(boldText)
                        }
                    }
                    citationNum != null && citationMap.containsKey(citationNum) -> {
                        val target = citationMap.getValue(citationNum)
                        pushLink(
                            LinkAnnotation.Clickable(
                                tag = "cite_$citationNum",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = extended.citationBadgeContent,
                                        background = extended.citationBadgeContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                ),
                                linkInteractionListener = { onCitationClick(target) }
                            )
                        )
                        append("\u00A0$citationNum\u00A0")
                        pop()
                    }
                    else -> append(match.value)
                }
                lastIndex = match.range.last + 1
            }
            if (lastIndex < content.length) {
                append(content.substring(lastIndex))
            }
        }
    }

    Column(modifier = modifier) {
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyLarge,
            color = onSurface
        )
        if (isStreaming) {
            Spacer(modifier = Modifier.height(6.dp))
            StreamingCursorIndicator()
        }
    }
}

@Composable
fun StreamingCursorIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "streaming_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )
    Row(
        modifier = modifier.alpha(alpha),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(width = 8.dp, height = 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.secondary)
        )
        Text(
            text = "Streaming response…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun HighlightedPassageText(
    fullText: String,
    highlightedPassage: String?,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val highlightColor = YggdrasilThemeTokens.extended.citationHighlight
    val searchBg = MaterialTheme.colorScheme.primaryContainer
    val onSurface = MaterialTheme.colorScheme.onSurface

    val annotated = remember(fullText, highlightedPassage, searchQuery, highlightColor, searchBg, onSurface) {
        buildAnnotatedString {
            append(fullText)
            val normalizedSnippet = highlightedPassage?.trim()?.take(180).orEmpty()
            if (normalizedSnippet.length >= 12) {
                val probe = normalizedSnippet.take(80)
                val idx = fullText.indexOf(probe, ignoreCase = true)
                if (idx >= 0) {
                    val end = (idx + normalizedSnippet.length).coerceAtMost(fullText.length)
                    addStyle(
                        style = SpanStyle(
                            background = highlightColor,
                            fontWeight = FontWeight.Medium,
                            color = onSurface
                        ),
                        start = idx,
                        end = end
                    )
                }
            }
            val q = searchQuery.trim()
            if (q.length >= 2) {
                var start = 0
                while (start < fullText.length) {
                    val found = fullText.indexOf(q, startIndex = start, ignoreCase = true)
                    if (found < 0) break
                    addStyle(
                        style = SpanStyle(
                            background = searchBg,
                            fontWeight = FontWeight.SemiBold,
                            color = onSurface
                        ),
                        start = found,
                        end = (found + q.length).coerceAtMost(fullText.length)
                    )
                    start = found + q.length
                }
            }
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
        color = onSurface,
        modifier = modifier
    )
}
