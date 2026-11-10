package com.techvisiondz.techyshare.security

import java.util.Base64

data class PairingPayload(
    val app: String = "TechyShare",
    val version: Int = 1,
    val sessionId: String,
    val deviceName: String,
    val address: String,
    val transport: String,
    val publicKeyBase64: String,
    val nonceBase64: String,
    val expiresAt: Long
) {
    fun serialize(): String {
        val encodedName = Base64.getEncoder().encodeToString(deviceName.toByteArray(Charsets.UTF_8))
        return listOf(
            app,
            version.toString(),
            sessionId,
            encodedName,
            address,
            transport,
            publicKeyBase64,
            nonceBase64,
            expiresAt.toString()
        ).joinToString("||")
    }

    companion object {
        fun deserialize(raw: String, currentTime: Long = System.currentTimeMillis()): PairingPayload? {
            return try {
                val parts = raw.split("||")
                if (parts.size != 9) return null
                if (parts[0] != "TechyShare") return null
                val version = parts[1].toIntOrNull() ?: return null
                if (version != 1) return null
                val sessionId = parts[2]
                val deviceName = String(Base64.getDecoder().decode(parts[3]), Charsets.UTF_8)
                val address = parts[4]
                val transport = parts[5]
                val publicKeyBase64 = parts[6]
                val nonceBase64 = parts[7]
                val expiresAt = parts[8].toLongOrNull() ?: return null

                if (currentTime > expiresAt) return null

                PairingPayload(
                    app = parts[0],
                    version = version,
                    sessionId = sessionId,
                    deviceName = deviceName,
                    address = address,
                    transport = transport,
                    publicKeyBase64 = publicKeyBase64,
                    nonceBase64 = nonceBase64,
                    expiresAt = expiresAt
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}
