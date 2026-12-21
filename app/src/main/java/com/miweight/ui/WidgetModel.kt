package com.miweight.ui

import java.time.LocalDate

internal data class WidgetModel(val date: String, val label: String)

internal fun widgetModel(date: LocalDate, recorded: Boolean?) = WidgetModel(
    date.toString(),
    when (recorded) {
        true -> "今天已记录"
        false -> "今天尚未记录"
        null -> "打开轻衡查看"
    },
)
