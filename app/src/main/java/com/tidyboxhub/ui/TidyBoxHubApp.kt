package com.tidyboxhub.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tidyboxhub.model.WorkspaceTab
import com.tidyboxhub.ui.components.BusyBar
import com.tidyboxhub.ui.components.ConsoleLogDock
import com.tidyboxhub.ui.components.DryRunPlanDialog
import com.tidyboxhub.ui.components.SimilarImagesReviewDialog
import com.tidyboxhub.ui.components.UndoJournalSheet
import com.tidyboxhub.ui.screens.CleanupScreen
import com.tidyboxhub.ui.screens.DedupScreen
import com.tidyboxhub.ui.screens.PdfScreen
import com.tidyboxhub.ui.screens.RulesScreen
import com.tidyboxhub.ui.screens.SortScreen
import com.tidyboxhub.ui.theme.BluePrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TidyBoxHubApp(vm: FileCraftViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = listOf(
        WorkspaceTab.DEDUP to ("التكرارات" to Icons.Default.ContentCopy),
        WorkspaceTab.SORT to ("الفرز" to Icons.Default.FolderCopy),
        WorkspaceTab.PDF to ("PDF" to Icons.Default.PictureAsPdf),
        WorkspaceTab.CLEANUP to ("تنظيف" to Icons.Default.CleaningServices),
        WorkspaceTab.RULES to ("قواعد" to Icons.AutoMirrored.Filled.Rule)
    )

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) vm.addFolder(uri)
    }

    val pdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.addPdfs(uris)
    }

    val sourceFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.addSourceFiles(uris)
    }

    val mergeOutputPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) vm.mergePdfsTo(uri)
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("TidyBoxHub", fontWeight = FontWeight.Bold, color = BluePrimary)
                            Text(
                                "خصوصية محلية 100%",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    actions = {
                        FilterChip(
                            selected = state.dryRun,
                            onClick = { vm.setDryRun(!state.dryRun) },
                            label = { Text(if (state.dryRun) "Dry-Run" else "تنفيذ") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Shield, contentDescription = null)
                            },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        IconButton(onClick = { vm.setShowUndoSheet(true) }) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "سجل التراجع")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { index, (_, pair) ->
                        val (label, icon) = pair
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, maxLines = 1) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                BusyBar(
                    isBusy = state.isBusy,
                    progress = state.progress,
                    label = state.progressLabel,
                    onStop = vm::requestStop
                )

                Column(modifier = Modifier.weight(1f)) {
                    when (tabs[selectedTab].first) {
                        WorkspaceTab.DEDUP -> DedupScreen(
                            state = state,
                            onAddFolder = { folderPicker.launch(null) },
                            onRemoveFolder = vm::removeFolder,
                            onClearFolders = vm::clearFolders,
                            onAddFiles = { sourceFilePicker.launch(arrayOf("*/*")) },
                            onRemoveFile = vm::removeSourceFile,
                            onClearFiles = vm::clearSourceFiles,
                            onExactDedup = vm::runExactDedup,
                            onSimilar = vm::runSimilarImages,
                            onSetRecursive = vm::setRecursive,
                            onSetThreshold = vm::setSimilarityThreshold
                        )
                        WorkspaceTab.SORT -> SortScreen(
                            state = state,
                            onAddFolder = { folderPicker.launch(null) },
                            onRemoveFolder = vm::removeFolder,
                            onClearFolders = vm::clearFolders,
                            onRunSort = vm::runSmartSort,
                            onSetUnmatched = vm::setUnmatchedPolicy
                        )
                        WorkspaceTab.PDF -> PdfScreen(
                            state = state,
                            onPickPdfs = { pdfPicker.launch(arrayOf("application/pdf")) },
                            onClearPdfs = vm::clearPdfs,
                            onExtract = vm::extractPdfText,
                            onMerge = { mergeOutputPicker.launch("merged.pdf") }
                        )
                        WorkspaceTab.CLEANUP -> CleanupScreen(
                            state = state,
                            onAddFolder = { folderPicker.launch(null) },
                            onRemoveFolder = vm::removeFolder,
                            onClearFolders = vm::clearFolders,
                            onFlatten = vm::runFlatten,
                            onCleanEmpty = vm::runCleanEmpty
                        )
                        WorkspaceTab.RULES -> RulesScreen(
                            state = state,
                            onAddRule = vm::addRule,
                            onRemoveRule = vm::removeRule,
                            onClearRules = vm::clearRules
                        )
                    }
                }

                ConsoleLogDock(
                    logs = state.logs,
                    onClear = vm::clearLogs,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }

    if (state.showDryRunDialog && state.lastDryRunPlan != null) {
        DryRunPlanDialog(
            plan = state.lastDryRunPlan!!,
            onConfirm = vm::confirmDryRunPlan,
            onDismiss = { vm.setShowDryRunDialog(false) }
        )
    }
    if (state.showUndoSheet) {
        UndoJournalSheet(
            batches = state.undoBatches,
            onUndo = vm::undoBatch,
            onDismiss = { vm.setShowUndoSheet(false) }
        )
    }
    if (state.showSimilarReview && state.lastSimilarGroups.isNotEmpty()) {
        SimilarImagesReviewDialog(
            groups = state.lastSimilarGroups,
            onToggle = vm::toggleSimilarSelection,
            onDeleteSelected = vm::deleteSelectedSimilar,
            onDismiss = { vm.setShowSimilarReview(false) }
        )
    }
}
