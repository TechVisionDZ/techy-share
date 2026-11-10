package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.filetransfer.protocol.ProtocolSerializer
import com.techvisiondz.techyshare.security.PairingPayload
import com.techvisiondz.techyshare.security.PinPairingManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException

class ProtocolSecurityTest {

    @Test(expected = IOException::class)
    fun testInvalidMagicHeaderThrowsException() {
        val badData = byteArrayOf(0x42, 0x41, 0x44, 0x53, 0x01, 0x01)
        val dis = DataInputStream(ByteArrayInputStream(badData))
        ProtocolSerializer.verifyHeader(dis)
    }

    @Test(expected = IOException::class)
    fun testUnsupportedVersionThrowsException() {
        val badData = byteArrayOf(0x54, 0x45, 0x43, 0x48, 0x99.toByte(), 0x01)
        val dis = DataInputStream(ByteArrayInputStream(badData))
        ProtocolSerializer.verifyHeader(dis)
    }

    @Test
    fun testTamperedPairingPayloadReturnsNull() {
        val payload = PairingPayload(
            sessionId = "test_session",
            deviceName = "Device",
            address = "127.0.0.1",
            transport = "WIFI_DIRECT",
            publicKeyBase64 = "pk",
            nonceBase64 = "nonce",
            expiresAt = System.currentTimeMillis() + 60000L
        )
        val serialized = payload.serialize()
        val tampered = serialized + "||extra_malicious_field"
        val parsed = PairingPayload.deserialize(tampered)
        assertNull(parsed)
    }

    @Test
    fun testPinLockoutAfterMaxAttempts() {
        val pinManager = PinPairingManager(expirationDurationMs = 60000L, maxFailedAttempts = 3)
        val pin = pinManager.generatePin()

        // 3 failed attempts
        pinManager.verifyPin("000000")
        pinManager.verifyPin("111111")
        pinManager.verifyPin("222222")

        // Correct PIN should now be rejected due to lockout
        val success = pinManager.verifyPin(pin)
        assertFalse(success)
    }
}
