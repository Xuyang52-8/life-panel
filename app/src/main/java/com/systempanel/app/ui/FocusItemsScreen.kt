package com.systempanel.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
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
import com.systempanel.app.data.FocusItemEntity
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelUp
import com.systempanel.app.ui.theme.PanelTextSub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 当前事项管理页（v0.3 §4）：
 * 进行中事项列表（排序在前）+ 已完成（灰色在后）；长按弹"完成/删除"。
 * 事项主要由 AI 判定契约的 focus 字段维护（add/complete），本页提供手动兜底。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusItemsScreen(viewModel: MainViewModel) {
    val focusItems by viewModel.focusItems.collectAsState()
    var actionTarget by remember { mutableStateOf<FocusItemEntity?>(null) }
    val dateFormat = remember { SimpleDateFormat("MM-dd", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "当前事项",
            color = PanelTextMain,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "说一句\"我开始做某事\"即自动登记，说\"某事完成了\"即自动勾掉；长按可手动完成/删除。",
            color = PanelTextSub,
            fontSize = 12.sp,
            lineHeight = 17.sp
        )

        if (focusItems.isEmpty()) {
            Text(
                text = "还没有当前事项，去说一句你最近在忙什么吧",
                color = PanelTextSub,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 12.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(focusItems, key = { it.id }) { item ->
                    val active = item.status == "active"
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { },
                                onLongClick = { actionTarget = item } // 长按手动完成/删除
                            ),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(
                                alpha = if (active) 1f else 0.5f
                            )
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (active) "○" else "●",
                                color = if (active) PanelUp else PanelTextSub,
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.padding(start = 10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.text,
                                    color = if (active) PanelTextMain else PanelTextSub,
                                    fontSize = 15.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    text = if (active) {
                                        "开始于 ${dateFormat.format(Date(item.createdAt))}"
                                    } else {
                                        "已完成 ${dateFormat.format(Date(item.updatedAt))}"
                                    },
                                    color = PanelTextSub,
                                    fontSize = 12.sp
                                )
                            }
                            if (!active) {
                                Text(text = "已完成", color = PanelTextSub, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // 长按操作弹窗：完成 / 删除
    actionTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text(item.text) },
            text = { Text("要对这个事项做什么？") },
            confirmButton = {
                if (item.status == "active") {
                    TextButton(onClick = {
                        viewModel.completeFocusItem(item.id)
                        actionTarget = null
                    }) { Text("标记完成", color = PanelAccent) }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.deleteFocusItem(item.id)
                    actionTarget = null
                }) { Text("删除", color = PanelDown) }
            }
        )
    }
}
