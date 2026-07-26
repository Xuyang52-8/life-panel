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
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.engine.MetaCalc
import com.systempanel.app.engine.StatEngine
import com.systempanel.app.engine.Targets
import kotlinx.coroutines.flow.first

/**
 * 桌面小组件（Glance，4x4/4x5 可缩放，v0.3 §4 改版）：
 * 上行：LV 徽章 + 竞争力指数 + HP 条；
 * 中区：当前事项列表（最多 3 条 active，超出显示"+N"，空则提示"说一句你最近在忙什么"）；
 * 下行：一条最紧急断档警告 + 右侧大圆钮"记"（点击跳录入页）。
 * 判定后/事项变动后由 updateAll 刷新。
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

        // 竞争力指数 + 等级（v0.3 §1，与 App 内同一套公式）
        val competitiveness = MetaCalc.competitiveness(attrs)
        val totalExp = db.deltaRecordDao().observeTotalExp().first()
        val level = MetaCalc.levelInfo(totalExp).level

        // 当前事项（最多显示 3 条 active，超出显示 +N）
        val activeFocus = db.focusItemDao().getActive()
        val shownFocus = activeFocus.take(3)
        val extraFocus = (activeFocus.size - shownFocus.size).coerceAtLeast(0)

        // 最紧急的一条断档警告：missedDays 最大且 ≥2 的 target
        val urgent = attrs.filter { it.missedDays >= 2 }.maxByOrNull { it.missedDays }
        val engine = StatEngine(db, SettingsStore(context))

        // 大圆钮"记"：点击打开 App 录入页
        val inputIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_TARGET_TAB, MainActivity.TAB_INPUT)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .appWidgetBackground()
                    .background(BG)
                    .cornerRadius(12.dp)
                    .padding(12.dp)
            ) {
                // ---- 上行：LV 徽章 + 竞争力指数 + HP ----
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // LV 徽章（主色圆角块）
                    Box(
                        modifier = GlanceModifier
                            .background(ACCENT)
                            .cornerRadius(8.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "LV.$level",
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    Column {
                        Text(
                            text = "竞争力",
                            style = TextStyle(color = ColorProvider(TEXT_SUB), fontSize = 10.sp)
                        )
                        Text(
                            text = Targets.fmt(competitiveness),
                            style = TextStyle(
                                color = ColorProvider(TEXT_MAIN),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    // HP 数值（红）
                    Text(
                        text = "HP ${Targets.fmt(hp)}",
                        style = TextStyle(
                            color = ColorProvider(DOWN),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                // HP 条（Glance 无进度条控件，用色块近似）
                Row(modifier = GlanceModifier.fillMaxWidth().height(5.dp)) {
                    if (hp > 0.5) {
                        Box(
                            GlanceModifier.defaultWeight().fillMaxSize()
                                .background(DOWN).cornerRadius(2.dp)
                        ) {}
                    }
                }

                Spacer(GlanceModifier.height(10.dp))

                // ---- 中区：当前事项列表 ----
                Text(
                    text = "当前事项",
                    style = TextStyle(color = ColorProvider(TEXT_SUB), fontSize = 11.sp)
                )
                Spacer(GlanceModifier.height(4.dp))
                if (shownFocus.isEmpty()) {
                    Text(
                        text = "说一句你最近在忙什么",
                        style = TextStyle(color = ColorProvider(TEXT_SUB), fontSize = 12.sp)
                    )
                } else {
                    shownFocus.forEach { item ->
                        Row(
                            modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "○",
                                style = TextStyle(color = ColorProvider(ACCENT), fontSize = 11.sp)
                            )
                            Spacer(GlanceModifier.width(6.dp))
                            Text(
                                text = item.text,
                                style = TextStyle(color = ColorProvider(TEXT_MAIN), fontSize = 12.sp),
                                maxLines = 1
                            )
                        }
                    }
                    if (extraFocus > 0) {
                        Text(
                            text = "+$extraFocus",
                            style = TextStyle(color = ColorProvider(TEXT_SUB), fontSize = 11.sp)
                        )
                    }
                }

                Spacer(GlanceModifier.defaultWeight())

                // ---- 下行：最紧急断档警告 + 右侧大圆钮"记" ----
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (urgent != null) {
                        val warnText = if (urgent.missedDays >= 3) {
                            "警告 ${urgent.displayName} 衰减中 −${
                                Targets.fmt(engine.currentDecayRate(urgent.missedDays))
                            }/天"
                        } else {
                            "警告 ${urgent.displayName} 已冻结2天"
                        }
                        Text(
                            text = warnText,
                            style = TextStyle(color = ColorProvider(DOWN), fontSize = 11.sp),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight()
                        )
                    } else {
                        Spacer(GlanceModifier.defaultWeight())
                    }
                    Spacer(GlanceModifier.width(8.dp))
                    // 大圆钮"记"（点击跳录入页）
                    Box(
                        modifier = GlanceModifier
                            .width(44.dp)
                            .height(44.dp)
                            .background(ACCENT)
                            .cornerRadius(22.dp)
                            .clickable(actionStartActivity(inputIntent)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "记",
                            style = TextStyle(
                                color = ColorProvider(Color.White),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }
        }
    }
}

/** Widget 接收器（Manifest 注册，meta-data 指向 panel_widget_info.xml） */
class PanelWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PanelWidget()
}
