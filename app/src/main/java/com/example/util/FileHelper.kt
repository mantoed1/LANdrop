package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.model.InstalledAppInfo
import com.example.data.model.QueuedItem
import com.example.data.model.TransferType
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.UUID

data class DestinationTarget(
    val outputStream: OutputStream,
    val savedUriString: String?,
    val displayPath: String,
    val onFinalize: (success: Boolean) -> Unit
)

object FileHelper {

    fun queryQueuedItemFromUri(
        context: Context,
        uri: Uri,
        typeHint: TransferType = TransferType.FILE
    ): QueuedItem? {
        val resolver = context.contentResolver
        var displayName: String? = null
        var sizeBytes = -1L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        if (sizeBytes < 0L) {
            sizeBytes = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            }.getOrDefault(0L).coerceAtLeast(0L)
        }

        val mime = resolver.getType(uri) ?: guessMimeType(displayName.orEmpty())
        val fallbackExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { ".$it" }.orEmpty()
        val safeName = FormatUtils.sanitizeFileName(
            displayName ?: uri.lastPathSegment ?: "item_${System.currentTimeMillis()}$fallbackExt"
        )

        val resolvedType = when {
            typeHint == TransferType.MEDIA -> TransferType.MEDIA
            safeName.endsWith(".apk", true) -> TransferType.APK
            mime.startsWith("image/") || mime.startsWith("video/") -> TransferType.MEDIA
            else -> typeHint
        }

