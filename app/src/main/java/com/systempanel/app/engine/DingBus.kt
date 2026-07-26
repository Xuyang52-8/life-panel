package com.systempanel.app.engine

import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * "叮！"即时反馈事件总线（v0.3 §3）：
 * 判定/申诉/健康同步产生加点（或扣分）、称号解锁时向总线发事件，
 * 主界面顶部滑出横幅展示（最多合并 3 条，3 秒自动消失）。
 * 单例对象：ViewModel（判定/申诉）与后台同步（健康/结算）都能发事件。
 */
object DingBus {

    /** 单条叮事件：展示文本 + 是否警告色（扣分/衰减为 true） */
    data class DingEvent(
        val text: String,
        val isWarning: Boolean = false
    )

    /** 事件流（缓冲 8 条，溢出丢最旧，UI 逐条合并展示） */
    val events = MutableSharedFlow<DingEvent>(
        extraBufferCapacity = 8,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )

    /** 发一条加点事件："叮！体力 +0.1500" */
    fun gain(text: String) {
        events.tryEmit(DingEvent(text = "叮！$text", isWarning = false))
    }

    /** 发一条扣分/警告事件（横幅用警告色） */
    fun penalty(text: String) {
        events.tryEmit(DingEvent(text = "叮！$text", isWarning = true))
    }

    /** 发一条称号解锁事件："叮！解锁称号【XXX】" */
    fun titleUnlocked(name: String) {
        events.tryEmit(DingEvent(text = "叮！解锁称号【$name】", isWarning = false))
    }
}
