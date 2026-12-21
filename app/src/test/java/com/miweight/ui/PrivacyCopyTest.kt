package com.miweight.ui

import org.junit.Assert.*
import org.junit.Test

class PrivacyCopyTest {
    @Test fun privacyStatesProtectionBoundaries() {
        val required = mapOf(
            "本机数据" to listOf("蓝牙", "身体资料"),
            "CSV 与分享" to listOf("未加密", "设备地址", "备注", "标签"),
            "加密备份" to listOf(".qhe", ".qh", "无法找回"),
            "自动快照" to listOf("5 份", "卸载", "未加密"),
            "系统备份" to listOf("Android", "迁移"),
        )
        required.forEach { (section, terms) ->
            terms.forEach { assertTrue("$section $it", privacyCopy.getValue(section).contains(it)) }
        }
    }
}
