package com.miweight.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal const val PROTECTED_LIMIT = 34 * 1024 * 1024
internal const val BAD_BACKUP = "口令错误或文件损坏"
private const val SIZE_ERROR = "备份文件超过 34 MiB"

internal fun validatePassword(password: CharArray, confirm: CharArray? = null) {
    var points = 0
    var i = 0
    while (i < password.size) {
        val point = Character.codePointAt(password, i)
        require(point !in 0xD800..0xDFFF) { "口令包含无效字符" }
        i += Character.charCount(point)
        points++
    }
    require(points in 12..128 && password.any { !it.isWhitespace() }) { "口令需为 12 至 128 个字符，不能全为空白" }
    require(confirm == null || password.contentEquals(confirm)) { "两次口令不一致" }
}

// Do not rely on a document provider's reported size or available().
internal fun readBackupBytes(input: InputStream): ByteArray {
    // Keep large documents in bounded chunks instead of doubling a 32 MiB array.
    val blocks = ArrayList<ByteArray>()
    var total = 0
    while (true) {
        val block = ByteArray(minOf(64 * 1024, PROTECTED_LIMIT - total + 1))
        var used = 0
        while (used < block.size) {
            val n = input.read(block, used, block.size - used)
            if (n < 0) break
            require(n > 0) { "无法读取备份文件" }
            require(n <= PROTECTED_LIMIT - total) { SIZE_ERROR }
            used += n
            total += n
        }
        if (used > 0) blocks.add(block)
        if (used < block.size) break
    }
    val bytes = ByteArray(total)
    var offset = 0
    for (block in blocks) {
        val n = minOf(block.size, total - offset)
        block.copyInto(bytes, offset, 0, n)
        offset += n
    }
    return bytes
}

internal object ProtectedArchive {
    private val magic = "QHE1".toByteArray(Charsets.US_ASCII)
    private const val HEADER = 32
    private const val TAG = 16
    private val random = SecureRandom()

    fun matches(bytes: ByteArray) = bytes.size >= 4 && magic.indices.all { bytes[it] == magic[it] }

    private fun cipher(mode: Int, header: ByteArray, password: CharArray): Cipher {
        val spec = PBEKeySpec(password, header.copyOfRange(4, 20), 600_000, 256)
        password.fill('\u0000')
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        try {
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header, 20, 12))
                updateAAD(header, 0, HEADER)
            }
        } finally {
            key.fill(0)
        }
    }

    // Own the mutable password supplied to each operation, including failure paths.
    fun seal(data: Archive, password: CharArray): ByteArray = try {
        validatePassword(password)
        val header = ByteArray(HEADER).also { random.nextBytes(it); magic.copyInto(it) }
        val encrypt = cipher(Cipher.ENCRYPT_MODE, header, password)
        val plain = object : ByteArrayOutputStream() {
            fun encryptAndVerify(): ByteArray {
                require(count <= PROTECTED_LIMIT - HEADER - TAG) { SIZE_ERROR }
                check(ArchiveCodec.read(ByteArrayInputStream(buf, 0, count)) == data)
                val file = ByteArray(HEADER + count + TAG)
                header.copyInto(file)
                check(encrypt.doFinal(buf, 0, count, file, HEADER) == count + TAG)
                return file
            }
            fun clear() = buf.fill(0)
        }
        try {
            ArchiveCodec.write(data, plain)
            plain.encryptAndVerify()
        } finally {
            plain.clear()
        }
    } finally {
        password.fill('\u0000')
    }

    fun open(file: ByteArray, password: CharArray): Archive = try {
        require(file.size <= PROTECTED_LIMIT) { SIZE_ERROR }
        require(matches(file) && file.size >= HEADER + TAG) { BAD_BACKUP }
        try {
            validatePassword(password)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException(BAD_BACKUP)
        }
        // doFinal must authenticate the entire envelope before the archive parser runs.
        val plain = try {
            cipher(Cipher.DECRYPT_MODE, file, password).doFinal(file, HEADER, file.size - HEADER)
        } catch (_: GeneralSecurityException) {
            throw IllegalArgumentException(BAD_BACKUP)
        }
        try {
            ArchiveCodec.read(plain.inputStream())
        } finally {
            plain.fill(0)
        }
    } finally {
        password.fill('\u0000')
    }
}
