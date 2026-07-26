package com.systempanel.app.ui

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.systempanel.app.engine.Targets
import com.systempanel.app.ui.theme.PanelAccent
import com.systempanel.app.ui.theme.PanelTextMain
import com.systempanel.app.ui.theme.PanelTextSub

/**
 * 初始化导入页（v0.2 §6 评估档案）：
 * 大文本框粘贴档案 → AI 解析为各 target 初始值（0-100，保守）+ 每条一句证据
 * → 用户预览确认后覆盖写入（每条写 init 变动记录）。
 */
@Composable
fun InitImportScreen(viewModel: MainViewModel) {
    val attributes by viewModel.attributes.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val preview by viewModel.initPreview.collectAsState()

    var profileText by remember { mutableStateOf("") }
    val attrNames = remember(attributes) { attributes.associate { it.target to it.displayName } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "导入个人评估档案",
            color = PanelTextMain,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "粘贴你的自我评估/测评结果，AI 会保守地映射为各属性初始值（0-100），" +
                "确认后覆盖当前数值。未导入前使用系统种子值。",
            color = PanelTextSub,
            fontSize = 12.sp,
            lineHeight = 18.sp
        )

        // 大文本框粘贴档案
        OutlinedTextField(
            value = profileText,
            onValueChange = { profileText = it },
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            placeholder = { Text("粘贴评估档案全文……") }
        )

        Button(
            onClick = { viewModel.previewInitImport(profileText) },
            enabled = profileText.isNotBlank() && !busy
        ) {
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.height(16.dp).padding(end = 6.dp),
                    strokeWidth = 2.dp
                )
            }
            Text(if (busy) "解析中…" else "导入评估档案（重建初始值）")
        }
    }

    // 预览确认弹窗：列出每条 target 初始值 + 证据
    preview?.let { resp ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissInitImport() },
            title = { Text("确认导入（共 ${resp.values.size} 项）") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    resp.values.forEach { v ->
                        Column(Modifier.padding(vertical = 4.dp)) {
                            Row {
                                Text(
                                    text = attrNames[v.target] ?: v.target,
                                    color = PanelTextMain,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = Targets.fmt(v.value.coerceIn(0.0, 100.0)),
                                    color = PanelTextMain,
                                    fontSize = 12.sp
                                )
                            }
                            if (v.evidence.isNotBlank()) {
                                Text(
                                    text = "证据：${v.evidence}",
                                    color = PanelTextSub,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmInitImport() }) { Text("确认覆盖写入") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissInitImport() }) { Text("取消") }
            }
        )
    }
}
