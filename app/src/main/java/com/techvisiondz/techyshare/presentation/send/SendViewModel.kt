package com.techvisiondz.techyshare.presentation.send

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.techvisiondz.techyshare.domain.model.FileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class FileCategory {
    ALL, IMAGES, VIDEOS, AUDIO, DOCUMENTS, APKS
}

data class SendUiState(
    val selectedFiles: List<FileItem> = emptyList(),
    val selectedCategory: FileCategory = FileCategory.ALL
) {
    val totalSizeBytes: Long
        get() = selectedFiles.sumOf { it.sizeBytes }

    val filteredFiles: List<FileItem>
        get() = when (selectedCategory) {
            FileCategory.ALL -> selectedFiles
            FileCategory.IMAGES -> selectedFiles.filter { it.mimeType.startsWith("image/") }
            FileCategory.VIDEOS -> selectedFiles.filter { it.mimeType.startsWith("video/") }
            FileCategory.AUDIO -> selectedFiles.filter { it.mimeType.startsWith("audio/") }
            FileCategory.DOCUMENTS -> selectedFiles.filter {
                it.mimeType.startsWith("application/pdf") ||
                        it.mimeType.contains("document") ||
                        it.mimeType.startsWith("text/")
            }
            FileCategory.APKS -> selectedFiles.filter {
                it.extension.equals("apk", ignoreCase = true) ||
                        it.mimeType.contains("android.package-archive")
            }
        }
}

class SendViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(SendUiState())
    val uiState: StateFlow<SendUiState> = _uiState.asStateFlow()

    fun selectCategory(category: FileCategory) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun addSelectedUris(context: Context, uris: List<Uri>) {
        // ContentResolver queries are disk-backed; keep them off the main
        // thread (large multi-select could otherwise jank or ANR).
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val newItems = uris.mapNotNull { uri ->
                getFileItemFromUri(appContext, uri)
            }
            _uiState.update { state ->
                val existingIds = state.selectedFiles.map { it.uriPath }.toSet()
                val uniqueNew = newItems.filterNot { existingIds.contains(it.uriPath) }
                state.copy(selectedFiles = state.selectedFiles + uniqueNew)
            }
        }
    }

    fun addSelectedFolderTree(context: Context, treeUri: Uri) {
        val appContext = context.applicationContext
        viewModelScope.launch(Dispatchers.IO) {
            val items = mutableListOf<FileItem>()
            try {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                traverseTree(appContext, childrenUri, "", items)
            } catch (_: Exception) {}
            _uiState.update { state ->
                val existingUris = state.selectedFiles.map { it.uriPath }.toSet()
                val uniqueNew = items.filterNot { existingUris.contains(it.uriPath) }
                state.copy(selectedFiles = state.selectedFiles + uniqueNew)
            }
        }
    }

    private fun traverseTree(context: Context, parentUri: Uri, relativePath: String, outList: MutableList<FileItem>) {
        try {
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE
            )
            context.contentResolver.query(parentUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol) ?: "file"
                    val mimeType = cursor.getString(mimeCol) ?: "application/octet-stream"
                    val size = if (sizeCol != -1) cursor.getLong(sizeCol) else 0L

                    val childUri = DocumentsContract.buildDocumentUriUsingTree(parentUri, docId)
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val nextPath = if (relativePath.isEmpty()) name else "$relativePath/$name"
                        val subChildrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(parentUri, docId)
                        traverseTree(context, subChildrenUri, nextPath, outList)
                    } else {
                        val displayName = if (relativePath.isEmpty()) name else "$relativePath/$name"
                        outList.add(
                            FileItem(
                                id = UUID.randomUUID().toString(),
                                name = displayName,
                                uriPath = childUri.toString(),
                                sizeBytes = size,
                                mimeType = mimeType
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}
    }

    fun removeFile(fileId: String) {
        _uiState.update { state ->
            state.copy(selectedFiles = state.selectedFiles.filterNot { it.id == fileId })
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedFiles = emptyList()) }
    }

    private fun getFileItemFromUri(context: Context, uri: Uri): FileItem? {
        var name = "File_${System.currentTimeMillis()}"
        var size = 0L
        val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex != -1) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
            }
        }

        return FileItem(
            id = UUID.randomUUID().toString(),
            name = name,
            uriPath = uri.toString(),
            sizeBytes = size,
            mimeType = mimeType
        )
    }
}
