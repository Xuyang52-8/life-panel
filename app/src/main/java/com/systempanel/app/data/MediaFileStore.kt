package com.systempanel.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 图片附件文件仓库（v0.3.1 §2）：
 * Photo Picker 选中的图片复制到 App 私有目录 files/media/（UUID 文件名，无需任何权限），
 * 图片纯本地存档展示，不上传 AI；删除条目时级联删除对应文件。
 */
object MediaFileStore {

    /** 单次录入最多可选图片数 */
    const val MAX_IMAGES_PER_ENTRY = 3

    /** 私有图片目录（files/media/，不存在则创建） */
    private fun mediaDir(context: Context): File =
        File(context.filesDir, "media").apply { mkdirs() }

    /**
     * 把若干相册 Uri 复制进私有目录，返回新文件绝对路径列表（最多 MAX_IMAGES_PER_ENTRY 张）。
     * 读取失败/超量的条目静默跳过（IO 线程执行）。
     */
    suspend fun importImages(context: Context, uris: List<Uri>): List<String> =
        withContext(Dispatchers.IO) {
            uris.take(MAX_IMAGES_PER_ENTRY).mapNotNull { uri ->
                try {
                    // 按内容类型猜扩展名，猜不到用 jpg
                    val ext = when (context.contentResolver.getType(uri)) {
                        "image/png" -> "png"
                        "image/webp" -> "webp"
                        "image/gif" -> "gif"
                        else -> "jpg"
                    }
                    val dest = File(mediaDir(context), "${UUID.randomUUID()}.$ext")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    } ?: return@mapNotNull null
                    dest.absolutePath
                } catch (e: Exception) {
                    null // 单张失败不影响其它图片
                }
            }
        }

    /** 删除一组图片文件（级联删除用；不存在的文件静默跳过） */
    suspend fun deleteFiles(paths: List<String>) = withContext(Dispatchers.IO) {
        paths.forEach { path ->
            try {
                File(path).delete()
            } catch (e: Exception) {
                // 单个文件删除失败不影响其它文件
            }
        }
    }
}
