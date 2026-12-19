package com.miweight.data
import java.io.*
import java.nio.file.Files
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class IndependentTest {
 private val now=Instant.parse("2026-01-03T10:00:00Z")
 private val zone=ZoneId.of("Asia/Shanghai")
 private val profile=UserProfile()
 private fun row(day:String)=MeasurementMapper.toManualEntity(ManualMeasurement.parse("70",LocalDateTime.parse(day+"T10:00"),now,zone),profile,now.toEpochMilli()).copy(id=1)
 private val normal=row("2026-01-01")
 private fun roundtrip(a:Archive):Archive {
   val bytes=ByteArrayOutputStream()
   ArchiveCodec.write(a,bytes)
   return ArchiveCodec.read(bytes.toByteArray().inputStream())
 }
 @Test fun oldManualCanMigrate(){
   Snapshots(Files.createTempDirectory("old").toFile()).save(Archive(profile,listOf(row("1969-12-31"))),"升级前")
 }
 @Test fun futureBirthdayCanBeCorrectedViaSnapshot(){
   Snapshots(Files.createTempDirectory("profile").toFile()).save(Archive(profile.copy(birthday=LocalDate.now().plusDays(1)),listOf(normal)),"资料更新前")
 }
 @Test fun futureRecordRejected(){
   assertThrows(IllegalArgumentException::class.java){roundtrip(Archive(profile,listOf(normal.copy(measuredAt=Instant.parse("2099-01-01T00:00:00Z").toEpochMilli()))))}
 }
 @Test fun invalidWaterRejected(){
   assertThrows(IllegalArgumentException::class.java){roundtrip(Archive(profile,listOf(normal.copy(water=Double.NaN))))}
 }
 @Test fun rollbackClockKeepsLatestSnapshot(){
   val dir=Files.createTempDirectory("clock").toFile()
   var time=1700000000000L
   val shots=Snapshots(dir){time}
   repeat(5){shots.save(Archive(profile,emptyList()),"恢复前");time++}
   time-=3600000
   shots.save(Archive(profile,listOf(normal)),"恢复前")
   assertTrue(shots.list().any{ArchiveCodec.read(it.inputStream()).rows.isNotEmpty()})
 }
 @Test fun capacityAfterManualInsert(){
   val archive=Archive(profile,List(50001){normal.copy(id=it+1L,dedupKey="key$it")})
   Snapshots(Files.createTempDirectory("limit").toFile()).save(archive,"恢复前")
 }
 @Test fun denseVsSparse(){
   for(dense in listOf(false,true)){
     val rows=List(500){normal.copy(id=it+1L,dedupKey="k$it",measuredAt=normal.measuredAt+(if(dense)0L else it*3600000L),weightKg=50.0+it*0.01)}
     val archive=Archive(profile,rows)
     val start=System.nanoTime()
     assertEquals(500,planImport(archive,rows,archive).duplicates)
     println("dense="+dense+" ms="+(System.nanoTime()-start)/1000000)
   }
 }
}
