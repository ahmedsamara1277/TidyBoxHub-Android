package com.tidyboxhub.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tidyboxhub.model.RuleType
import com.tidyboxhub.model.SortingRule
import com.tidyboxhub.ui.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    state: UiState,
    onAddRule: (SortingRule) -> Unit,
    onRemoveRule: (Int) -> Unit,
    onClearRules: () -> Unit
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var selectedType by remember { mutableStateOf(RuleType.FILENAME_KEYWORDS) }
    var rawValue by remember { mutableStateOf("") }
    var targetFolder by remember { mutableStateOf("") }

    val typeLabels = mapOf(
        RuleType.FILENAME_KEYWORDS to "كلمات مفتاحية في الاسم",
        RuleType.FILE_EXTENSIONS to "امتدادات الملفات",
        RuleType.PATH_FRAGMENT to "جزء من المسار"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("🧭 قواعد فرز مخصصة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("إضافة قاعدة جديدة", fontWeight = FontWeight.Bold)

                ExposedDropdownMenuBox(
                    expanded = typeExpanded,
                    onExpandedChange = { typeExpanded = it }
                ) {
                    TextField(
                        value = typeLabels[selectedType] ?: "",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("نوع القاعدة") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = typeExpanded,
                        onDismissRequest = { typeExpanded = false }
                    ) {
                        typeLabels.forEach { (type, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    selectedType = type
                                    typeExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = rawValue,
                    onValueChange = { rawValue = it },
                    label = { Text("القيمة (مفصولة بفاصلة)") },
                    placeholder = { Text("عقد، هوية  أو  pdf, jpg") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = targetFolder,
                    onValueChange = { targetFolder = it },
                    label = { Text("المجلد الهدف") },
                    placeholder = { Text("Legal_Docs") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(
                    onClick = {
                        if (rawValue.isNotBlank() && targetFolder.isNotBlank()) {
                            onAddRule(
                                SortingRule(
                                    type = selectedType,
                                    rawValue = rawValue.trim(),
                                    targetFolder = targetFolder.trim()
                                )
                            )
                            rawValue = ""
                            targetFolder = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = rawValue.isNotBlank() && targetFolder.isNotBlank()
                ) {
                    Text("إضافة القاعدة")
                }
            }
        }

        if (state.rules.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("القواعد الحالية (${state.rules.size})", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onClearRules) { Text("مسح الكل") }
            }
            state.rules.forEachIndexed { index, rule ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(typeLabels[rule.type] ?: rule.type.name, fontWeight = FontWeight.SemiBold)
                        Text("${rule.rawValue} → ${rule.targetFolder}", style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { onRemoveRule(index) }) {
                        Icon(Icons.Default.Close, contentDescription = "حذف")
                    }
                }
            }
        } else {
            Text("لا توجد قواعد بعد. أضف قاعدة أعلاه.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
