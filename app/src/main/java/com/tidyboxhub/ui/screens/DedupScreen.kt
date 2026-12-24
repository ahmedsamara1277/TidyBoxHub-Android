package com.tidyboxhub.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tidyboxhub.model.ImageSimilarityThreshold
import com.tidyboxhub.ui.UiState
import com.tidyboxhub.ui.components.FolderListPanel

@Composable
fun DedupScreen(
    state: UiState,
    onAddFolder: () -> Unit,
    onRemoveFolder: (Int) -> Unit,
    onClearFolders: () -> Unit,
    onExactDedup: () -> Unit,
    onSimilar: () -> Unit,
    onSetRecursive: (Boolean) -> Unit,
    onSetThreshold: (ImageSimilarityThreshold) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("🗑️ إزالة التكرارات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("تطابق تام (SHA-256) + تشابه بصري للصور (dHash)", style = MaterialTheme.typography.bodyMedium)

        FolderListPanel(
            names = state.selectedFolderNames,
            onRemove = onRemoveFolder,
            onClear = onClearFolders,
            onAdd = onAddFolder
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("مسح فرعي (Recursive)", modifier = Modifier.weight(1f))
            Switch(checked = state.recursive, onCheckedChange = onSetRecursive)
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تطابق تام للملفات", fontWeight = FontWeight.Bold)
                Button(
                    onClick = onExactDedup,
                    enabled = !state.isBusy && state.selectedFolders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("فحص وحذف التكرارات التامة")
                }
                if (state.lastDedupCandidates.isNotEmpty()) {
                    Text(
                        "آخر نتيجة: ${state.lastDedupCandidates.size} مكرر • ${"%.2f".format(state.lastDedupReclaimBytes / 1_048_576.0)} MB",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("صور متشابهة بصريًا", fontWeight = FontWeight.Bold)
                Text("عتبة التشابه:", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ImageSimilarityThreshold.entries.forEach { t ->
                        FilterChip(
                            selected = state.similarityThreshold == t,
                            onClick = { onSetThreshold(t) },
                            label = { Text("${100 - t.maxHammingDistance * 100 / 64}%+", maxLines = 1) }
                        )
                    }
                }
                Button(
                    onClick = onSimilar,
                    enabled = !state.isBusy && state.selectedFolders.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("فحص الصور المتشابهة")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
