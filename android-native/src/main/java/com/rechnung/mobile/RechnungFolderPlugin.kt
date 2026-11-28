package com.rechnung.mobile

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.activity.result.ActivityResult
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin
import java.util.UUID

@CapacitorPlugin(name = "RechnungFolder")
class RechnungFolderPlugin : Plugin() {
    private val prefs by lazy { context.getSharedPreferences("rechnung_saf", 0) }

    @PluginMethod
    fun pickFolder(call: PluginCall) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        startActivityForResult(call, intent, "picked")
    }

    @ActivityCallback
    private fun picked(call: PluginCall, result: ActivityResult) {
        if (call == null) return
        val data = result.data
        val folderUri = data?.data
        if (result.resultCode != android.app.Activity.RESULT_OK || folderUri == null) {
            call.reject("Cancelled", "USER_CANCELLED")
            return
        }

        val grantedFlags = (data.flags) and (
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        try {
            context.contentResolver.takePersistableUriPermission(folderUri, grantedFlags)
        } catch (error: Exception) {
            call.reject(error.message ?: "Unable to persist folder permission")
            return
        }

        val id = UUID.randomUUID().toString()
        prefs.edit().putString(id, folderUri.toString()).apply()
        val response = JSObject()
        response.put("treeId", id)
        response.put("name", name(folderUri))
        call.resolve(response)
    }

    @PluginMethod
    fun hasFolder(call: PluginCall) {
        val id = call.getString("treeId") ?: ""
        val folderUri = uri(id)
        val granted = folderUri != null && context.contentResolver.persistedUriPermissions.any {
            it.uri == folderUri && it.isReadPermission && it.isWritePermission
        }
        call.resolve(JSObject().put("granted", granted))
    }

    @PluginMethod
    fun forgetFolder(call: PluginCall) {
        val id = call.getString("treeId") ?: ""
        uri(id)?.let {
            try {
                context.contentResolver.releasePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Exception) {
                // The permission may already have been revoked.
            }
        }
        prefs.edit().remove(id).apply()
        call.resolve()
    }

    private fun uri(id: String): Uri? = prefs.getString(id, null)?.let(Uri::parse)

    private fun tree(call: PluginCall): Uri {
        val id = call.getString("treeId") ?: throw IllegalArgumentException("treeId required")
        val folderUri = uri(id) ?: throw SecurityException("Folder not selected")
        val hasPermission = context.contentResolver.persistedUriPermissions.any {
            it.uri == folderUri && it.isReadPermission && it.isWritePermission
        }
        if (!hasPermission) throw SecurityException("Folder permission expired")
        return folderUri
    }

    private fun parts(path: String): MutableList<String> {
        if (path.isEmpty()) return mutableListOf()
        if (path.startsWith('/') || path.endsWith('/') || path.contains("//")) {
            throw IllegalArgumentException("Invalid path")
        }
        return path.split('/').toMutableList().also { segments ->
            if (segments.any { it.isEmpty() || it == ".." || it == "." || it.indexOf(0.toChar()) >= 0 }) {
                throw IllegalArgumentException("Invalid path")
            }
        }
    }

    private fun requireDirectory(documentUri: Uri, path: String) {
        if (context.contentResolver.getType(documentUri) != DocumentsContract.Document.MIME_TYPE_DIR) {
            throw IllegalArgumentException("Path component is not a directory: $path")
        }
    }

    private fun requireFile(documentUri: Uri, path: String) {
        if (context.contentResolver.getType(documentUri) == DocumentsContract.Document.MIME_TYPE_DIR) {
            throw IllegalArgumentException("Path is a directory, not a file: $path")
        }
    }

    private fun children(treeUri: Uri, parentUri: Uri): List<Triple<String, String, Uri>> {
        val queryUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getDocumentId(parentUri)
        )
        val entries = mutableListOf<Triple<String, String, Uri>>()
        context.contentResolver.query(
            queryUri,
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
                val documentId = cursor.getString(0)
                entries.add(
                    Triple(
                        cursor.getString(1),
                        cursor.getString(2),
                        DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
                    )
                )
            }
        }
        return entries
    }

    private fun resolve(treeUri: Uri, path: String, create: Boolean = false): Uri {
        var current = DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )
        val segments = parts(path)
        for ((index, segment) in segments.withIndex()) {
            requireDirectory(current, path)
            var entry = children(treeUri, current).firstOrNull { it.first == segment }
            if (entry == null && create) {
                val created = DocumentsContract.createDocument(
                    context.contentResolver,
                    current,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment
                ) ?: throw java.io.IOException("Cannot create folder")
                entry = Triple(segment, DocumentsContract.Document.MIME_TYPE_DIR, created)
            }
            current = entry?.third ?: throw java.io.FileNotFoundException(path)
            if (index < segments.lastIndex) requireDirectory(current, path)
        }
        return current
    }

    private fun name(folderUri: Uri): String {
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(
            folderUri,
            DocumentsContract.getTreeDocumentId(folderUri)
        )
        return context.contentResolver.query(
            documentUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else "Folder"
        } ?: "Folder"
    }

    private fun run(call: PluginCall, operation: (Uri) -> JSObject) {
        try {
            call.resolve(operation(tree(call)))
        } catch (error: Exception) {
            val code = when (error) {
                is SecurityException -> "FOLDER_PERMISSION_DENIED"
                is java.io.FileNotFoundException -> "NOT_FOUND"
                else -> "FOLDER_IO_ERROR"
            }
            call.reject(error.message ?: "Storage error", code, error)
        }
    }

    @PluginMethod
    fun listChildren(call: PluginCall) = run(call) { treeUri ->
        val path = call.getString("path") ?: ""
        val entries = JSArray()
        children(treeUri, resolve(treeUri, path)).forEach { entry ->
            val item = JSObject()
            item.put("name", entry.first)
            item.put(
                "kind",
                if (entry.second == DocumentsContract.Document.MIME_TYPE_DIR) "directory" else "file"
            )
            item.put("mimeType", entry.second)
            entries.put(item)
        }
        JSObject().put("entries", entries)
    }

    @PluginMethod
    fun readFile(call: PluginCall) = run(call) { treeUri ->
        val path = call.getString("path") ?: throw IllegalArgumentException("path required")
        if (parts(path).isEmpty()) throw IllegalArgumentException("File path required")
        val documentUri = resolve(treeUri, path)
        requireFile(documentUri, path)
        val bytes = context.contentResolver.openInputStream(documentUri)?.use { it.readBytes() }
            ?: throw java.io.IOException("Unable to open file")
        JSObject()
            .put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .put("mimeType", context.contentResolver.getType(documentUri) ?: "application/octet-stream")
    }

    @PluginMethod
    fun writeFile(call: PluginCall) = run(call) { treeUri ->
        val path = call.getString("path") ?: throw IllegalArgumentException("path required")
        if (path.isBlank() || path.endsWith("/")) {
            throw IllegalArgumentException("File path required")
        }
        val segments = parts(path)
        if (segments.isEmpty()) throw IllegalArgumentException("File path required")
        val fileName = segments.removeAt(segments.lastIndex)
        val parentUri = resolve(treeUri, segments.joinToString("/"), true)
        val existing = children(treeUri, parentUri).firstOrNull { it.first == fileName }
        val mimeType = call.getString("mimeType") ?: when (fileName.substringAfterLast('.', "").lowercase()) {
            "pdf" -> "application/pdf"
            "json" -> "application/json"
            "png" -> "image/png"
            else -> "application/octet-stream"
        }
        existing?.let { requireFile(it.third, path) }
        val documentUri = existing?.third ?: DocumentsContract.createDocument(
            context.contentResolver,
            parentUri,
            mimeType,
            fileName
        ) ?: throw java.io.IOException("Create failed")
        val bytes = Base64.decode(call.getString("data") ?: "", Base64.DEFAULT)
        context.contentResolver.openOutputStream(documentUri, "wt")?.use { it.write(bytes) }
            ?: throw java.io.IOException("Unable to open output stream")
        JSObject().put("written", bytes.size)
    }

    @PluginMethod
    fun createDirectory(call: PluginCall) = run(call) { treeUri ->
        val path = call.getString("path") ?: throw IllegalArgumentException("path required")
        if (parts(path).isEmpty()) throw IllegalArgumentException("Directory path required")
        JSObject().put("created", resolve(treeUri, path, true).toString())
    }

    private fun deleteRecursively(treeUri: Uri, documentUri: Uri) {
        if (context.contentResolver.getType(documentUri) == DocumentsContract.Document.MIME_TYPE_DIR) {
            children(treeUri, documentUri).forEach { child ->
                deleteRecursively(treeUri, child.third)
            }
        }
        if (!DocumentsContract.deleteDocument(context.contentResolver, documentUri)) {
            throw java.io.IOException("Unable to delete document")
        }
    }

    @PluginMethod
    fun deleteEntry(call: PluginCall) = run(call) { treeUri ->
        val path = call.getString("path") ?: throw IllegalArgumentException("path required")
        if (parts(path).isEmpty()) {
            throw IllegalArgumentException("Cannot delete the selected root folder")
        }
        val documentUri = resolve(treeUri, path)
        val isDirectory =
            context.contentResolver.getType(documentUri) == DocumentsContract.Document.MIME_TYPE_DIR
        if (isDirectory && call.getBoolean("recursive", false) != true &&
            children(treeUri, documentUri).isNotEmpty()
        ) {
            throw IllegalStateException("Directory not empty")
        }
        if (isDirectory && call.getBoolean("recursive", false) == true) {
            deleteRecursively(treeUri, documentUri)
        } else {
            if (!DocumentsContract.deleteDocument(context.contentResolver, documentUri)) {
                throw java.io.IOException("Unable to delete document")
            }
        }
        JSObject().put("deleted", true)
    }
}
