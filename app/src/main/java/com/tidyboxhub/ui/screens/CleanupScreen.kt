package com.tidyboxhub.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tidyboxhub.ui.UiState
import com.tidyboxhub.ui.components.FolderListPanel

@Composable
fun CleanupScreen(
    state: UiState,
    onAddFolder: () -> Unit,
    onRemoveFolder: (Int) -> Unit,
    onClearFolders: () -> Unit,
    onFlatten: () -> Unit,
    onCleanEmpty: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("🧹 التنظيف والتسطيح", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("تسطيح المجلدات المتداخلة وحذف المجلدات الفارغة")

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
                Button(
                    onClick = onFlatten,
                    enabled = !state.isBusy && state.selectedFolders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تسطيح المجلد (Flatten)")
                }
                Button(
                    onClick = onCleanEmpty,
                    enabled = !state.isBusy && state.selectedFolders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("حذف المجلدات الفارغة")
                }
                Text(
                    if (state.dryRun) "⚠️ Dry-Run مفعّل — لن يتم تعديل الملفات"
                    else "✅ وضع التنفيذ الفعلي",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
