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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.systempanel.app.data.WealthAccountEntity
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 三桶键 → 中文名 */
private val BUCKETS = listOf(
    "available" to "可支配",
    "locked" to "锁定",
    "investment" to "投资"
)

private fun bucketLabel(bucket: String): String =
    BUCKETS.firstOrNull { it.first == bucket }?.second ?: bucket

/**
 * 财富账户管理页（v0.2 §5 余额制三桶）：
 * 按桶分组列出账户，增删账户；点账户直接修改余额（写调整日志）；底部为调整日志列表。
 */
@Composable
fun WealthScreen(viewModel: MainViewModel) {
    val accounts by viewModel.wealthAccounts.collectAsState()
    val logs by viewModel.wealthLogs.collectAsState()

    var showAdd by remember { mutableStateOf(false) }
    var editAccount by remember { mutableStateOf<WealthAccountEntity?>(null) }
    var deleteAccount by remember { mutableStateOf<WealthAccountEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "财富账户",
                color = PanelTextMain,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = { showAdd = true }) {
                Text("＋添加账户", color = PanelAccent, fontSize = 12.sp)
            }
        }
        Text(
            text = "净资产  ¥${String.format("%.2f", accounts.sumOf { it.balance })}（三桶总和）",
            color = PanelTextMain,
            fontSize = 15.sp
        )

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 按桶分组显示账户
            BUCKETS.forEach { (bucket, label) ->
                val bucketAccounts = accounts.filter { it.bucket == bucket }
                item(key = "bucket_$bucket") {
                    Text(
                        text = "$label  ¥${String.format("%.2f", bucketAccounts.sumOf { it.balance })}",
                        color = PanelTextSub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (bucketAccounts.isEmpty()) {
                    item(key = "bucket_empty_$bucket") {
                        Text(text = "（无账户）", color = PanelTextSub, fontSize = 12.sp)
                    }
                } else {
                    items(bucketAccounts, key = { "acc_${it.id}" }) { account ->
                        AccountCard(
                            account = account,
                            onClick = { editAccount = account },
                            onLongClick = { deleteAccount = account }
                        )
                    }
                }
            }

            // 余额调整日志
            if (logs.isNotEmpty()) {
                item(key = "log_header") {
                    Text(
                        text = "调整日志",
                        color = PanelTextSub,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(logs.take(50), key = { "log_${it.id}" }) { log ->
                    val accountName = accounts.firstOrNull { it.id == log.accountId }?.name ?: "账户#${log.accountId}"
                    val timeFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
                    Column(Modifier.padding(vertical = 2.dp)) {
                        Text(
                            text = "${timeFormat.format(Date(log.createdAt))}  $accountName  " +
                                "¥${String.format("%.2f", log.oldBalance)} → ¥${String.format("%.2f", log.newBalance)}",
                            color = PanelTextMain,
                            fontSize = 12.sp
                        )
                        if (log.note.isNotBlank()) {
                            Text(text = log.note, color = PanelTextSub, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    // 添加账户弹窗
    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var bucket by remember { mutableStateOf("available") }
        var balanceText by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("添加账户") },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("账户名（如 招商银行卡）") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    // 三桶选择（简洁行内单选）
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BUCKETS.forEach { (key, label) ->
                            val selected = bucket == key
                            Text(
                                text = label,
                                color = if (selected) PanelAccent else PanelTextSub,
                                fontSize = 15.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clickable { bucket = key }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = { Text("当前余额") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addWealthAccount(name, bucket, balanceText.toDoubleOrNull() ?: 0.0)
                        showAdd = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text("取消") }
            }
        )
    }

    // 修改余额弹窗（点账户直接进入）
    editAccount?.let { account ->
        var balanceText by remember { mutableStateOf(String.format("%.2f", account.balance)) }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editAccount = null },
            title = { Text("修改「${account.name}」余额") },
            text = {
                Column {
                    Text(
                        text = "当前余额 ¥${String.format("%.2f", account.balance)}",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = { Text("新余额") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选，如 发工资 / 转入理财）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    balanceText.toDoubleOrNull()?.let { v ->
                        viewModel.updateWealthBalance(account.id, v, note)
                    }
                    editAccount = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editAccount = null }) { Text("取消") }
            }
        )
    }

    // 删除账户确认弹窗
    deleteAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { deleteAccount = null },
            title = { Text("删除账户") },
            text = { Text("确认删除「${account.name}」？（调整日志会保留）") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteWealthAccount(account.id)
                    deleteAccount = null
                }) { Text("删除", color = PanelDown) }
            },
            dismissButton = {
                TextButton(onClick = { deleteAccount = null }) { Text("取消") }
            }
        )
    }
}

/** 账户卡片：名称 + 桶标签 + 余额；点击改余额，长按删除 */
@Composable
private fun AccountCard(
    account: WealthAccountEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = account.name,
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = bucketLabel(account.bucket),
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "¥${String.format("%.2f", account.balance)}",
                color = if (account.balance >= 0) PanelTextMain else PanelDown,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            // 删除入口（点击进确认弹窗）
            TextButton(onClick = onLongClick) {
                Text("删", color = PanelDown, fontSize = 12.sp)
            }
        }
    }
}
