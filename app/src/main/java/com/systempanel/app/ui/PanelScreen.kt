package com.systempanel.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.engine.MetaCalc
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * 面板页（v0.3 §2 大道至简重构，默认页）：
 * 首屏只留三个视觉焦点——
 * 1. 顶部C位：LV 徽章 + 竞争力指数大数字（4位小数，全屏最大字号）+ 经验进度条 + HP 条；
 * 2. 中部：六维雷达图（Canvas 自绘，点轴名/区域进对应属性详情页）；
 * 3. 底部中央记忆笔大圆钮在底部导航中（MainActivity）。
 * 断档警告压缩为顶部一条横幅（有警告时才出现，点击跳对应详情）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PanelScreen(
    viewModel: MainViewModel,
    onOpenDetail: (String) -> Unit // 点雷达图轴/警告横幅 → 属性详情页
) {
    val attributes by viewModel.attributes.collectAsState()
    val hp by viewModel.hp.collectAsState()
    val competitiveness by viewModel.competitiveness.collectAsState()
    val levelInfo by viewModel.levelInfo.collectAsState()
    // v0.3.1 §1.1：首屏两个实时数字（今日已记录条数 / 连续记录天数）
    val todayCount by viewModel.todayRecordCount.collectAsState()
    val streak by viewModel.recordStreak.collectAsState()
    // v0.3.1 §1.2：下拉刷新（今日数据重载 + 小组件刷新）
    val refreshing by viewModel.panelRefreshing.collectAsState()

    // 最紧急一条断档警告（missedDays 最大且 ≥2）
    val urgent = attributes.filter { it.missedDays >= 2 }.maxByOrNull { it.missedDays }

    // 下拉刷新：触发今日数据重载 + 小组件刷新（v0.3.1 §1.2）
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { viewModel.refreshPanel() },
        modifier = Modifier.fillMaxSize()
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // ---- 断档警告顶部横幅（有警告时才出现，点击跳对应详情） ----
        if (urgent != null) {
            val warnText = if (urgent.missedDays >= 3) {
                val rate = 0.05 * Math.pow((urgent.missedDays - 2).toDouble(), 1.2)
                "警告 ${urgent.displayName} 衰减中 −${Targets.fmt(rate)}/天，点我查看"
            } else {
                "警告 ${urgent.displayName} 已冻结2天，明日开始衰减，点我查看"
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenDetail(urgent.groupKey) },
                color = PanelDown.copy(alpha = 0.15f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = warnText,
                    color = PanelDown,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // ---- 顶部C位：LV 徽章 + 竞争力大数字 + 经验条 + HP 条 ----
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // LV 徽章（主色圆角块）
                    Surface(
                        color = PanelAccent,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "LV.${levelInfo.level}",
                            color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "竞争力指数",
                            color = PanelTextSub,
                            fontSize = 12.sp
                        )
                        // 竞争力大数字：4 位小数，全屏最大字号
                        Text(
                            text = Targets.fmt(competitiveness),
                            color = PanelTextMain,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 48.sp
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // 经验进度条 + "距 LV.n+1 还差 X.XX"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "EXP", color = PanelTextSub, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    LinearProgressIndicator(
                        progress = { levelInfo.progress },
                        modifier = Modifier.weight(1f).height(6.dp),
                        color = PanelUp,
                        trackColor = PanelUp.copy(alpha = 0.15f)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "距 LV.${levelInfo.level + 1} 还差 ${String.format("%.2f", levelInfo.remaining)}",
                    color = PanelTextSub,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.End)
                )

                // v0.3.1 §1.1：今日已记录条数 · 连续记录天数（经验条下方一行小字，不抢视觉）
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "今日已记录 $todayCount 条 · 连续记录 $streak 天",
                    color = PanelTextSub,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.End)
                )

                Spacer(Modifier.height(10.dp))

                // HP 条（带数值；HP<60 低迷提示）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "HP", color = PanelTextSub, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    LinearProgressIndicator(
                        progress = { (hp / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.weight(1f).height(8.dp),
                        color = PanelDown,
                        trackColor = PanelDown.copy(alpha = 0.2f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${Targets.fmt(hp)} / 100",
                        color = PanelTextMain,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (hp < 60.0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "状态低迷：成长效率 ×0.7",
                        color = PanelDown,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.Start)
                    )
                }
            }
        }

        // ---- 中部：六维雷达图（点轴名/区域 → 该属性详情页） ----
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "六维面板",
                    color = PanelTextSub,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(4.dp))
                // 六轴数据：主属性名 + 子项均值（轴端标 1 位小数）
                val axes = Targets.GROUPS.map { group ->
                    Targets.groupDisplayName(group) to MetaCalc.groupMean(attributes, group)
                }
                RadarChart(
                    axes = axes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    onAxisClick = { index -> onOpenDetail(Targets.GROUPS[index]) }
                )
                Text(
                    text = "点击轴向查看详情",
                    color = PanelTextSub,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
    } // PullToRefreshBox
}

