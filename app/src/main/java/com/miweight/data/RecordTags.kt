package com.miweight.data

internal enum class RecordTag(val bit: Int, val label: String) {
    Fasting(0, "空腹"),
    AfterMeal(1, "餐后"),
    AfterExercise(2, "运动后"),
    BeforeSleep(3, "睡前"),
    Menstrual(4, "经期"),
    Other(5, "其他"),
    ;

    val mask: Int get() = 1 shl bit
}

internal enum class RecordOrigin { Manual, Csv, ScaleOrOther }

internal object RecordTags {
    private val known = (0..0b111111)

    fun mask(vararg tags: RecordTag): Int = tags.fold(0) { acc, tag -> acc or tag.mask }

    fun toggle(mask: Int, tag: RecordTag): Int {
        val current = checked(mask)
        val bit = tag.mask
        if (tag == RecordTag.Fasting || tag == RecordTag.AfterMeal) {
            val other = if (tag == RecordTag.Fasting) RecordTag.AfterMeal.mask else RecordTag.Fasting.mask
            return if (current and bit != 0) current and bit.inv() else (current and other.inv()) or bit
        }
        return current xor bit
    }

    fun checked(mask: Int): Int {
        require(mask in known) { "标签无效" }
        require(mask and RecordTag.Fasting.mask == 0 || mask and RecordTag.AfterMeal.mask == 0) {
            "标签冲突：空腹与餐后不能同时选择"
        }
        return mask
    }

    fun labels(mask: Int): List<String> =
        RecordTag.entries.filter { checked(mask) and it.mask != 0 }.map { it.label }

    fun formatCell(mask: Int): String = labels(mask).joinToString("|")

    fun parseCell(text: String): Int {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return 0
        val parts = trimmed.split('|').map { it.trim() }
        require(parts.none { it.isEmpty() }) { "未知标签" }
        val tags = parts.map { part ->
            RecordTag.entries.firstOrNull { it.label == part } ?: throw IllegalArgumentException("未知标签")
        }
        require(tags.distinct().size == tags.size) { "未知标签" }
        return checked(tags.fold(0) { acc, tag -> acc or tag.mask })
    }
}

internal fun normalizeNote(raw: String): String? {
    val trimmed = raw.trim()
    require(trimmed.length <= 500) { "备注过长" }
    return trimmed.ifEmpty { null }
}

internal fun MeasurementEntity.recordOrigin(): RecordOrigin = when {
    source == ManualMeasurement.SOURCE && deviceName == "CSV 导入" -> RecordOrigin.Csv
    source == ManualMeasurement.SOURCE && deviceName.isBlank() -> RecordOrigin.Manual
    else -> RecordOrigin.ScaleOrOther
}

internal fun MeasurementEntity.allowsWeightEdit(): Boolean = recordOrigin() == RecordOrigin.Manual

internal fun MeasurementEntity.withManualEdit(
    entry: ManualMeasurement,
    profile: UserProfile,
    note: String?,
): MeasurementEntity {
    require(allowsWeightEdit()) { "秤测及导入记录不能修改体重" }
    return MeasurementMapper.toManualEntity(entry, profile, recordedAt)
        .copy(id = id, note = note, tagsMask = tagsMask, deletedAt = deletedAt)
}

internal fun MeasurementEntity.withAnnotation(note: String?, tagsMask: Int): MeasurementEntity {
    val mask = runCatching { RecordTags.checked(tagsMask) }.getOrDefault(this.tagsMask)
    return copy(note = note, tagsMask = mask)
}

internal fun MeasurementEntity.applyingEdit(
    entry: ManualMeasurement?,
    profile: UserProfile,
    note: String?,
    tagsMask: Int,
): MeasurementEntity {
    val mask = RecordTags.checked(tagsMask)
    require((note?.length ?: 0) <= 500) { "备注过长" }
    if (entry == null) return withAnnotation(note, mask)
    return withManualEdit(entry, profile, note).copy(tagsMask = mask)
}
