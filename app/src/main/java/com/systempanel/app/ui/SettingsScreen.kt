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
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp

/**
 * 设置页（v0.2.1）：
 * 顶部「权限中心」入口 + DeepSeek API Key（含「测试连接」按钮，修2）+
 * 模型名输入 + 「高级」折叠的 Base URL（修1）+ 主题三选一（§7）+
 * 「导入个人评估档案」入口（§6）+「重新查看新手指引」（修5）+ 关于（版本 0.2.1）。
 */
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenPermissions: () -> Unit,  // 权限中心（§10）
    onOpenInitImport: () -> Unit    // 初始化导入（§6）
) {
    val savedKey by viewModel.apiKey.collectAsState()
    val savedModel by viewModel.apiModel.collectAsState()
    val savedBaseUrl by viewModel.apiBaseUrl.collectAsState()
    val themeKey by viewModel.themeKey.collectAsState()
    val connTest by viewModel.connTest.collectAsState()
    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf("") }
    var baseUrlInput by remember { mutableStateOf("") }
    var advancedOpen by remember { mutableStateOf(false) } // 「高级」折叠
    var detailOpen by remember { mutableStateOf(false) }   // 测试失败"查看详情"折叠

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

        // DeepSeek API Key + 测试连接（v0.2.1 修2）
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "DeepSeek API Key",
                    color = PanelTextMain,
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
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            viewModel.saveApiKey(keyInput)
                            keyInput = ""
                        },
                        enabled = keyInput.isNotBlank()
                    ) { Text("保存") }
                    // 测试连接（修2：最小请求，模型问题会先自动容错再报结果）
                    Button(
                        onClick = {
                            detailOpen = false
                            viewModel.testConnection()
                        },
                        enabled = savedKey.isNotBlank() && connTest?.running != true
                    ) { Text(if (connTest?.running == true) "测试中…" else "测试连接（1秒验证Key）") }
                }
                // 测试结果：成功绿勾 / 失败人话主文案 + 可展开"查看详情"
                connTest?.takeIf { !it.running }?.let { result ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = (if (result.success) "✓ " else "✗ ") + result.message,
                        color = if (result.success) PanelUp else PanelDown,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    if (!result.success && result.detail.isNotBlank()) {
                        Text(
                            text = if (detailOpen) "收起详情 ▲" else "查看详情 ▼",
                            color = PanelTextMain,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clickable { detailOpen = !detailOpen }
                                .padding(vertical = 4.dp)
                        )
                        if (detailOpen) {
                            Text(
                                text = result.detail,
                                color = PanelTextSub,
                                fontSize = 12.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // 模型名（v0.2.1 修1：默认 deepseek-v4-flash，400 容错会自动改写）
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("模型（当前：$savedModel）") },
                    placeholder = { Text(SettingsStore.DEFAULT_API_MODEL) },
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.saveApiModel(modelInput)
                            modelInput = ""
                        },
                        enabled = modelInput.isNotBlank()
                    ) { Text("保存模型") }
                    Text(
                        text = "留空则沿用当前；一般无需修改",
                        color = PanelTextSub,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                // 「高级」折叠：Base URL（修1）
                Text(
                    text = if (advancedOpen) "高级 ▲" else "高级 ▼",
                    color = PanelTextMain,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { advancedOpen = !advancedOpen }
                        .padding(vertical = 4.dp)
                )
                if (advancedOpen) {
                    OutlinedTextField(
                        value = baseUrlInput,
                        onValueChange = { baseUrlInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Base URL（当前：$savedBaseUrl）") },
                        placeholder = { Text(SettingsStore.DEFAULT_API_BASE_URL) },
                        singleLine = true
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            viewModel.saveApiBaseUrl(baseUrlInput)
                            baseUrlInput = ""
                        },
                        enabled = baseUrlInput.isNotBlank()
                    ) { Text("保存 Base URL") }
                }
            }
        }

        // 主题三选一（§7：全 App 即时切换）
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "主题",
                    color = PanelTextMain,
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

        // 重新查看新手指引（v0.2.1 修5）
        EntryCard(
            title = "重新查看新手指引",
            desc = "三步向导：填 API Key、开权限、说第一句话。",
            onClick = { viewModel.reopenOnboarding() }
        )

        // 关于
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = "关于",
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text("人生系统面板", color = PanelTextMain, fontSize = 15.sp)
                Text("版本号 0.3.1", color = PanelTextSub, fontSize = 12.sp)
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
                    color = PanelTextMain,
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
