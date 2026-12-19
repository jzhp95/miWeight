package com.miweight.data
import java.io.*
import java.nio.file.Files
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class ReviewTest {
 private val empty = Archive(UserProfile(),emptyList())
 private val row = parseCsv("测量时间,体重kg\n2026-01-01 00:00:00,70", empty,Instant.parse("2026-01-03T00:00:00Z"),ZoneOffset.UTC).additions.single().copy(id=1)
 @Test fun latestFiveSameMillis(){
  val dir=Files.createTempDirectory("qh").toFile()
  val shots=Snapshots(dir){1700000000000}
  repeat(10){shots.save(empty.copy(rows=listOf(row.copy(id=it+1L))),"合并前")}
  assertEquals(listOf(10L,9L,8L,7L,6L),shots.list().map{ArchiveCodec.read(it.inputStream()).rows.single().id})
 }
 @Test fun cleanOnlyOwned(){
  val dir=Files.createTempDirectory("qh").toFile()
  val other=File(dir,"other.txt").apply{writeText("test")}
  purgeExpiredExports(dir,other.lastModified()+EXPORT_MAX_AGE_MS+1)
  assertTrue(other.exists())
 }
 @Test fun realArchiveLimit(){
  val rows=List(1024){row.copy(id=it+1L,dedupKey="k$it",rawHex="a".repeat(32000))}
  val remaining=(MAX_BYTES-ArchiveCodec.uncompressedSize(empty.copy(rows=rows))).toInt()
  fun archive(n:Int)=empty.copy(rows=rows.mapIndexed{i,r->r.copy(rawHex=r.rawHex+"a".repeat(n/1024+if(i<n%1024)1 else 0))})
  val full=archive(remaining)
  assertEquals(MAX_BYTES.toLong(),ArchiveCodec.uncompressedSize(full))
  val out=ByteArrayOutputStream()
  ArchiveCodec.write(full,out)
  assertEquals(full,ArchiveCodec.read(out.toByteArray().inputStream()))
  assertThrows(IllegalArgumentException::class.java){ArchiveCodec.write(archive(remaining+1),ByteArrayOutputStream())}
 }
 @Test fun invalidMarkerIsBlocked(){
  val dir=Files.createTempDirectory("qh").toFile()
  val journal=RestoreJournal(dir)
  journal.publish(empty,false)
  File(dir,"pending").delete()
  File(dir,"pending").mkdir()
  assertTrue(journal.inspect().pending)
 }

 @Test fun largeSparse(){
  val rows=List(50000){row.copy(id=it+1L,dedupKey="r$it",measuredAt=row.measuredAt-it*3600000L)}
  val stamp=System.nanoTime()
  val plan=planImport(empty,rows)
  println("50000 sparse ms="+(System.nanoTime()-stamp)/1000000)
  assertEquals(50000,plan.additions.size)
 }
}
