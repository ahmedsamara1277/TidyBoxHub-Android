package com.tidyboxhub.engine

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.tidyboxhub.model.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Core engine – ports the desktop FileCraft logic to Android using SAF.
 */
class FileCraftEngine(private val context: Context) {

    val saf = SafFileSystem(context)

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfBoxInitialized = true
        }
    }

    private fun nowStamp(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    companion object {
        /** Soft cap to avoid OOM / ANR on huge trees. */
        const val MAX_SCAN_FILES = 25_000
        /** Concurrent content-hash streams (keep low on mid-range devices). */
        const val HASH_CONCURRENCY = 2

        val LEGAL_KEYWORDS = listOf(
            "حكم", "طعن", "قضية", "استئناف", "نقض", "دعوى",
            "عقد", "هوية", "جواز", "توكيل", "مذكرة"
        )
        val IMAGE_EXTENSIONS = setOf(
            ".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif", ".heic", ".heif", ".tif", ".tiff"
        )

        data class HashedImageSample(
            val file: SafFileItem,
            val dHash: Long,
            val width: Int,
            val height: Int
        )

        fun isImageFile(name: String, mimeType: String): Boolean {
            if (mimeType.startsWith("image/", ignoreCase = true)) return true
            val ext = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
            return ".$ext" in IMAGE_EXTENSIONS
        }

        fun clusterSimilarImages(
            samples: List<HashedImageSample>,
            threshold: ImageSimilarityThreshold
        ): List<SimilarImageGroup> {
            if (samples.size < 2) return emptyList()
            val ordered = samples.sortedWith(
                compareByDescending<HashedImageSample> { it.width.toLong() * it.height }
                    .thenByDescending { it.file.sizeBytes }
                    .thenBy { it.file.relativePath }
            )
            val assigned = BooleanArray(ordered.size)
            val groups = mutableListOf<SimilarImageGroup>()
            val maxDist = threshold.maxHammingDistance

            for (i in ordered.indices) {
                if (assigned[i]) continue
                val anchor = ordered[i]
                val members = mutableListOf<HashedImageSample>()
                for (j in i until ordered.size) {
                    if (assigned[j]) continue
                    if (HashingEngine.hammingDistance(anchor.dHash, ordered[j].dHash) <= maxDist) {
                        assigned[j] = true
                        members.add(ordered[j])
                    }
                }
                if (members.size > 1) {
                    val candidates = members.mapIndexed { idx, sample ->
                        SimilarImageCandidate(
                            file = sample.file,
                            dHash = sample.dHash,
                            width = sample.width,
                            height = sample.height,
                            similarityPercent = HashingEngine.similarityPercent(anchor.dHash, sample.dHash),
                            isBestOriginal = idx == 0,
                            selectedForDeletion = idx != 0
                        )
                    }
                    groups.add(SimilarImageGroup(items = candidates))
                } else {
                    assigned[i] = true
                }
            }
            return groups
        }
    }

    // =========================================================================
    // 1. Exact Deduplication (size → partial hash → full hash)
    // =========================================================================

    suspend fun scanDuplicatesPlan(
        rootUris: List<Uri>,
        pickedFiles: List<PickedSourceFile> = emptyList(),
        recursive: Boolean,
        isCancelled: () -> Boolean,
        onProgress: (Float?, String) -> Unit,
        onLog: (LogLevel, String) -> Unit
    ): Pair<List<SafFileItem>, Long> = coroutineScope {
        onLog(LogLevel.INFO, "[+] بدء فحص التكرارات عبر ${rootUris.size} مجلد و ${pickedFiles.size} ملف...")
        val allFiles = mutableListOf<SafFileItem>()
        val folderTotal = rootUris.size.coerceAtLeast(1)
        var hitCap = false

        for ((folderIndex, uri) in rootUris.withIndex()) {
            if (isCancelled()) return@coroutineScope emptyList<SafFileItem>() to 0L
            if (allFiles.size >= MAX_SCAN_FILES) {
                hitCap = true
                break
            }
            val folderName = saf.getTreeDisplayName(uri)
            onLog(LogLevel.INFO, "    • $folderName")
            onProgress(
                0.05f * (folderIndex + 1) / folderTotal,
                "[…] مسح المجلد: $folderName (${folderIndex + 1}/$folderTotal)"
            )
            val remaining = MAX_SCAN_FILES - allFiles.size
            val scanned = saf.scanFiles(uri, recursive, isCancelled, maxFiles = remaining) { count ->
                // Throttle UI callbacks – every 200 files is enough
                if (count % 200 == 0) {
                    onProgress(
                        0.05f * (folderIndex + 0.5f) / folderTotal,
                        "[…] $folderName: $count ملف..."
                    )
                }
            }
            allFiles.addAll(scanned)
            onLog(LogLevel.INFO, "      → ${scanned.size} ملف من $folderName")
            if (scanned.size >= remaining) hitCap = true
        }

        for (picked in pickedFiles) {
            if (isCancelled()) return@coroutineScope emptyList<SafFileItem>() to 0L
            if (allFiles.size >= MAX_SCAN_FILES) {
                hitCap = true
                break
            }
            val resolvedSize = if (picked.sizeBytes > 0L) picked.sizeBytes
            else saf.getSingleDocumentMetaWithMime(Uri.parse(picked.uriString)).second
            allFiles.add(
                SafFileItem(
                    treeUriString = "",
                    documentId = picked.uriString,
                    parentDocumentId = "",
                    name = picked.displayName,
                    relativePath = "Picked/${picked.displayName}",
                    sizeBytes = resolvedSize,
                    mimeType = picked.mimeType
                )
            )
        }

        if (hitCap) {
            onLog(LogLevel.WARN, "[!] تم بلوغ الحد الأقصى ($MAX_SCAN_FILES ملف). قلّل المجلدات أو عطّل Recursive.")
        }
        onLog(LogLevel.SUCCESS, "[✓] تم مسح ${allFiles.size} ملف.")
        if (isCancelled()) return@coroutineScope emptyList<SafFileItem>() to 0L

        // Stage 1 – group by size
        val sizeGroups = allFiles.filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }
        val candidates = sizeGroups.values.filter { it.size > 1 }.flatten()
        if (candidates.isEmpty()) {
            onLog(LogLevel.SUCCESS, "[✓] لا توجد ملفات مكررة (لا يوجد ملفان بنفس الحجم).")
            return@coroutineScope emptyList<SafFileItem>() to 0L
        }

        // Stage 2 – partial hash
        onLog(LogLevel.PROGRESS, "[…] البصمة السريعة لـ ${candidates.size} مرشح...")
        val semaphore = Semaphore(HASH_CONCURRENCY)
        val donePartial = java.util.concurrent.atomic.AtomicInteger(0)
        val partialPairs = candidates.map { item ->
            async(Dispatchers.IO) {
                if (isCancelled()) return@async item to null
                semaphore.withPermit {
                    val stream = if (item.treeUriString.isBlank()) {
                        saf.openDirectInputStream(Uri.parse(item.documentId))
                    } else {
                        saf.openInputStream(Uri.parse(item.treeUriString), item.documentId)
                    }
                    val hash = stream?.use { HashingEngine.partialHash(it, item.sizeBytes) }
                    val n = donePartial.incrementAndGet()
                    if (n % 50 == 0 || n == candidates.size) {
                        onProgress(0.15f + 0.35f * n / candidates.size, "[…] بصمة سريعة: $n/${candidates.size}")
                    }
                    item to hash
                }
            }
        }.awaitAll()

        if (isCancelled()) return@coroutineScope emptyList<SafFileItem>() to 0L

        val fullCandidates = partialPairs
            .filter { it.second != null }
            .groupBy { it.second!! }
            .values
            .filter { it.size > 1 }
            .flatten()
            .map { it.first }

        if (fullCandidates.isEmpty()) {
            onLog(LogLevel.SUCCESS, "[✓] لا توجد مكررات حقيقية.")
            return@coroutineScope emptyList<SafFileItem>() to 0L
        }

        // Stage 3 – full hash
        onLog(LogLevel.PROGRESS, "[…] البصمة الكاملة لـ ${fullCandidates.size} ملف...")
        val doneFull = java.util.concurrent.atomic.AtomicInteger(0)
        val fullPairs = fullCandidates.map { item ->
            async(Dispatchers.IO) {
                if (isCancelled()) return@async item to null
                semaphore.withPermit {
                    val stream = if (item.treeUriString.isBlank()) {
                        saf.openDirectInputStream(Uri.parse(item.documentId))
                    } else {
                        saf.openInputStream(Uri.parse(item.treeUriString), item.documentId)
                    }
                    val hash = stream?.use { HashingEngine.fullContentHash(it, isCancelled) }
                    val n = doneFull.incrementAndGet()
                    if (n % 25 == 0 || n == fullCandidates.size) {
                        onProgress(0.5f + 0.45f * n / fullCandidates.size, "[…] بصمة كاملة: $n/${fullCandidates.size}")
                    }
                    item to hash
                }
            }
        }.awaitAll()

        if (isCancelled()) return@coroutineScope emptyList<SafFileItem>() to 0L

        val duplicatesToDelete = mutableListOf<SafFileItem>()
        var reclaimBytes = 0L
        fullPairs.filter { it.second != null }
            .groupBy { it.second!! }
            .values
            .filter { it.size > 1 }
            .forEach { group ->
                val sorted = group.map { it.first }
                    .sortedWith(compareBy({ it.treeUriString.isBlank() }, { it.relativePath.length }, { it.relativePath }))
                sorted.drop(1).forEach { dup ->
                    duplicatesToDelete.add(dup)
                    reclaimBytes += dup.sizeBytes
                }
            }

        onProgress(1f, "")
        onLog(LogLevel.SUCCESS, "[✓] وُجد ${duplicatesToDelete.size} ملف مكرر (يمكن توفير ${"%.2f".format(reclaimBytes / 1_048_576.0)} MB).")
        return@coroutineScope duplicatesToDelete to reclaimBytes
    }

    fun executeDeduplication(
        duplicates: List<SafFileItem>,
        isCancelled: () -> Boolean,
        onLog: (LogLevel, String) -> Unit
    ) {
        var deleted = 0
        var reclaimed = 0L
        for (dup in duplicates) {
            if (isCancelled()) break
            val ok = if (dup.treeUriString.isBlank()) {
                saf.deleteDirectUri(Uri.parse(dup.documentId))
            } else {
                saf.deleteFile(Uri.parse(dup.treeUriString), dup.documentId)
            }
            if (ok) {
                deleted++
                reclaimed += dup.sizeBytes
                onLog(LogLevel.WARN, "[-] تم حذف المكرر: ${dup.name}")
            } else {
                onLog(LogLevel.ERROR, "[!] تعذر حذف: ${dup.name}")
            }
        }
        onLog(LogLevel.SUCCESS, "[🎉] اكتملت إزالة التكرارات: حذف $deleted ملف وتوفير ${"%.2f".format(reclaimed / 1_048_576.0)} MB.")
    }

    // =========================================================================
    // 2. Visual similar-image detection (dHash)
    // =========================================================================

    suspend fun scanSimilarImages(
        rootUris: List<Uri>,
        recursive: Boolean,
        threshold: ImageSimilarityThreshold,
        isCancelled: () -> Boolean,
        onProgress: (Float?, String) -> Unit,
        onLog: (LogLevel, String) -> Unit
    ): List<SimilarImageGroup> = coroutineScope {
        onLog(LogLevel.INFO, "[+] بدء فحص الصور المتشابهة بصريًا...")
        val allFiles = mutableListOf<SafFileItem>()
        for ((idx, uri) in rootUris.withIndex()) {
            if (isCancelled()) return@coroutineScope emptyList()
            if (allFiles.size >= MAX_SCAN_FILES) break
            val remaining = MAX_SCAN_FILES - allFiles.size
            onProgress(0.05f * (idx + 1) / rootUris.size.coerceAtLeast(1), "[…] مسح الصور...")
            allFiles.addAll(saf.scanFiles(uri, recursive, isCancelled, maxFiles = remaining) { c ->
                if (c % 200 == 0) onProgress(null, "[…] مسح: $c ملف...")
            })
        }
        val images = allFiles.filter { isImageFile(it.name, it.mimeType) }
        onLog(LogLevel.INFO, "[…] وُجد ${images.size} صورة.")

        val semaphore = Semaphore(3)
        var done = 0
        val samples = images.map { item ->
            async(Dispatchers.IO) {
                if (isCancelled()) return@async null
                semaphore.withPermit {
                    val stream = if (item.treeUriString.isBlank()) {
                        saf.openDirectInputStream(Uri.parse(item.documentId))
                    } else {
                        saf.openInputStream(Uri.parse(item.treeUriString), item.documentId)
                    } ?: return@withPermit null

                    stream.use { input ->
                        val opts = BitmapFactory.Options().apply {
                            inJustDecodeBounds = true
                        }
                        BitmapFactory.decodeStream(input, null, opts)
                        // Re-open for actual decode (stream was consumed)
                    }

                    val stream2 = if (item.treeUriString.isBlank()) {
                        saf.openDirectInputStream(Uri.parse(item.documentId))
                    } else {
                        saf.openInputStream(Uri.parse(item.treeUriString), item.documentId)
                    } ?: return@withPermit null

                    val bitmap = stream2.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                            inSampleSize = calculateInSampleSize(optsOutWidth = 0, optsOutHeight = 0, req = 9)
                            // Force small decode
                            inJustDecodeBounds = false
                        })
                    } ?: return@withPermit null

                    // Scale to 9×8
                    val scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, 9, 8, true)
                    bitmap.recycle()
                    val lum = IntArray(72)
                    for (y in 0 until 8) {
                        for (x in 0 until 9) {
                            val pixel = scaled.getPixel(x, y)
                            val r = (pixel shr 16) and 0xFF
                            val g = (pixel shr 8) and 0xFF
                            val b = pixel and 0xFF
                            lum[y * 9 + x] = (0.299 * r + 0.587 * g + 0.114 * b).toInt()
                        }
                    }
                    scaled.recycle()
                    val dHash = HashingEngine.computeDHashFromLuminance(lum)
                    done++
                    if (done % 20 == 0) {
                        onProgress(done.toFloat() / images.size, "[…] dHash: $done/${images.size}")
                    }
                    HashedImageSample(item, dHash, 9, 8)
                }
            }
        }.awaitAll().filterNotNull()

        onProgress(1f, "")
        val groups = clusterSimilarImages(samples, threshold)
        onLog(LogLevel.SUCCESS, "[✓] وُجدت ${groups.size} مجموعة صور متشابهة.")
        groups
    }

    private fun calculateInSampleSize(optsOutWidth: Int, optsOutHeight: Int, req: Int): Int {
        // Simple power-of-two sample size aiming for ~req pixels on the long side
        var inSampleSize = 1
        // We don't have real bounds here easily; return a safe default
        return 8
    }

    // =========================================================================
    // 3. Smart Sort by rules / legal keywords
    // =========================================================================

    suspend fun planSmartSort(
        rootUris: List<Uri>,
        rules: List<SortingRule>,
        unmatchedPolicy: UnmatchedPolicy,
        recursive: Boolean,
        isCancelled: () -> Boolean,
        onLog: (LogLevel, String) -> Unit
    ): DryRunPlan {
        onLog(LogLevel.INFO, "[+] تخطيط الفرز الذكي...")
        val actions = mutableListOf<DryRunAction>()
        var reclaim = 0L

        for (uri in rootUris) {
            if (isCancelled()) break
            val files = saf.scanFiles(uri, recursive, isCancelled)
            for (file in files) {
                if (isCancelled()) break
                var matched = false
                for (rule in rules) {
                    if (rule.matches(file.name, file.relativePath)) {
                        actions.add(
                            DryRunAction(
                                type = DryRunActionType.MOVE,
                                sourcePath = file.relativePath,
                                targetPath = "${rule.targetFolder}/${file.name}",
                                sizeBytes = file.sizeBytes
                            )
                        )
                        matched = true
                        break
                    }
                }
                // Built-in legal keywords fallback
                if (!matched) {
                    val nameLower = file.name.lowercase()
                    if (LEGAL_KEYWORDS.any { nameLower.contains(it) }) {
                        actions.add(
                            DryRunAction(
                                type = DryRunActionType.MOVE,
                                sourcePath = file.relativePath,
                                targetPath = "Legal_and_IDs/${file.name}",
                                sizeBytes = file.sizeBytes
                            )
                        )
                        matched = true
                    }
                }
                if (!matched && unmatchedPolicy == UnmatchedPolicy.MOVE_TO_OTHER) {
                    actions.add(
                        DryRunAction(
                            type = DryRunActionType.MOVE,
                            sourcePath = file.relativePath,
                            targetPath = "Other_Files/${file.name}",
                            sizeBytes = file.sizeBytes
                        )
                    )
                }
            }
        }
        onLog(LogLevel.SUCCESS, "[✓] خطة الفرز جاهزة: ${actions.size} عملية.")
        return DryRunPlan(actions, reclaim)
    }

    // =========================================================================
    // 4. Cleanup / Flatten
    // =========================================================================

    fun flattenFolder(
        treeUri: Uri,
        isCancelled: () -> Boolean,
        onLog: (LogLevel, String) -> Unit
    ): UndoBatch? {
        onLog(LogLevel.INFO, "[+] بدء تسطيح المجلد...")
        val root = androidx.documentfile.provider.DocumentFile.fromTreeUri(context, treeUri)
            ?: return null
        val entries = mutableListOf<UndoMoveEntry>()
        // Simple implementation: move all files from sub-folders to root
        fun walk(dir: androidx.documentfile.provider.DocumentFile, rel: String) {
            if (isCancelled()) return
            for (child in dir.listFiles()) {
                if (child.isDirectory) {
                    walk(child, if (rel.isEmpty()) (child.name ?: "") else "$rel/${child.name}")
                } else if (child.isFile && rel.isNotEmpty()) {
                    val name = child.name ?: return
                    // Attempt move to root
                    val target = root.createFile(child.type ?: "application/octet-stream", name)
                    if (target != null) {
                        try {
                            context.contentResolver.openInputStream(child.uri)?.use { input ->
                                context.contentResolver.openOutputStream(target.uri)?.use { output ->
                                    input.copyTo(output)
                                }
                            }
                            child.delete()
                            entries.add(
                                UndoMoveEntry(
                                    treeUriString = treeUri.toString(),
                                    currentParentDocId = root.uri.toString(),
                                    originalParentDocId = dir.uri.toString(),
                                    originalName = name,
                                    currentName = name
                                )
                            )
                            onLog(LogLevel.INFO, "[→] نُقل: $rel/$name")
                        } catch (_: Exception) {
                            target.delete()
                        }
                    }
                }
            }
        }
        walk(root, "")
        if (entries.isEmpty()) {
            onLog(LogLevel.INFO, "[!] لا توجد ملفات لنقلها.")
            return null
        }
        onLog(LogLevel.SUCCESS, "[✓] تم تسطيح ${entries.size} ملف.")
        return UndoBatch(
            id = UUID.randomUUID().toString(),
            timestampLabel = nowStamp(),
            operationName = "التسطيح",
            entries = entries
        )
    }

    fun cleanEmptyDirs(treeUri: Uri, onLog: (LogLevel, String) -> Unit) {
        val removed = saf.deleteEmptyDirectories(treeUri)
        onLog(LogLevel.SUCCESS, "[🧹] تم حذف $removed مجلد فارغ.")
    }

    // =========================================================================
    // 5. PDF tools
    // =========================================================================

    fun extractTextFromPdfs(
        pdfs: List<PickedPdfFile>,
        isCancelled: () -> Boolean,
        onLog: (LogLevel, String) -> Unit
    ): List<PdfExtractResult> {
        ensurePdfBox()
        val results = mutableListOf<PdfExtractResult>()
        for (pdf in pdfs) {
            if (isCancelled()) break
            try {
                val stream = saf.openDirectInputStream(Uri.parse(pdf.uriString)) ?: continue
                stream.use { input ->
                    PDDocument.load(input).use { doc ->
                        val stripper = PDFTextStripper()
                        val text = stripper.getText(doc)
                        results.add(
                            PdfExtractResult(
                                sourceName = pdf.displayName,
                                text = text,
                                pageCount = doc.numberOfPages
                            )
                        )
                        onLog(LogLevel.SUCCESS, "[✓] استُخرج نص من ${pdf.displayName} (${doc.numberOfPages} صفحة)")
                    }
                }
            } catch (e: Exception) {
                onLog(LogLevel.ERROR, "[!] فشل استخراج ${pdf.displayName}: ${e.message}")
            }
        }
        return results
    }

    fun mergePdfs(
        pdfs: List<PickedPdfFile>,
        outputUri: Uri,
        isCancelled: () -> Boolean,
        onLog: (LogLevel, String) -> Unit
    ): Boolean {
        ensurePdfBox()
        return try {
            val merger = PDFMergerUtility()
            for (pdf in pdfs) {
                if (isCancelled()) return false
                val stream = saf.openDirectInputStream(Uri.parse(pdf.uriString)) ?: continue
                // PDFBox Android needs file or stream; we copy to temp
                val tmp = java.io.File.createTempFile("merge_", ".pdf", context.cacheDir)
                tmp.outputStream().use { out -> stream.use { it.copyTo(out) } }
                merger.addSource(tmp)
            }
            val outStream = saf.openOutputStream(outputUri) ?: return false
            merger.destinationStream = outStream
            merger.mergeDocuments(null)
            outStream.close()
            onLog(LogLevel.SUCCESS, "[✓] تم دمج ${pdfs.size} ملف PDF بنجاح.")
            true
        } catch (e: Exception) {
            onLog(LogLevel.ERROR, "[!] فشل الدمج: ${e.message}")
            false
        }
    }
}
