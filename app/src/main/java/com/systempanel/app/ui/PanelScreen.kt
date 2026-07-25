package com.systempanel.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.data.AttributeEntity
import com.systempanel.app.data.WealthAccountEntity
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp

/**
 * 面板页（v0.2 §2，默认页）：
 * HP 卡片顶部 + 六张主属性卡（折叠：主属性名+总值+今日总变动+最紧急警告，子项不再平铺）
 * + 财富卡（三桶合计）+ 底部中央大椭圆"记一笔"按钮（跳录入页）。
 */
@Composable
fun PanelScreen(
    viewModel: MainViewModel,
    onOpenDetail: (String) -> Unit,   // 点主属性卡 → 属性详情页
    onOpenWealth: () -> Unit,         // 点财富卡 → 账户管理页
    onGoInput: () -> Unit             // "记一笔" → 录入页
) {
    val attributes by viewModel.attributes.collectAsState()
    val hp by viewModel.hp.collectAsState()
    val wealthAccounts by viewModel.wealthAccounts.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp), // 卡片间距 12dp
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HpCard(hp)

        // 六张主属性卡（折叠显示，点击进详情页）
        Targets.GROUPS.forEach { group ->
            val subAttrs = attributes.filter { it.groupKey == group }
            GroupCard(
                groupKey = group,
                subAttrs = subAttrs,
                onClick = { onOpenDetail(group) }
            )
        }

        WealthCard(accounts = wealthAccounts, onClick = onOpenWealth)

        // 底部中央：大椭圆"记一笔"按钮（宽胶囊形、主色、大触感）
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onGoInput,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            shape = RoundedCornerShape(percent = 50), // 椭圆胶囊
            colors = ButtonDefaults.buttonColors(containerColor = PanelAccent)
        ) {
            Text(
                text = "记一笔",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** HP 卡片：红色长条 + 数值；HP<60 时警告边框 + 低迷提示 */
@Composable
private fun HpCard(hp: Double) {
    val lowHp = hp < 60.0
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        // HP<60 时卡片边框为警告色
        border = if (lowHp) BorderStroke(1.dp, PanelDown) else null
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "HP",
                    color = PanelTextSub,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${Targets.fmt(hp)} / 100", // 4 位小数
                    color = PanelTextMain,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(10.dp))
            // 红色 HP 长条
            LinearProgressIndicator(
                progress = { (hp / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = PanelDown,
                trackColor = PanelDown.copy(alpha = 0.2f)
            )
            if (lowHp) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "状态低迷：成长效率 ×0.7",
                    color = PanelDown,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * 主属性卡（v0.2 §2 折叠版）：
 * 只显示 主属性名 + 总值(子项均值,4位小数) + 今日总变动 + 最紧急一条断档警告。子项不再平铺。
 */
@Composable
private fun GroupCard(
    groupKey: String,
    subAttrs: List<AttributeEntity>,
    onClick: () -> Unit
) {
    // 主属性总值 = 子项均值（4 位小数）
    val mean = if (subAttrs.isEmpty()) 0.0 else subAttrs.sumOf { it.value } / subAttrs.size
    // 今日总变动 = 子项 todayDelta 之和
    val todayTotal = subAttrs.sumOf { it.todayDelta }
    // 最紧急一条断档警告：missedDays 最大且 ≥2
    val urgent = subAttrs.filter { it.missedDays >= 2 }.maxByOrNull { it.missedDays }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = Targets.groupDisplayName(groupKey),
                    color = PanelAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                // 今日总变动（涨跌着色）
                val deltaColor = when {
                    todayTotal > 0 -> PanelUp
                    todayTotal < 0 -> PanelDown
                    else -> PanelTextSub
                }
                val sign = if (todayTotal >= 0) "+" else ""
                Text(
                    text = "今日 $sign${Targets.fmt(todayTotal)}",
                    color = deltaColor,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = Targets.fmt(mean), // 总值 = 子项均值，4 位小数
                color = PanelTextMain,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            // 最紧急一条断档警告
            if (urgent != null) {
                Spacer(Modifier.height(6.dp))
                val warnText = if (urgent.missedDays >= 3) {
                    val rate = 0.05 * Math.pow((urgent.missedDays - 2).toDouble(), 1.2)
                    "警告 ${urgent.displayName} 衰减中 −${Targets.fmt(rate)}/天"
                } else {
                    "警告 ${urgent.displayName} 已冻结2天，明日开始衰减"
                }
                Text(text = warnText, color = PanelDown, fontSize = 12.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "查看详情 ›",
                color = PanelTextSub,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}

/** 财富卡（v0.2 §5 余额制）：净资产合计 + 三桶各合计，点击进账户管理页 */
@Composable
private fun WealthCard(accounts: List<WealthAccountEntity>, onClick: () -> Unit) {
    // 三桶合计
    val bucketSum = accounts.groupBy { it.bucket }.mapValues { (_, list) -> list.sumOf { it.balance } }
    val total = accounts.sumOf { it.balance } // 净资产 = 三桶总和

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "财富",
                    color = PanelAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "管理账户 ›",
                    color = PanelTextSub,
                    fontSize = 11.sp
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "净资产  ¥${String.format("%.2f", total)}",
                color = if (total >= 0) PanelTextMain else PanelDown,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            // 三桶分行显示
            listOf("available" to "可支配", "locked" to "锁定", "investment" to "投资").forEach { (bucket, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text = label, color = PanelTextSub, fontSize = 13.sp, modifier = Modifier.width(56.dp))
                    Text(
                        text = "¥${String.format("%.2f", bucketSum[bucket] ?: 0.0)}",
                        color = PanelTextMain,
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(2.dp))
            }
            if (accounts.isEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(text = "暂无账户，点击添加", color = PanelTextSub, fontSize = 12.sp)
            }
        }
    }
}
