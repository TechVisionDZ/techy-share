package com.techvisiondz.techyshare.security

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object SecurePairingCrypto {
    private const val GCM_TAG_LENGTH = 128
    private const val GCM_IV_LENGTH = 12
    private const val HMAC_ALGORITHM = "HmacSHA256"

    fun generateKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        return kpg.generateKeyPair()
    }

    fun generateNonce(): ByteArray {
        val nonce = ByteArray(16)
        SecureRandom().nextBytes(nonce)
        return nonce
    }

    fun publicKeyToBase64(publicKey: PublicKey): String {
        return Base64.getEncoder().encodeToString(publicKey.encoded)
    }

    fun base64ToPublicKey(base64: String): PublicKey {
        val bytes = Base64.getDecoder().decode(base64)
        val spec = X509EncodedKeySpec(bytes)
        val kf = KeyFactory.getInstance("EC")
        return kf.generatePublic(spec)
    }

    /**
     * RFC 5869 HKDF Extract
     */
    fun hkdfExtract(salt: ByteArray?, ikm: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        val actualSalt = salt ?: ByteArray(mac.macLength) { 0x00 }
        mac.init(SecretKeySpec(actualSalt, HMAC_ALGORITHM))
        return mac.doFinal(ikm)
    }

    /**
     * RFC 5869 HKDF Expand
     */
    fun hkdfExpand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(prk, HMAC_ALGORITHM))
        val hashLen = mac.macLength
        val n = (length + hashLen - 1) / hashLen
        require(n <= 255) { "Length too large for HKDF-Expand" }

        val okm = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        for (i in 1..n) {
            mac.update(t)
            mac.update(info)
            mac.update(i.toByte())
            t = mac.doFinal()
            val copyLen = minOf(hashLen, length - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
        }
        return okm
    }

    fun deriveSessionKey(
        privateKey: PrivateKey,
        remotePublicKey: PublicKey,
        salt: ByteArray? = null,
        info: ByteArray = "TechyShare-Session-Key".toByteArray(Charsets.UTF_8)
    ): SecretKeySpec {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(remotePublicKey, true)
        val sharedSecret = ka.generateSecret()

        val prk = hkdfExtract(salt, sharedSecret)
        val derivedKeyBytes = hkdfExpand(prk, info, 32) // 256 bits for AES-256
        return SecretKeySpec(derivedKeyBytes, "AES")
    }

    fun encrypt(plainText: ByteArray, secretKey: SecretKeySpec, aad: ByteArray? = null): EncryptedData {
        val iv = ByteArray(GCM_IV_LENGTH)
        SecureRandom().nextBytes(iv) // Fresh random IV per operation ensuring nonce uniqueness

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec)
        if (aad != null) {
            cipher.updateAAD(aad)
        }
        val cipherText = cipher.doFinal(plainText)
        return EncryptedData(iv, cipherText)
    }

    fun decrypt(encryptedData: EncryptedData, secretKey: SecretKeySpec, aad: ByteArray? = null): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, encryptedData.iv)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
        if (aad != null) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(encryptedData.cipherText)
    }
}

data class EncryptedData(
    val iv: ByteArray,
    val cipherText: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EncryptedData
        if (!iv.contentEquals(other.iv)) return false
        if (!cipherText.contentEquals(other.cipherText)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = iv.contentHashCode()
        result = 31 * result + cipherText.contentHashCode()
        return result
    }
}
