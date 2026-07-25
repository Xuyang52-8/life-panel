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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.systempanel.app.data.ThoughtEntity
import com.systempanel.app.data.WeeklyReportEntity
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 想法 Tab（v0.2 §4 念叨模式）：
 * 时间流列表（时间+地点+内容+临时标签）+ 顶部"生成本周想法周报"按钮 + 周报历史（可翻）。
 */
@Composable
fun ThoughtsScreen(viewModel: MainViewModel) {
    val thoughts by viewModel.thoughts.collectAsState()
    val weeklyReports by viewModel.weeklyReports.collectAsState()
    val busy by viewModel.busy.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部：生成本周想法周报
        Button(
            onClick = { viewModel.generateWeeklyReport() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.height(16.dp).padding(end = 6.dp),
                    strokeWidth = 2.dp
                )
            }
            Text(if (busy) "生成中…" else "生成本周想法周报")
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 周报区（本周 + 历史，点击展开）
            if (weeklyReports.isNotEmpty()) {
                item(key = "weekly_header") {
                    Text(
                        text = "想法周报",
                        color = PanelTextSub,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(weeklyReports, key = { "weekly_${it.weekStartDate}" }) { report ->
                    WeeklyReportCard(report)
                }
            }

            // 想法时间流
            item(key = "stream_header") {
                Text(
                    text = "想法时间流（共 ${thoughts.size} 条）",
                    color = PanelTextSub,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (thoughts.isEmpty()) {
                item(key = "stream_empty") {
                    Text(
                        text = "还没有想法。去「录入」页念叨几句，AI 会自动分流到这里。",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                }
            } else {
                items(thoughts, key = { it.id }) { thought ->
                    ThoughtCard(thought)
                }
            }
        }
    }
}

/** 周报卡片：默认折叠（前 2 行），点击展开全文（历史可翻） */
@Composable
private fun WeeklyReportCard(report: WeeklyReportEntity) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = "本周周报 · ${report.weekStartDate} 起",
                color = PanelAccent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = report.content,
                color = PanelTextMain,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 2
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (expanded) "收起" else "展开全文",
                color = PanelTextSub,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}

/** 单条想法：时间 + 地点（可空）+ 内容 + 临时标签（可空） */
@Composable
private fun ThoughtCard(thought: ThoughtEntity) {
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = timeFormat.format(Date(thought.createdAt)),
                    color = PanelTextSub,
                    fontSize = 11.sp
                )
                // 可选地点（授权定位时才有）
                if (!thought.locationName.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "📍${thought.locationName}",
                        color = PanelTextSub,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                // AI 周报回填的临时标签
                if (!thought.clusterLabel.isNullOrBlank()) {
                    Text(
                        text = thought.clusterLabel ?: "",
                        color = PanelAccent,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = thought.text,
                color = PanelTextMain,
                fontSize = 14.sp
            )
        }
    }
}
