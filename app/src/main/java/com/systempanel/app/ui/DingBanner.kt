package com.systempanel.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.engine.DingBus
import com.systempanel.app.ui.theme.PanelCard
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelUp
import kotlinx.coroutines.delay

/**
 * "叮！"即时反馈横幅宿主（v0.3 §3）：
 * 监听 DingBus 事件，从屏幕顶部滑出（加点主色/扣分警告色），
 * 多条合并最多展示 3 条，3 秒自动消失，带滑入滑出动画。
 */
@Composable
fun DingBannerHost(modifier: Modifier = Modifier) {
    var current by remember { mutableStateOf<List<DingBus.DingEvent>>(emptyList()) }

    // 收集事件：追加并只保留最近 3 条
    LaunchedEffect(Unit) {
        DingBus.events.collect { event ->
            current = (current + event).takeLast(3)
        }
    }
    // 3 秒自动消失（新事件到来会重置计时）
    LaunchedEffect(current) {
        if (current.isNotEmpty()) {
            delay(3000)
            current = emptyList()
        }
    }

    AnimatedVisibility(
        visible = current.isNotEmpty(),
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            current.forEach { event ->
                val color = if (event.isWarning) PanelDown else PanelUp
                Surface(
                    color = PanelCard,
                    shape = RoundedCornerShape(12.dp),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = event.text,
                        color = color,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
