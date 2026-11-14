package com.techvisiondz.techyshare.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated key exchange (AKP-style) built on ephemeral ECDH (secp256r1)
 * with an explicit human-verifiable SAS (short authentication string).
 *
 * Both peers exchange a HELLO message containing a fresh ephemeral public key
 * and nonce. The transcript of both HELLO payloads is hashed and fed into
 * HKDF-SHA256 to derive directional AES-256 keys plus a confirmation token.
 * A 6-digit SAS derived from the same transcript must be confirmed by the user
 * on both devices before the session is considered established.
 */
object SecureHandshake {

    private const val KEY_INFO = "TechyShare-Session-v2"
    private const val CONFIRM_INFO = "TechyShare-Confirm-v2"
    private const val SAS_PREFIX = "TechyShare-SAS-v2"
    private const val HKDF_KEY_MATERIAL_LENGTH = 64 // two 32-byte directional keys

    data class HelloMessage(
        val version: Byte,
        val sessionId: String,
        val nonce: ByteArray,
        val publicKey: PublicKey,
        val rawPayload: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is HelloMessage) return false
            return version == other.version &&
                sessionId == other.sessionId &&
                nonce.contentEquals(other.nonce) &&
                publicKey == other.publicKey
        }

        override fun hashCode(): Int = 31 * sessionId.hashCode() + nonce.contentHashCode()
    }

    data class SessionKeys(
        /** Key used by the initiator when sending to the responder. */
        val initiatorToResponder: SecretKeySpec,
        /** Key used by the responder when sending to the initiator. */
        val responderToInitiator: SecretKeySpec,
        /** Shared token both sides must echo in their first encrypted frame. */
        val confirmToken: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is SessionKeys) return false
            return initiatorToResponder == other.initiatorToResponder &&
                responderToInitiator == other.responderToInitiator &&
                confirmToken.contentEquals(other.confirmToken)
        }

        override fun hashCode(): Int =
            31 * (31 * initiatorToResponder.hashCode() + responderToInitiator.hashCode()) +
                confirmToken.contentHashCode()
    }

    fun encodeHelloPayload(
        version: Byte,
        sessionId: String,
        nonce: ByteArray,
        publicKey: PublicKey
    ): ByteArray {
        require(nonce.size == SecureProtocol.PEER_NONCE_LENGTH) { "Invalid nonce length" }
        val sessionIdBytes = sessionId.toByteArray(Charsets.UTF_8)
        require(sessionIdBytes.size in 1..SecureProtocol.MAX_SESSION_ID_LENGTH) {
            "Invalid session id length"
        }
        val keyBytes = publicKey.encoded
        require(keyBytes.isNotEmpty() && keyBytes.size <= SecureProtocol.MAX_HANDSHAKE_PAYLOAD) {
            "Invalid public key encoding"
        }

        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { dos ->
            dos.writeByte(version.toInt())
            dos.writeShort(sessionIdBytes.size)
            dos.write(sessionIdBytes)
            dos.write(nonce)
            dos.writeShort(keyBytes.size)
            dos.write(keyBytes)
        }
        return baos.toByteArray()
    }

    fun parseHelloPayload(payload: ByteArray): HelloMessage {
        if (payload.isEmpty() || payload.size > SecureProtocol.MAX_HANDSHAKE_PAYLOAD) {
            throw SecureException.invalidFrame("Invalid handshake payload size")
        }
        val dis = DataInputStream(ByteArrayInputStream(payload))
        val version = try {
            dis.readByte()
        } catch (e: Exception) {
            throw SecureException.invalidFrame("Truncated handshake message", e)
        }
        if (version != SecureProtocol.SECURE_VERSION) {
            throw SecureException.handshake("Unsupported secure protocol version: $version")
        }
        val sessionIdLen = readUnsignedShort(dis, "session id")
        if (sessionIdLen !in 1..SecureProtocol.MAX_SESSION_ID_LENGTH) {
            throw SecureException.invalidFrame("Invalid session id length: $sessionIdLen")
        }
        val sessionIdBytes = ByteArray(sessionIdLen)
        dis.readFully(sessionIdBytes)
        val sessionId = try {
            String(sessionIdBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            throw SecureException.invalidFrame("Malformed session id", e)
        }
        val nonce = ByteArray(SecureProtocol.PEER_NONCE_LENGTH)
        dis.readFully(nonce)
        if (nonce.all { it == 0.toByte() }) {
            throw SecureException.invalidFrame("Zero handshake nonce")
        }
        val keyLen = readUnsignedShort(dis, "public key")
        if (keyLen <= 0 || keyLen > dis.available()) {
            throw SecureException.invalidFrame("Invalid public key length: $keyLen")
        }
        val keyBytes = ByteArray(keyLen)
        dis.readFully(keyBytes)
        if (dis.available() != 0) {
            throw SecureException.invalidFrame("Trailing handshake data")
        }
        val publicKey = try {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
        } catch (e: Exception) {
            throw SecureException.invalidKey("Unparseable peer public key", e)
        }
        if (publicKey !is ECPublicKey) {
            throw SecureException.invalidKey("Peer key is not an EC public key")
        }
        return HelloMessage(version, sessionId, nonce, publicKey, payload)
    }

    private fun readUnsignedShort(dis: DataInputStream, what: String): Int {
        return try {
            dis.readUnsignedShort()
        } catch (e: Exception) {
            throw SecureException.invalidFrame("Truncated handshake field: $what", e)
        }
    }

    /**
     * Canonical transcript binding both HELLO payloads. Length-prefixed to keep
     * the encoding unambiguous.
     */
    private const val TRANSCRIPT_PREFIX = "TechyShare-Transcript-v2"

    fun transcript(initiatorHello: ByteArray, responderHello: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.write(TRANSCRIPT_PREFIX.toByteArray(Charsets.UTF_8))
            dos.writeShort(initiatorHello.size)
            dos.write(initiatorHello)
            dos.writeShort(responderHello.size)
            dos.write(responderHello)
        }
        return out.toByteArray()
    }

    fun sasCode(transcriptBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(SAS_PREFIX.toByteArray(Charsets.UTF_8) + transcriptBytes)
        val value = ((digest[0].toInt() and 0xFF) shl 16) or
            ((digest[1].toInt() and 0xFF) shl 8) or
            (digest[2].toInt() and 0xFF)
        val digits = "%06d".format(value % 1_000_000)
        return "${digits.substring(0, 3)}-${digits.substring(3)}"
    }

    fun deriveSessionKeys(
        privateKey: PrivateKey,
        peerPublicKey: PublicKey,
        transcriptBytes: ByteArray
    ): SessionKeys {
        val sharedSecret = try {
            val ka = javax.crypto.KeyAgreement.getInstance("ECDH")
            ka.init(privateKey)
            ka.doPhase(peerPublicKey, true)
            ka.generateSecret()
        } catch (e: Exception) {
            throw SecureException.invalidKey("ECDH key agreement failed", e)
        }
        if (sharedSecret.all { it == 0.toByte() }) {
            throw SecureException.invalidKey("Degenerate ECDH shared secret")
        }

        val salt = MessageDigest.getInstance("SHA-256").digest(transcriptBytes)
        val prk = SecurePairingCrypto.hkdfExtract(salt, sharedSecret)
        val okm = SecurePairingCrypto.hkdfExpand(
            prk,
            KEY_INFO.toByteArray(Charsets.UTF_8),
            HKDF_KEY_MATERIAL_LENGTH
        )
        val confirmToken = SecurePairingCrypto.hkdfExpand(
            prk,
            CONFIRM_INFO.toByteArray(Charsets.UTF_8),
            SecureProtocol.CONFIRM_TOKEN_LENGTH
        )
        return SessionKeys(
            initiatorToResponder = SecretKeySpec(okm.copyOfRange(0, 32), "AES"),
            responderToInitiator = SecretKeySpec(okm.copyOfRange(32, 64), "AES"),
            confirmToken = confirmToken
        )
    }

    fun tokensMatch(expected: ByteArray, actual: ByteArray): Boolean {
        return MessageDigest.isEqual(expected, actual)
    }
}
