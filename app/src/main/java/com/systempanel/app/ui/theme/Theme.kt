package com.systempanel.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 三套主题（SPEC_v0.2 §7）：
 * night 暗夜（v0.1 配色）/ qing 玄青（深青铜色）/ paper 宣纸（米白浅色）。
 * 涨跌色与 HP 警示色三主题共用。
 */
data class PanelPalette(
    val background: Color,
    val card: Color,
    val accent: Color,
    val up: Color,      // 涨色（三主题共用）
    val down: Color,    // 跌/警告/HP 条（三主题共用）
    val textMain: Color,
    val textSub: Color,
    val isDark: Boolean
)

// 涨跌/警示色三主题共用（SPEC_v0.2 §7）
private val SharedUp = Color(0xFF5B8C5A)
private val SharedDown = Color(0xFFB5462F)

/** 暗夜（v0.1 低饱和科幻风，SPEC §6.1） */
val NightPalette = PanelPalette(
    background = Color(0xFF0E1116),
    card = Color(0xFF171C24),
    accent = Color(0xFF4E7CA1),
    up = SharedUp,
    down = SharedDown,
    textMain = Color(0xFFD8DEE4),
    textSub = Color(0xFF7A8494),
    isDark = true
)

/** 玄青：深青底 #0F1A1A、卡片 #182826、强调 #B08D57 铜色 */
val QingPalette = PanelPalette(
    background = Color(0xFF0F1A1A),
    card = Color(0xFF182826),
    accent = Color(0xFFB08D57),
    up = SharedUp,
    down = SharedDown,
    textMain = Color(0xFFD8DEE4),
    textSub = Color(0xFF7A8494),
    isDark = true
)

/** 宣纸：米白底 #F5F1E8、卡片 #FFFFFF、文字 #2B2B2B、强调 #4E7CA1 */
val PaperPalette = PanelPalette(
    background = Color(0xFFF5F1E8),
    card = Color(0xFFFFFFFF),
    accent = Color(0xFF4E7CA1),
    up = SharedUp,
    down = SharedDown,
    textMain = Color(0xFF2B2B2B),
    textSub = Color(0xFF7A7466),
    isDark = false
)

/** 当前主题调色板（CompositionLocal，切换主题全 App 即时生效） */
val LocalPanelPalette = compositionLocalOf { NightPalette }

// —— 兼容 v0.1 命名的可组合取值（UI 代码无需大改） ——
val PanelBackground: Color @Composable get() = LocalPanelPalette.current.background
val PanelCard: Color @Composable get() = LocalPanelPalette.current.card
val PanelAccent: Color @Composable get() = LocalPanelPalette.current.accent
val PanelUp: Color @Composable get() = LocalPanelPalette.current.up
val PanelDown: Color @Composable get() = LocalPanelPalette.current.down
val PanelTextMain: Color @Composable get() = LocalPanelPalette.current.textMain
val PanelTextSub: Color @Composable get() = LocalPanelPalette.current.textSub

/** 主题键 → 调色板 */
fun paletteOf(themeKey: String): PanelPalette = when (themeKey) {
    "qing" -> QingPalette
    "paper" -> PaperPalette
    else -> NightPalette // night 暗夜为默认
}

/** 应用主题：按 themeKey 切换三套配色，圆角 12dp */
@Composable
fun SystemPanelTheme(themeKey: String = "night", content: @Composable () -> Unit) {
    val palette = paletteOf(themeKey)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            background = palette.background,
            surface = palette.card,
            surfaceVariant = palette.card,
            primary = palette.accent,
            onPrimary = Color.White,
            onBackground = palette.textMain,
            onSurface = palette.textMain,
            onSurfaceVariant = palette.textSub,
            error = palette.down,
            outline = palette.textSub
        )
    } else {
        // 宣纸为浅色主题
        lightColorScheme(
            background = palette.background,
            surface = palette.card,
            surfaceVariant = palette.card,
            primary = palette.accent,
            onPrimary = Color.White,
            onBackground = palette.textMain,
            onSurface = palette.textMain,
            onSurfaceVariant = palette.textSub,
            error = palette.down,
            outline = palette.textSub
        )
    }
    CompositionLocalProvider(LocalPanelPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = Shapes(
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(12.dp),
                large = RoundedCornerShape(12.dp)
            ),
            content = content
        )
    }
}
