package com.tidyboxhub.model

import org.json.JSONArray
import org.json.JSONObject

// ---------------------------------------------------------------------------
// Enums & basic types
// ---------------------------------------------------------------------------

enum class RuleType {
    FILENAME_KEYWORDS,
    FILE_EXTENSIONS,
    PATH_FRAGMENT
}

enum class UnmatchedPolicy {
    KEEP_IN_PLACE,
    MOVE_TO_OTHER
}

enum class ImageSimilarityThreshold(val maxHammingDistance: Int, val labelAr: String) {
    ALMOST_EXACT(1, "98%+ (تطابق بصري شبه تام)"),
    RECOMMENDED(3, "95%+ (موصى به — صور مضغوطة)"),
    CLOSE(6, "90%+ (صور متقاربة)"),
    WIDE(10, "85%+ (تشابه واسع)")
}

enum class LogLevel {
    INFO, PROGRESS, SUCCESS, WARN, ERROR
}

enum class WorkspaceTab {
    DEDUP, SORT, PDF, CLEANUP, RULES
}

enum class AppLanguage {
    ARABIC, ENGLISH
}

enum class DryRunActionType {
    MOVE, DELETE, RENAME, CREATE_FOLDER
}

// ---------------------------------------------------------------------------
// Data classes
// ---------------------------------------------------------------------------

data class SortingRule(
    val type: RuleType,
    val rawValue: String,
    val targetFolder: String
) {
    private val tokens: List<String> by lazy {
        rawValue.split(',', '،')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
    }

    fun matches(fileName: String, relativePath: String): Boolean {
        val nameLower = fileName.lowercase()
        val pathLower = relativePath.lowercase()
        return when (type) {
            RuleType.FILENAME_KEYWORDS -> tokens.any { nameLower.contains(it) }
            RuleType.FILE_EXTENSIONS -> {
                val ext = nameLower.substringAfterLast('.', missingDelimiterValue = "")
                tokens.any { token ->
                    val clean = token.removePrefix(".")
                    ext == clean
                }
            }
            RuleType.PATH_FRAGMENT -> tokens.any { pathLower.contains(it) }
        }
    }
}

data class SafFileItem(
    val treeUriString: String,
    val documentId: String,
    val parentDocumentId: String,
    val name: String,
    val relativePath: String,
    val sizeBytes: Long,
    val mimeType: String = ""
)

data class PickedSourceFile(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long = 0L
)

data class PickedPdfFile(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long = 0L
)

data class UndoMoveEntry(
    val treeUriString: String,
    val currentParentDocId: String,
    val originalParentDocId: String,
    val originalName: String,
    val currentName: String
)

data class UndoBatch(
    val id: String,
    val timestampLabel: String,
    val operationName: String,
    val entries: List<UndoMoveEntry>
)

data class DryRunAction(
    val type: DryRunActionType,
    val sourcePath: String,
    val targetPath: String = "",
    val sizeBytes: Long = 0L
)

data class DryRunPlan(
    val actions: List<DryRunAction>,
    val reclaimBytes: Long = 0L
)

data class SimilarImageCandidate(
    val file: SafFileItem,
    val dHash: Long,
    val width: Int,
    val height: Int,
    val similarityPercent: Int,
    val isBestOriginal: Boolean,
    var selectedForDeletion: Boolean
)

data class SimilarImageGroup(
    val items: List<SimilarImageCandidate>
)

data class PdfExtractResult(
    val sourceName: String,
    val text: String,
    val pageCount: Int
)

// ---------------------------------------------------------------------------
// JSON helpers (compatible with desktop schema)
// ---------------------------------------------------------------------------

fun rulesToJson(rules: List<SortingRule>): String {
    val arr = JSONArray()
    rules.forEach { rule ->
        arr.put(JSONObject().apply {
            put("type", rule.type.name)
            put("rawValue", rule.rawValue)
            put("targetFolder", rule.targetFolder)
        })
    }
    return arr.toString(2)
}

fun rulesFromJson(json: String): List<SortingRule> {
    if (json.isBlank()) return emptyList()
    val arr = JSONArray(json)
    val result = mutableListOf<SortingRule>()
    for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        val type = runCatching { RuleType.valueOf(obj.getString("type")) }.getOrNull()
            ?: continue
        result.add(
            SortingRule(
                type = type,
                rawValue = obj.optString("rawValue", ""),
                targetFolder = obj.optString("targetFolder", "Sorted")
            )
        )
    }
    return result
}

fun undoBatchesToJson(batches: List<UndoBatch>): String {
    val arr = JSONArray()
    batches.forEach { batch ->
        val entriesArr = JSONArray()
        batch.entries.forEach { e ->
            entriesArr.put(JSONObject().apply {
                put("treeUriString", e.treeUriString)
                put("currentParentDocId", e.currentParentDocId)
                put("originalParentDocId", e.originalParentDocId)
                put("originalName", e.originalName)
                put("currentName", e.currentName)
            })
        }
        arr.put(JSONObject().apply {
            put("id", batch.id)
            put("timestampLabel", batch.timestampLabel)
            put("operationName", batch.operationName)
            put("entries", entriesArr)
        })
    }
    return arr.toString(2)
}

fun undoBatchesFromJson(json: String): List<UndoBatch> {
    if (json.isBlank()) return emptyList()
    val arr = JSONArray(json)
    val result = mutableListOf<UndoBatch>()
    for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        val entriesArr = obj.optJSONArray("entries") ?: JSONArray()
        val entries = mutableListOf<UndoMoveEntry>()
        for (j in 0 until entriesArr.length()) {
            val e = entriesArr.getJSONObject(j)
            entries.add(
                UndoMoveEntry(
                    treeUriString = e.optString("treeUriString"),
                    currentParentDocId = e.optString("currentParentDocId"),
                    originalParentDocId = e.optString("originalParentDocId"),
                    originalName = e.optString("originalName"),
                    currentName = e.optString("currentName")
                )
            )
        }
        result.add(
            UndoBatch(
                id = obj.optString("id"),
                timestampLabel = obj.optString("timestampLabel"),
                operationName = obj.optString("operationName"),
                entries = entries
            )
        )
    }
    return result
}
