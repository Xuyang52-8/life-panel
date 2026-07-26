package com.systempanel.app.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.data.ScarcityReportEntity
import com.systempanel.app.data.TitleEntity
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "我的"页（v0.3 §2/§3/§1.3）：
 * 收纳原底部导航入口（想法/简报/财富/设置，图标+名称列表）；
 * 稀缺性指数卡片（月度 AI 评估）；
 * 称号墙（已解锁亮色 / 未解锁灰色）；
 * 当前事项管理入口。
 */
@Composable
fun MeScreen(
    viewModel: MainViewModel,
    onOpenThoughts: () -> Unit,   // 想法页
    onOpenReport: () -> Unit,     // 简报页
    onOpenWealth: () -> Unit,     // 财富页
    onOpenSettings: () -> Unit,   // 设置页
    onOpenFocusItems: () -> Unit  // 当前事项管理页
) {
    val titles by viewModel.titles.collectAsState()
    val scarcity by viewModel.scarcity.collectAsState()
    val focusItems by viewModel.focusItems.collectAsState()
    val busy by viewModel.busy.collectAsState()

    val activeFocusCount = focusItems.count { it.status == "active" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "我的",
            color = PanelTextMain,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        // ---- 稀缺性指数卡片（v0.3 §1.3，月度 AI 评估） ----
        ScarcityCard(
            report = scarcity,
            cooldownDays = viewModel.scarcityCooldownDays(scarcity),
            evaluating = busy,
            onEvaluate = { viewModel.evaluateScarcity() }
        )

        // ---- 称号墙（v0.3 §3：已解锁亮色 / 未解锁灰色） ----
        TitleWallCard(titles)

        // ---- 当前事项入口（v0.3 §4） ----
        EntryCard(
            icon = "◎",
            name = "当前事项",
            desc = if (activeFocusCount > 0) "$activeFocusCount 项进行中" else "说一句你最近在忙什么",
            onClick = onOpenFocusItems
        )

        // ---- 收纳入口（原底部导航四页，图标+名称） ----
        EntryCard(icon = "✎", name = "想法", desc = "碎碎念与想法周报", onClick = onOpenThoughts)
        EntryCard(icon = "☰", name = "简报", desc = "每日 AI 日报", onClick = onOpenReport)
        EntryCard(icon = "¥", name = "财富", desc = "余额制三桶账户", onClick = onOpenWealth)
        EntryCard(icon = "⚙", name = "设置", desc = "API / 主题 / 权限 / 导入", onClick = onOpenSettings)

        Spacer(Modifier.height(8.dp))
    }
}

/** 稀缺性指数卡片：分数(4位小数) + AI 一句评语 + 评估日期 + 重新评估按钮（<25天置灰） */
@Composable
private fun ScarcityCard(
    report: ScarcityReportEntity?,
    cooldownDays: Int,
    evaluating: Boolean,
    onEvaluate: () -> Unit
) {
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "稀缺性指数",
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                if (cooldownDays > 0) {
                    // 距上次 <25 天：按钮置灰并提示下次可评估日期
                    val nextDate = dateFormat.format(
                        Date((report?.evaluatedAt ?: 0L) + 25L * 24 * 3600 * 1000)
                    )
                    Text(
                        text = "下次可评估：$nextDate",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                } else {
                    OutlinedButton(onClick = onEvaluate, enabled = !evaluating) {
                        Text(
                            text = if (report == null) "开始评估" else "重新评估",
                            color = PanelAccent,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (report == null) {
                Text(
                    text = "每月一次的 AI 组合稀缺度评估，尚未评估过",
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = Targets.fmt(report.score), // 0-100，4 位小数
                        color = PanelTextMain,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "/ 100",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                }
                if (report.comment.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = report.comment,
                        color = PanelTextMain,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "评估日期：${dateFormat.format(Date(report.evaluatedAt))}",
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
            }
        }
    }
}

/** 称号墙卡片：8 个称号两行排布，已解锁亮色 / 未解锁灰色 + 条件描述 */
@Composable
private fun TitleWallCard(titles: List<TitleEntity>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp)) {
            val unlockedCount = titles.count { it.unlockedAt != null }
            Text(
                text = "称号墙（$unlockedCount / ${titles.size}）",
                color = PanelTextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            // 两列排布
            titles.chunked(2).forEach { rowTitles ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowTitles.forEach { title ->
                        val unlocked = title.unlockedAt != null
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp)
                        ) {
                            Text(
                                text = "【${title.name}】",
                                // 已解锁亮色 / 未解锁灰色
                                color = if (unlocked) PanelUp else PanelTextSub.copy(alpha = 0.6f),
                                fontSize = 15.sp,
                                fontWeight = if (unlocked) FontWeight.Bold else FontWeight.Normal
                            )
                            Text(
                                text = title.conditionDesc,
                                color = PanelTextSub.copy(alpha = if (unlocked) 1f else 0.6f),
                                fontSize = 12.sp
                            )
                        }
                    }
                    // 奇数个称号时补齐空列
                    if (rowTitles.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 收纳入口行：图标 + 名称 + 一句描述 + 右侧箭头 */
@Composable
private fun EntryCard(icon: String, name: String, desc: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = icon, color = PanelTextSub, fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = desc, color = PanelTextSub, fontSize = 12.sp)
            }
            Text(text = "›", color = PanelTextSub, fontSize = 15.sp)
        }
    }
}
