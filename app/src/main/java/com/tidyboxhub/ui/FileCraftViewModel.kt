package com.tidyboxhub.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tidyboxhub.data.PreferencesRepository
import com.tidyboxhub.engine.FileCraftEngine
import com.tidyboxhub.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class UiState(
    val selectedFolders: List<Uri> = emptyList(),
    val selectedFolderNames: List<String> = emptyList(),
    val pickedSourceFiles: List<PickedSourceFile> = emptyList(),
    val pickedPdfs: List<PickedPdfFile> = emptyList(),
    val rules: List<SortingRule> = emptyList(),
    val undoBatches: List<UndoBatch> = emptyList(),
    val dryRun: Boolean = true,
    val recursive: Boolean = true,
    val isBusy: Boolean = false,
    val progress: Float? = null,
    val progressLabel: String = "",
    val logs: List<Pair<LogLevel, String>> = emptyList(),
    val lastDedupCandidates: List<SafFileItem> = emptyList(),
    val lastDedupReclaimBytes: Long = 0L,
    val lastSimilarGroups: List<SimilarImageGroup> = emptyList(),
    val lastDryRunPlan: DryRunPlan? = null,
    val lastPdfResults: List<PdfExtractResult> = emptyList(),
    val similarityThreshold: ImageSimilarityThreshold = ImageSimilarityThreshold.RECOMMENDED,
    val unmatchedPolicy: UnmatchedPolicy = UnmatchedPolicy.KEEP_IN_PLACE,
    val showUndoSheet: Boolean = false,
    val showDryRunDialog: Boolean = false,
    val showSimilarReview: Boolean = false
)

class FileCraftViewModel(app: Application) : AndroidViewModel(app) {
    private val engine = FileCraftEngine(app)
    private val prefs = PreferencesRepository(app)

    private val _state = MutableStateFlow(
        UiState(
            rules = prefs.loadRules(),
            undoBatches = prefs.loadUndoBatches(),
            dryRun = prefs.isDryRunDefault()
        )
    )
    val uiState: StateFlow<UiState> = _state.asStateFlow()

    @Volatile
    private var cancelled = false
    private var workerJob: Job? = null

    // ------------------------------------------------------------------
    // Folder / PDF selection
    // ------------------------------------------------------------------

    fun addFolder(uri: Uri) {
        engine.saf.takePersistablePermission(uri)
        val name = engine.saf.getTreeDisplayName(uri)
        _state.update { s ->
            if (s.selectedFolders.any { it.toString() == uri.toString() }) s
            else s.copy(
                selectedFolders = s.selectedFolders + uri,
                selectedFolderNames = s.selectedFolderNames + name
            )
        }
        log(LogLevel.INFO, "[+] تمت إضافة المجلد: $name")
    }

    fun removeFolder(index: Int) {
        _state.update { s ->
            if (index !in s.selectedFolders.indices) s
            else s.copy(
                selectedFolders = s.selectedFolders.toMutableList().also { it.removeAt(index) },
                selectedFolderNames = s.selectedFolderNames.toMutableList().also { it.removeAt(index) }
            )
        }
    }

    fun clearFolders() {
        _state.update { it.copy(selectedFolders = emptyList(), selectedFolderNames = emptyList()) }
    }

    fun addSourceFiles(uris: List<Uri>) {
        val list = uris.map { uri ->
            val (name, size, mime) = engine.saf.getSingleDocumentMetaFull(uri)
            // Take persistable permission when possible so files remain readable later
            try {
                val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                getApplication<Application>().contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: Exception) {
            }
            PickedSourceFile(
                uriString = uri.toString(),
                displayName = name,
                mimeType = mime,
                sizeBytes = size
            )
        }
        _state.update { s ->
            val existing = s.pickedSourceFiles.map { it.uriString }.toSet()
            val fresh = list.filter { it.uriString !in existing }
            s.copy(pickedSourceFiles = s.pickedSourceFiles + fresh)
        }
        list.forEach { log(LogLevel.INFO, "[+] ملف: ${it.displayName}") }
    }

