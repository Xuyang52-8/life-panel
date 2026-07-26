package com.systempanel.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.systempanel.app.data.MediaEntity
import com.systempanel.app.data.ThoughtEntity
import com.systempanel.app.data.WeeklyReportEntity
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 想法 Tab（v0.2 §4 念叨模式 + v0.3.1 军规/图片）：
 * 顶部"生成本周想法周报（看穿自己）"按钮 + 「时间流｜相册」切换；
 * 时间流：左滑删除（撤销 Snackbar，级联删图片文件）+ 图片缩略图；
 * 相册：全部图片 3 列网格，点击看大图及所属条目。
 */
@Composable
fun ThoughtsScreen(viewModel: MainViewModel) {
    val thoughts by viewModel.thoughts.collectAsState()
    val weeklyReports by viewModel.weeklyReports.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val busy by viewModel.busy.collectAsState()

    var albumMode by remember { mutableStateOf(false) } // false=时间流 true=相册
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 想法 id → 图片附件（时间流条目缩略图）
    val mediaByThought = remember(allMedia) {
        allMedia.filter { it.ownerType == MediaEntity.OWNER_THOUGHT }.groupBy { it.ownerId }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 顶部：生成本周想法周报（v0.3.1 文案"动作+收益"）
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
                Text(if (busy) "生成中…" else "生成本周想法周报（看穿自己）")
            }

            // 「时间流｜相册」切换（v0.3.1 §2）
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    text = "时间流",
                    color = if (!albumMode) PanelAccent else PanelTextSub,
                    fontSize = 15.sp,
                    fontWeight = if (!albumMode) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clickable { albumMode = false }
                )
                Text(
                    text = "相册",
                    color = if (albumMode) PanelAccent else PanelTextSub,
                    fontSize = 15.sp,
                    fontWeight = if (albumMode) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clickable { albumMode = true }
                )
            }

            if (albumMode) {
                // ---- 相册：全部图片 3 列网格 ----
                MediaAlbumGrid(allMedia, thoughts)
            } else {
                // ---- 时间流：周报历史 + 想法列表（左滑删除） ----
                ThoughtStream(
                    thoughts = thoughts,
                    weeklyReports = weeklyReports,
                    mediaByThought = mediaByThought,
                    onDelete = { thought ->
                        // 左滑删除：先删 DB（图片文件暂留），Snackbar 撤销窗口内可恢复
                        viewModel.deleteThought(thought)
                        scope.launch {
                            val result = snackbarHostState.showSnackbar(
                                message = "已删除该想法",
                                actionLabel = "撤销",
                                duration = androidx.compose.material3.SnackbarDuration.Short
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                viewModel.undoDeleteThought()
                            } else {
                                viewModel.purgePendingDeletion() // 超时：级联删除图片文件
                            }
                        }
                    }
                )
            }
        }

        // 撤销 Snackbar 宿主（本页自有，不与全局提示冲突）
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/** 想法时间流：周报历史 + 想法列表（每项左滑删除） */
@Composable
private fun ThoughtStream(
    thoughts: List<ThoughtEntity>,
    weeklyReports: List<WeeklyReportEntity>,
    mediaByThought: Map<Long, List<MediaEntity>>,
    onDelete: (ThoughtEntity) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 周报区（本周 + 历史，点击展开）
        if (weeklyReports.isNotEmpty()) {
            item(key = "weekly_header") {
                Text(
                    text = "想法周报",
                    color = PanelTextSub,
                    fontSize = 15.sp,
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
                fontSize = 15.sp,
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
                SwipeDeleteThoughtItem(
                    thought = thought,
                    media = mediaByThought[thought.id] ?: emptyList(),
                    onDelete = { onDelete(thought) }
                )
            }
        }
    }
}

/** 单条想法（左滑删除，v0.3.1 §1.2）：滑出红色"删除"底，松手即删并弹撤销 Snackbar */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeDeleteThoughtItem(
    thought: ThoughtEntity,
    media: List<MediaEntity>,
    onDelete: () -> Unit
) {
    // 只允许左滑（EndToStart）触发删除
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { it == SwipeToDismissBoxValue.EndToStart }
    )
    // 滑到删除位：触发删除并把滑动状态归位（行随列表刷新消失；撤销时重新出现）
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onDelete()
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false, // 仅左滑
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(PanelDown.copy(alpha = 0.25f)),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = "删除",
                    color = PanelDown,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 20.dp)
                )
            }
        }
    ) {
        ThoughtCard(thought, media)
    }
}

/** 相册网格（v3.1 §2）：全部图片 3 列，点击看大图及所属条目 */
@Composable
private fun MediaAlbumGrid(
    allMedia: List<MediaEntity>,
    thoughts: List<ThoughtEntity>
) {
    if (allMedia.isEmpty()) {
        Text(
            text = "还没有图片。去「录入」页点「图片」按钮，从相册选图随录入一起保存。",
            color = PanelTextSub,
            fontSize = 12.sp
        )
        return
    }
    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
    var viewing by remember { mutableStateOf<MediaEntity?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(allMedia, key = { it.id }) { item ->
            AsyncImage(
                model = File(item.filePath),
                contentDescription = "相册图片",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewing = item }
            )
        }
    }

    // 大图 + 所属条目说明（想法带原文摘要；行动日志注明来源）
    viewing?.let { item ->
        val caption = buildString {
            append(
                when (item.ownerType) {
                    MediaEntity.OWNER_THOUGHT -> "来自想法"
                    else -> "来自行动日志"
                }
            )
            append(" · ").append(timeFormat.format(Date(item.createdAt)))
            if (item.ownerType == MediaEntity.OWNER_THOUGHT) {
                thoughts.firstOrNull { it.id == item.ownerId }?.let { t ->
                    append("\n").append(t.text.take(30))
                }
            }
        }
        FullImageDialog(
            imagePath = item.filePath,
            caption = caption,
            onDismiss = { viewing = null }
        )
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

/** 单条想法：时间 + 地点（可空）+ 内容 + 图片缩略图（可空）+ 临时标签（可空） */
@Composable
private fun ThoughtCard(thought: ThoughtEntity, media: List<MediaEntity>) {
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
                    fontSize = 12.sp
                )
                // 可选地点（授权定位时才有）
                if (!thought.locationName.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "📍${thought.locationName}",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                // AI 周报回填的临时标签
                if (!thought.clusterLabel.isNullOrBlank()) {
                    Text(
                        text = thought.clusterLabel ?: "",
                        color = PanelTextSub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = thought.text,
                color = PanelTextMain,
                fontSize = 15.sp
            )
            // v0.3.1 §2：图片附件缩略图横排（点击看大图，可双指缩放）
            if (media.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                MediaThumbnailRow(media)
            }
        }
    }
}
