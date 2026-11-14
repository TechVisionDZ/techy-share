package com.techvisiondz.techyshare.security

import java.io.IOException

/**
 * Typed failure categories for the secure session and encrypted framing layer.
 * These are internal diagnostics only — user-facing strings are mapped from
 * [TransferStatus] and never expose cryptographic details.
 */
class SecureException(
    message: String,
    val category: Category,
    cause: Throwable? = null
) : IOException(message, cause) {

    enum class Category {
        HANDSHAKE,
        AUTHENTICATION,
        INVALID_KEY,
        ENCRYPTION,
        DECRYPTION,
        AUTH_TAG,
        REPLAY,
        SEQUENCE,
        INVALID_FRAME,
        INVALID_METADATA,
        INTEGRITY,
        TRANSPORT,
        TIMEOUT
    }

    companion object {
        fun handshake(message: String, cause: Throwable? = null) =
            SecureException(message, Category.HANDSHAKE, cause)

        fun authentication(message: String, cause: Throwable? = null) =
            SecureException(message, Category.AUTHENTICATION, cause)

        fun invalidKey(message: String, cause: Throwable? = null) =
            SecureException(message, Category.INVALID_KEY, cause)

        fun encryption(message: String, cause: Throwable? = null) =
            SecureException(message, Category.ENCRYPTION, cause)

        fun decryption(message: String, cause: Throwable? = null) =
            SecureException(message, Category.DECRYPTION, cause)

        fun authTag(message: String, cause: Throwable? = null) =
            SecureException(message, Category.AUTH_TAG, cause)

        fun replay(message: String) = SecureException(message, Category.REPLAY)

        fun sequence(message: String) = SecureException(message, Category.SEQUENCE)

        fun invalidFrame(message: String, cause: Throwable? = null) =
            SecureException(message, Category.INVALID_FRAME, cause)

        fun invalidMetadata(message: String) =
            SecureException(message, Category.INVALID_METADATA)

        fun integrity(message: String) = SecureException(message, Category.INTEGRITY)

        fun transport(message: String, cause: Throwable? = null) =
            SecureException(message, Category.TRANSPORT, cause)

        fun timeout(message: String) = SecureException(message, Category.TIMEOUT)
    }
}
