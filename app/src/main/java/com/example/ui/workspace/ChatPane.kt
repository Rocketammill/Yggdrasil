package com.example.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.UploadFile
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.ChatMessage
import com.example.domain.model.Citation
import com.example.domain.model.EngineMode
import com.example.domain.model.MessageRole
import com.example.ui.components.CitationChip
import com.example.ui.components.FormattedAnswerText
import com.example.ui.components.PreviewModeBanner
import com.example.ui.theme.YggdrasilThemeTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatPane(
    messages: List<ChatMessage>,
    engineMode: EngineMode,
    selectedSourceCount: Int,
    totalSourceCount: Int,
    isStreaming: Boolean,
    streamingText: String,
    streamingCitations: List<Citation>,
    onSendQuestion: (String) -> Unit,
    onStopStreaming: () -> Unit,
    onCitationClick: (Citation) -> Unit,
    onUploadPdf: () -> Unit,
    onUploadCookbook: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoToSources: () -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var showAttachMenu by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(messages.size, isStreaming, streamingText.length) {
        val lastIdx = messages.size + (if (isStreaming) 1 else 0)
        if (lastIdx > 0) {
            runCatching { listState.animateScrollToItem(lastIdx) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (engineMode == EngineMode.PREVIEW) {
                item(key = "preview_banner") {
                    PreviewModeBanner(onOpenSettings = onOpenSettings)
                }
            }

            if (messages.isEmpty() && !isStreaming) {
                item(key = "empty_chat") {
                    EmptyChatState(
                        hasSources = totalSourceCount > 0,
                        onGoToSources = onGoToSources,
                        onSelectPrompt = { prompt ->
                            onSendQuestion(prompt)
                        }
                    )
                }
            }

            items(items = messages, key = { it.id }) { msg ->
                when (msg.role) {
                    MessageRole.USER -> UserQuestionCard(content = msg.content)
                    MessageRole.ASSISTANT -> AssistantAnswerCard(
                        content = msg.content,
                        citations = msg.citations,
                        isStreaming = false,
                        isPreview = msg.isPreviewResponse,
                        engineLabel = msg.engineLabel,
                        onCitationClick = onCitationClick,
                        onCopy = { clipboard.setText(AnnotatedString(msg.content)) }
                    )
                    MessageRole.SYSTEM_ERROR -> ErrorMessageCard(
                        message = msg.content,
                        engineMode = engineMode,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            if (isStreaming) {
                item(key = "streaming_message") {
                    AssistantAnswerCard(
                        content = streamingText.ifEmpty { "Consulting your sources…" },
                        citations = streamingCitations,
                        isStreaming = true,
                        isPreview = engineMode == EngineMode.PREVIEW,
                        engineLabel = engineMode.displayName,
                        onCitationClick = onCitationClick,
                        onCopy = {}
                    )
                }
            }
        }

        HorizontalDivider(color = YggdrasilThemeTokens.extended.hairline)

        // Grounded Composer
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (totalSourceCount == 0) {
                        "No sources imported yet"
                    } else {
                        "$selectedSourceCount of $totalSourceCount sources selected for context"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = YggdrasilThemeTokens.extended.subtleText
                )
                if (totalSourceCount == 0) {
                    TextButton(onClick = onGoToSources) {
                        Text(
                            text = "Add sources",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box {
                    IconButton(
                        onClick = { showAttachMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("chat_attach_button")
                    ) {
                        Icon(
                            imageVector = androidx.compose.material.icons.Icons.Outlined.AttachFile,
                            contentDescription = "Upload PDF or cookbook",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = showAttachMenu,
                        onDismissRequest = { showAttachMenu = false }
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Upload PDF") },
                            leadingIcon = {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Outlined.UploadFile,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showAttachMenu = false
                                onUploadPdf()
                            }
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Upload Cookbook") },
                            leadingIcon = {
                                Icon(
                                    imageVector = androidx.compose.material.icons.Icons.Outlined.MenuBook,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showAttachMenu = false
                                onUploadCookbook()
                            }
                        )
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(stringResource(R.string.hint_ask_question)) },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedBorderColor = YggdrasilThemeTokens.extended.hairline,
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_question_input")
                )
                if (isStreaming) {
                    Surface(
                        onClick = onStopStreaming,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("stop_streaming_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Stop,
                                contentDescription = stringResource(R.string.action_stop_streaming),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                } else {
                    val canSend = draft.isNotBlank()
                    Surface(
                        onClick = {
                            if (canSend) {
                                val text = draft
                                draft = ""
                                onSendQuestion(text)
                            }
                        },
                        enabled = canSend,
                        shape = CircleShape,
                        color = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_question_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.action_send_message),
                                tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserQuestionCard(content: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Text(
                text = content,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantAnswerCard(
    content: String,
    citations: List<Citation>,
    isStreaming: Boolean,
    isPreview: Boolean,
    engineLabel: String?,
    onCitationClick: (Citation) -> Unit,
    onCopy: () -> Unit
) {
    val extended = YggdrasilThemeTokens.extended
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, extended.hairline, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (isPreview) extended.citationBadgeContent else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = engineLabel ?: if (isPreview) "Preview mode" else "Yggdrasil",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isPreview) extended.citationBadgeContent else MaterialTheme.colorScheme.primary
                    )
                }
                if (!isStreaming && content.isNotBlank()) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("copy_answer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy answer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            FormattedAnswerText(
                content = content,
                citations = citations,
                isStreaming = isStreaming,
                onCitationClick = onCitationClick
            )

            if (citations.isNotEmpty()) {
                HorizontalDivider(color = extended.hairline)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SOURCES & CITATIONS",
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.subtleText
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        citations.forEach { citation ->
                            CitationChip(
                                citation = citation,
                                onClick = { onCitationClick(citation) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorMessageCard(
    message: String,
    engineMode: EngineMode,
    onOpenSettings: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Request could not be completed",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(onClick = onOpenSettings) {
                Text(
                    text = if (engineMode == EngineMode.ON_DEVICE) {
                        "Check model settings"
                    } else {
                        "Check server settings"
                    },
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatState(
    hasSources: Boolean,
    onGoToSources: () -> Unit,
    onSelectPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = stringResource(R.string.empty_chat_title),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = stringResource(R.string.empty_chat_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        if (hasSources) {
            val starters = listOf(
                "Summarize the key arguments across my sources",
                "What evidence supports the main conclusion?",
                "Highlight open questions or disagreements"
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                starters.forEach { prompt ->
                    Surface(
                        onClick = { onSelectPrompt(prompt) },
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.border(
                            1.dp,
                            YggdrasilThemeTokens.extended.hairline,
                            RoundedCornerShape(12.dp)
                        )
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        } else {
            Surface(
                onClick = onGoToSources,
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Import a PDF, DOCX, or TXT source",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }
    }
}