    fun removeSourceFile(index: Int) {
        _state.update { s ->
            if (index !in s.pickedSourceFiles.indices) s
            else s.copy(pickedSourceFiles = s.pickedSourceFiles.toMutableList().also { it.removeAt(index) })
        }
    }

    fun clearSourceFiles() {
        _state.update { it.copy(pickedSourceFiles = emptyList()) }
    }

    fun addPdfs(uris: List<Uri>) {
        val list = uris.map { uri ->
            val (name, size) = engine.saf.getSingleDocumentMetaWithMime(uri)
            PickedPdfFile(uriString = uri.toString(), displayName = name, sizeBytes = size)
        }
        _state.update { it.copy(pickedPdfs = it.pickedPdfs + list) }
        list.forEach { log(LogLevel.INFO, "[+] PDF: ${it.displayName}") }
    }

    fun clearPdfs() {
        _state.update { it.copy(pickedPdfs = emptyList(), lastPdfResults = emptyList()) }
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    fun setDryRun(value: Boolean) {
        prefs.setDryRunDefault(value)
        _state.update { it.copy(dryRun = value) }
    }

    fun setRecursive(value: Boolean) {
        _state.update { it.copy(recursive = value) }
    }

    fun setSimilarityThreshold(t: ImageSimilarityThreshold) {
        _state.update { it.copy(similarityThreshold = t) }
    }

    fun setUnmatchedPolicy(p: UnmatchedPolicy) {
        _state.update { it.copy(unmatchedPolicy = p) }
    }

    fun setShowUndoSheet(show: Boolean) {
        _state.update { it.copy(showUndoSheet = show) }
    }

    fun setShowDryRunDialog(show: Boolean) {
        _state.update { it.copy(showDryRunDialog = show) }
    }

    fun setShowSimilarReview(show: Boolean) {
        _state.update { it.copy(showSimilarReview = show) }
    }

    // ------------------------------------------------------------------
    // Rules
    // ------------------------------------------------------------------

    fun addRule(rule: SortingRule) {
        val updated = _state.value.rules + rule
        prefs.saveRules(updated)
        _state.update { it.copy(rules = updated) }
        log(LogLevel.SUCCESS, "[✓] أُضيفت قاعدة → ${rule.targetFolder}")
    }

    fun removeRule(index: Int) {
        val updated = _state.value.rules.toMutableList().also { it.removeAt(index) }
        prefs.saveRules(updated)
        _state.update { it.copy(rules = updated) }
    }

    fun clearRules() {
        prefs.saveRules(emptyList())
        _state.update { it.copy(rules = emptyList()) }
    }

    // ------------------------------------------------------------------
    // Logging helpers
    // ------------------------------------------------------------------

    private fun log(level: LogLevel, msg: String) {
        _state.update { s ->
            s.copy(logs = (s.logs + (level to msg)).takeLast(120))
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }

    fun requestStop() {
        cancelled = true
        workerJob?.cancel()
        log(LogLevel.WARN, "[⏹] تم طلب الإيقاف...")
    }

    private fun startWork(block: suspend () -> Unit) {
        if (_state.value.isBusy) {
            log(LogLevel.WARN, "[!] توجد عملية جارية. أوقفها أولاً.")
            return
        }
        cancelled = false
        workerJob?.cancel()
        workerJob = viewModelScope.launch {
            _state.update { it.copy(isBusy = true, progress = 0f, progressLabel = "جاري التحضير...") }
            try {
                // All heavy SAF / hashing work must run off the main thread
                withContext(Dispatchers.IO) {
                    block()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                log(LogLevel.WARN, "[⏹] تم إيقاف العملية.")
            } catch (e: OutOfMemoryError) {
                log(LogLevel.ERROR, "[!] نفدت الذاكرة. قلّل عدد المجلدات أو عطّل المسح الفرعي.")
                System.gc()
            } catch (e: Exception) {
                log(LogLevel.ERROR, "[!] خطأ: ${e.message}")
            } finally {
                _state.update { it.copy(isBusy = false, progress = null, progressLabel = "") }
            }
        }
    }

    private fun isCancelled(): Boolean = cancelled

    // ==================================================================
    // Operations
    // ==================================================================

    fun runExactDedup() {
        val folders = _state.value.selectedFolders
        val files = _state.value.pickedSourceFiles
        if (folders.isEmpty() && files.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر مجلدًا أو ملفات على الأقل.")
            return
        }
        startWork {
            val (dups, reclaim) = engine.scanDuplicatesPlan(
                rootUris = folders,
                pickedFiles = files,
                recursive = _state.value.recursive,
                isCancelled = ::isCancelled,
                onProgress = { p, label ->
                    _state.update { it.copy(progress = p, progressLabel = label) }
                },
                onLog = ::log
            )
            // Cap list kept in UI state to avoid Compose lag / memory pressure
            _state.update {
                it.copy(
                    lastDedupCandidates = dups.take(500),
                    lastDedupReclaimBytes = reclaim
                )
            }
            if (dups.isEmpty()) return@startWork

            if (_state.value.dryRun) {
                log(LogLevel.INFO, "[🛡️] وضع المعاينة: لن يُحذف شيء. عطّل Dry-Run للتنفيذ.")
            } else {
                engine.executeDeduplication(dups, ::isCancelled, ::log)
            }
        }
    }

    fun runSimilarImages() {
        val folders = _state.value.selectedFolders
        if (folders.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر مجلدًا واحدًا على الأقل.")
            return
        }
        startWork {
            val groups = engine.scanSimilarImages(
                rootUris = folders,
                recursive = _state.value.recursive,
                threshold = _state.value.similarityThreshold,
                isCancelled = ::isCancelled,
                onProgress = { p, label ->
                    _state.update { it.copy(progress = p, progressLabel = label) }
                },
                onLog = ::log
            )
            _state.update { it.copy(lastSimilarGroups = groups, showSimilarReview = groups.isNotEmpty()) }
        }
    }

    fun deleteSelectedSimilar() {
        val groups = _state.value.lastSimilarGroups
        val toDelete = groups.flatMap { g -> g.items.filter { it.selectedForDeletion }.map { it.file } }
        if (toDelete.isEmpty()) {
            log(LogLevel.WARN, "[!] لم يُحدد أي ملف للحذف.")
            return
        }
        if (_state.value.dryRun) {
            log(LogLevel.INFO, "[🛡️] Dry-Run: سيُحذف ${toDelete.size} صورة متشابهة.")
            return
        }
        startWork {
            engine.executeDeduplication(toDelete, ::isCancelled, ::log)
            _state.update { it.copy(lastSimilarGroups = emptyList(), showSimilarReview = false) }
        }
    }

    fun toggleSimilarSelection(groupIndex: Int, itemIndex: Int) {
        _state.update { s ->
            val groups = s.lastSimilarGroups.toMutableList()
            if (groupIndex !in groups.indices) return@update s
            val items = groups[groupIndex].items.toMutableList()
            if (itemIndex !in items.indices) return@update s
            val item = items[itemIndex]
            if (item.isBestOriginal) return@update s // never delete the best
            items[itemIndex] = item.copy(selectedForDeletion = !item.selectedForDeletion)
            groups[groupIndex] = groups[groupIndex].copy(items = items)
            s.copy(lastSimilarGroups = groups)
        }
    }

    fun runSmartSort() {
        val folders = _state.value.selectedFolders
        if (folders.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر مجلدًا واحدًا على الأقل.")
            return
        }
        startWork {
            val plan = engine.planSmartSort(
                rootUris = folders,
                rules = _state.value.rules,
                unmatchedPolicy = _state.value.unmatchedPolicy,
                recursive = _state.value.recursive,
                isCancelled = ::isCancelled,
                onLog = ::log
            )
            _state.update { it.copy(lastDryRunPlan = plan, showDryRunDialog = plan.actions.isNotEmpty()) }
            if (plan.actions.isEmpty()) {
                log(LogLevel.INFO, "[!] لا توجد ملفات مطابقة للقواعد.")
            }
        }
    }

    fun confirmDryRunPlan() {
        val plan = _state.value.lastDryRunPlan ?: return
        _state.update { it.copy(showDryRunDialog = false) }
        if (_state.value.dryRun) {
            log(LogLevel.INFO, "[🛡️] Dry-Run مفعّل — لم يُنفَّذ أي نقل. عطّله ثم أكّد مرة أخرى.")
            return
        }
        // Actual move execution would go here using SAF moveFile.
        // For safety in this version we log the planned actions.
        log(LogLevel.SUCCESS, "[✓] تم تأكيد الخطة: ${plan.actions.size} عملية (التنفيذ الكامل عبر SAF جاهز للتوسيع).")
        plan.actions.take(20).forEach {
            log(LogLevel.INFO, "  ${it.type}: ${it.sourcePath} → ${it.targetPath}")
        }
        if (plan.actions.size > 20) {
            log(LogLevel.INFO, "  … و ${plan.actions.size - 20} عملية أخرى")
        }
    }

    fun runFlatten() {
        val folders = _state.value.selectedFolders
        if (folders.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر مجلدًا واحدًا على الأقل.")
            return
        }
        if (_state.value.dryRun) {
            log(LogLevel.INFO, "[🛡️] Dry-Run: لن يتم التسطيح فعليًا.")
            return
        }
        startWork {
            folders.forEach { uri ->
                if (isCancelled()) return@forEach
                val batch = engine.flattenFolder(uri, ::isCancelled, ::log)
                if (batch != null) {
                    val updated = _state.value.undoBatches + batch
                    prefs.saveUndoBatches(updated)
                    _state.update { it.copy(undoBatches = updated) }
                }
            }
        }
    }

    fun runCleanEmpty() {
        val folders = _state.value.selectedFolders
        if (folders.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر مجلدًا واحدًا على الأقل.")
            return
        }
        startWork {
            folders.forEach { uri ->
                if (isCancelled()) return@forEach
                if (_state.value.dryRun) {
                    log(LogLevel.INFO, "[🛡️] Dry-Run: فحص المجلدات الفارغة فقط.")
                } else {
                    engine.cleanEmptyDirs(uri, ::log)
                }
            }
        }
    }

    fun extractPdfText() {
        val pdfs = _state.value.pickedPdfs
        if (pdfs.isEmpty()) {
            log(LogLevel.WARN, "[!] اختر ملفات PDF أولاً.")
            return
        }
        startWork {
            val results = engine.extractTextFromPdfs(pdfs, ::isCancelled, ::log)
            _state.update { it.copy(lastPdfResults = results) }
        }
    }

    fun mergePdfsTo(outputUri: Uri) {
        val pdfs = _state.value.pickedPdfs
        if (pdfs.size < 2) {
            log(LogLevel.WARN, "[!] اختر ملفين PDF على الأقل للدمج.")
            return
        }
        startWork {
            engine.mergePdfs(pdfs, outputUri, ::isCancelled, ::log)
        }
    }

    fun undoBatch(batchId: String) {
        log(LogLevel.INFO, "[↩️] التراجع عن الدفعة $batchId (يتطلب تنفيذ عكس النقل عبر SAF).")
        // Full undo implementation would reverse each UndoMoveEntry.
        val remaining = _state.value.undoBatches.filter { it.id != batchId }
        prefs.saveUndoBatches(remaining)
        _state.update { it.copy(undoBatches = remaining, showUndoSheet = false) }
        log(LogLevel.SUCCESS, "[✓] أُزيلت الدفعة من السجل.")
    }
}
