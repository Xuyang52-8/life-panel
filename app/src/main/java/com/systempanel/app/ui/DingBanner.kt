package com.systempanel.app.ui

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current

    // 收集事件：追加并只保留最近 3 条；判定/申诉/称号等成功事件伴随短震动（v0.3.1 §1.3）
    LaunchedEffect(Unit) {
        DingBus.events.collect { event ->
            current = (current + event).takeLast(3)
            if (!event.isWarning) vibrateShort(context) // 成功反馈：50ms 短震动
        }
    }
    // 3 秒自动消失（新事件到来会重置计时）
    LaunchedEffect(current) {
        if (current.isNotEmpty()) {
            delay(3000)
            current = emptyList()
        }
    }

    // v0.3.1 §1.3：叮横幅加入缩放微动画（滑入 + 淡入 + 0.85→1 回弹缩放）
    AnimatedVisibility(
        visible = current.isNotEmpty(),
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn() + scaleIn(initialScale = 0.85f),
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
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

/**
 * 短震动反馈（v0.3.1 §1.3，50ms）：
 * API31+ 走 VibratorManager，以下走旧 Vibrator 服务；需要 VIBRATE 权限（清单已声明）。
 */
private fun vibrateShort(context: android.content.Context) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        vibrator.vibrate(
            VibrationEffect.createOneShot(50, VibrationEffect.DEFAULT_AMPLITUDE)
        )
    } catch (e: Exception) {
        // 无振动硬件/权限异常时静默，不影响横幅展示
    }
}
