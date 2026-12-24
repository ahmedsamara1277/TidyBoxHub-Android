package com.tidyboxhub.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tidyboxhub.ui.UiState

@Composable
fun PdfScreen(
    state: UiState,
    onPickPdfs: () -> Unit,
    onClearPdfs: () -> Unit,
    onExtract: () -> Unit,
    onMerge: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("📄 معالجة الـ PDF", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("استخراج النص ودمج الملفات محليًا (PDFBox)")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onPickPdfs, modifier = Modifier.weight(1f)) {
                Text("اختيار PDF")
            }
            OutlinedButton(onClick = onClearPdfs, enabled = state.pickedPdfs.isNotEmpty()) {
                Text("تفريغ")
            }
        }

        if (state.pickedPdfs.isNotEmpty()) {
            Text("الملفات المختارة (${state.pickedPdfs.size}):", fontWeight = FontWeight.SemiBold)
            state.pickedPdfs.forEach { pdf ->
                Text("• ${pdf.displayName} (${pdf.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onExtract,
                    enabled = !state.isBusy && state.pickedPdfs.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("استخراج النص")
                }
                Button(
                    onClick = onMerge,
                    enabled = !state.isBusy && state.pickedPdfs.size >= 2,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("دمج ملفات PDF")
                }
            }
        }

        if (state.lastPdfResults.isNotEmpty()) {
            Text("نتائج الاستخراج:", fontWeight = FontWeight.Bold)
            state.lastPdfResults.forEach { result ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${result.sourceName} (${result.pageCount} صفحة)", fontWeight = FontWeight.SemiBold)
                        Text(
                            result.text.take(500) + if (result.text.length > 500) "…" else "",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.heightIn(max = 120.dp)
                        )
                    }
                }
            }
        }
    }
}
