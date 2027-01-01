package com.example.ui.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.VerticalSplit
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.SourceDocument
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.EngineStatusPill
import com.example.ui.components.RenameNotebookDialog
import com.example.ui.theme.YggdrasilThemeTokens

private val PDF_MIME_TYPES = arrayOf("application/pdf")

private val COOKBOOK_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "text/plain",
    "text/markdown",
    "application/json"
)

private val GENERAL_DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/msword",
    "text/plain",
    "text/markdown",
    "application/json"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
    viewModel: WorkspaceViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var menuExpanded by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showClearChatDialog by remember { mutableStateOf(false) }
    var sourceToDelete by remember { mutableStateOf<SourceDocument?>(null) }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris, com.example.domain.model.SourceCategory.DOCUMENT)
        }
    }

    val cookbookPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris, com.example.domain.model.SourceCategory.COOKBOOK)
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris, com.example.domain.model.SourceCategory.DOCUMENT)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { err ->
            snackbarHostState.showSnackbar(err)
            viewModel.dismissError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("workspace_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = state.notebook?.title ?: "Notebook",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.sources.size} ${if (state.sources.size == 1) "source" else "sources"} · ${state.messages.size} notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = YggdrasilThemeTokens.extended.subtleText
                        )
                    }
                },
                actions = {
                    EngineStatusPill(
                        mode = state.settings.engineMode,
                        hasRemoteUrl = state.settings.serverBaseUrl.isNotBlank(),
                        onClick = onOpenSettings
                    )
                    IconButton(
                        onClick = { viewModel.toggleSplitView() },
                        modifier = Modifier.testTag("toggle_split_view_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerticalSplit,
                            contentDescription = stringResource(R.string.label_split_view),
                            tint = if (state.isSplitView) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("workspace_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "More options"
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Upload PDF") },
                                leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    pdfPicker.launch(PDF_MIME_TYPES)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Upload Cookbook") },
                                leadingIcon = { Icon(Icons.Outlined.MenuBook, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    cookbookPicker.launch(COOKBOOK_MIME_TYPES)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Edit notebook") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    showRenameDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear chat history") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
                                enabled = state.messages.isNotEmpty(),
                                onClick = {
                                    menuExpanded = false
                                    showClearChatDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Engine & Server settings") },
                                leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWideScreen = maxWidth >= 800.dp

            val sourcesContent: @Composable () -> Unit = {
                SourcesPane(
                    notebook = state.notebook,
                    sources = state.sources,
                    isImporting = state.isImporting,
                    isGeneratingSummary = state.isGeneratingSummary,
                    onUploadPdfClick = { pdfPicker.launch(PDF_MIME_TYPES) },
                    onUploadCookbookClick = { cookbookPicker.launch(COOKBOOK_MIME_TYPES) },
                    onImportOtherClick = { documentPicker.launch(GENERAL_DOCUMENT_MIME_TYPES) },
                    onRetryUpload = viewModel::retryUploadSource,
                    onGenerateSummary = viewModel::generateSummary,
                    onAskQuestion = { question ->
                        viewModel.sendQuestion(question)
                    },
                    onToggleSource = viewModel::toggleSourceSelected,
                    onOpenSource = { sourceId -> viewModel.openSourceInViewer(sourceId) },
                    onDeleteSource = { sourceToDelete = it }
                )
            }

            val chatContent: @Composable () -> Unit = {
                ChatPane(
                    messages = state.messages,
                    engineMode = state.settings.engineMode,
                    selectedSourceCount = state.selectedSourceCount,
                    totalSourceCount = state.sources.size,
                    isStreaming = state.isStreaming,
                    streamingText = state.streamingText,
                    streamingCitations = state.streamingCitations,
                    onSendQuestion = viewModel::sendQuestion,
                    onStopStreaming = viewModel::stopStreaming,
                    onCitationClick = viewModel::onCitationClicked,
                    onUploadPdf = { pdfPicker.launch(PDF_MIME_TYPES) },
                    onUploadCookbook = { cookbookPicker.launch(COOKBOOK_MIME_TYPES) },
                    onOpenSettings = onOpenSettings,
                    onGoToSources = { viewModel.selectTab(WorkspaceTab.SOURCES) }
                )
            }

            val viewerContent: @Composable () -> Unit = {
                DocumentViewerPane(
                    sources = state.sources,
                    activeSource = state.activeSource,
                    activePageNumber = state.activePageNumber,
                    activePageText = state.activePageText,
                    cookbookEntries = state.cookbookEntries,
                    citedFocus = state.citedFocus,
                    searchQuery = state.documentSearchQuery,
                    showPdfTextMode = state.showPdfTextOverlay,
                    pdfPageRenderer = viewModel.pdfPageRenderer,
                    onSelectSource = viewModel::selectViewerSource,
                    onPageChange = viewModel::setViewerPage,
                    onTogglePdfTextMode = viewModel::togglePdfTextMode,
                    onSearchQueryChange = viewModel::updateDocumentSearch,
                    onNextSearchMatch = viewModel::jumpToNextSearchMatch,
                    onDismissCitation = viewModel::clearCitedFocus,
                    onGoToSources = { viewModel.selectTab(WorkspaceTab.SOURCES) }
                )
            }

            when {
                // True side-by-side canonical layout on tablets / foldables
                isWideScreen -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .width(310.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surface)
                        ) {
                            sourcesContent()
                        }
                        VerticalDivider(color = YggdrasilThemeTokens.extended.hairline)
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            chatContent()
                        }
                        VerticalDivider(color = YggdrasilThemeTokens.extended.hairline)
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            viewerContent()
                        }
                    }
                }
                // Phone stacked side-by-side mode: Document Viewer above live AI Chat!
                state.isSplitView -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxWidth()
                        ) {
                            viewerContent()
                        }
                        HorizontalDivider(
                            thickness = 2.dp,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxWidth()
                        ) {
                            chatContent()
                        }
                    }
                }
                // Phone tabbed workspace
                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        PrimaryTabRow(
                            selectedTabIndex = state.activeTab.ordinal,
                            containerColor = MaterialTheme.colorScheme.surface,
                            divider = { HorizontalDivider(color = YggdrasilThemeTokens.extended.hairline) }
                        ) {
                            WorkspaceTab.entries.forEach { tab ->
                                val icon = when (tab) {
                                    WorkspaceTab.SOURCES -> Icons.Outlined.Description
                                    WorkspaceTab.CHAT -> Icons.Outlined.ChatBubbleOutline
                                    WorkspaceTab.VIEWER -> Icons.Outlined.MenuBook
                                }
                                val badge = when (tab) {
                                    WorkspaceTab.SOURCES -> if (state.sources.isNotEmpty()) " (${state.sources.size})" else ""
                                    else -> ""
                                }
                                Tab(
                                    selected = state.activeTab == tab,
                                    onClick = { viewModel.selectTab(tab) },
                                    modifier = Modifier.testTag("workspace_tab_${tab.name.lowercase()}"),
                                    text = {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "${tab.label}$badge",
                                                style = MaterialTheme.typography.labelLarge,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                )
                            }
                        }

                        AnimatedContent(
                            targetState = state.activeTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            label = "workspace_tab_content"
                        ) { tab ->
                            when (tab) {
                                WorkspaceTab.SOURCES -> sourcesContent()
                                WorkspaceTab.CHAT -> chatContent()
                                WorkspaceTab.VIEWER -> viewerContent()
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog && state.notebook != null) {
        RenameNotebookDialog(
            initialTitle = state.notebook!!.title,
            initialDescription = state.notebook!!.description,
            onDismiss = { showRenameDialog = false },
            onSave = { title, desc ->
                showRenameDialog = false
                viewModel.renameNotebook(title, desc)
            }
        )
    }

    if (showClearChatDialog) {
        DeleteConfirmDialog(
            title = "Clear chat history?",
            message = "All questions and answers inside this notebook will be removed. Your imported sources will remain intact.",
            confirmLabel = "Clear",
            onDismiss = { showClearChatDialog = false },
            onConfirm = {
                showClearChatDialog = false
                viewModel.clearChatHistory()
            }
        )
    }

    sourceToDelete?.let { source ->
        DeleteConfirmDialog(
            title = "Remove source?",
            message = "\"${source.title}\" will be deleted from this notebook and removed from device storage.",
            confirmLabel = "Remove",
            onDismiss = { sourceToDelete = null },
            onConfirm = {
                sourceToDelete = null
                viewModel.deleteSource(source.id)
            }
        )
    }
}
