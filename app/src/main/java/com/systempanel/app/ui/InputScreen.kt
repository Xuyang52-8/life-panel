package com.systempanel.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.systempanel.app.data.ActionLogEntity
import com.systempanel.app.data.MediaEntity
import com.systempanel.app.data.MediaFileStore
import com.systempanel.app.engine.StatEngine
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelDown
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub
import com.systempanel.app.ui.theme.PanelUp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 录入页（SPEC §6.3 + v0.2 §4 统一入口 AI 分流）：
 * 大输入框为主（用户用键盘自带语音），麦克风为缩小的次要入口保留；
 * 行动与念叨统一从这里进，AI 判定 route 分流（action/thought/mixed）。
 * 下方为今日日志列表（含申诉入口）。
 */
@Composable
fun InputScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val logs by viewModel.todayLogs.collectAsState()
    val apiKey by viewModel.apiKey.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val attributes by viewModel.attributes.collectAsState()
    val skillSuggestion by viewModel.pendingSkillSuggestion.collectAsState()
    // target → 中文名（含动态技能）
    val attrNames = remember(attributes) { attributes.associate { it.target to it.displayName } }

    var inputText by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var appealTarget by remember { mutableStateOf<ActionLogEntity?>(null) }

    // v0.3.1 §2：图片附件——Photo Picker 多选（无需权限），最多 3 张，提交时复制入私有目录
    var imageUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MediaFileStore.MAX_IMAGES_PER_ENTRY)
    ) { uris -> if (uris.isNotEmpty()) imageUris = uris.take(MediaFileStore.MAX_IMAGES_PER_ENTRY) }

    // 日志 id → 图片附件（今日日志缩略图展示）
    val allMedia by viewModel.allMedia.collectAsState()
    val mediaByLog = remember(allMedia) {
        allMedia.filter { it.ownerType == MediaEntity.OWNER_ACTION_LOG }.groupBy { it.ownerId }
    }

    // 语音识别器（中文 zh-CN）
    val speechRecognizer = remember {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    // 识别回调：结果追加到输入框
    DisposableEffect(speechRecognizer) {
        val listener = object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    inputText = if (inputText.isBlank()) text else "$inputText，$text"
                }
                listening = false
            }

            override fun onError(error: Int) {
                listening = false
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
        speechRecognizer?.setRecognitionListener(listener)
        onDispose { speechRecognizer?.destroy() }
    }

    // 开始一次中文语音识别
    fun startListening() {
        val recognizer = speechRecognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN") // 中文识别
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        recognizer.startListening(intent)
        listening = true
    }

    // RECORD_AUDIO 权限动态申请：授权后开始识别，拒绝则降级为纯文字
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening()
        // 拒绝时不做任何事，界面保持纯文字录入（降级）
    }

    fun onMicClick() {
        if (listening) {
            speechRecognizer?.stopListening()
            listening = false
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startListening() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 未配置 API key 时的引导提示
        if (apiKey.isBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = PanelDown.copy(alpha = 0.15f))) {
                Text(
                    text = "未配置 DeepSeek API Key，判定不可用（可存草稿）。请到「设置」页填写。",
                    color = PanelDown,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // 大输入框（行动与念叨统一入口）
        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            placeholder = { Text("记录行为或念叨想法：锻炼、学习、熬夜、吐槽、计划……AI 自动分流") }
        )

        // v0.3.1 §2：图片按钮（系统相册多选 ≤3 张）+ 已选缩略图（点 × 移除）
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = {
                    pickImages.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !busy
            ) {
                Text("🖼 图片（最多3张）", fontSize = 12.sp)
            }
            Spacer(Modifier.padding(start = 10.dp))
            imageUris.forEach { uri ->
                Box {
                    AsyncImage(
                        model = uri,
                        contentDescription = "已选图片",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Text(
                        text = "×",
                        color = PanelDown,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clickable { imageUris = imageUris - uri }
                            .padding(2.dp)
                    )
                }
                Spacer(Modifier.padding(start = 6.dp))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 提交按钮（AI 分流：行动判定 / 想法集；v0.3.1 文案"动作+收益"）
            Button(
                onClick = {
                    viewModel.submitEntry(inputText, imageUris)
                    if (apiKey.isNotBlank()) {
                        inputText = ""
                        imageUris = emptyList() // 已提交的图片选择一并清空
                    }
                },
                enabled = inputText.isNotBlank() && !busy
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.height(18.dp).padding(end = 6.dp),
                        strokeWidth = 2.dp
                    )
                }
                Text(if (busy) "判定中…" else "提交判定（AI 即刻评分）")
            }
            // 麦克风按钮（次要入口，语音识别不可用或权限被拒时降级为纯文字）
            OutlinedButton(onClick = { onMicClick() }, enabled = speechRecognizer != null) {
                Text(if (listening) "■" else "🎙", fontSize = 12.sp)
            }
            if (listening) {
                Text("聆听中…", color = PanelUp, fontSize = 12.sp)
            }
        }

        // 今日日志列表
        Text(
            text = "今日日志",
            color = PanelTextSub,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(logs, key = { it.id }) { log ->
                LogCard(
                    log = log,
                    attrNames = attrNames,
                    media = mediaByLog[log.id] ?: emptyList(), // v0.3.1 §2：条目图片缩略图
                    onAppeal = { appealTarget = log },
                    onRetry = { viewModel.retryJudge(log.id) } // v0.2.1 修3：pending 点按重试
                )
            }
        }
    }

    // AI 建议新技能确认弹窗（v0.2 §1：suggestSkill 需用户确认后才创建）
    skillSuggestion?.let { suggestion ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissSkillSuggestion() },
            title = { Text("发现新技能？") },
            text = {
                Text(
                    text = "AI 建议创建技能「${suggestion.name}」\n${suggestion.reason}",
                    fontSize = 12.sp,
                    color = PanelTextSub
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.acceptSkillSuggestion() }) {
                    Text("创建（初始值 10.0）")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSkillSuggestion() }) { Text("忽略") }
            }
        )
    }

    // 申诉弹窗
    appealTarget?.let { log ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { appealTarget = null },
            title = { Text("申诉（终审）") },
            text = {
                Column {
                    Text(
                        text = "对「${log.rawText.take(30)}」的判定有异议？输入理由：",
                        fontSize = 12.sp,
                        color = PanelTextSub
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("申诉理由") }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.appeal(log.id, reason)
                        appealTarget = null
                    },
                    enabled = reason.isNotBlank()
                ) { Text("提交申诉") }
            },
            dismissButton = {
                TextButton(onClick = { appealTarget = null }) { Text("取消") }
            }
        )
    }
}

