package com.techvisiondz.techyshare.filetransfer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.techvisiondz.techyshare.filetransfer.protocol.TransferProtocol
import java.io.File
import java.io.FileOutputStream

/**
 * Writes received files into the public Download/TechyShare directory.
 *
 * On Android 10+ (API 29) scoped storage forbids direct file-path writes to
 * shared storage, so files are created through [MediaStore.Downloads] with
 * IS_PENDING=1: the file stays invisible to the user and other apps until
 * [IncomingFileWriter.finalize] clears the pending flag after the SHA-256
 * integrity check passes. [IncomingFileWriter.abort] deletes the pending row
 * so incomplete files are never exposed.
 *
 * On older releases the legacy File-based temp+rename path is used.
 */
class IncomingFileWriter private constructor(
    private val context: Context,
    private val legacyTempFile: File?,
    private val legacyTargetFile: File?,
    private val mediaUri: Uri?,
    private val mediaPfd: android.os.ParcelFileDescriptor?,
    val displayName: String,
    val outputStream: FileOutputStream
) {
    /**
     * Marks the received file as complete and visible. For MediaStore this
     * clears IS_PENDING; for legacy storage the temp file is renamed into
     * place. Returns false when finalization fails.
     */
    fun finalize(): Boolean {
        mediaUri?.let { uri ->
            val values = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            return runCatching {
                context.contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
        }
        val temp = legacyTempFile ?: return false
        val target = legacyTargetFile ?: return false
        return temp.renameTo(target)
    }

    /**
     * Closes the underlying file descriptor. Call after [outputStream] has
     * been closed; safe to invoke on either backend.
     */
    fun close() {
        runCatching { mediaPfd?.close() }
    }

    /** Removes the incomplete file (pending MediaStore row or .tmp file). */
    fun abort() {
        mediaUri?.let { uri ->
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
        legacyTempFile?.delete()
    }

    companion object {
        /**
         * Creates a writer for [fileName] inside Download/TechyShare,
         * generating a non-conflicting display name.
         */
        fun create(context: Context, fileName: String): IncomingFileWriter {
            val safeName = TransferProtocol.sanitizeFileName(fileName)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                createMediaStore(context, safeName)
            } else {
                createLegacyFile(context, safeName)
            }
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun createMediaStore(context: Context, safeName: String): IncomingFileWriter {
            val displayName = uniqueDisplayName(context, safeName)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + SUBDIRECTORY)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw java.io.IOException("Failed to create download entry for $displayName")
            val pfd = resolver.openFileDescriptor(uri, "w")
                ?: run {
                    resolver.delete(uri, null, null)
                    throw java.io.IOException("Failed to open download file for $displayName")
                }
            return try {
                IncomingFileWriter(
                    context = context,
                    legacyTempFile = null,
                    legacyTargetFile = null,
                    mediaUri = uri,
                    mediaPfd = pfd,
                    displayName = displayName,
                    outputStream = FileOutputStream(pfd.fileDescriptor)
                )
            } catch (e: Exception) {
                runCatching { pfd.close() }
                resolver.delete(uri, null, null)
                throw e
            }
        }

        private fun createLegacyFile(context: Context, safeName: String): IncomingFileWriter {
            val destDir = TransferProtocol.getDestinationDirectory(context)
            val target = TransferProtocol.getUniqueTargetFile(destDir, "", safeName)
            val temp = File(destDir, "${target.name}.tmp")
            return IncomingFileWriter(
                context = context,
                legacyTempFile = temp,
                legacyTargetFile = target,
                mediaUri = null,
                mediaPfd = null,
                displayName = target.name,
                outputStream = FileOutputStream(temp)
            )
        }

        /** Display names already present in Download/TechyShare (API 29+). */
        @RequiresApi(Build.VERSION_CODES.Q)
        private fun existingMediaStoreNames(context: Context): Set<String> {
            val names = mutableSetOf<String>()
            val projection = arrayOf(MediaStore.Downloads.DISPLAY_NAME)
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ?"
            val selectionArgs = arrayOf(
                Environment.DIRECTORY_DOWNLOADS + "/" + SUBDIRECTORY + "/"
            )
            runCatching {
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection, selection, selectionArgs, null
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                    while (cursor.moveToNext()) {
                        names.add(cursor.getString(idx))
                    }
                }
            }
            return names
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun uniqueDisplayName(context: Context, safeName: String): String {
            val existing = existingMediaStoreNames(context)
            if (safeName !in existing) return safeName
            val base = File(safeName).nameWithoutExtension
            val ext = File(safeName).extension.let { if (it.isNotEmpty()) ".$it" else "" }
            var count = 1
            while ("$base ($count)$ext" in existing) count++
            return "$base ($count)$ext"
        }

        private const val SUBDIRECTORY = "TechyShare"
    }
}
