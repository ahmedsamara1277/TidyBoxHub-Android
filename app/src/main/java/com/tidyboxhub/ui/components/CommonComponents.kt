package com.tidyboxhub.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.tidyboxhub.model.DryRunPlan
import com.tidyboxhub.model.LogLevel
import com.tidyboxhub.model.SimilarImageGroup
import com.tidyboxhub.model.UndoBatch
import com.tidyboxhub.ui.theme.ConsoleBg
import com.tidyboxhub.ui.theme.ConsoleFg
import com.tidyboxhub.ui.theme.Error
import com.tidyboxhub.ui.theme.Success
import com.tidyboxhub.ui.theme.Warning

@Composable
fun FolderListPanel(
    names: List<String>,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onAdd: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onAdd, modifier = Modifier.weight(1f)) {
                Text("➕ إضافة مجلد")
            }
            OutlinedButton(onClick = onClear, enabled = names.isNotEmpty()) {
                Text("تفريغ")
            }
        }
        if (names.isEmpty()) {
            Text(
                "لم يُختر أي مجلد بعد. أضف مجلدات واحداً تلو الآخر (قيود Android).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            names.forEachIndexed { index, name ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null)
                    Text(
                        name,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                        maxLines = 1
                    )
                    IconButton(onClick = { onRemove(index) }) {
                        Icon(Icons.Default.Close, contentDescription = "إزالة")
                    }
                }
            }
        }
    }
}

@Composable
fun BusyBar(isBusy: Boolean, progress: Float?, label: String, onStop: () -> Unit) {
    if (!isBusy) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier
                    .height(20.dp)
                    .padding(end = 8.dp),
                strokeWidth = 2.dp
            )
            Text(label.ifBlank { "جاري العمل..." }, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onStop) { Text("⏹ إيقاف") }
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ConsoleLogDock(
    logs: List<Pair<LogLevel, String>>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.animateScrollToItem(logs.lastIndex)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ConsoleBg, RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("سجل العمليات", color = ConsoleFg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            TextButton(onClick = onClear) {
                Text("مسح", color = ConsoleFg, fontSize = 12.sp)
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 160.dp)
        ) {
            items(logs) { (level, msg) ->
                val color = when (level) {
                    LogLevel.SUCCESS -> Success
                    LogLevel.WARN -> Warning
                    LogLevel.ERROR -> Error
                    LogLevel.PROGRESS -> Color(0xFF38BDF8)
                    LogLevel.INFO -> ConsoleFg
                }
                Text(
                    msg,
                    color = color,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun DryRunPlanDialog(
    plan: DryRunPlan,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("معاينة الخطة (Dry-Run)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("${plan.actions.size} عملية مخططة")
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(plan.actions.take(50)) { action ->
                        Text(
                            "${action.type}: ${action.sourcePath} → ${action.targetPath}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    if (plan.actions.size > 50) {
                        item { Text("… و ${plan.actions.size - 50} أخرى") }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("إلغاء")
                    }
                    Button(onClick = onConfirm, modifier = Modifier.weight(1f)) {
                        Text("تنفيذ")
                    }
                }
            }
        }
    }
}

@Composable
fun UndoJournalSheet(
    batches: List<UndoBatch>,
    onUndo: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("سجل التراجع", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (batches.isEmpty()) {
                    Text("لا توجد عمليات قابلة للتراجع.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(batches.reversed()) { batch ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(batch.operationName, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${batch.timestampLabel} — ${batch.entries.size} ملف",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                TextButton(onClick = { onUndo(batch.id) }) {
                                    Text("تراجع")
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("إغلاق")
                }
            }
        }
    }
}

@Composable
fun SimilarImagesReviewDialog(
    groups: List<SimilarImageGroup>,
    onToggle: (groupIndex: Int, itemIndex: Int) -> Unit,
    onDeleteSelected: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    "مراجعة الصور المتشابهة (${groups.size} مجموعة)",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(groups) { gIdx, group ->
                        Text(
                            "مجموعة ${gIdx + 1}",
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        group.items.forEachIndexed { iIdx, item ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = item.selectedForDeletion,
                                    onCheckedChange = { onToggle(gIdx, iIdx) },
                                    enabled = !item.isBestOriginal
                                )
                                Column {
                                    Text(
                                        item.file.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${item.similarityPercent}% • ${item.file.sizeBytes / 1024} KB" +
                                            if (item.isBestOriginal) " • الأفضل" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text("إلغاء")
                    }
                    Button(onClick = onDeleteSelected, modifier = Modifier.weight(1f)) {
                        Text("حذف المحدد")
                    }
                }
            }
        }
    }
}
