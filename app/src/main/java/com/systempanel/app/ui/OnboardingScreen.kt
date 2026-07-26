package com.systempanel.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp

/**
 * 新手引导（SPEC_v0.2.1 修5）：首启一次的全屏三步向导。
 * 1. 欢迎 + 填 API Key（内嵌测试连接按钮，可跳过）
 * 2. 权限速览（电池白名单/使用情况访问/通知，各带跳转按钮 + 受限设置提示，可跳过）
 * 3. "说第一句话试试"（直接提交判定，成功显示结果，失败按人话提示，可跳过）
 * 任何一步点"完成/跳过"都标记 onboardingDone，之后不再弹出；设置页可重看。
 */
@Composable
fun OnboardingDialog(viewModel: MainViewModel) {
    var step by remember { mutableIntStateOf(0) }

    /** 任何一步"完成/跳过"的统一出口：标记完成，向导关闭（onboardingDone 变 true 后不再组合） */
    fun finish() {
        viewModel.completeOnboarding()
    }

    Dialog(
        onDismissRequest = { finish() }, // 点外部/返回键视同跳过
        properties = DialogProperties(usePlatformDefaultWidth = false) // 全屏
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 步骤指示
                Text(
                    text = "新手指引 · 第 ${step + 1} / 3 步",
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
                when (step) {
                    0 -> OnboardingStepApiKey(viewModel, onNext = { step = 1 }, onSkip = { finish() })
                    1 -> OnboardingStepPermissions(onNext = { step = 2 }, onSkip = { finish() })
                    else -> OnboardingStepFirstEntry(viewModel, onDone = { finish() })
                }
            }
        }
    }
}

/** 第一步：欢迎 + 填 API Key（内嵌测试连接按钮，可跳过） */
@Composable
private fun OnboardingStepApiKey(
    viewModel: MainViewModel,
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    val savedKey by viewModel.apiKey.collectAsState()
    val connTest by viewModel.connTest.collectAsState()
    var keyInput by remember { mutableStateOf("") }

    Text(
        text = "欢迎来到人生系统面板",
        color = PanelTextMain,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "把你的日常行为变成可量化的属性。一切从一枚 DeepSeek API Key 开始" +
            "（到 platform.deepseek.com 免费申请，API 无需梯子）。",
        color = PanelTextSub,
        fontSize = 12.sp,
        lineHeight = 19.sp
    )
    OutlinedTextField(
        value = keyInput,
        onValueChange = { keyInput = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("DeepSeek API Key（sk-...）") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = {
                viewModel.saveApiKey(keyInput)
                keyInput = ""
            },
            enabled = keyInput.isNotBlank()
        ) { Text("保存") }
        // 内嵌测试连接按钮（修2 同款最小请求）
        OutlinedButton(
            onClick = { viewModel.testConnection() },
            enabled = savedKey.isNotBlank() && connTest?.running != true
        ) { Text(if (connTest?.running == true) "测试中…" else "测试连接") }
    }
    // 测试结果展示（成功绿勾 / 失败人话原因）
    connTest?.takeIf { !it.running }?.let { result ->
        Text(
            text = (if (result.success) "✓ " else "✗ ") + result.message,
            color = if (result.success) PanelUp else PanelDown,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
    if (savedKey.isNotBlank()) {
        Text("✓ API Key 已保存", color = PanelUp, fontSize = 12.sp)
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onNext) { Text("下一步") }
        TextButton(onClick = onSkip) { Text("跳过", color = PanelTextSub) }
    }
}

/** 第二步：权限速览（电池白名单/使用情况访问/通知，各带跳转按钮 + 受限设置提示，可跳过） */
@Composable
private fun OnboardingStepPermissions(
    onNext: () -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    // 通知权限（Android 13+ 运行时申请）
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    Text(
        text = "把该开的权限开了",
        color = PanelTextMain,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "三条最关键：电池白名单保命、使用情况访问自动扣分、通知提醒。之后可在「设置 → 权限中心」补开。",
        color = PanelTextSub,
        fontSize = 12.sp,
        lineHeight = 19.sp
    )

    // 电池优化白名单
    OnboardingPermissionRow(
        title = "电池优化白名单",
        desc = "每日零点结算靠它保命，不开会被系统杀后台。"
    ) {
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
            )
        } catch (e: Exception) {
            openAppDetailsPage(context) // 部分 ROM 拒绝直跳，降级应用详情页
        }
    }

    // 使用情况访问
    OnboardingPermissionRow(
        title = "使用情况访问",
        desc = "统计短视频/熬夜时长并自动扣分，只读不写。"
    ) {
        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    // 通知
    OnboardingPermissionRow(
        title = "通知",
        desc = "后台任务与系统提示（Android 13+ 弹窗申请）。"
    ) {
        if (Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // 受限设置提示（小米 HyperOS 拦截侧载 App 的敏感权限）
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = "开关灰色/提示'由受限设置控制'？这是小米对非商店安装 App 的限制：" +
                    "设置→应用设置→应用管理→人生系统面板→右上角⋮→允许受限设置，然后再回来打开开关。",
                color = PanelTextSub,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
            OutlinedButton(
                onClick = { openAppDetailsPage(context) },
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("打开应用详情页", color = PanelAccent, fontSize = 12.sp)
            }
        }
    }

    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onNext) { Text("下一步") }
        TextButton(onClick = onSkip) { Text("跳过", color = PanelTextSub) }
    }
}

/** 第三步："说第一句话试试"（直接提交判定，成功显示结果，失败按人话提示，可跳过/完成） */
@Composable
private fun OnboardingStepFirstEntry(
    viewModel: MainViewModel,
    onDone: () -> Unit
) {
    val busy by viewModel.busy.collectAsState()
    var input by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf<String?>(null) }
    var resultOk by remember { mutableStateOf(false) }

    Text(
        text = "说第一句话试试",
        color = PanelTextMain,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold
    )
    Text(
        text = "比如：\"今天跑步 5 公里，晚上看了一小时书\"。AI 会自动判定属性变动。",
        color = PanelTextSub,
        fontSize = 12.sp,
        lineHeight = 19.sp
    )
    OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp),
        placeholder = { Text("记录一件今天做的事…") }
    )
    Button(
        onClick = {
            viewModel.tryFirstEntry(input) { ok, msg ->
                resultOk = ok
                resultText = msg
            }
        },
        enabled = input.isNotBlank() && !busy
    ) { Text(if (busy) "判定中…" else "提交判定") }
    // 判定结果：成功显示旁白，失败按修1人话提示（内容已防丢保存）
    resultText?.let { msg ->
        Text(
            text = (if (resultOk) "✓ " else "✗ ") + msg,
            color = if (resultOk) PanelUp else PanelDown,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onDone) { Text("完成") }
        TextButton(onClick = onDone) { Text("跳过", color = PanelTextSub) }
    }
}

/** 向导第二步的单条权限行：标题 + 说明 + 跳转按钮 */
@Composable
private fun OnboardingPermissionRow(
    title: String,
    desc: String,
    onJump: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PanelTextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = desc, color = PanelTextSub, fontSize = 12.sp, lineHeight = 17.sp)
            }
            OutlinedButton(onClick = onJump) {
                Text("去开启", color = PanelAccent, fontSize = 12.sp)
            }
        }
    }
}

/** 打开本应用详情页（受限设置入口在其中：右上角⋮→允许受限设置） */
private fun openAppDetailsPage(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
    )
}
