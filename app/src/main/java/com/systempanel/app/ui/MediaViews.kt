package com.systempanel.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.systempanel.app.data.MediaEntity
import com.systempanel.app.ui.theme.PanelTextSub
import java.io.File

/**
 * 图片附件 UI 组件（v0.3.1 §2）：
 * MediaThumbnailRow 条目内缩略图横排（点击看大图）；
 * FullImageDialog 全屏大图（双指缩放 + 拖拽平移，点空白/关闭退出）。
 * 图片为 App 私有目录本地文件，不上传 AI。
 */

/** 条目内图片缩略图横排（56dp 方图，点击看大图） */
@Composable
fun MediaThumbnailRow(media: List<MediaEntity>, modifier: Modifier = Modifier) {
    if (media.isEmpty()) return
    var viewing by remember { mutableStateOf<MediaEntity?>(null) }
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        media.forEach { item ->
            AsyncImage(
                model = File(item.filePath),
                contentDescription = "图片附件",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { viewing = item }
            )
        }
    }
    viewing?.let { FullImageDialog(imagePath = it.filePath, onDismiss = { viewing = null }) }
}

/** 全屏大图查看：双指缩放（1x–5x）+ 拖拽平移；底部可选说明行（所属条目信息） */
@Composable
fun FullImageDialog(
    imagePath: String,
    caption: String? = null,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false) // 全屏
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background.copy(alpha = 0.95f)
        ) {
            Box(Modifier.fillMaxSize()) {
                var scale by remember { mutableFloatStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                AsyncImage(
                    model = File(imagePath),
                    contentDescription = "大图查看",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        // 双指缩放 + 拖拽平移
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 5f)
                                offset = if (scale > 1f) offset + pan else Offset.Zero
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                        // 单击图片外区域关闭由下方关闭按钮/返回键承担
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (!caption.isNullOrBlank()) {
                        Text(
                            text = caption,
                            color = PanelTextSub,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    TextButton(onClick = onDismiss) {
                        Text("关闭", fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
