package com.systempanel.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.systempanel.app.auto.AutoSync
import com.systempanel.app.location.LocationHelper
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp

/** 小米「受限设置」引导文案（v0.2.1 修4：三项敏感权限卡片底部固定提示块共用） */
private const val RESTRICTED_SETTINGS_HINT =
    "开关灰色/提示'由受限设置控制'？这是小米对非商店安装 App 的限制：" +
        "设置→应用设置→应用管理→人生系统面板→右上角⋮→允许受限设置，然后再回来打开开关。"

/**
 * 权限中心（SPEC_v0.2 §10 新手上路·权限引导页 + SPEC_v0.2.1 修4）：
 * 每项：名称 + 一句人话说明 + 状态检测（绿勾已开/黄色未开）+ 点击按钮跳对应系统页。
 * 使用情况访问/健康数据/无障碍三项底部带「受限设置」图文指引与「打开应用详情页」按钮；
 * Health Connect 不可用（部分国产 ROM 无此组件）时灰色降级，不再显示死按钮。
 * 从系统设置返回后自动刷新状态（onResume）。
 */
@Composable
fun PermissionCenterScreen() {
    val context = LocalContext.current
    val refreshTick = rememberRefreshOnResume() // 回到本页时刷新状态

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "权限中心",
            color = PanelTextMain,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "按顺序把该开的都开了，自动化才能跑起来。",
            color = PanelTextSub,
            fontSize = 12.sp
        )

        // ---- 通知（Android 13+ 运行时申请） ----
        val notifGranted = remember(refreshTick) {
            Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        val notifLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }
        PermissionItem(
            title = "通知",
            desc = "用于后台任务与系统提示，不开也能用但少了提醒。",
            granted = notifGranted,
            buttonText = "去开启"
        ) {
            if (Build.VERSION.SDK_INT >= 33) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // ---- 电池优化白名单 ----
        val batteryGranted = remember(refreshTick) {
            val pm = context.getSystemService(PowerManager::class.java)
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        }
        PermissionItem(
            title = "电池优化白名单",
            desc = "每日零点结算靠它保命，不开会被系统杀后台。",
            granted = batteryGranted,
            buttonText = "加入白名单"
        ) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}")
                    )
                )
            } catch (e: Exception) {
                openAppDetails(context) // 部分 ROM 拒绝直跳，降级到应用详情页
            }
        }

        // ---- 使用情况访问（屏幕使用统计） ----
        val usageGranted = remember(refreshTick) { AutoSync.hasUsageAccess(context) }
        PermissionItem(
            title = "使用情况访问",
            desc = "用于统计短视频/熬夜时长并自动扣分，只读不写。",
            granted = usageGranted,
            buttonText = "去授权",
            restrictedHint = true // v0.2.1 修4：受限设置指引
        ) {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }

        // ---- 健康数据（Health Connect） ----
        // v0.2.1 修4：先检测 SDK 状态，不可用（部分国产 ROM 无 Health Connect）则灰色降级
        val healthSdkAvailable by produceState(initialValue = true, refreshTick) {
            value = try {
                androidx.health.connect.client.HealthConnectClient.getSdkStatus(context) ==
                    androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE
            } catch (e: Exception) {
                false
            }
        }
        val healthGranted by produceState(initialValue = false, refreshTick) {
            value = try {
                AutoSync.healthAvailable(context)
            } catch (e: Exception) {
                false
            }
        }
        // Health Connect 权限申请契约（系统健康应用弹窗，companion 静态方法）
        val healthContract = remember {
            androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()
        }
        val healthLauncher = rememberLauncherForActivityResult(healthContract) { }
        if (healthSdkAvailable) {
            PermissionItem(
                title = "健康数据",
                desc = "读取睡眠/运动/步数（系统 Health Connect），每日自动同步。" +
                    "也可在 Health Connect 应用权限列表中找到本应用手动开启。", // v0.3 §5：文字兜底指引
                granted = healthGranted,
                buttonText = "去授权",
                restrictedHint = true // v0.2.1 修4：受限设置指引
            ) {
                // v0.3 §5：授权跳转三级兜底——PermissionController 合约 → HC 设置页 → 应用详情页
                openHealthConnectPermissionFlow(context) {
                    healthLauncher.launch(AutoSync.HEALTH_PERMISSIONS)
                }
            }
        } else {
            // 降级态：灰色禁用，显示可跳过文案，不再有死按钮
            PermissionItem(
                title = "健康数据",
                desc = "当前系统不支持健康数据同步（部分国产 ROM 无此组件），可跳过。",
                granted = null,
                buttonText = "不可用",
                enabled = false
            ) { }
        }

        // ---- 无障碍（下一版本开放，灰色占位） ----
        PermissionItem(
            title = "无障碍",
            desc = "自动记账(下一版本开放)，现在不用开。",
            granted = null, // 灰色占位，不做状态检测
            buttonText = "查看设置",
            restrictedHint = true // v0.2.1 修4：受限设置指引
        ) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        // ---- 自启动（小米优先，失败降级应用详情页） ----
        PermissionItem(
            title = "自启动",
            desc = "HyperOS（小米）必开：设置→应用设置→授权管理→自启动管理，允许本应用自启动。",
            granted = null, // 系统无标准检测接口，只提供引导
            buttonText = "去设置"
        ) {
            try {
                // 尝试小米自启动管理页
                context.startActivity(
                    Intent().apply {
                        component = ComponentName(
                            "com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity"
                        )
                    }
                )
            } catch (e: Exception) {
                openAppDetails(context) // 非小米 ROM 降级到应用详情页
            }
        }

        // ---- 定位（可选，为念叨模式地点服务） ----
        val locationGranted = remember(refreshTick) { LocationHelper.hasLocationPermission(context) }
        val locationLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { }
        PermissionItem(
            title = "定位（可选）",
            desc = "念叨模式记录想法时顺便记下大概位置（如\"江宁区\"），不开则留空。",
            granted = locationGranted,
            buttonText = "去授权"
        ) {
            locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
}

