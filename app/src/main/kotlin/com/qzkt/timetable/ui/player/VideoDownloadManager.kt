package com.qzkt.timetable.ui.player

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 已下载视频的清单：查询 / 删除。
 *
 * 下载落盘由 [VideoDownloadStore] 负责，这里只做「回头看」：
 * Android 10+ 从 MediaStore 查 `Movies/qzkt/`，旧版本直接列应用外部目录。
 *
 * 注意 MediaStore 的删除需要用户确认（API 30+ 的 RecoverableSecurityException），
 * 所以 [delete] 走 `ContentResolver.delete`，失败时把异常抛给调用方，
 * 由界面提示「系统不允许删除，请到相册里操作」—— 而不是悄悄失败。
 */
class VideoDownloadManager(private val context: Context) {

    data class Item(
        val name: String,
        val sizeBytes: Long,
        /** 删除时用；旧版本是文件绝对路径。 */
        val uri: String,
        val location: String,
        /** 修改时间（毫秒），用于排序。 */
        val modifiedAt: Long,
    ) {
        val readableSize: String get() = formatVideoSize(sizeBytes)
    }

    /** 列出全部已下载视频，最新的在前。 */
    suspend fun list(): List<Item> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listFromMediaStore() else listFromFile()
    }

    private fun listFromMediaStore(): List<Item> {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
        )
        // 只查我们自己的目录，别看整个相册
        val selection = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ?"
        val args = arrayOf("%" + VIDEO_DOWNLOAD_FOLDER + "%")
        val items = ArrayList<Item>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val timeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                items += Item(
                    name = cursor.getString(nameCol) ?: "未命名",
                    sizeBytes = cursor.getLong(sizeCol),
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    location = Environment.DIRECTORY_MOVIES + "/" + VIDEO_DOWNLOAD_FOLDER,
                    modifiedAt = cursor.getLong(timeCol) * 1000,
                )
            }
        }
        return items.sortedByDescending { it.modifiedAt }
    }

    private fun listFromFile(): List<Item> {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: context.filesDir
        if (!dir.exists()) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.map {
                Item(
                    name = it.name,
                    sizeBytes = it.length(),
                    uri = it.absolutePath,
                    location = it.absolutePath,
                    modifiedAt = it.lastModified(),
                )
            }
            ?.sortedByDescending { it.modifiedAt }
            .orEmpty()
    }

    /**
     * 删除一个文件。返回 null 表示成功，否则是给用户看的原因。
     *
     * MediaStore 的删除在 Android 11+ 可能被系统拦下（非本应用创建的条目），
     * 这种情况下把原因如实带出去，不假装成功。
     */
    suspend fun delete(item: Item): String? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val deleted = context.contentResolver.delete(android.net.Uri.parse(item.uri), null, null)
                if (deleted <= 0) "系统没有删除这个文件（可能需要到相册里手动删）" else null
            } else {
                val file = File(item.uri)
                if (file.exists() && !file.delete()) "删除失败：文件可能正被占用" else null
            }
        } catch (e: SecurityException) {
            "系统不允许本应用删除它，请到相册里手动删除"
        } catch (e: Exception) {
            "删除失败：" + (e.message ?: e.javaClass.simpleName)
        }
    }

    private companion object {
        fun formatVideoSize(bytes: Long): String = when {
            bytes >= 1L shl 30 -> String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024)
            bytes >= 1L shl 20 -> String.format("%.1f MB", bytes / 1024.0 / 1024)
            bytes >= 1L shl 10 -> String.format("%.0f KB", bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}
