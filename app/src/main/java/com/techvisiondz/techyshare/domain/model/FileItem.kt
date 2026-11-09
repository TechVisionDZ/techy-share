package com.techvisiondz.techyshare.domain.model

data class FileItem(
    val id: String,
    val name: String,
    val uriPath: String,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String = name.substringAfterLast('.', "")
)
