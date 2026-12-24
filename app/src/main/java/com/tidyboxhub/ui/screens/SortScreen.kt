package com.tidyboxhub.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tidyboxhub.model.UnmatchedPolicy
import com.tidyboxhub.ui.UiState
import com.tidyboxhub.ui.components.FolderListPanel

@Composable
fun SortScreen(
    state: UiState,
    onAddFolder: () -> Unit,
    onRemoveFolder: (Int) -> Unit,
    onClearFolders: () -> Unit,
    onRunSort: () -> Unit,
    onSetUnmatched: (UnmatchedPolicy) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("📂 الفرز والتصنيف", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("قواعد مخصصة + كلمات قانونية عربية مدمجة")

        FolderListPanel(
            names = state.selectedFolderNames,
            onRemove = onRemoveFolder,
            onClear = onClearFolders,
            onAdd = onAddFolder
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("الملفات غير المطابقة:", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.unmatchedPolicy == UnmatchedPolicy.KEEP_IN_PLACE,
                        onClick = { onSetUnmatched(UnmatchedPolicy.KEEP_IN_PLACE) },
                        label = { Text("إبقاء في مكانها") }
                    )
                    FilterChip(
                        selected = state.unmatchedPolicy == UnmatchedPolicy.MOVE_TO_OTHER,
                        onClick = { onSetUnmatched(UnmatchedPolicy.MOVE_TO_OTHER) },
                        label = { Text("نقل إلى Other_Files") }
                    )
                }
                Text(
                    "قواعد نشطة: ${state.rules.size} • كلمات قانونية: حكم، عقد، هوية، توكيل…",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onRunSort,
                    enabled = !state.isBusy && state.selectedFolders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("بدء الفرز الذكي")
                }
            }
        }
    }
}
