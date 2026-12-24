package com.tidyboxhub.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.tidyboxhub.model.SafFileItem
import java.io.InputStream
import java.io.OutputStream

/**
 * Storage Access Framework (SAF) helper.
 * All file operations go through content:// URIs – no direct path access needed.
 */
class SafFileSystem(private val context: Context) {

    enum class QuickFolderTarget {
        CAMERA, PICTURES, DOCUMENTS, DOWNLOADS
    }

    fun takePersistablePermission(uri: Uri) {
        try {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            // Some providers do not support persistable permissions
        }
    }

    fun getTreeDisplayName(treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        return doc?.name ?: treeUri.lastPathSegment ?: treeUri.toString()
    }

    fun buildQuickFolderInitialUri(target: QuickFolderTarget): Uri? {
        // Best-effort initial URI for the system folder picker.
        // On modern Android the picker ignores it most of the time, but it helps on some devices.
        val primary = "primary"
        val path = when (target) {
            QuickFolderTarget.CAMERA -> "DCIM/Camera"
            QuickFolderTarget.PICTURES -> "Pictures"
            QuickFolderTarget.DOCUMENTS -> "Documents"
            QuickFolderTarget.DOWNLOADS -> "Download"
        }
        return try {
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "$primary:$path"
            )
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // Scanning
    // ------------------------------------------------------------------

    fun scanFiles(
        treeUri: Uri,
        recursive: Boolean,
        isCancelled: () -> Boolean,
        maxFiles: Int = Int.MAX_VALUE,
        onCount: (Int) -> Unit = {}
    ): List<SafFileItem> {
        // Prefer DocumentsContract query – much faster than DocumentFile.listFiles() on large trees.
        val queried = tryQueryTree(treeUri, recursive, isCancelled, maxFiles, onCount)
        if (queried != null) return queried
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val result = mutableListOf<SafFileItem>()
        scanRecursive(root, treeUri.toString(), "", recursive, isCancelled, result, maxFiles, onCount)
        return result
    }

    /**
     * Fast path via DocumentsContract cursor. Returns null if the provider rejects the query.
     */
    private fun tryQueryTree(
        treeUri: Uri,
        recursive: Boolean,
        isCancelled: () -> Boolean,
        maxFiles: Int,
        onCount: (Int) -> Unit
    ): List<SafFileItem>? {
        return try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val result = mutableListOf<SafFileItem>()
            val queue = ArrayDeque<Pair<String, String>>() // documentId to relativePath
            queue.add(treeDocId to "")
            var reported = 0

            while (queue.isNotEmpty()) {
                if (isCancelled() || result.size >= maxFiles) return result
                val (parentDocId, parentRel) = queue.removeFirst()
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    if (idIdx < 0 || nameIdx < 0) return@use
                    while (cursor.moveToNext()) {
                        if (isCancelled() || result.size >= maxFiles) return result
                        val docId = cursor.getString(idIdx) ?: continue
                        val name = cursor.getString(nameIdx) ?: continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                        val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                        val childRel = if (parentRel.isEmpty()) name else "$parentRel/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (recursive) queue.add(docId to childRel)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                            result.add(
                                SafFileItem(
                                    treeUriString = treeUri.toString(),
                                    documentId = docUri.toString(),
                                    parentDocumentId = parentUri.toString(),
                                    name = name,
                                    relativePath = childRel,
                                    sizeBytes = size,
                                    mimeType = mime
                                )
                            )
                            if (result.size - reported >= 200) {
                                reported = result.size
                                onCount(result.size)
                            }
                        }
                    }
                }
            }
            if (result.isNotEmpty()) onCount(result.size)
            result
        } catch (_: Exception) {
            null
        }
    }

    private fun scanRecursive(
        dir: DocumentFile,
        treeUriString: String,
        relativePath: String,
        recursive: Boolean,
        isCancelled: () -> Boolean,
        out: MutableList<SafFileItem>,
        maxFiles: Int,
        onCount: (Int) -> Unit
    ) {
        if (isCancelled() || out.size >= maxFiles) return
        val children = try {
            dir.listFiles()
        } catch (_: Exception) {
            return
        }
        for (child in children) {
            if (isCancelled() || out.size >= maxFiles) return
            val name = child.name ?: continue
            val childRel = if (relativePath.isEmpty()) name else "$relativePath/$name"
            if (child.isDirectory) {
                if (recursive) {
                    scanRecursive(child, treeUriString, childRel, true, isCancelled, out, maxFiles, onCount)
                }
            } else if (child.isFile) {
                out.add(
                    SafFileItem(
                        treeUriString = treeUriString,
                        documentId = child.uri.toString(),
                        parentDocumentId = dir.uri.toString(),
                        name = name,
                        relativePath = childRel,
                        sizeBytes = child.length(),
                        mimeType = child.type ?: ""
                    )
                )
                if (out.size % 200 == 0) onCount(out.size)
            }
        }
    }

    // ------------------------------------------------------------------
    // Streams
    // ------------------------------------------------------------------

    fun openInputStream(treeUri: Uri, documentIdOrUri: String): InputStream? {
        return try {
            val uri = Uri.parse(documentIdOrUri)
            context.contentResolver.openInputStream(uri)
        } catch (_: Exception) {
            null
        }
    }

    fun openDirectInputStream(uri: Uri): InputStream? {
        return try {
            context.contentResolver.openInputStream(uri)
        } catch (_: Exception) {
            null
        }
    }

    fun openOutputStream(uri: Uri): OutputStream? {
        return try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // Mutations
    // ------------------------------------------------------------------

    fun deleteFile(treeUri: Uri, documentIdOrUri: String): Boolean {
        return try {
            val uri = Uri.parse(documentIdOrUri)
            val doc = DocumentFile.fromSingleUri(context, uri)
            doc?.delete() == true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteDirectUri(uri: Uri): Boolean {
        return try {
            val doc = DocumentFile.fromSingleUri(context, uri)
            doc?.delete() == true
        } catch (_: Exception) {
            false
        }
    }

    fun createDirectory(parentTreeUri: Uri, parentDocId: String, folderName: String): DocumentFile? {
        return try {
            val parentUri = if (parentDocId.startsWith("content://")) {
                Uri.parse(parentDocId)
            } else {
                DocumentsContract.buildDocumentUriUsingTree(parentTreeUri, parentDocId)
            }
            val parent = DocumentFile.fromTreeUri(context, parentTreeUri)
                ?: DocumentFile.fromSingleUri(context, parentUri)
                ?: return null
            // Check if already exists
            parent.listFiles().firstOrNull { it.isDirectory && it.name == folderName }
                ?: parent.createDirectory(folderName)
        } catch (_: Exception) {
            null
        }
    }

    fun moveFile(
        treeUri: Uri,
        sourceDocUri: String,
        targetParentDocId: String,
        newName: String? = null
    ): Boolean {
        return try {
            val sourceUri = Uri.parse(sourceDocUri)
            val source = DocumentFile.fromSingleUri(context, sourceUri) ?: return false
            val name = newName ?: source.name ?: return false

            // Resolve target parent
            val targetParent = DocumentFile.fromTreeUri(context, treeUri)?.let { root ->
                findOrCreatePath(root, targetParentDocId)
            } ?: return false

            // Copy then delete (true move across SAF is limited)
            val target = targetParent.createFile(source.type ?: "application/octet-stream", name)
                ?: return false
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                context.contentResolver.openOutputStream(target.uri)?.use { output ->
                    input.copyTo(output)
                } ?: return false
            } ?: return false
            source.delete()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findOrCreatePath(root: DocumentFile, relativeOrUri: String): DocumentFile? {
        // If it looks like a full URI, try direct
        if (relativeOrUri.startsWith("content://")) {
            return DocumentFile.fromSingleUri(context, Uri.parse(relativeOrUri))
        }
        // Otherwise treat as relative path segments under root
        var current = root
        val segments = relativeOrUri.split('/').filter { it.isNotBlank() }
        for (seg in segments) {
            val next = current.listFiles().firstOrNull { it.isDirectory && it.name == seg }
                ?: current.createDirectory(seg)
                ?: return null
            current = next
        }
        return current
    }

    fun getSingleDocumentMetaWithMime(uri: Uri): Pair<String, Long> {
        val (name, size, _) = getSingleDocumentMetaFull(uri)
        return name to size
    }

    /** Returns displayName, sizeBytes, mimeType for a single document URI. */
    fun getSingleDocumentMetaFull(uri: Uri): Triple<String, Long, String> {
        var name = uri.lastPathSegment ?: "unknown"
        var size = 0L
        var mime = ""
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val mimeIdx = cursor.getColumnIndex("mime_type")
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                    if (mimeIdx >= 0) mime = cursor.getString(mimeIdx) ?: ""
                }
            }
            if (mime.isBlank()) {
                mime = context.contentResolver.getType(uri) ?: ""
            }
        } catch (_: Exception) {
        }
        return Triple(name, size, mime)
    }

    fun deleteEmptyDirectories(treeUri: Uri, isCancelled: () -> Boolean = { false }): Int {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return 0
        return deleteEmptyRecursive(root, isCancelled)
    }

    private fun deleteEmptyRecursive(dir: DocumentFile, isCancelled: () -> Boolean): Int {
        if (isCancelled()) return 0
        var removed = 0
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                removed += deleteEmptyRecursive(child, isCancelled)
            }
        }
        // After cleaning children, if this dir is empty → delete it (never delete the root)
        if (dir.listFiles().isEmpty() && dir.parentFile != null) {
            if (dir.delete()) removed++
        }
        return removed
    }
}