/**
 * 六维雷达图（Canvas 自绘，v0.3 §2）：
 * 六轴 = 体力/智力/技能/经验/精神/魅力；三层网格多边形，数值多边形半透明填充 + 主色描边；
 * 轴端标中文名 + 当前值（1 位小数）；点击轴名/区域回调轴索引。三主题共用涨跌色与主色。
 */
@Composable
private fun RadarChart(
    axes: List<Pair<String, Double>>,
    modifier: Modifier = Modifier,
    onAxisClick: (Int) -> Unit
) {
    require(axes.size == 6) { "雷达图固定六轴" }
    val textMeasurer = rememberTextMeasurer()
    val accent = PanelAccent
    val gridColor = PanelTextSub
    val labelColor = PanelTextMain
    val valueColor = PanelAccent

    Canvas(
        modifier = modifier.pointerInput(axes) {
            detectTapGestures { offset ->
                val center = Offset(size.width / 2f, size.height / 2f)
                val dx = offset.x - center.x
                val dy = offset.y - center.y
                // 计算点击方位角（与绘制口径一致：-90° 起，每轴 60°）
                var angle = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble()))
                angle = (angle + 90.0 + 360.0) % 360.0
                val index = ((angle + 30.0) / 60.0).toInt() % 6
                onAxisClick(index)
            }
        }
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = min(size.width, size.height) / 2f * 0.62f

        /** 第 i 轴、比例 f 处的坐标（-90° 起顺时针每轴 60°） */
        fun axisPoint(i: Int, f: Float): Offset {
            val rad = Math.toRadians((-90.0 + i * 60.0))
            return Offset(
                center.x + (cos(rad) * radius * f).toFloat(),
                center.y + (sin(rad) * radius * f).toFloat()
            )
        }

        // 三层网格多边形（33% / 66% / 100%）
        listOf(0.33f, 0.66f, 1.0f).forEach { ring ->
            val path = Path()
            for (i in 0 until 6) {
                val p = axisPoint(i, ring)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            drawPath(path, color = gridColor.copy(alpha = 0.25f), style = Stroke(width = 1.dp.toPx()))
        }
        // 六条轴线
        for (i in 0 until 6) {
            val p = axisPoint(i, 1.0f)
            drawLine(
                color = gridColor.copy(alpha = 0.25f),
                start = center,
                end = p,
                strokeWidth = 1.dp.toPx()
            )
        }

        // 数值多边形（半透明填充 + 主色描边）；数值 0 也给 4% 最小可见点
        val valuePath = Path()
        for (i in 0 until 6) {
            val fraction = (axes[i].second / 100.0).coerceIn(0.04, 1.0).toFloat()
            val p = axisPoint(i, fraction)
            if (i == 0) valuePath.moveTo(p.x, p.y) else valuePath.lineTo(p.x, p.y)
        }
        valuePath.close()
        drawPath(valuePath, color = valueColor.copy(alpha = 0.22f))
        drawPath(valuePath, color = accent, style = Stroke(width = 2.dp.toPx()))
        // 顶点圆点
        for (i in 0 until 6) {
            val fraction = (axes[i].second / 100.0).coerceIn(0.04, 1.0).toFloat()
            val p = axisPoint(i, fraction)
            drawCircle(color = accent, radius = 3.dp.toPx(), center = p)
        }

        // 轴端标签：中文名 + 当前值（1 位小数），位于轴向外延
        for (i in 0 until 6) {
            val label = "${axes[i].first}\n${String.format("%.1f", axes[i].second)}"
            val layoutResult = textMeasurer.measure(
                text = label,
                style = TextStyle(color = labelColor, fontSize = 12.sp, lineHeight = 14.sp)
            )
            val anchor = axisPoint(i, 1.22f)
            // 以锚点为中心绘制文本块
            val topLeft = Offset(
                anchor.x - layoutResult.size.width / 2f,
                anchor.y - layoutResult.size.height / 2f
            )
            drawText(textLayoutResult = layoutResult, topLeft = topLeft)
        }
    }
}
