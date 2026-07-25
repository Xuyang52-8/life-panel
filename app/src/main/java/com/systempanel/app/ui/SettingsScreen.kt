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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.data.SettingsStore
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub

/**
 * 设置页（v0.2）：
 * 顶部「权限中心」入口 + DeepSeek API Key + 主题三选一（§7）+
 * 「导入个人评估档案」入口（§6）+ 关于（版本 0.2.0）。
 */
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenPermissions: () -> Unit,  // 权限中心（§10）
    onOpenInitImport: () -> Unit    // 初始化导入（§6）
) {
    val savedKey by viewModel.apiKey.collectAsState()
    val themeKey by viewModel.themeKey.collectAsState()
    var keyInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 顶部入口：权限中心（§10 新手上路·权限引导页）
        EntryCard(
            title = "权限中心",
            desc = "通知 / 电池白名单 / 使用情况访问 / 健康数据 / 自启动 / 定位，一站式引导。",
            onClick = onOpenPermissions
        )

        // DeepSeek API Key
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "DeepSeek API Key",
                    color = PanelAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (savedKey.isBlank()) "未配置（判定与简报不可用，可存草稿）" else "已配置（可重新填写覆盖）",
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                // 密码样式输入
                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("sk-...") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.saveApiKey(keyInput)
                        keyInput = ""
                    },
                    enabled = keyInput.isNotBlank()
                ) { Text("保存") }
            }
        }

        // 主题三选一（§7：全 App 即时切换）
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "主题",
                    color = PanelAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf(
                        SettingsStore.THEME_NIGHT to "暗夜",
                        SettingsStore.THEME_QING to "玄青",
                        SettingsStore.THEME_PAPER to "宣纸"
                    ).forEach { (key, label) ->
                        val selected = themeKey == key
                        Text(
                            text = label,
                            color = if (selected) PanelAccent else PanelTextSub,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .clickable { viewModel.setTheme(key) }
                                .padding(vertical = 6.dp, horizontal = 8.dp)
                        )
                    }
                }
            }
        }

        // 初始化导入入口（§6 评估档案）
        EntryCard(
            title = "导入个人评估档案",
            desc = "粘贴自我评估/测评结果，AI 保守映射为各属性初始值，确认后覆盖写入。",
            onClick = onOpenInitImport
        )

        // 关于
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "关于",
                    color = PanelAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text("人生系统面板", color = PanelTextMain, fontSize = 14.sp)
                Text("版本号 0.2.0", color = PanelTextSub, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

/** 设置页入口卡片：标题 + 说明 + 点击跳转 */
@Composable
private fun EntryCard(title: String, desc: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PanelAccent,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(text = desc, color = PanelTextSub, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Text(text = "›", color = PanelTextSub, fontSize = 20.sp)
        }
    }
}
