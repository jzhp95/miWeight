package com.miweight.data

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.*

class ProtectedArchiveTest {
    private val data = Archive(UserProfile(), emptyList())
    private fun pass() = " 轻衡 sample 2026🔒 ".toCharArray()

    @Test fun bilingualRoundTripAndIndependentJcaRead() {
        for (phrase in listOf("english passphrase", pass().concatToString())) {
            val secret = phrase.toCharArray()
            val file = ProtectedArchive.seal(data, secret)
            assertTrue(secret.all { it.code == 0 })
            assertEquals("QHE1", String(file, 0, 4, Charsets.US_ASCII))
            assertEquals(data, ProtectedArchive.open(file, phrase.toCharArray()))
            val spec = PBEKeySpec(phrase.toCharArray(), file.copyOfRange(4,20), 600000, 256)
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
            spec.clearPassword()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key.encoded, "AES"), GCMParameterSpec(128, file, 20, 12))
            cipher.updateAAD(file, 0, 32)
            assertEquals(data, ArchiveCodec.read(cipher.doFinal(file, 32, file.size - 32).inputStream()))
        }
    }

    @Test fun independentSaltAndNonce() {
        val a = ProtectedArchive.seal(data, pass())
        val b = ProtectedArchive.seal(data, pass())
        assertFalse(a.copyOfRange(4,20).contentEquals(b.copyOfRange(4,20)))
        assertFalse(a.copyOfRange(20,32).contentEquals(b.copyOfRange(20,32)))
    }

    @Test fun authenticationFailureIsUniform() {
        val bytes = ProtectedArchive.seal(data, pass())
        fun reject(file: ByteArray, secret: CharArray = pass()) {
            val e = assertThrows(IllegalArgumentException::class.java) { ProtectedArchive.open(file, secret) }
            assertEquals("口令错误或文件损坏", e.message)
            assertTrue(secret.all { it.code == 0 })
        }
        reject(bytes, "wrong".toCharArray())
        reject(bytes, "different-password".toCharArray())
        reject(bytes, pass().concatToString().trim().toCharArray())
        reject(bytes.copyOf(30))
        reject(bytes.copyOf(bytes.size - 1))
        for (i in listOf(0,4,20,32,bytes.lastIndex)) reject(bytes.clone().also { it[i] = (it[i].toInt() xor 1).toByte() })
    }

    @Test fun codePointsSpacesAndConfirmation() {
        for (s in listOf("🔐".repeat(12), "a".repeat(128), " 1234567890 ")) {
            validatePassword(s.toCharArray(), s.toCharArray())
        }
        for (s in listOf("🔐".repeat(11), "x".repeat(129), "　".repeat(12))) {
            assertThrows(IllegalArgumentException::class.java) { validatePassword(s.toCharArray()) }
        }
        assertThrows(IllegalArgumentException::class.java) { validatePassword(pass(), pass().reversedArray()) }
    }

    @Test fun outerLimitEvenWithUntrustedStream() {
        assertEquals(34 * 1024 * 1024, PROTECTED_LIMIT)
        val endless = object : InputStream() {
            override fun read() = 0
            override fun read(bytes: ByteArray, off: Int, len: Int) = len
        }
        assertThrows(IllegalArgumentException::class.java) { readBackupBytes(endless) }
    }

    @Test fun shortReadsPreserveEveryByteAcrossChunks() {
        for (size in listOf(0, 10, 65535, 65536, 65537, 131072)) {
            val bytes = ByteArray(size) { it.toByte() }
            val stream = object : java.io.ByteArrayInputStream(bytes) {
                override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, 71))
            }
            assertArrayEquals(bytes, readBackupBytes(stream))
        }
    }
}
