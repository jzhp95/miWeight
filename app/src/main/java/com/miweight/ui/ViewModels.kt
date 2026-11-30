package com.miweight.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.miweight.MiWeightApplication
import com.miweight.data.ManualMeasurement
import com.miweight.data.UserProfile
import com.miweight.protocol.Sex
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MeasureViewModel(app: Application) : AndroidViewModel(app) {
    private val weightApp = app as MiWeightApplication
    private val repository = weightApp.repository
    private val profileStore = weightApp.profileStore

    val status = repository.status
    val sync = repository.sync
    val live = repository.live
    val weighSession = repository.weighSession
    val devices = repository.deviceList
    val info = repository.deviceInfo
    val logs = repository.logs
    val recent = repository.recent.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val profile = profileStore.profile.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserProfile())
    private val loaded = MutableStateFlow(false)
    val profileLoaded = loaded.asStateFlow()

    init {
        viewModelScope.launch {
            profileStore.profile.first()
            loaded.value = true
        }
    }

    fun start() = repository.startListening()
    fun stop() = repository.stopListening()
    fun sync(address: String) = repository.syncHistory(address)
    fun cancelSync() = repository.cancelSync()
    fun dismissWeigh() = repository.dismissWeigh()
}

class HistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    val history = repository.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    var message by mutableStateOf<String?>(null)
        private set

    fun export(context: Context) {
        viewModelScope.launch {
            try {
                val file = repository.exportCsv()
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "导出记录"))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                message = error.message ?: "导出失败"
            }
        }
    }
}

class ManualMeasurementViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository

    var saving by mutableStateOf(false)
        private set
    var savedId by mutableStateOf<Long?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun clearError() {
        error = null
    }

    fun save(weight: String, measuredAt: LocalDateTime) {
        if (saving || savedId != null) return
        val entry = try {
            ManualMeasurement.parse(weight, measuredAt, Instant.now(), ZoneId.systemDefault())
        } catch (invalid: IllegalArgumentException) {
            error = invalid.message
            return
        }
        saving = true
        error = null
        viewModelScope.launch {
            try {
                savedId = repository.addManualMeasurement(entry)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "保存失败，请重试"
            } finally {
                saving = false
            }
        }
    }
}

class DetailViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val id = checkNotNull(savedStateHandle.get<String>("id")).toLong()
    val entity = repository.observe(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.delete(id)
            onDone()
        }
    }
}

class ProfileViewModel(app: Application) : AndroidViewModel(app) {
    private val weightApp = app as MiWeightApplication
    private val store = weightApp.profileStore
    private val repository = weightApp.repository

    var sex by mutableStateOf<Sex?>(null)
    var heightText by mutableStateOf("")
    var birthday by mutableStateOf<LocalDate?>(null)
    var message by mutableStateOf<String?>(null)
        private set

    init {
        viewModelScope.launch {
            val saved = store.profile.first()
            sex = saved.sex
            heightText = saved.heightCm?.toHeightText().orEmpty()
            birthday = saved.birthday
        }
    }

    fun save(onDone: () -> Unit = {}) {
        val height = heightText.toDoubleOrNull()
        val chosenSex = sex
        val chosenBirthday = birthday
        when {
            chosenSex == null || chosenBirthday == null -> {
                message = "还差性别或生日"
                return
            }
            height == null || height !in 100.0..220.0 -> {
                message = "身高需要在 100 到 220 厘米之间"
                return
            }
        }
        viewModelScope.launch {
            try {
                repository.saveProfile(UserProfile(chosenSex, height, chosenBirthday))
                onDone()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                message = "资料或历史指标更新失败，请重试"
            }
        }
    }
}

private fun Double.toHeightText(): String {
    return if (this % 1.0 == 0.0) toInt().toString() else toString()
}