        return QueuedItem(
            id = UUID.randomUUID().toString(),
            name = safeName,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            mimeType = mime,
            type = resolvedType,
            uri = uri
        )
    }

    /**
     * Recursively enumerates a user-picked SAF folder tree preserving relativePath structure.
     */
    fun collectFolderItems(context: Context, treeUri: Uri, maxFiles: Int = 500): List<QueuedItem> {
        val resolver = context.contentResolver
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return emptyList()
        val rootFolderName = resolveTreeFolderLabel(context, treeUri)
        val result = mutableListOf<QueuedItem>()

        fun walk(parentDocId: String, currentRelPath: String) {
            if (result.size >= maxFiles) return
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                    while (cursor.moveToNext() && result.size < maxFiles) {
                        val docId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx) else "item"
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else "application/octet-stream"
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val safeName = FormatUtils.sanitizeFileName(name)
                        val rel = if (currentRelPath.isBlank()) safeName else "$currentRelPath/$safeName"

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docId, rel)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            result.add(
                                QueuedItem(
                                    id = UUID.randomUUID().toString(),
                                    name = safeName,
                                    sizeBytes = size.coerceAtLeast(0L),
                                    mimeType = mime.ifBlank { guessMimeType(safeName) },
                                    type = TransferType.FOLDER_ITEM,
                                    uri = docUri,
                                    relativePath = rel
                                )
                            )
                        }
                    }
                }
            }
        }

        walk(rootDocId, FormatUtils.sanitizeFileName(rootFolderName, "Folder"))
        return result
    }

    fun resolveTreeFolderLabel(context: Context, treeUri: Uri): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
        val tail = docId.substringAfter(':', docId).trim('/')
        if (tail.isNotBlank()) return tail
        val docUri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        }.getOrNull()
        if (docUri != null) {
            runCatching {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) return c.getString(0) ?: "Folder Kustom"
                }
            }
        }
        return "Folder Kustom"
    }

    /**
     * Play-Policy-compliant enumerator of launchable apps using `<queries>` MAIN/LAUNCHER intent.
     */
    fun loadLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seen = HashSet<String>()
        val items = mutableListOf<InstalledAppInfo>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (!seen.add(pkg)) continue
            runCatching {
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                val appInfo = pkgInfo.applicationInfo ?: return@runCatching
                val sourceDir = appInfo.publicSourceDir ?: appInfo.sourceDir ?: return@runCatching
                val apkFile = File(sourceDir)
                if (!apkFile.exists() || !apkFile.canRead()) return@runCatching
                val label = pm.getApplicationLabel(appInfo).toString().ifBlank { pkg }
                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                items.add(
                    InstalledAppInfo(
                        packageName = pkg,
                        appName = label,
                        versionName = pkgInfo.versionName ?: "1.0",
                        apkPath = sourceDir,
                        apkSizeBytes = apkFile.length(),
                        isSystemApp = isSystem
                    )
                )
            }
        }
        return items.sortedWith(compareBy<InstalledAppInfo> { it.isSystemApp }.thenBy { it.appName.lowercase() })
    }

    /**
     * Opens a streaming OutputStream to either the user-selected SAF folder OR default Download/LanDrop.
     */
    fun createDestinationTarget(
        context: Context,
        rawFileName: String,
        mimeType: String,
        relativePath: String?,
        customTreeUriString: String,
        customFolderLabel: String
    ): DestinationTarget {
        val safeName = FormatUtils.sanitizeFileName(rawFileName)
        val safeMime = mimeType.ifBlank { guessMimeType(safeName) }
        val subSegments = FormatUtils.sanitizeSubfolderSegments(relativePath)

        // 1. Custom SAF folder if configured and still writable
        if (customTreeUriString.isNotBlank()) {
            val safTarget = runCatching {
                val treeUri = Uri.parse(customTreeUriString)
                var parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                for (seg in subSegments) {
                    parentDocId = findOrCreateSafSubdir(context, treeUri, parentDocId, seg)
                }
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    safeMime,
                    safeName
                ) ?: error("Tidak dapat membuat file di folder SAF")
                val os = context.contentResolver.openOutputStream(createdUri, "w")
                    ?: error("Gagal membuka stream SAF")
                val subDisplay = if (subSegments.isEmpty()) "" else "/${subSegments.joinToString("/")}"
                DestinationTarget(
                    outputStream = os,
                    savedUriString = createdUri.toString(),
                    displayPath = "$customFolderLabel$subDisplay/$safeName",
                    onFinalize = { success ->
                        runCatching { os.close() }
                        if (!success) {
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
                        }
                    }
                )
            }.getOrNull()
            if (safTarget != null) return safTarget
        }

        // 2. Default MediaStore Downloads/LanDrop on Android 10+ (zero storage permission required!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relDir = buildString {
                append(Environment.DIRECTORY_DOWNLOADS)
                append("/LanDrop")
                if (subSegments.isNotEmpty()) {
                    append("/")
                    append(subSegments.joinToString("/"))
                }
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, safeMime)
                put(MediaStore.Downloads.RELATIVE_PATH, relDir)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val insertedUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (insertedUri != null) {
                val os = resolver.openOutputStream(insertedUri, "w")
                if (os != null) {
                    return DestinationTarget(
                        outputStream = os,
                        savedUriString = insertedUri.toString(),
                        displayPath = "$relDir/$safeName",
                        onFinalize = { success ->
                            runCatching { os.close() }
                            if (success) {
                                val doneValues = ContentValues().apply {
                                    put(MediaStore.Downloads.IS_PENDING, 0)
                                }
                                runCatching { resolver.update(insertedUri, doneValues, null, null) }
                            } else {
                                runCatching { resolver.delete(insertedUri, null, null) }
                            }
                        }
                    )
                }
            }
        }

        // 3. Fallback app-scoped external Downloads folder (Android 7-9, zero permissions needed!)
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        var targetDir = File(baseDir, "LanDrop")
        for (seg in subSegments) {
            targetDir = File(targetDir, seg)
        }
        targetDir.mkdirs()
        val destFile = uniqueFile(targetDir, safeName)
        val fos = FileOutputStream(destFile)
        val contentUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile).toString()
        }.getOrElse { Uri.fromFile(destFile).toString() }

        return DestinationTarget(
            outputStream = fos,
            savedUriString = contentUri,
            displayPath = "LanDrop/${if (subSegments.isEmpty()) "" else subSegments.joinToString("/") + "/"}${destFile.name}",
            onFinalize = { success ->
                runCatching { fos.close() }
                if (!success) {
                    runCatching { destFile.delete() }
                }
            }
        )
    }

    private fun findOrCreateSafSubdir(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        folderName: String
    ): String {
        val resolver = context.contentResolver
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null,
            null,
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                val name = cursor.getString(1)
                val mime = cursor.getString(2)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name.equals(folderName, ignoreCase = true)) {
                    return id
                }
            }
        }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = DocumentsContract.createDocument(
            resolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: error("Gagal membuat subfolder $folderName")
        return DocumentsContract.getDocumentId(created)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists() && counter < 999) {
            candidate = File(dir, "${stem}_($counter)$ext")
            counter++
        }
        return candidate
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isBlank()) return "application/octet-stream"
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext == "dng" || ext == "raw" || ext == "cr2" || ext == "nef" || ext == "arw") return "image/x-raw"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun openUri(context: Context, uriString: String, mimeType: String): Boolean {
        return runCatching {
            val uri = Uri.parse(uriString)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Buka dengan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }

    fun shareUri(context: Context, uriString: String, mimeType: String, fileName: String): Boolean {
        return runCatching {
            val uri = Uri.parse(uriString)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Bagikan $fileName").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
    }
}
