package com.systempanel.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.systempanel.app.ui.AttributeDetailScreen
import com.systempanel.app.ui.InitImportScreen
import com.systempanel.app.ui.InputScreen
import com.systempanel.app.ui.MainViewModel
import com.systempanel.app.ui.OnboardingDialog
import com.systempanel.app.ui.PanelScreen
import com.systempanel.app.ui.PermissionCenterScreen
import com.systempanel.app.ui.ReportScreen
import com.systempanel.app.ui.SettingsScreen
import com.systempanel.app.ui.ThoughtsScreen
import com.systempanel.app.ui.WealthScreen
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelCard
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.SystemPanelTheme
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 主 Activity（singleTask）：
 * 底部 5 个 Tab（面板/录入/想法/简报/设置，v0.2 §12），简单状态切换；
 * 覆盖页（属性详情/财富账户/权限中心/初始化导入）用状态叠加，返回键可退出；
 * 处理 Widget 跳转 extra 定位到指定 Tab；主题随 DataStore 即时切换。
 */
class MainActivity : ComponentActivity() {

    companion object {
        /** Widget 跳转携带的 extra：目标 Tab */
        const val EXTRA_TARGET_TAB = "extra_target_tab"
        const val TAB_PANEL = "panel"
        const val TAB_INPUT = "input"
        const val TAB_THOUGHT = "thought"
        const val TAB_REPORT = "report"
        const val TAB_SETTINGS = "settings"

        // Tab 顺序与索引（v0.2：面板/录入/想法/简报/设置）
        private val TABS = listOf(TAB_PANEL, TAB_INPUT, TAB_THOUGHT, TAB_REPORT, TAB_SETTINGS)
        private val TAB_LABELS = listOf("面板", "录入", "想法", "简报", "设置")
    }

    // Widget/外部跳转请求的 Tab（onNewIntent 时更新）
    private val tabRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            val viewModel: MainViewModel = viewModel()
            val themeKey by viewModel.themeKey.collectAsState()
            SystemPanelTheme(themeKey = themeKey) {
                MainScaffold(viewModel = viewModel, tabRequest = tabRequest)
            }
        }
    }

    // singleTask：已存在实例被再次启动（如点击 Widget）时回调
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** 解析跳转 extra，定位到目标 Tab */
    private fun handleIntent(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA_TARGET_TAB)
        if (target in TABS) {
            tabRequest.value = target
        }
    }
}

/** 覆盖页类型（叠加在主 Tab 之上） */
private sealed class Overlay {
    data class AttrDetail(val groupKey: String) : Overlay() // 属性详情页
    object Wealth : Overlay()                               // 财富账户管理页
    object Permissions : Overlay()                          // 权限中心
    object InitImport : Overlay()                           // 初始化导入
}

/** 主界面骨架：底部导航 + 5 个 Tab 内容 + 覆盖页 + 全局提示 Snackbar */
@Composable
private fun MainScaffold(viewModel: MainViewModel, tabRequest: MutableStateFlow<String?>) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val requested by tabRequest.collectAsState()
    val message by viewModel.message.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    // v0.2.1 修5：首启一次的新手引导（任何一步完成/跳过后不再弹出）
    val onboardingDone by viewModel.onboardingDone.collectAsState()

    // 响应 Widget 跳转请求
    LaunchedEffect(requested) {
        requested?.let { tab ->
            val index = listOf("panel", "input", "thought", "report", "settings").indexOf(tab)
            if (index >= 0) {
                overlay = null // 跳 Tab 时收起覆盖页
                selectedTab = index
            }
            tabRequest.value = null
        }
    }

    // 全局提示消息
    LaunchedEffect(message) {
        message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    // 覆盖页打开时，返回键先退出覆盖页
    BackHandler(enabled = overlay != null) {
        overlay = null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = PanelCard) {
                val tabs = listOf("panel", "input", "thought", "report", "settings")
                val labels = listOf("面板", "录入", "想法", "简报", "设置")
                tabs.forEachIndexed { index, _ ->
                    NavigationBarItem(
                        selected = selectedTab == index && overlay == null,
                        onClick = {
                            overlay = null
                            selectedTab = index
                        },
                        icon = { Text(text = labels[index]) }, // 简洁文字导航
                        label = null,
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PanelAccent,
                            unselectedIconColor = PanelTextSub,
                            indicatorColor = PanelAccent.copy(alpha = 0.15f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        // 内容区应用 Scaffold 内边距，避免被底部导航遮挡
        Box(Modifier.padding(innerPadding)) {
            when (val current = overlay) {
                // —— 覆盖页 ——
                is Overlay.AttrDetail -> AttributeDetailScreen(viewModel, current.groupKey)
                Overlay.Wealth -> WealthScreen(viewModel)
                Overlay.Permissions -> PermissionCenterScreen()
                Overlay.InitImport -> InitImportScreen(viewModel)
                // —— 主 Tab ——
                null -> when (selectedTab) {
                    0 -> PanelScreen(
                        viewModel = viewModel,
                        onOpenDetail = { group -> overlay = Overlay.AttrDetail(group) },
                        onOpenWealth = { overlay = Overlay.Wealth },
                        onGoInput = { selectedTab = 1 } // "记一笔" → 录入页
                    )
                    1 -> InputScreen(viewModel)      // 录入（统一入口）
                    2 -> ThoughtsScreen(viewModel)   // 想法（v0.2 新增）
                    3 -> ReportScreen(viewModel)     // 简报
                    else -> SettingsScreen(
                        viewModel = viewModel,
                        onOpenPermissions = { overlay = Overlay.Permissions },
                        onOpenInitImport = { overlay = Overlay.InitImport }
                    )
                }
            }
            // 新手引导三步向导（首启一次；设置页"重新查看新手指引"会重置标记再次弹出）
            if (!onboardingDone) {
                OnboardingDialog(viewModel)
            }
        }
    }
}