/**
 * 单项权限行：名称 + 人话说明 + 状态（绿勾已开/黄色未开/灰占位）+ 跳转按钮。
 * @param restrictedHint v0.2.1 修4：卡片底部加可展开的「受限设置」图文指引 + 「打开应用详情页」按钮
 * @param enabled false 时按钮灰显禁用（如 Health Connect 不可用降级态）
 */
@Composable
private fun PermissionItem(
    title: String,
    desc: String,
    granted: Boolean?, // null = 无法检测/灰色占位
    buttonText: String,
    restrictedHint: Boolean = false,
    enabled: Boolean = true,
    onJump: () -> Unit
) {
    val context = LocalContext.current
    var hintOpen by remember { mutableStateOf(false) } // 受限设置指引展开态

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 状态指示：绿勾已开 / 黄色未开 / 灰横线占位
                Text(
                    text = when (granted) {
                        true -> "✓"
                        false -> "!"
                        null -> "—"
                    },
                    color = when (granted) {
                        true -> PanelUp
                        false -> PanelDown
                        null -> PanelTextSub
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 10.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = if (granted == null || !enabled) PanelTextSub else PanelTextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = desc,
                        color = PanelTextSub,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
                OutlinedButton(onClick = onJump, enabled = enabled) {
                    Text(
                        buttonText,
                        color = if (enabled) PanelAccent else PanelTextSub,
                        fontSize = 12.sp
                    )
                }
            }
            // v0.2.1 修4：受限设置图文指引（折叠可展开）+ 打开应用详情页
            if (restrictedHint) {
                Text(
                    text = if (hintOpen) "开关打不开？看受限设置指引 ▲" else "开关打不开？看受限设置指引 ▼",
                    color = PanelAccent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clickable { hintOpen = !hintOpen }
                        .padding(vertical = 6.dp)
                )
                if (hintOpen) {
                    Text(
                        text = RESTRICTED_SETTINGS_HINT,
                        color = PanelTextSub,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                    OutlinedButton(
                        onClick = { openAppDetails(context) },
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Text("打开应用详情页", color = PanelAccent, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

/** 降级：打开本应用详情页 */
private fun openAppDetails(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
    )
}

/**
 * Health Connect 授权跳转三级兜底（v0.3 §5）：
 * 1. PermissionController 合约（系统健康应用弹窗）；
 * 2. 合约失败 → 跳 Health Connect 设置页（ACTION_HEALTH_CONNECT_SETTINGS）；
 * 3. 再失败 → 引导本应用详情页。
 */
private fun openHealthConnectPermissionFlow(context: Context, launchContract: () -> Unit) {
    try {
        launchContract()
        return
    } catch (e: Exception) {
        // 合约失败，继续下一级兜底
    }
    try {
        context.startActivity(
            Intent("androidx.health.connect.client.action.HEALTH_CONNECT_SETTINGS")
        )
        return
    } catch (e: Exception) {
        // HC 设置页也不可用，继续下一级兜底
    }
    try {
        openAppDetails(context)
    } catch (e: Exception) {
        // 应用详情页都打不开时静默（极端 ROM）
    }
}

/** 从系统设置返回本页时自动刷新（返回递增计数，驱动状态重算） */
@Composable
private fun rememberRefreshOnResume(): Int {
    val lifecycleOwner = LocalLifecycleOwner.current
    val tick = remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick.intValue++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return tick.intValue
}
