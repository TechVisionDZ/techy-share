package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.security.PairingPayload
import com.techvisiondz.techyshare.security.PinPairingManager
import com.techvisiondz.techyshare.security.SecurePairingCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurePairingTest {

    @Test
    fun testPairingPayloadSerializationAndDeserialization() {
        val now = System.currentTimeMillis()
        val kp = SecurePairingCrypto.generateKeyPair()
        val pkBase64 = SecurePairingCrypto.publicKeyToBase64(kp.public)
        val nonce = SecurePairingCrypto.generateNonce()
        val nonceBase64 = java.util.Base64.getEncoder().encodeToString(nonce)

        val payload = PairingPayload(
            sessionId = "session_123",
            deviceName = "Test Device",
            address = "192.168.49.1",
            transport = "WIFI_DIRECT",
            publicKeyBase64 = pkBase64,
            nonceBase64 = nonceBase64,
            expiresAt = now + 60_000L
        )

        val serialized = payload.serialize()
        val deserialized = PairingPayload.deserialize(serialized, now)

        assertNotNull(deserialized)
        assertEquals("session_123", deserialized?.sessionId)
        assertEquals("Test Device", deserialized?.deviceName)
        assertEquals(pkBase64, deserialized?.publicKeyBase64)
    }

    @Test
    fun testExpiredPayloadRejection() {
        val now = System.currentTimeMillis()
        val payload = PairingPayload(
            sessionId = "session_expired",
            deviceName = "Old Device",
            address = "192.168.49.1",
            transport = "WIFI_DIRECT",
            publicKeyBase64 = "pk",
            nonceBase64 = "nonce",
            expiresAt = now - 1000L // Expired 1 second ago
        )

        val serialized = payload.serialize()
        val deserialized = PairingPayload.deserialize(serialized, now)
        assertNull(deserialized)
    }

    @Test
    fun testEcdhKeyDerivationAndEncryptionRoundtrip() {
        val aliceKp = SecurePairingCrypto.generateKeyPair()
        val bobKp = SecurePairingCrypto.generateKeyPair()

        val aliceKey = SecurePairingCrypto.deriveSessionKey(aliceKp.private, bobKp.public)
        val bobKey = SecurePairingCrypto.deriveSessionKey(bobKp.private, aliceKp.public)

        val message = "Secure Transfer Payload".toByteArray(Charsets.UTF_8)
        val encrypted = SecurePairingCrypto.encrypt(message, aliceKey)
        val decrypted = SecurePairingCrypto.decrypt(encrypted, bobKey)

        assertEquals("Secure Transfer Payload", String(decrypted, Charsets.UTF_8))
    }

    @Test
    fun testPinPairingExpirationAndLockout() {
        val manager = PinPairingManager(expirationDurationMs = 1000L, maxFailedAttempts = 2)
        val pin = manager.generatePin()

        assertNotNull(pin)
        assertEquals(6, pin.length)

        // Wrong PIN
        val success1 = manager.verifyPin("000000")
        assertTrue(!success1)

        // Wrong PIN again -> Lockout
        val success2 = manager.verifyPin("111111")
        assertTrue(!success2)

        // Correct PIN now locked out
        val success3 = manager.verifyPin(pin)
        assertTrue(!success3)
    }
}
