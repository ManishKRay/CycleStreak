package com.example.backup

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.example.data.ExportManager
import com.example.data.ExportTarget
import com.example.domain.TrackerCalculationResult
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AutoBackupRunResult(
    val updatedConfig: AutoBackupConfig,
    val message: String,
    val usedSelectedFolder: Boolean
)

object AutoBackupManager {

    /**
     * Resolves which subfolders to create inside a user-picked folder so we always
     * write into `.../AppBackups/CycleStreak/` without ever double-nesting folders.
     */
    internal fun resolveSubfolderNames(selectedFolderName: String?): List<String> {
        val clean = selectedFolderName?.trim().orEmpty()
        return when {
            clean.equals(AutoBackupConfig.SUBFOLDER_APP, ignoreCase = true) -> emptyList()
            clean.equals(AutoBackupConfig.SUBFOLDER_ROOT, ignoreCase = true) -> listOf(AutoBackupConfig.SUBFOLDER_APP)
            else -> listOf(AutoBackupConfig.SUBFOLDER_ROOT, AutoBackupConfig.SUBFOLDER_APP)
        }
    }

    internal fun buildDisplayFolderPath(rawFolderName: String?): String {
        val clean = rawFolderName?.trim()?.trim('/')?.takeIf { it.isNotEmpty() } ?: "MyFolder"
        val subfolders = resolveSubfolderNames(clean)
        return if (subfolders.isEmpty()) {
            "$clean/"
        } else {
            "$clean/${subfolders.joinToString("/")}/"
        }
    }

    fun extractFolderNameFromTreeUri(treeUri: Uri): String {
        val rawDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val tail = rawDocId.substringAfterLast(':', rawDocId)
            .trim('/')
            .substringAfterLast('/')
        return tail.ifBlank { "MyFolder" }
    }

    fun performBackupNow(
        context: Context,
        result: TrackerCalculationResult,
        config: AutoBackupConfig = AutoBackupStore.load(context)
    ): Result<AutoBackupRunResult> = runCatching {
        val now = System.currentTimeMillis()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(now))
        val targets = when (config.format) {
            AutoBackupFormat.CSV_AND_PDF -> listOf(
                ExportTarget.TRACKER_CSV to "CycleStreak_Backup_$stamp.csv",
                ExportTarget.FULL_REPORT_PDF to "CycleStreak_Backup_$stamp.pdf"
            )
            AutoBackupFormat.PDF_ONLY -> listOf(
                ExportTarget.FULL_REPORT_PDF to "CycleStreak_Backup_$stamp.pdf"
            )
            AutoBackupFormat.CSV_ONLY -> listOf(
                ExportTarget.TRACKER_CSV to "CycleStreak_Backup_$stamp.csv"
            )
        }

        val savedNames = mutableListOf<String>()
        val treeUri = config.treeUriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        var usedSafFolder = false
        var safError: String? = null

        if (treeUri != null) {
            val safAttempt = runCatching {
                writeTargetsToSafFolder(context, treeUri, targets, result)
            }
            safAttempt.onSuccess { names ->
                savedNames.addAll(names)
                usedSafFolder = true
            }.onFailure { err ->
                safError = err.localizedMessage ?: "Selected folder unavailable."
            }
        }

        // Fallback safety copy in app-specific Documents/AppBackups/CycleStreak/ (zero permissions)
        if (!usedSafFolder) {
            val localNames = writeTargetsToAppFolder(context, targets, result)
            savedNames.addAll(localNames)
        }

        val primaryFile = savedNames.joinToString(", ")
        val targetLabel = if (usedSafFolder) {
            config.displayFolderLabel
        } else {
            "App storage/AppBackups/CycleStreak/"
        }
        val statusText = when {
            usedSafFolder -> "Saved to $targetLabel"
            safError != null -> "Saved in app storage (re-select folder: $safError)"
            else -> "Saved in app storage — pick MyFolder to mirror"
        }

