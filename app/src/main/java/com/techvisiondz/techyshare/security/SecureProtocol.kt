package com.techvisiondz.techyshare.security

/**
 * Constants for the authenticated secure-session protocol (version 2).
 *
 * Wire layout — plaintext handshake phase (before keys exist):
 *   [u32 length][u8 handshakeType][payload]   length <= [MAX_HANDSHAKE_PAYLOAD]
 *
 * Wire layout — encrypted phase:
 *   [u32 length][u8 msgType][u64 seq][12B nonce][ciphertext || 16B GCM tag]
 *   length = 1 + 8 + 12 + ciphertext.size, ciphertext.size = payload + 16
 *
 * AAD authenticated per frame:
 *   u8 secureVersion || u16 sessionIdLen || sessionId || u8 msgType || u64 seq
 */
object SecureProtocol {
    const val SECURE_VERSION: Byte = 2

    // Handshake message types (plaintext, length-prefixed).
    const val HS_HELLO: Byte = 0x51
    const val HS_HELLO_REPLY: Byte = 0x52

    // Encrypted application message types reuse TransferProtocol.MSG_*.
    // MSG_SECURE_CONFIRM is the first encrypted frame in each direction and
    // carries the 16-byte confirmation token proving the user verified the SAS.
    const val MSG_SECURE_CONFIRM: Byte = 0x7F

    const val MAX_HANDSHAKE_PAYLOAD: Int = 4096
    const val MAX_FRAME_PAYLOAD: Int = 1024 * 1024 // 1 MiB plaintext per frame
    const val MAX_SESSION_ID_LENGTH: Int = 128
    const val MAX_METADATA_STRING_LENGTH: Int = 1024

    const val NONCE_LENGTH: Int = 12
    const val TAG_LENGTH: Int = 16
    const val CONFIRM_TOKEN_LENGTH: Int = 16
    const val PEER_NONCE_LENGTH: Int = 16

    const val HEADER_OVERHEAD: Int = 1 + 8 + NONCE_LENGTH // type + seq + nonce
    const val MIN_FRAME_LENGTH: Int = HEADER_OVERHEAD + TAG_LENGTH
    const val MAX_FRAME_LENGTH: Int = HEADER_OVERHEAD + MAX_FRAME_PAYLOAD + TAG_LENGTH

    const val HANDSHAKE_USER_TIMEOUT_MS: Long = 120_000L

    /**
     * Absolute deadline for the whole handshake, including user SAS
     * confirmation. Must exceed [HANDSHAKE_USER_TIMEOUT_MS] plus margin for
     * the HELLO exchange and confirmation-token round trip.
     */
    const val HANDSHAKE_DEADLINE_MS: Long = 180_000L

    /**
     * Maximum silence tolerated on an established channel before it is
     * closed. Covers both transports: TCP reads can also block indefinitely
     * once soTimeout is cleared, and RFCOMM has no timeout at all. Generous
     * enough to cover slow links and large-file digest pre-passes, short
     * enough to detect a dead peer.
     */
    const val IDLE_TIMEOUT_MS: Long = 300_000L
}
