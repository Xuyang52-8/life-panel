package com.systempanel.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.systempanel.app.ui.AttributeDetailScreen
import com.systempanel.app.ui.DingBannerHost
import com.systempanel.app.ui.FocusItemsScreen
import com.systempanel.app.ui.InitImportScreen
import com.systempanel.app.ui.InputScreen
import com.systempanel.app.ui.MainViewModel
import com.systempanel.app.ui.MeScreen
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
 * 主 Activity（singleTask，v0.3 §2 首屏重构）：
 * 底部导航从 5 个砍为 3 个：面板｜中央大圆钮"记忆笔"（直径 72dp，跳录入页）｜我的；
 * "想法/简报/财富/设置"收进"我的"页，以覆盖页形式打开（返回键可退出）；
 * "叮！"即时反馈横幅置顶于内容区；主题随 DataStore 即时切换。
 */
class MainActivity : ComponentActivity() {

    companion object {
        /** Widget 跳转携带的 extra：目标 Tab */
        const val EXTRA_TARGET_TAB = "extra_target_tab"
        const val TAB_PANEL = "panel"
        const val TAB_INPUT = "input" // 录入以覆盖页形式打开
        const val TAB_ME = "me"

        // 可跳转目标（Widget/外部跳转白名单）
        private val TABS = listOf(TAB_PANEL, TAB_INPUT, TAB_ME)
    }

    // Widget/外部跳转请求（onNewIntent 时更新）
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

    /** 解析跳转 extra，定位到目标 Tab/覆盖页 */
    private fun handleIntent(intent: Intent?) {
        val target = intent?.getStringExtra(EXTRA_TARGET_TAB)
        if (target in TABS) {
            tabRequest.value = target
        }
    }
}

/** 覆盖页类型（叠加在主 Tab 之上，返回键可退出） */
private sealed class Overlay {
    data class AttrDetail(val groupKey: String) : Overlay() // 属性详情页
    object Input : Overlay()                                // 录入页（记忆笔大圆钮打开）
    object Thoughts : Overlay()                             // 想法页（"我的"收纳）
    object Report : Overlay()                               // 简报页（"我的"收纳）
    object Wealth : Overlay()                               // 财富账户管理页（"我的"收纳）
    object Settings : Overlay()                             // 设置页（"我的"收纳）
    object Permissions : Overlay()                          // 权限中心
    object InitImport : Overlay()                           // 初始化导入
    object FocusItems : Overlay()                           // 当前事项管理页（v0.3 §4）
}

/** 主界面骨架：底部 3 口导航 + 覆盖页 + "叮！"横幅 + 全局提示 Snackbar */
@Composable
private fun MainScaffold(viewModel: MainViewModel, tabRequest: MutableStateFlow<String?>) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0=面板 1=我的
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val requested by tabRequest.collectAsState()
    val message by viewModel.message.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    // v0.2.1 修5：首启一次的新手引导（任何一步完成/跳过后不再弹出）
    val onboardingDone by viewModel.onboardingDone.collectAsState()

    // 响应 Widget 跳转请求
    LaunchedEffect(requested) {
        requested?.let { tab ->
            when (tab) {
                MainActivity.TAB_INPUT -> overlay = Overlay.Input // 录入改为覆盖页
                MainActivity.TAB_ME -> {
                    overlay = null
                    selectedTab = 1
                }
                else -> {
                    overlay = null
                    selectedTab = 0
                }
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
            // 底部 3 口导航：面板｜中央大圆钮"记忆笔"｜我的（v0.3 §2）
            Box(modifier = Modifier.fillMaxWidth().height(84.dp)) {
                // 导航条本体（64dp，置底）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .align(Alignment.BottomCenter)
                        .background(PanelCard)
                ) {
                    BottomNavItem(
                        label = "面板",
                        selected = selectedTab == 0 && overlay == null,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            overlay = null
                            selectedTab = 0
                        }
                    )
                    // 中央占位（大圆钮悬浮其上）
                    Spacer(Modifier.weight(1f))
                    BottomNavItem(
                        label = "我的",
                        selected = selectedTab == 1 && overlay == null,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            overlay = null
                            selectedTab = 1
                        }
                    )
                }
                // 中央大圆钮"记忆笔"（直径 72dp，主色，点击跳录入页）
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(72.dp),
                    shape = CircleShape,
                    color = PanelAccent,
                    shadowElevation = 8.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { overlay = Overlay.Input },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "记",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        // 内容区应用 Scaffold 内边距，避免被底部导航遮挡
        Box(Modifier.padding(innerPadding)) {
            when (val current = overlay) {
                // —— 覆盖页 ——
                is Overlay.AttrDetail -> AttributeDetailScreen(viewModel, current.groupKey)
                Overlay.Input -> InputScreen(viewModel) // 录入（记忆笔大圆钮打开）
                Overlay.Thoughts -> ThoughtsScreen(viewModel)
                Overlay.Report -> ReportScreen(viewModel)
                Overlay.Wealth -> WealthScreen(viewModel)
                Overlay.Settings -> SettingsScreen(
                    viewModel = viewModel,
                    onOpenPermissions = { overlay = Overlay.Permissions },
                    onOpenInitImport = { overlay = Overlay.InitImport }
                )
                Overlay.Permissions -> PermissionCenterScreen()
                Overlay.InitImport -> InitImportScreen(viewModel)
                Overlay.FocusItems -> FocusItemsScreen(viewModel)
                // —— 主 Tab ——
                null -> when (selectedTab) {
                    0 -> PanelScreen(
                        viewModel = viewModel,
                        onOpenDetail = { group -> overlay = Overlay.AttrDetail(group) }
                    )
                    else -> MeScreen(
                        viewModel = viewModel,
                        onOpenThoughts = { overlay = Overlay.Thoughts },
                        onOpenReport = { overlay = Overlay.Report },
                        onOpenWealth = { overlay = Overlay.Wealth },
                        onOpenSettings = { overlay = Overlay.Settings },
                        onOpenFocusItems = { overlay = Overlay.FocusItems }
                    )
                }
            }
            // "叮！"即时反馈横幅（v0.3 §3：顶部滑出，最多 3 条，3 秒自动消失）
            DingBannerHost(modifier = Modifier.align(Alignment.TopCenter))
            // 新手引导三步向导（首启一次；设置页"重新查看新手指引"会重置标记再次弹出）
            if (!onboardingDone) {
                OnboardingDialog(viewModel)
            }
        }
    }
}

/** 底部导航文字项（面板/我的） */
@Composable
private fun BottomNavItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) PanelAccent else PanelTextSub,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