        val updated = config.copy(
            lastBackupMillis = now,
            lastBackupFileName = primaryFile,
            lastBackupStatus = statusText
        )
        AutoBackupStore.save(context, updated)

        val message = if (usedSafFolder) {
            "Backup saved to $targetLabel ($primaryFile)"
        } else if (safError != null) {
            "Selected folder unavailable — saved safely in app storage. Please re-select MyFolder."
        } else {
            "Backup saved ($primaryFile). Select MyFolder to save directly to your folder."
        }

        AutoBackupRunResult(
            updatedConfig = updated,
            message = message,
            usedSelectedFolder = usedSafFolder
        )
    }

    private fun writeTargetsToSafFolder(
        context: Context,
        treeUri: Uri,
        targets: List<Pair<ExportTarget, String>>,
        result: TrackerCalculationResult
    ): List<String> {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootFolderName = extractFolderNameFromTreeUri(treeUri)
        var currentDocId = rootDocId

        // Walk/create AppBackups/CycleStreak inside the chosen folder URI
        resolveSubfolderNames(rootFolderName).forEach { folderName ->
            currentDocId = findOrCreateSubfolder(context, treeUri, currentDocId, folderName)
        }

        val targetDirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
        val savedNames = mutableListOf<String>()

        targets.forEach { (target, fileName) ->
            val mime = ExportManager.mimeType(target)
            val createdUri = DocumentsContract.createDocument(resolver, targetDirUri, mime, fileName)
                ?: error("Could not create $fileName in selected folder.")
            resolver.openOutputStream(createdUri, "w")?.use { out ->
                when (target) {
                    ExportTarget.TRACKER_CSV -> {
                        out.write(ExportManager.buildTrackerCsv(result).toByteArray(Charsets.UTF_8))
                    }
                    ExportTarget.CYCLE_PLAN_CSV -> {
                        out.write(ExportManager.buildCyclePlanCsv(result).toByteArray(Charsets.UTF_8))
                    }
                    ExportTarget.FULL_REPORT_PDF -> {
                        ExportManager.writeReportPdfToStream(out, result)
                    }
                }
            } ?: error("Could not write $fileName.")
            savedNames.add(fileName)
        }
        return savedNames
    }

    private fun findOrCreateSubfolder(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        folderName: String
    ): String {
        val resolver = context.contentResolver
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                if (name.equals(folderName, ignoreCase = true) &&
                    mime == DocumentsContract.Document.MIME_TYPE_DIR &&
                    idIdx >= 0
                ) {
                    return cursor.getString(idIdx)
                }
            }
        }

        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdDirUri = DocumentsContract.createDocument(
            resolver,
            parentDocUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: error("Unable to create folder $folderName.")
        return DocumentsContract.getDocumentId(createdDirUri)
    }

    private fun writeTargetsToAppFolder(
        context: Context,
        targets: List<Pair<ExportTarget, String>>,
        result: TrackerCalculationResult
    ): List<String> {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val backupDir = File(baseDir, "${AutoBackupConfig.SUBFOLDER_ROOT}/${AutoBackupConfig.SUBFOLDER_APP}")
            .apply { mkdirs() }
        val savedNames = mutableListOf<String>()

        targets.forEach { (target, fileName) ->
            val outFile = File(backupDir, fileName)
            FileOutputStream(outFile).use { out ->
                when (target) {
                    ExportTarget.TRACKER_CSV -> {
                        out.write(ExportManager.buildTrackerCsv(result).toByteArray(Charsets.UTF_8))
                    }
                    ExportTarget.CYCLE_PLAN_CSV -> {
                        out.write(ExportManager.buildCyclePlanCsv(result).toByteArray(Charsets.UTF_8))
                    }
                    ExportTarget.FULL_REPORT_PDF -> {
                        ExportManager.writeReportPdfToStream(out, result)
                    }
                }
            }
            savedNames.add(fileName)
        }
        return savedNames
    }
}
