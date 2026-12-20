package com.miweight.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miweight.MiWeightApplication
import com.miweight.data.*
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

class DataViewModel(app: Application) : AndroidViewModel(app) {
    private val resolver = app.contentResolver
    private val repo = (app as MiWeightApplication).repository
    val pairs = repo.history.map { suspectedDuplicates(it) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trash = repo.trash.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    internal var preview by mutableStateOf<ImportPlan?>(null)
        private set
    var snapshots by mutableStateOf(emptyList<File>())
        private set

    init {
        viewModelScope.launch { snapshots = withContext(Dispatchers.IO) { repo.snapshots.list() } }
    }

    private fun perform(action: suspend () -> String?) {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                message = action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                preview = null
                message = when (e) {
                    is IllegalArgumentException -> e.message?.takeUnless { it.startsWith("Failed requirement") }
                    else -> null
                } ?: "操作失败，请检查文件格式、权限和可用空间"
            } finally {
                busy = false
                snapshots = withContext(Dispatchers.IO) { repo.snapshots.list() }
            }
        }
    }

    fun backup(uri: Uri) = perform {
        withContext(Dispatchers.IO) {
            val current = repo.archive()
            val data = current.copy(format = ArchiveCodec.portableVersion(current))
            val bytes = java.io.ByteArrayOutputStream().also { ArchiveCodec.write(data, it) }.toByteArray()
            check(ArchiveCodec.read(bytes.inputStream()) == data)
            checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            checkNotNull(resolver.openInputStream(uri)).use { check(ArchiveCodec.read(it) == data) }
            "${data.format} 备份已保存并校验，共 ${data.rows.size} 条（含回收站）"
        }
    }

    fun load(uri: Uri, csv: Boolean) = perform {
        preview = withContext(Dispatchers.IO) {
            val original = repo.archive()
            checkNotNull(resolver.openInputStream(uri)).use { input ->
                if (csv) {
                    val text = input.limited().bufferedReader(Charsets.UTF_8).readText()
                    require('\uFFFD' !in text) { "请使用 UTF-8 编码的 CSV" }
                    parseCsv(text, original, Instant.now(), ZoneId.systemDefault())
                } else {
                    val data = ArchiveCodec.read(input)
                    planImport(original, data.rows, data)
                }
            }
        }
        null
    }

    fun loadSnapshot(file: File) = perform {
        preview = withContext(Dispatchers.IO) {
            require(file in repo.snapshots.list()) { "快照已更新，请重新选择" }
            val data = ArchiveCodec.readLocal(file)
            planImport(repo.archive(), data.rows, data)
        }
        null
    }

    fun dismiss() { preview = null }

    fun apply(replace: Boolean) = perform {
        val plan = checkNotNull(preview)
        if (!replace && plan.additions.isEmpty()) {
            preview = null
            return@perform "没有可合并的新记录，未写入"
        }
        repo.applyImport(plan, replace)
        preview = null
        if (replace) "完整恢复成功，含回收站共 ${plan.backup!!.rows.size} 条"
        else "已新增 ${plan.additions.size} 条，原有记录和个人资料保留"
    }

    fun restore(row: MeasurementEntity) = perform {
        repo.restoreRow(row.id)
        "已恢复记录"
    }

    fun trashOne(row: MeasurementEntity) = perform {
        repo.delete(row.id)
        "已移入回收站"
    }

    fun purge(row: MeasurementEntity) = perform {
        repo.purge(row.id)
        "该记录已从回收站永久删除"
    }
}
