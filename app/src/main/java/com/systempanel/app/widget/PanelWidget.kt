package com.systempanel.app.widget

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.MainActivity
import com.systempanel.app.data.PanelDatabase
import com.systempanel.app.engine.Targets

/**
 * 桌面小组件（Glance，4x4 可缩放，v0.2 §11 适配）：
 * HP 条+数值、六大主属性总值（子项均值，4位小数）、今日总变动、
 * 最紧急断档警告、"＋录入"按钮（点击打开 App 录入页）。
 */
class PanelWidget : GlanceAppWidget() {

    companion object {
        // 配色与 App 内一致（SPEC §6.1）
        private val BG = Color(0xFF171C24)
        private val TEXT_MAIN = Color(0xFFD8DEE4)
        private val TEXT_SUB = Color(0xFF7A8494)
        private val ACCENT = Color(0xFF4E7CA1)
        private val UP = Color(0xFF5B8C5A)
        private val DOWN = Color(0xFFB5462F)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // 读取数据库快照
        val db = PanelDatabase.get(context)
        val attrs = db.attributeDao().getAll()
        val hp = db.hpDao().get()?.value ?: Targets.INITIAL_HP

        // 六大主属性各自总值（子项均值）
        val mainMeans = Targets.GROUPS.map { group ->
            val values = attrs.filter { it.groupKey == group }.map { it.value }
            group to (if (values.isEmpty()) 0.0 else values.sum() / values.size)
        }
        // 今日总变动 = 全部 target 的 todayDelta 之和
        val todayTotal = attrs.sumOf { it.todayDelta }
        // 最紧急的一条断档警告：missedDays 最大且 ≥2 的 target
        val urgent = attrs.filter { it.missedDays >= 2 }.maxByOrNull { it.missedDays }
        val engine = com.systempanel.app.engine.StatEngine(
            db, com.systempanel.app.data.SettingsStore(context)
        )

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .appWidgetBackground()
                    .background(BG)
                    .cornerRadius(12.dp)
                    .padding(12.dp)
            ) {
                // 标题行 + 录入按钮
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "人生系统",
                        style = TextStyle(
                            color = ColorProvider(TEXT_MAIN),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Spacer(GlanceModifier.defaultWeight())
                    // "＋录入"按钮：点击打开 App 并定位到录入 Tab
                    val intent = Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_TARGET_TAB, MainActivity.TAB_INPUT)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    Box(
                        modifier = GlanceModifier
                            .background(ACCENT)
                            .cornerRadius(8.dp)
                            .clickable(actionStartActivity(intent))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "＋录入",
                            style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp)
                        )
                    }
                }

                Spacer(GlanceModifier.height(8.dp))

                // HP 条 + 数值
                Text(
                    text = "HP  ${Targets.fmt(hp)} / 100",
                    style = TextStyle(color = ColorProvider(DOWN), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(4.dp))
                // 简易 HP 条：按百分比拼接色块（Glance 无进度条控件）
                Row(modifier = GlanceModifier.fillMaxWidth().height(6.dp)) {
                    if (hp > 0.5) {
                        Box(GlanceModifier.defaultWeight().fillMaxSize().background(DOWN).cornerRadius(3.dp)) {}
                    }
                }

                Spacer(GlanceModifier.height(8.dp))

                // 六大主属性总值（子项均值，4 位小数）
                mainMeans.forEach { (group, mean) ->
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = Targets.groupDisplayName(group),
                            style = TextStyle(color = ColorProvider(TEXT_SUB), fontSize = 12.sp)
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        Text(
                            text = Targets.fmt(mean),
                            style = TextStyle(color = ColorProvider(TEXT_MAIN), fontSize = 12.sp)
                        )
                    }
                }

                Spacer(GlanceModifier.height(6.dp))

                // 今日总变动（涨跌着色）
                val totalColor = if (todayTotal >= 0) UP else DOWN
                val totalSign = if (todayTotal >= 0) "+" else ""
                Text(
                    text = "今日变动  $totalSign${Targets.fmt(todayTotal)}",
                    style = TextStyle(color = ColorProvider(totalColor), fontSize = 12.sp)
                )

                // 最紧急断档警告
                if (urgent != null) {
                    Spacer(GlanceModifier.height(4.dp))
                    val warnText = if (urgent.missedDays >= 3) {
                        "警告 ${urgent.displayName} 衰减中 −${
                            Targets.fmt(engine.currentDecayRate(urgent.missedDays))
                        }/天"
                    } else {
                        "警告 ${urgent.displayName} 已冻结2天，明日开始衰减"
                    }
                    Text(
                        text = warnText,
                        style = TextStyle(color = ColorProvider(DOWN), fontSize = 11.sp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** Widget 接收器（Manifest 注册，meta-data 指向 panel_widget_info.xml） */
class PanelWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PanelWidget()
}
