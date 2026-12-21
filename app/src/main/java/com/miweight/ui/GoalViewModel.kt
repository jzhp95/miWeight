package com.miweight.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.miweight.MiWeightApplication
import com.miweight.data.ConfirmedReading
import com.miweight.data.GOAL_CHANGED
import com.miweight.data.GOAL_EMPTY_HISTORY
import com.miweight.data.GOAL_REVIEW
import com.miweight.data.Goal
import com.miweight.data.GoalProgress
import com.miweight.data.MeasurementEntity
import com.miweight.data.confirmedReading
import com.miweight.data.validateGoalDeadline
import com.miweight.data.formatCentiKg
import com.miweight.data.latestReading
import com.miweight.data.parseGoalTarget
import com.miweight.data.progress
import com.miweight.data.resolveGoalWrite
import com.miweight.data.toCentiKg
import com.miweight.data.finishGoal
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal data class GoalDraft(val targetText: String, val deadlineEpochDay: Long?)

internal enum class GoalSaveState { Idle, Saving, Failed, Saved }

internal data class GoalUiState(
    val draft: GoalDraft,
    val original: Goal?,
    val latest: MeasurementEntity?,
    val fieldError: String?,
    val operationError: String?,
    val saveState: GoalSaveState,
    val needsReview: Boolean,
    val goalChanged: Boolean,
    val canSave: Boolean,
    val progress: GoalProgress?,
    val bound: Boolean,
)

internal class GoalForm(private val saved: SavedStateHandle) {
    private var original: Goal? = null
    private var rows: List<MeasurementEntity> = emptyList()
    private var latest: MeasurementEntity? = null
    private var now: Instant = Instant.EPOCH
    private var zone: ZoneId = ZoneId.of("UTC")
    private var bound = false
    private var needsReview = false
    private var saving = false
    private var saveState = GoalSaveState.Idle
    private var statusMessage: String? = null
    private var pendingNavigation = false

    fun bind(original: Goal?, rows: List<MeasurementEntity>, now: Instant, zone: ZoneId) {
        val firstBind = !bound
        val previous = this.original
        this.original = original
        this.rows = rows
        this.now = now
        this.zone = zone
        bound = true
        val ended = original == null && (previous != null || baseline() != null)
        if (ended || (saved.get<Boolean>(DIRTY) != true && (firstBind || previous != original))) {
            resetDraft()
        }
        latest = latestReading(rows, now)
        syncReview(latest)
    }

    fun advanceClock(now: Instant, zone: ZoneId) {
        this.now = now
        this.zone = zone
        if (!bound) return
        latest = latestReading(rows, now)
        syncReview(latest)
    }

    fun cancelEdit() = resetDraft()

    private fun resetDraft() {
        saved[TARGET] = original?.let { formatCentiKg(it.targetCentiKg) }.orEmpty()
        saved[DEADLINE] = original?.deadlineEpochDay
        saved[DIRTY] = false
        statusMessage = null
        if (!saving && !pendingNavigation) saveState = GoalSaveState.Idle
    }

    fun confirmedReading(): ConfirmedReading? = readConfirmed()

    // Keep the editor's baseline across Flow emissions and process recreation.
    fun startEdit() {
        if (saved.get<Boolean>(DIRTY) == true) return
        saved[BASE_MEMBER] = original?.id
        saved[BASE_AT] = original?.startAt
        saved[BASE_START] = original?.startCentiKg
        saved[BASE_TARGET] = original?.targetCentiKg
        saved[BASE_DATE] = original?.deadlineEpochDay
        saved[DIRTY] = true
    }

    fun baseline(): Goal? {
        if (saved.get<Boolean>(DIRTY) != true) return original
        val at = saved.get<Long>(BASE_AT) ?: return null
        return Goal(
            id = saved.get<Long>(BASE_MEMBER) ?: com.miweight.data.OWNER,
            startAt = at,
            startCentiKg = checkNotNull(saved.get<Int>(BASE_START)),
            targetCentiKg = checkNotNull(saved.get<Int>(BASE_TARGET)),
            deadlineEpochDay = saved[BASE_DATE],
        )
    }

    fun editTarget(text: String) {
        startEdit()
        saved[TARGET] = text
        statusMessage = null
        if (saveState == GoalSaveState.Failed || saveState == GoalSaveState.Saved) saveState = GoalSaveState.Idle
    }

    fun editDeadline(epochDay: Long?) {
        startEdit()
        saved[DEADLINE] = epochDay
        statusMessage = null
        if (saveState == GoalSaveState.Failed || saveState == GoalSaveState.Saved) saveState = GoalSaveState.Idle
    }

    fun acknowledgeLatest() {
        writeCapture(latest)
        needsReview = false
    }

    fun state(): GoalUiState {
        val current = if (bound) latest else null
        val draft = GoalDraft(saved.get<String>(TARGET).orEmpty(), saved.get<Long>(DEADLINE))
        val today = now.atZone(zone).toLocalDate()
        val progress = original?.let { goal ->
            runCatching { goal.progress(current?.weightKg?.toCentiKg(), today) }.getOrNull()
        }
        val startCenti = original?.startCentiKg ?: current?.weightKg?.toCentiKg()
        val goalChanged = bound && baseline() != original
        val validation = when {
            !bound -> null
            original == null && current == null -> GOAL_EMPTY_HISTORY
            goalChanged -> GOAL_CHANGED
            needsReview -> GOAL_REVIEW
            draft.targetText.isBlank() || startCenti == null -> null
            else -> runCatching { parseGoalTarget(draft.targetText, startCenti) }.exceptionOrNull()?.message
        }
        val dateError = if (bound && validation == null && draft.targetText.isNotBlank() && startCenti != null) {
            deadlineError(draft.deadlineEpochDay)
        } else {
            null
        }
        val fieldError = validation ?: dateError
        val canSave = bound && !saving && !pendingNavigation && !needsReview && fieldError == null && draft.targetText.isNotBlank() &&
            (current != null || original != null)
        return GoalUiState(
            draft = draft,
            original = original,
            latest = current,
            fieldError = fieldError,
            operationError = statusMessage,
            saveState = saveState,
            needsReview = needsReview,
            goalChanged = goalChanged,
            canSave = canSave,
            progress = progress,
            bound = bound,
        )
    }

