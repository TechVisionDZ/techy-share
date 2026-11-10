package com.techvisiondz.techyshare.security

import java.security.SecureRandom

class PinPairingManager(
    private val expirationDurationMs: Long = 120_000L, // 2 minutes
    private val maxFailedAttempts: Int = 3
) {
    private var currentPin: String? = null
    private var pinExpiresAt: Long = 0L
    private var failedAttempts: Int = 0
    private var isLockedOut: Boolean = false

    fun generatePin(): String {
        val randomNum = SecureRandom().nextInt(900_000) + 100_000
        currentPin = randomNum.toString()
        pinExpiresAt = System.currentTimeMillis() + expirationDurationMs
        failedAttempts = 0
        isLockedOut = false
        return currentPin!!
    }

    fun verifyPin(inputPin: String, currentTime: Long = System.currentTimeMillis()): Boolean {
        if (isLockedOut || currentPin == null || currentTime > pinExpiresAt) {
            return false
        }
        if (currentPin == inputPin) {
            invalidate()
            return true
        } else {
            failedAttempts++
            if (failedAttempts >= maxFailedAttempts) {
                isLockedOut = true
            }
            return false
        }
    }

    fun invalidate() {
        currentPin = null
        pinExpiresAt = 0L
    }

    fun isExpired(currentTime: Long = System.currentTimeMillis()): Boolean {
        return currentPin == null || currentTime > pinExpiresAt
    }
}
