package com.techvisiondz.techyshare.filetransfer.protocol

import android.content.Context
import android.os.Environment
import java.io.File
import java.util.UUID

object TransferProtocol {
    const val MAGIC_HEADER: Int = 0x54454348 // "TECH"
    const val PROTOCOL_VERSION: Byte = 1
    const val DEFAULT_PORT: Int = 8888
    const val BUFFER_SIZE: Int = 64 * 1024 // 64 KB buffer

    val TECHY_SHARE_UUID: UUID = UUID.fromString("fa87c0d0-afac-11de-8a39-0800200c9a66")

    // Message Types
    const val MSG_TRANSFER_OFFER: Byte = 1
    const val MSG_TRANSFER_ACCEPT: Byte = 2
    const val MSG_TRANSFER_DECLINE: Byte = 3
    const val MSG_FILE_HEADER: Byte = 4
    const val MSG_FILE_CHUNK: Byte = 5
    const val MSG_TRANSFER_ACK: Byte = 6
    const val MSG_TRANSFER_CANCEL: Byte = 7
    const val MSG_TRANSFER_ERROR: Byte = 8
    const val MSG_TRANSFER_END: Byte = 9
    const val MSG_BATCH_OFFER: Byte = 10
    const val MSG_BATCH_FILE_HEADER: Byte = 11
    const val MSG_BATCH_ACK: Byte = 12

    /**
     * Sanitizes file names and relative paths to prevent path traversal security vulnerabilities.
     */
    fun sanitizeFileName(fileName: String): String {
        val nameOnly = File(fileName).name
        val clean = nameOnly.replace("[\\\\/:*?\"<>|\\x00]".toRegex(), "_")
        return if (clean.isBlank()) "TechyShare_File_${System.currentTimeMillis()}" else clean
    }

    /**
     * Returns the target save directory: Download/TechyShare
     */
    fun getDestinationDirectory(context: Context): File {
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val techyShareDir = File(downloadDir, "TechyShare")
        if (!techyShareDir.exists()) {
            techyShareDir.mkdirs()
        }
        return techyShareDir
    }

    /**
     * Generates a unique target file to prevent overwriting existing files.
     */
    fun getUniqueTargetFile(directory: File, relativePath: String, fileName: String): File {
        val cleanSubPath = if (relativePath.isNotBlank()) sanitizeFileName(relativePath) else ""
        val subDir = if (cleanSubPath.isNotEmpty()) File(directory, cleanSubPath) else directory
        if (!subDir.exists()) {
            subDir.mkdirs()
        }

        val sanitizedName = sanitizeFileName(fileName)
        var candidate = File(subDir, sanitizedName)
        if (!candidate.exists()) return candidate

        val nameWithoutExtension = candidate.nameWithoutExtension
        val extension = if (candidate.extension.isNotEmpty()) ".${candidate.extension}" else ""
        var count = 1

        while (candidate.exists()) {
            candidate = File(subDir, "$nameWithoutExtension ($count)$extension")
            count++
        }
        return candidate
    }
}