    fun beginSave(): Goal? {
        if (saving) return null
        statusMessage = null
        val current = state()
        if (!current.canSave) return null
        val latest = current.latest
        val startCenti = current.original?.startCentiKg ?: latest!!.weightKg.toCentiKg()
        val startAt = current.original?.startAt ?: now.toEpochMilli()
        return try {
            val proposed = Goal(
                startAt = startAt,
                startCentiKg = startCenti,
                targetCentiKg = parseGoalTarget(current.draft.targetText, startCenti),
                deadlineEpochDay = current.draft.deadlineEpochDay,
            )
            resolveGoalWrite(
                current.original,
                proposed,
                latest,
                now,
                zone,
                readConfirmed(),
                baseline(),
            ).also {
                saving = true
                saveState = GoalSaveState.Saving
            }
        } catch (error: IllegalArgumentException) {
            statusMessage = error.message
            null
        }
    }

    fun fail(message: String) {
        saving = false
        saveState = GoalSaveState.Failed
        statusMessage = message
    }

    fun succeed() {
        saving = false
        saveState = GoalSaveState.Saved
        statusMessage = null
        pendingNavigation = true
    }

    fun consumeSaved(): Boolean {
        if (!pendingNavigation) return false
        pendingNavigation = false
        return true
    }

    fun end(confirmed: Boolean): Goal? = finishGoal(confirmed, original, emptyList()).first

    private fun deadlineError(day: Long?): String? =
        runCatching { validateGoalDeadline(day, original, now, zone) }.exceptionOrNull()?.message

    private fun syncReview(latest: MeasurementEntity?) {
        val incoming = latest?.confirmedReading()
        if (saved.get<Boolean>(CAPTURED) != true) {
            writeCapture(latest)
            needsReview = false
            return
        }
        val sawReading = saved.get<Boolean>(SAW) == true
        if (original == null && !sawReading && incoming != null) {
            writeCapture(latest)
            needsReview = false
            return
        }
        needsReview = readConfirmed() != incoming
    }

    private fun writeCapture(latest: MeasurementEntity?) {
        saved[CAPTURED] = true
        saved[CAPTURED_ID] = latest?.id
        saved[CAPTURED_AT] = latest?.measuredAt
        saved[CAPTURED_CENTI] = latest?.weightKg?.toCentiKg()
        if (latest != null) saved[SAW] = true
    }

    private fun readConfirmed(): ConfirmedReading? {
        if (saved.get<Boolean>(CAPTURED) != true) return null
        val id = saved.get<Long>(CAPTURED_ID) ?: return null
        val at = saved.get<Long>(CAPTURED_AT) ?: return null
        val centi = saved.get<Int>(CAPTURED_CENTI) ?: return null
        return ConfirmedReading(id, at, centi)
    }

    private companion object {
        const val TARGET = "goalTarget"
        const val DEADLINE = "goalDeadline"
        const val DIRTY = "goalDirty"
        const val BASE_MEMBER = "goalBaseMember"
        const val BASE_AT = "goalBaseAt"
        const val BASE_START = "goalBaseStart"
        const val BASE_TARGET = "goalBaseTarget"
        const val BASE_DATE = "goalBaseDate"
        const val CAPTURED = "goalCaptured"
        const val CAPTURED_ID = "goalCapturedId"
        const val CAPTURED_AT = "goalCapturedAt"
        const val CAPTURED_CENTI = "goalCapturedCenti"
        const val SAW = "goalSawReading"
    }
}

class GoalViewModel(app: Application, saved: SavedStateHandle) : AndroidViewModel(app) {
    private val repository = (app as MiWeightApplication).repository
    private val opened = repository.selection.value
    private val form = GoalForm(saved)
    internal var state by mutableStateOf(form.state())
        private set

    init {
        viewModelScope.launch {
            combine(repository.goals, repository.history) { goal, rows -> goal to rows }
                .collect { (goal, rows) ->
                    form.bind(goal, rows, Instant.now(), ZoneId.systemDefault())
                    state = form.state()
                }
        }
    }

    fun startEdit() = form.startEdit()

    fun editTarget(text: String) {
        form.editTarget(text)
        state = form.state()
    }

    fun editDeadline(epochDay: Long?) {
        form.editDeadline(epochDay)
        state = form.state()
    }

    fun acknowledgeLatest() {
        form.acknowledgeLatest()
        state = form.state()
    }

    fun cancelEdit() {
        form.cancelEdit()
        state = form.state()
    }

    fun save() {
        form.advanceClock(Instant.now(), ZoneId.systemDefault())
        val proposed = form.beginSave() ?: run {
            state = form.state()
            return
        }
        val confirmed = form.confirmedReading()
        val baseline = form.baseline()
        state = form.state()
        viewModelScope.launch {
            try {
                repository.saveGoal(opened, proposed, confirmed, baseline)
                form.succeed()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                form.fail(error.message ?: "保存失败，请重试")
            }
            state = form.state()
        }
    }

    fun consumeSaved(): Boolean = form.consumeSaved()

    fun end() {
        viewModelScope.launch {
            try {
                repository.endGoal(opened, confirmed = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                form.fail(error.message ?: "结束失败，请重试")
                state = form.state()
            }
        }
    }
}
