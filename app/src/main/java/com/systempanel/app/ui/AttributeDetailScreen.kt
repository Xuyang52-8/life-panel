package com.systempanel.app.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.data.AttributeEntity
import com.systempanel.app.data.DeltaRecordEntity
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp
import kotlinx.coroutines.flow.combine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 属性详情页（v0.2 §2/§3）：
 * 子项列表（数值+进度条+今日变动）+ 变动时间线（倒序，涨跌着色+来源标签，点击展开完整理由）。
 * 技能组额外提供"＋添加技能"与手动调整数值入口。
 */
@Composable
fun AttributeDetailScreen(
    viewModel: MainViewModel,
    groupKey: String
) {
    val attributes by viewModel.attributes.collectAsState()
    val subAttrs = attributes.filter { it.groupKey == groupKey }

    // 组内全部 target 的变动时间线合并（倒序）
    val timelineFlow = remember(subAttrs.map { it.target }) {
        val flows = subAttrs.map { viewModel.deltaRecordsFor(it.target) }
        if (flows.isEmpty()) {
            kotlinx.coroutines.flow.flowOf(emptyList<DeltaRecordEntity>())
        } else {
            combine(flows) { arrays ->
                arrays.flatMap { it.toList() }.sortedByDescending { it.createdAt }
            }
        }
    }
    val timeline by timelineFlow.collectAsState(initial = emptyList())

    var showAddSkill by remember { mutableStateOf(false) }
    var adjustTarget by remember { mutableStateOf<AttributeEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 标题行
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = Targets.groupDisplayName(groupKey),
                color = PanelTextMain,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            // 技能为动态列表：技能组提供"＋添加技能"
            if (groupKey == "skill") {
                OutlinedButton(onClick = { showAddSkill = true }) {
                    Text("＋添加技能", color = PanelAccent, fontSize = 12.sp)
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ---- 子项列表：数值 + 进度条 + 今日变动 ----
            items(subAttrs, key = { "attr_${it.target}" }) { attr ->
                SubAttrCard(
                    attr = attr,
                    // 技能组点击可手动调整数值
                    onClick = if (groupKey == "skill") ({ adjustTarget = attr }) else null
                )
            }

            // ---- 变动时间线 ----
            item(key = "timeline_header") {
                Text(
                    text = "变动时间线",
                    color = PanelTextSub,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            if (timeline.isEmpty()) {
                // v0.3 §5：时间线空态提示
                item(key = "timeline_empty") {
                    Text(
                        text = "还没有变动记录，去说点什么吧",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                }
            } else {
                items(timeline, key = { "delta_${it.id}" }) { record ->
                    DeltaRecordRow(record, subAttrs.associate { it.target to it.displayName })
                }
            }
        }
    }

    // 添加技能弹窗
    if (showAddSkill) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSkill = false },
            title = { Text("添加技能") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("技能名（如 吉他 / Rust）") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addSkill(name)
                        showAddSkill = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("创建（初始值 10.0）") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSkill = false }) { Text("取消") }
            }
        )
    }

    // 手动调整技能数值弹窗
    adjustTarget?.let { attr ->
        var valueText by remember { mutableStateOf(Targets.fmt(attr.value)) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adjustTarget = null },
            title = { Text("调整「${attr.displayName}」数值") },
            text = {
                Column {
                    OutlinedTextField(
                        value = valueText,
                        onValueChange = { valueText = it },
                        label = { Text("新数值（0-100）") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    valueText.toDoubleOrNull()?.let { v ->
                        viewModel.adjustSkillValue(attr.target, v, note)
                    }
                    adjustTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { adjustTarget = null }) { Text("取消") }
            }
        )
    }
}

/** 子项卡：名称、4 位小数数值、细进度条、今日变动（涨跌着色）、断档警告 */
@Composable
private fun SubAttrCard(attr: AttributeEntity, onClick: (() -> Unit)?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = { onClick?.invoke() }
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = attr.displayName,
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(96.dp)
                )
                LinearProgressIndicator(
                    progress = { (attr.value / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(4.dp),
                    color = PanelAccent,
                    trackColor = PanelAccent.copy(alpha = 0.15f)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Targets.fmt(attr.value), // 4 位小数
                    color = PanelTextMain,
                    fontSize = 15.sp
                )
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val deltaColor = when {
                    attr.todayDelta > 0 -> PanelUp
                    attr.todayDelta < 0 -> PanelDown
                    else -> PanelTextSub
                }
                val sign = if (attr.todayDelta >= 0) "+" else ""
                Text(
                    text = "今日 $sign${Targets.fmt(attr.todayDelta)}",
                    color = deltaColor,
                    fontSize = 12.sp
                )
                Spacer(Modifier.weight(1f))
                // 断档警告
                if (attr.missedDays == 2) {
                    Text("已冻结2天，明日开始衰减", color = PanelDown, fontSize = 12.sp)
                } else if (attr.missedDays >= 3) {
                    val rate = 0.05 * Math.pow((attr.missedDays - 2).toDouble(), 1.2)
                    Text("衰减中 −${Targets.fmt(rate)}/天", color = PanelDown, fontSize = 12.sp)
                }
            }
        }
    }
}

/** 时间线单条：时间、±变动（涨跌着色）、来源标签、一句话理由；点击展开完整理由 */
@Composable
private fun DeltaRecordRow(record: DeltaRecordEntity, names: Map<String, String>) {
    var expanded by remember { mutableStateOf(false) }
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
    val deltaColor = when {
        record.delta > 0 -> PanelUp
        record.delta < 0 -> PanelDown
        else -> PanelTextSub
    }
    val sign = if (record.delta >= 0) "+" else ""

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
        )
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // v0.3 §5：每条显示"时间·地点·±变动·原因"（地点可空）
                val timePlace = buildString {
                    append(timeFormat.format(Date(record.createdAt)))
                    record.locationName?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                }
                Text(
                    text = timePlace,
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
                Spacer(Modifier.width(8.dp))
                // 来源标签
                Text(
                    text = sourceLabel(record.source),
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = names[record.target] ?: Targets.displayNameOf(record.target),
                    color = PanelTextMain,
                    fontSize = 12.sp
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "$sign${Targets.fmt(record.delta)}",
                    color = deltaColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = record.reason,
                color = PanelTextSub,
                fontSize = 12.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 1
            )
            // 点击展开完整上下文（detailJson）
            if (expanded && record.detailJson.isNotBlank() && record.detailJson != "{}") {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = record.detailJson,
                    color = PanelTextSub.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

/** 来源标记 → 中文标签 */
private fun sourceLabel(source: String): String = when (source) {
    "judge" -> "判定"
    "appeal" -> "申诉"
    "decay" -> "衰减"
    "health" -> "健康"
    "usage" -> "屏幕"
    "init" -> "初始化"
    "manual" -> "手动"
    "system" -> "系统" // v0.3：竞争力指数重算
    else -> source
}