/** 单条日志卡片：原文、图片缩略图、各 target 变动、旁白、申诉按钮；pending（判定失败）整卡可点按重试 */
@Composable
private fun LogCard(
    log: ActionLogEntity,
    attrNames: Map<String, String>,
    media: List<MediaEntity>,
    onAppeal: () -> Unit,
    onRetry: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.US) }
    val pending = log.judgeStatus == "pending" // v0.2.1 修3：判定失败待重试

    Card(
        modifier = Modifier
            .fillMaxWidth()
            // pending 日志整卡可点按重试判定
            .then(if (pending) Modifier.clickable(onClick = onRetry) else Modifier),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = timeFormat.format(Date(log.createdAt)),
                    color = PanelTextSub,
                    fontSize = 12.sp
                )
                Spacer(Modifier.weight(1f))
                // 判定失败标记（点击本条即可重试）
                if (pending) {
                    Text("判定失败 · 点按重试", color = PanelDown, fontSize = 12.sp)
                }
                // 已申诉标记
                if (log.appealed == 1) {
                    Text("已终审", color = PanelTextSub, fontSize = 12.sp)
                    Spacer(Modifier.weight(0.05f))
                }
                // 草稿/失败（未判定）不显示申诉按钮
                if (log.judgmentsJson.isNotBlank() && !pending) {
                    TextButton(onClick = onAppeal) {
                        Text("申诉", color = PanelAccent, fontSize = 12.sp)
                    }
                }
            }
            // 录入原文
            Text(text = log.rawText, color = PanelTextMain, fontSize = 15.sp)

            // v0.3.1 §2：图片附件缩略图横排（点击看大图，可双指缩放）
            if (media.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                MediaThumbnailRow(media)
            }

            // 各 target 变动（涨跌着色）
            val detail = remember(log.appliedDeltasJson) {
                StatEngine.parseAppliedDetail(log.appliedDeltasJson)
            }
            if (detail != null && (detail.deltas.isNotEmpty() || detail.hpDelta != 0.0)) {
                Spacer(Modifier.height(6.dp))
                // 逐项着色：涨绿跌红
                val colored = androidx.compose.ui.text.buildAnnotatedString {
                    detail.deltas.forEach { d ->
                        withStyle(androidx.compose.ui.text.SpanStyle(color = if (d.delta >= 0) PanelUp else PanelDown)) {
                            append("${attrNames[d.target] ?: d.target} ${if (d.delta >= 0) "+" else ""}${Targets.fmt(d.delta)}   ")
                        }
                    }
                    if (detail.hpDelta != 0.0) {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = if (detail.hpDelta >= 0) PanelUp else PanelDown)) {
                            append("HP ${if (detail.hpDelta >= 0) "+" else ""}${Targets.fmt(detail.hpDelta)}")
                        }
                    }
                }
                Text(text = colored, fontSize = 12.sp)
            }

            // AI 旁白
            if (log.comment.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(text = log.comment, color = PanelTextSub, fontSize = 12.sp)
            }
        }
    }
}
