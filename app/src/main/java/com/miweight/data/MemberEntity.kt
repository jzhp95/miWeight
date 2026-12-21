package com.miweight.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.miweight.protocol.Sex
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

internal const val OWNER = 1L

@Entity(tableName = "members", indices = [Index(value = ["displayName"], unique = true)])
data class MemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val displayName: String,
    val sex: String? = null,
    val heightCm: Double? = null,
    val birthdayEpochDay: Long? = null,
    val archivedAt: Long? = null,
)

internal val MemberEntity.profile get() = UserProfile(sex?.let(Sex::valueOf), heightCm, birthdayEpochDay?.let(LocalDate::ofEpochDay))
internal fun MemberEntity.withProfile(value: UserProfile) = copy(
    sex = value.sex?.name, heightCm = value.heightCm, birthdayEpochDay = value.birthday?.toEpochDay(),
)

internal fun memberName(raw: String, others: Collection<MemberEntity>): String {
    val name = raw.trim()
    require(name.codePointCount(0, name.length) in 1..20 && name.none { it.isISOControl() }) { "名称需为 1 至 20 个字符" }
    require(others.none { it.displayName == name }) { "成员名称已存在" }
    return name
}

internal fun MemberEntity.archiveAt(time: Long?): MemberEntity {
    require(id != OWNER || time == null) { "主人不能归档" }
    return copy(archivedAt = time)
}

internal data class MemberScope(val id: Long, val revision: Long) {
    fun checkExport(rows: List<MeasurementEntity>) = require(rows.all { it.memberId == id && it.deletedAt == null }) {
        "导出范围已变化，请重新确认"
    }
    fun checkCurrent(current: MemberScope) = require(this == current) { "家庭成员已切换，请重新打开" }
}

// Capture at screen creation. A collector restarted after A → B → A is still stale.
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun <T> StateFlow<MemberScope>.scoped(empty: T, read: (Long) -> Flow<T>): Flow<T> {
    val opened = value
    return flatMapLatest { current ->
        if (current != opened) flowOf(empty) else read(current.id)
    }
}

internal fun MeasurementEntity.forMember(target: Long): MeasurementEntity {
    val key = if (source == ManualMeasurement.SOURCE) {
        "member|$target|" + dedupKey.removePrefix("member|$memberId|")
    } else dedupKey
    return copy(memberId = target, dedupKey = key)
}

internal data class FamilyMember(val member: MemberEntity, val goal: Goal? = null)

internal fun Archive.asFamily(): Archive {
    if (format == FAMILY_VERSION) return this
    val owner = MemberEntity(OWNER, "主人").withProfile(profile)
    return copy(format = FAMILY_VERSION, members = listOf(FamilyMember(owner, goal)))
}

internal fun Archive.validateFamily() {
    require(members.size in 1..MAX_ROWS) { "家庭成员数量无效" }
    val ids = HashSet<Long>()
    val names = HashSet<String>()
    for ((member, target) in members) {
        require(member.id in 1 until Long.MAX_VALUE && ids.add(member.id)) { "成员编号重复或无效" }
        require(memberName(member.displayName, emptyList()) == member.displayName && names.add(member.displayName)) { "成员名称重复或无效" }
        require(target == null || target.id == member.id) { "目标归属无效" }
        require(member.archivedAt == null || member.archivedAt >= 0 && member.id != OWNER) { "归档状态无效" }
    }
    val owner = requireNotNull(members.find { it.member.id == OWNER }) { "家庭备份缺少主人" }
    require(owner.member.profile == profile && owner.goal == goal) { "主人资料或目标不一致" }
    val keys = HashSet<String>()
    val rowIds = HashSet<Long>()
    for (row in rows) {
        require(row.id > 0 && row.id != Long.MAX_VALUE && rowIds.add(row.id) && row.dedupKey.isNotBlank() && keys.add(row.dedupKey)) { "记录编号或去重键无效" }
        require(row.memberId == null || row.memberId in ids) { "记录引用未知成员" }
        require(row.memberId != null || row.source != ManualMeasurement.SOURCE) { "手动记录缺少归属" }
    }
}
