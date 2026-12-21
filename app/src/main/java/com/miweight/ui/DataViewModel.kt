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

internal sealed interface PasswordRequest {
    data class Create(val destination: Uri? = null) : PasswordRequest
    data class Unlock(val uri: Uri, val mode: BackupMode) : PasswordRequest
}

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

    private val pending = PendingBackup()
    private var sensitiveJob: Job? = null
    internal var request by mutableStateOf<PasswordRequest?>(null)
        private set
    internal var checked by mutableStateOf<BackupResult.Checked?>(null)
        private set
    internal var encrypted by mutableStateOf(false)
        private set
    internal var launchPicker by mutableStateOf(false)
        private set

    private fun perform(action: suspend () -> String?): Job? {
        if (busy) return null
        busy = true
        message = null
        return viewModelScope.launch {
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

    internal fun beginBackup() {
        if (busy) return
        message = null
        request = PasswordRequest.Create()
    }

    internal fun beginPicker() {
        message = null
        launchPicker = false
    }

    internal fun pickerFailed() {
        pending.take(false)
        message = "无法打开文件选择器，请重试"
    }

    internal fun destination(uri: Uri?) {
        val file = pending.take(uri != null)
        if (uri == null) {
            message = null
        } else if (file == null) {
            // The process may have been reclaimed while the picker was visible.
            request = PasswordRequest.Create(uri)
            message = "请重新输入并确认口令，将使用当前记录创建备份"
        } else {
            perform { writeFile(uri, file) }
        }
    }

    private suspend fun writeFile(uri: Uri, file: ByteArray) = withContext(Dispatchers.IO) {
        writeVerified(file, { resolver.openOutputStream(uri, "wt") }, { resolver.openInputStream(uri) })
    }

    internal fun clearSensitive() {
        sensitiveJob?.cancel()
        sensitiveJob = null
        if (encrypted) dismiss()
    }

    internal fun cancelPassword() {
        clearSensitive()
        request = null
        message = null
    }

    internal fun answer(password: CharArray) {
        val prompt = request
        if (busy || prompt == null) {
            password.fill('\u0000')
            return
        }
        sensitiveJob = perform {
            try {
                when (prompt) {
                    is PasswordRequest.Create -> {
                        val file = withContext(Dispatchers.IO) {
                            val current = repo.archive()
                            val data = current.copy(format = ArchiveCodec.portableVersion(current))
                            ensureActive()
                            ProtectedArchive.seal(data, password)
                        }
                        request = null
                        sensitiveJob = null
                        if (prompt.destination != null) writeFile(prompt.destination, file)
                        else {
                            pending.prepare(file)
                            launchPicker = true
                            null
                        }
                    }
                    is PasswordRequest.Unlock -> {
                        val result = withContext(Dispatchers.IO) {
                            val file = checkNotNull(resolver.openInputStream(prompt.uri)).use(::readBackupBytes)
                            ensureActive()
                            inspectBackup(file, password, prompt.mode, repo::archive)
                        }
                        request = null
                        showResult(result)
                        null
                    }
                }
            } finally {
                password.fill('\u0000')
            }
        }
    }

    private fun showResult(result: BackupResult) {
        when (result) {
            is BackupResult.Checked -> checked = result
            is BackupResult.Preview -> {
                encrypted = result.encrypted
                preview = result.plan
            }
        }
    }

    internal fun openBackup(uri: Uri?, mode: BackupMode) {
        if (uri == null) return
        perform {
            val result = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(uri)).buffered().use { input ->
                    input.mark(4)
                    val header = ByteArray(4)
                    try {
                        java.io.DataInputStream(input).readFully(header)
                    } catch (_: java.io.EOFException) {
                        throw IllegalArgumentException(BAD_BACKUP)
                    }
                    if (isProtectedBackup(header)) return@use null
                    input.reset()
                    inspectBackup(readBackupBytes(input), null, mode, repo::archive)
                }
            }
            if (result == null) request = PasswordRequest.Unlock(uri, mode) else showResult(result)
            null
        }
    }

    fun loadCsv(uri: Uri) {
        perform {
            encrypted = false
            preview = withContext(Dispatchers.IO) {
                val original = repo.archive()
                checkNotNull(resolver.openInputStream(uri)).use { input ->
                    val text = input.limited().bufferedReader(Charsets.UTF_8).readText()
                    require('\uFFFD' !in text) { "请使用 UTF-8 编码的 CSV" }
                    parseCsv(text, original, Instant.now(), ZoneId.systemDefault())
                }
            }
            null
        }
    }

    fun loadSnapshot(file: File) {
        perform {
            encrypted = false
            preview = withContext(Dispatchers.IO) {
                require(file in repo.snapshots.list()) { "快照已更新，请重新选择" }
                val data = ArchiveCodec.readLocal(file)
                planImport(repo.archive(), data.rows, data)
            }
            null
        }
    }

    fun dismiss() {
        checked = null
        preview = null
        encrypted = false
    }

    override fun onCleared() {
        pending.take(false)
        clearSensitive()
        super.onCleared()
    }

    fun apply(replace: Boolean) {
        perform {
            val plan = checkNotNull(preview)
            if (!replace && plan.additions.isEmpty()) {
                preview = null
                return@perform "没有可合并的新记录，未写入"
            }
            repo.applyImport(plan, replace)
            dismiss()
            if (replace) "完整恢复成功，含回收站共 ${plan.backup!!.rows.size} 条"
            else "已新增 ${plan.additions.size} 条，原有记录和个人资料保留"
        }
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
