package com.systempanel.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import com.systempanel.app.data.DailyReportEntity
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 简报页（SPEC §6.4）：
 * 今日简报卡片（无则显示"生成今日简报"按钮）+ 历史简报列表（日期倒序，点击展开全文）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(viewModel: MainViewModel) {
    val reports by viewModel.reports.collectAsState()
    val busy by viewModel.busy.collectAsState()
    // v0.3.1 §1.2：下拉刷新（列表重载）
    val refreshing by viewModel.reportRefreshing.collectAsState()

    val todayStr = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
    val todayReport = reports.firstOrNull { it.date == todayStr }
    val history = reports.filter { it.date != todayStr }

    // 下拉刷新：触发简报列表重载（v0.3.1 §1.2）
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { viewModel.refreshReports() },
        modifier = Modifier.fillMaxSize()
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 今日简报卡片
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "今日简报 · $todayStr",
                    color = PanelTextMain,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                if (todayReport != null) {
                    Text(
                        text = todayReport.content,
                        color = PanelTextMain,
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    // 允许重新生成（覆盖当日）
                    Button(onClick = { viewModel.generateTodayReport() }, enabled = !busy) {
                        Text(if (busy) "生成中…" else "重新生成")
                    }
                } else {
                    Text(
                        text = "今日简报尚未生成。",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { viewModel.generateTodayReport() }, enabled = !busy) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.height(16.dp).padding(end = 6.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        // v0.3.1 §1.5：文案"动作+收益"
                        Text(if (busy) "生成中…" else "生成今日简报（看今日涨跌）")
                    }
                }
            }
        }

        // 历史简报列表（日期倒序，点击展开全文）
        if (history.isNotEmpty()) {
            Text(
                text = "历史简报",
                color = PanelTextSub,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, key = { it.date }) { report ->
                    HistoryReportCard(report)
                }
            }
        }
    }
    } // PullToRefreshBox
}

/** 历史简报卡片：默认折叠（显示前 2 行），点击展开全文 */
@Composable
private fun HistoryReportCard(report: DailyReportEntity) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                text = report.date,
                color = PanelTextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = report.content,
                color = PanelTextMain,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                maxLines = if (expanded) Int.MAX_VALUE else 2
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (expanded) "收起" else "展开全文",
                color = PanelTextSub,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}
