package com.miweight.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.*
import org.junit.Test

class ArchiveCompatibilityTest {
    private fun file(name: String) = checkNotNull(javaClass.getResourceAsStream("/qingheng-$name")).use { it.readBytes() }
    @Test fun frozenArchivesKeepEveryField() {
        for ((name, version) in listOf("v1-sample", "v2-goal", "v2-nogoal", "v3-family", "v4-sample").zip(listOf(1,2,2,3,4))) {
            val bytes = file("$name.qh")
            val data = ArchiveCodec.read(bytes.inputStream())
            assertEquals("QINGHENG/$version", data.format)
            val out = ByteArrayOutputStream()
            ArchiveCodec.write(data, out)
            assertArrayEquals(bytes.inputStream().let(::javaGzip), javaGzip(out.toByteArray().inputStream()))
            val family = data.asFamily()
            val migrated = ByteArrayOutputStream().also { ArchiveCodec.write(family, it) }
            assertEquals(family, ArchiveCodec.read(migrated.toByteArray().inputStream()))
            if (version < 4) assertTrue(family.rows.all { it.memberId == OWNER })
        }
    }
    private fun javaGzip(input: java.io.InputStream) = java.util.zip.GZIPInputStream(input).use { it.readBytes() }

    @Test fun frozenProtectedFamilyMatchesPlain() {
        val bytes = file("v4-sample.qhe")
        assertEquals(ArchiveCodec.read(file("v4-sample.qh").inputStream()),
            ProtectedArchive.open(bytes, "sample-290-test".toCharArray()))
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { ProtectedArchive.open(bytes, "sample-290-test".toCharArray()) }
    }
    @Test fun unknownAndTruncatedAreRejected() {
        val out = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(out)).use { it.writeUTF("QINGHENG/99") }
        assertThrows(IllegalArgumentException::class.java) { ArchiveCodec.read(out.toByteArray().inputStream()) }
        assertThrows(Exception::class.java) { ArchiveCodec.read(file("v4-sample.qh").take(40).toByteArray().inputStream()) }
    }
}
