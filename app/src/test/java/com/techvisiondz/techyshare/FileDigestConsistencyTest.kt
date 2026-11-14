package com.techvisiondz.techyshare

import com.techvisiondz.techyshare.filetransfer.engine.digestStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest

/**
 * Phase 18 file-consistency tests for the sender's digest/stream double-pass:
 * the streamed pass must reproduce the digest and byte count captured by the
 * authenticated pre-pass, otherwise the source changed mid-transfer.
 */
class FileDigestConsistencyTest {

    private fun digestOf(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    @Test
    fun `digestStream returns total byte count`() {
        val data = ByteArray(100_000) { (it % 251).toByte() }
        val digest = MessageDigest.getInstance("SHA-256")
        val count = digestStream(
            ByteArrayInputStream(data), digest, ByteArray(8 * 1024)
        )
        assertEquals(data.size.toLong(), count)
        assertArrayEquals(digestOf(data), digest.digest())
    }

    @Test
    fun `empty stream yields zero bytes and empty digest`() {
        val digest = MessageDigest.getInstance("SHA-256")
        val count = digestStream(
            ByteArrayInputStream(ByteArray(0)), digest, ByteArray(1024)
        )
        assertEquals(0L, count)
        assertArrayEquals(digestOf(ByteArray(0)), digest.digest())
    }

    @Test
    fun `modified content produces different digest`() {
        val original = "hello world".toByteArray()
        val modified = "hello WORLD".toByteArray()

        val d1 = MessageDigest.getInstance("SHA-256")
        val c1 = digestStream(ByteArrayInputStream(original), d1, ByteArray(4))
        val d2 = MessageDigest.getInstance("SHA-256")
        val c2 = digestStream(ByteArrayInputStream(modified), d2, ByteArray(4))

        assertEquals(original.size.toLong(), c1)
        assertEquals(modified.size.toLong(), c2)
        assertFalse(d1.digest().contentEquals(d2.digest()))
    }

    @Test
    fun `truncated stream yields different byte count`() {
        val full = ByteArray(10_000) { 7 }
        val truncated = full.copyOf(4_000)

        val d1 = MessageDigest.getInstance("SHA-256")
        val c1 = digestStream(ByteArrayInputStream(full), d1, ByteArray(1024))
        val d2 = MessageDigest.getInstance("SHA-256")
        val c2 = digestStream(ByteArrayInputStream(truncated), d2, ByteArray(1024))

        assertEquals(10_000L, c1)
        assertEquals(4_000L, c2)
        assertFalse(d1.digest().contentEquals(d2.digest()))
    }
}
