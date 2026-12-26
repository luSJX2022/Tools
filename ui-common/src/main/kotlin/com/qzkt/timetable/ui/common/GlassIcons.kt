package com.qzkt.timetable.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 强化玻璃图标库：全 App 的图标都从这里取，不再用 Material Icons。
 *
 * 为什么要自己画一套：Material 那套是「实心/描边」两套混用，线条粗细、圆角、视觉重量每个图标都不一样，
 * 放进玻璃底座（[GlassIconBadge]）里远看是一片高矮不一的剪影。这里统一成一套几何语言：
 *
 *  * **玻璃片**：闭合形状 = 半透明玻璃体 + 实色边缘 —— 边缘是「高光」，体是「厚度」，和 [LiquidGlassCard] 同一套逻辑；
 *  * **线条**：开放形状只描边，2dp 宽、圆头圆角，跟玻璃片的圆角呼应；
 *  * **网格**：24x24 视口，内容落在 3..21 的安全区里，视觉重量一致。
 *
 * 绘制时所有形状都用同一支「墨」（[Ink]），`Icon` 会按 tint 整体染色，
 * 所以半透明玻璃体在染色后依然是「更淡的同色」——这就是玻璃感的来源。
 *
 * 生成说明：坐标由脚本从图形数据生成，方便统一调整；改动单个图标时直接改这里的形状调用即可。
 */
object GlassIcons {

    /** 钱包（AccountBalanceWallet） */
    val AccountBalanceWallet: ImageVector by lazy {
        glassIcon("AccountBalanceWallet", autoMirror = false) {
            rrect(4.0f, 6.5f, 17.0f, 19.5f, 3.0f)
            rrect(13.5f, 10.2f, 20.0f, 15.0f, 2.0f)
            dot(16.75f, 12.6f, 1.0f)
        }
    }

    /** 圆形头像（AccountCircle） */
    val AccountCircle: ImageVector by lazy {
        glassIcon("AccountCircle", autoMirror = false) {
            circle(12.0f, 12.0f, 8.5f)
            ring(12.0f, 9.5f, 2.3f)
            stroke { moveTo(6.4f, 17.8f); curveTo(7.4f, 15.3f, 9.6f, 14.3f, 12.0f, 14.3f); curveTo(14.4f, 14.3f, 16.6f, 15.3f, 17.6f, 17.8f) }
        }
    }

    /** 添加（Add） */
    val Add: ImageVector by lazy {
        glassIcon("Add", autoMirror = false) {
            line(12.0f, 5.0f, 12.0f, 19.0f)
            line(5.0f, 12.0f, 19.0f, 12.0f)
        }
    }

    /** 返回（ArrowBack） */
    val ArrowBack: ImageVector by lazy {
        glassIcon("ArrowBack", autoMirror = true) {
            line(20.0f, 12.0f, 4.5f, 12.0f)
            poly(10.5f, 6.0f, 4.5f, 12.0f, 10.5f, 18.0f)
        }
    }

    /** 清单（Assignment） */
    val Assignment: ImageVector by lazy {
        glassIcon("Assignment", autoMirror = true) {
            rrect(5.0f, 5.5f, 19.0f, 20.5f, 3.0f)
            rrect(9.5f, 3.5f, 14.5f, 6.5f, 1.6f)
            line(8.5f, 10.9f, 15.5f, 10.9f)
            line(8.5f, 14.3f, 15.5f, 14.3f)
            line(8.5f, 17.7f, 15.5f, 17.7f)
        }
    }

    /** 智能（AutoAwesome） */
    val AutoAwesome: ImageVector by lazy {
        glassIcon("AutoAwesome", autoMirror = false) {
            pane { moveTo(10.4f, 6.8f); quadTo(12.032f, 11.968f, 17.2f, 13.6f); quadTo(12.032f, 15.232f, 10.4f, 20.4f); quadTo(8.768f, 15.232f, 3.6f, 13.6f); quadTo(8.768f, 11.968f, 10.4f, 6.8f); close() }
            pane { moveTo(17.6f, 3.8f); quadTo(18.272f, 5.928f, 20.4f, 6.6f); quadTo(18.272f, 7.272f, 17.6f, 9.4f); quadTo(16.928f, 7.272f, 14.8f, 6.6f); quadTo(16.928f, 5.928f, 17.6f, 3.8f); close() }
            solid { moveTo(18.4f, 15.6f); quadTo(18.884f, 17.316f, 20.6f, 17.8f); quadTo(18.884f, 18.284f, 18.4f, 20.0f); quadTo(17.916f, 18.284f, 16.2f, 17.8f); quadTo(17.916f, 17.316f, 18.4f, 15.6f); close() }
        }
    }

    /** 书签（Bookmark） */
    val Bookmark: ImageVector by lazy {
        glassIcon("Bookmark", autoMirror = false) {
            pane { moveTo(8.0f, 4.0f); lineTo(16.0f, 4.0f); quadTo(18.0f, 4.0f, 18.0f, 6.0f); lineTo(18.0f, 20.0f); lineTo(12.0f, 15.2f); lineTo(6.0f, 20.0f); lineTo(6.0f, 6.0f); quadTo(6.0f, 4.0f, 8.0f, 4.0f); close() }
        }
    }

    /** 调试（BugReport） */
    val BugReport: ImageVector by lazy {
        glassIcon("BugReport", autoMirror = false) {
            pane { moveTo(16.5f, 14.0f); curveTo(16.5f, 16.761f, 14.485f, 19.0f, 12.0f, 19.0f); curveTo(9.515f, 19.0f, 7.5f, 16.761f, 7.5f, 14.0f); curveTo(7.5f, 11.239f, 9.515f, 9.0f, 12.0f, 9.0f); curveTo(14.485f, 9.0f, 16.5f, 11.239f, 16.5f, 14.0f); close() }
            circle(12.0f, 6.8f, 2.2f)
            line(10.1f, 5.8f, 8.0f, 4.3f)
            line(13.9f, 5.8f, 16.0f, 4.3f)
            line(7.9f, 12.0f, 4.8f, 10.8f)
            line(7.9f, 16.0f, 4.8f, 17.2f)
            line(16.1f, 12.0f, 19.2f, 10.8f)
            line(16.1f, 16.0f, 19.2f, 17.2f)
        }
    }

    /** 日历（CalendarMonth） */
    val CalendarMonth: ImageVector by lazy {
        glassIcon("CalendarMonth", autoMirror = false) {
            rrect(4.0f, 5.5f, 20.0f, 20.5f, 3.0f)
            line(4.0f, 10.0f, 20.0f, 10.0f)
            line(8.0f, 3.8f, 8.0f, 7.4f)
            line(16.0f, 3.8f, 16.0f, 7.4f)
            solid { moveTo(9.05f, 13.6f); curveTo(9.05f, 14.18f, 8.58f, 14.65f, 8.0f, 14.65f); curveTo(7.42f, 14.65f, 6.95f, 14.18f, 6.95f, 13.6f); curveTo(6.95f, 13.02f, 7.42f, 12.55f, 8.0f, 12.55f); curveTo(8.58f, 12.55f, 9.05f, 13.02f, 9.05f, 13.6f); close(); moveTo(13.05f, 13.6f); curveTo(13.05f, 14.18f, 12.58f, 14.65f, 12.0f, 14.65f); curveTo(11.42f, 14.65f, 10.95f, 14.18f, 10.95f, 13.6f); curveTo(10.95f, 13.02f, 11.42f, 12.55f, 12.0f, 12.55f); curveTo(12.58f, 12.55f, 13.05f, 13.02f, 13.05f, 13.6f); close(); moveTo(17.05f, 13.6f); curveTo(17.05f, 14.18f, 16.58f, 14.65f, 16.0f, 14.65f); curveTo(15.42f, 14.65f, 14.95f, 14.18f, 14.95f, 13.6f); curveTo(14.95f, 13.02f, 15.42f, 12.55f, 16.0f, 12.55f); curveTo(16.58f, 12.55f, 17.05f, 13.02f, 17.05f, 13.6f); close(); moveTo(9.05f, 17.2f); curveTo(9.05f, 17.78f, 8.58f, 18.25f, 8.0f, 18.25f); curveTo(7.42f, 18.25f, 6.95f, 17.78f, 6.95f, 17.2f); curveTo(6.95f, 16.62f, 7.42f, 16.15f, 8.0f, 16.15f); curveTo(8.58f, 16.15f, 9.05f, 16.62f, 9.05f, 17.2f); close(); moveTo(13.05f, 17.2f); curveTo(13.05f, 17.78f, 12.58f, 18.25f, 12.0f, 18.25f); curveTo(11.42f, 18.25f, 10.95f, 17.78f, 10.95f, 17.2f); curveTo(10.95f, 16.62f, 11.42f, 16.15f, 12.0f, 16.15f); curveTo(12.58f, 16.15f, 13.05f, 16.62f, 13.05f, 17.2f); close(); moveTo(17.05f, 17.2f); curveTo(17.05f, 17.78f, 16.58f, 18.25f, 16.0f, 18.25f); curveTo(15.42f, 18.25f, 14.95f, 17.78f, 14.95f, 17.2f); curveTo(14.95f, 16.62f, 15.42f, 16.15f, 16.0f, 16.15f); curveTo(16.58f, 16.15f, 17.05f, 16.62f, 17.05f, 17.2f); close() }
        }
    }

    /** 相机（CameraAlt） */
    val CameraAlt: ImageVector by lazy {
        glassIcon("CameraAlt", autoMirror = false) {
            pane { moveTo(7.0f, 7.5f); lineTo(8.4f, 7.5f); lineTo(9.6f, 4.5f); lineTo(14.4f, 4.5f); lineTo(15.6f, 7.5f); lineTo(17.0f, 7.5f); curveTo(18.7f, 7.5f, 20.0f, 8.8f, 20.0f, 10.5f); lineTo(20.0f, 16.5f); curveTo(20.0f, 18.2f, 18.7f, 19.5f, 17.0f, 19.5f); lineTo(7.0f, 19.5f); curveTo(5.3f, 19.5f, 4.0f, 18.2f, 4.0f, 16.5f); lineTo(4.0f, 10.5f); curveTo(4.0f, 8.8f, 5.3f, 7.5f, 7.0f, 7.5f); close() }
            ring(12.0f, 13.4f, 3.3f)
        }
    }

    /** 对勾（Check） */
    val Check: ImageVector by lazy {
        glassIcon("Check", autoMirror = false) {
            poly(5.0f, 12.6f, 9.8f, 17.4f, 19.0f, 6.8f)
        }
    }

    /** 完成（CheckCircle） */
    val CheckCircle: ImageVector by lazy {
        glassIcon("CheckCircle", autoMirror = false) {
            circle(12.0f, 12.0f, 8.5f)
            poly(8.3f, 12.3f, 11.0f, 15.0f, 15.8f, 9.6f)
        }
    }

    /** 右尖角（ChevronRight） */
    val ChevronRight: ImageVector by lazy {
        glassIcon("ChevronRight", autoMirror = false) {
            poly(10.0f, 7.5f, 15.5f, 12.0f, 10.0f, 16.5f)
        }
    }

    /** 关闭（Close） */
    val Close: ImageVector by lazy {
        glassIcon("Close", autoMirror = false) {
            line(6.0f, 6.0f, 18.0f, 18.0f)
            line(18.0f, 6.0f, 6.0f, 18.0f)
        }
    }

    /** 复制（ContentCopy） */
    val ContentCopy: ImageVector by lazy {
        glassIcon("ContentCopy", autoMirror = false) {
            rrect(8.5f, 7.5f, 20.0f, 19.5f, 2.5f)
            stroke { moveTo(5.0f, 16.2f); lineTo(5.0f, 6.5f); quadTo(5.0f, 4.5f, 7.0f, 4.5f); lineTo(15.0f, 4.5f); quadTo(17.0f, 4.5f, 17.0f, 6.5f); lineTo(17.0f, 7.5f) }
        }
    }

    /** 删除（Delete） */
    val Delete: ImageVector by lazy {
        glassIcon("Delete", autoMirror = false) {
            line(4.5f, 6.5f, 19.5f, 6.5f)
            poly(9.5f, 6.5f, 10.2f, 4.0f, 13.8f, 4.0f, 14.5f, 6.5f)
            rrect(6.5f, 8.5f, 17.5f, 20.5f, 2.5f)
            line(10.0f, 11.8f, 10.0f, 17.2f)
            line(14.0f, 11.8f, 14.0f, 17.2f)
        }
    }

    /** 删除（描边）（DeleteOutline） */
    val DeleteOutline: ImageVector by lazy {
        glassIcon("DeleteOutline", autoMirror = false) {
            line(4.5f, 6.5f, 19.5f, 6.5f)
            poly(9.5f, 6.5f, 10.2f, 4.0f, 13.8f, 4.0f, 14.5f, 6.5f)
            stroke { moveTo(6.5f, 8.5f); lineTo(6.5f, 18.0f); quadTo(6.5f, 20.5f, 9.0f, 20.5f); lineTo(15.0f, 20.5f); quadTo(17.5f, 20.5f, 17.5f, 18.0f); lineTo(17.5f, 8.5f) }
            line(10.0f, 11.8f, 10.0f, 17.2f)
            line(14.0f, 11.8f, 14.0f, 17.2f)
        }
    }

    /** 文档（Description） */
    val Description: ImageVector by lazy {
        glassIcon("Description", autoMirror = false) {
            pane { moveTo(7.5f, 3.5f); lineTo(14.0f, 3.5f); lineTo(18.5f, 8.0f); lineTo(18.5f, 18.5f); quadTo(18.5f, 20.5f, 16.5f, 20.5f); lineTo(7.5f, 20.5f); quadTo(5.5f, 20.5f, 5.5f, 18.5f); lineTo(5.5f, 5.5f); quadTo(5.5f, 3.5f, 7.5f, 3.5f); close() }
            poly(14.0f, 3.5f, 14.0f, 8.0f, 18.5f, 8.0f)
            line(8.5f, 12.3f, 15.5f, 12.3f)
            line(8.5f, 16.3f, 15.5f, 16.3f)
        }
    }

    /** 下载（Download） */
    val Download: ImageVector by lazy {
        glassIcon("Download", autoMirror = false) {
            line(12.0f, 4.0f, 12.0f, 14.6f)
            poly(7.8f, 10.6f, 12.0f, 14.8f, 16.2f, 10.6f)
            stroke { moveTo(4.5f, 15.2f); lineTo(4.5f, 18.5f); quadTo(4.5f, 20.5f, 6.5f, 20.5f); lineTo(17.5f, 20.5f); quadTo(19.5f, 20.5f, 19.5f, 18.5f); lineTo(19.5f, 15.2f) }
        }
    }

    /** 下载完成（DownloadDone） */
    val DownloadDone: ImageVector by lazy {
        glassIcon("DownloadDone", autoMirror = false) {
            stroke { moveTo(4.5f, 13.5f); lineTo(4.5f, 18.5f); quadTo(4.5f, 20.5f, 6.5f, 20.5f); lineTo(17.5f, 20.5f); quadTo(19.5f, 20.5f, 19.5f, 18.5f); lineTo(19.5f, 13.5f) }
            poly(8.0f, 9.5f, 11.3f, 12.8f, 16.2f, 7.2f)
        }
    }

    /** 编辑（Edit） */
    val Edit: ImageVector by lazy {
        glassIcon("Edit", autoMirror = false) {
            pane { moveTo(9.855f, 16.315f); lineTo(16.643f, 9.527f); lineTo(13.673f, 6.557f); lineTo(6.885f, 13.345f); close() }
            stroke { moveTo(6.885f, 13.345f); lineTo(5.4f, 17.8f); lineTo(9.855f, 16.315f) }
            line(4.5f, 20.5f, 19.5f, 20.5f)
        }
    }

    /** 记事（EditNote） */
    val EditNote: ImageVector by lazy {
        glassIcon("EditNote", autoMirror = false) {
            line(4.5f, 6.5f, 16.0f, 6.5f)
            line(4.5f, 11.0f, 13.5f, 11.0f)
            line(4.5f, 15.5f, 9.5f, 15.5f)
            pane { moveTo(15.053f, 18.61f); lineTo(19.861f, 13.802f); lineTo(17.598f, 11.539f); lineTo(12.79f, 16.347f); close() }
            stroke { moveTo(12.79f, 16.347f); lineTo(11.8f, 19.6f); lineTo(15.053f, 18.61f) }
        }
    }

    /** 奖杯（EmojiEvents） */
    val EmojiEvents: ImageVector by lazy {
        glassIcon("EmojiEvents", autoMirror = false) {
            pane { moveTo(9.0f, 4.0f); lineTo(15.0f, 4.0f); quadTo(16.5f, 4.0f, 16.5f, 5.5f); lineTo(16.5f, 10.0f); curveTo(16.5f, 13.0f, 14.6f, 15.2f, 12.0f, 15.2f); curveTo(9.4f, 15.2f, 7.5f, 13.0f, 7.5f, 10.0f); lineTo(7.5f, 5.5f); quadTo(7.5f, 4.0f, 9.0f, 4.0f); close() }
            arc(7.5f, 8.8f, 3.0f, 90.0f, 180.0f)
            arc(16.5f, 8.8f, 3.0f, 270.0f, 180.0f)
            line(12.0f, 15.2f, 12.0f, 19.5f)
            line(8.5f, 19.5f, 15.5f, 19.5f)
        }
    }

    /** 出错（描边）（ErrorOutline） */
    val ErrorOutline: ImageVector by lazy {
        glassIcon("ErrorOutline", autoMirror = false) {
            ring(12.0f, 12.0f, 8.5f)
            line(12.0f, 7.4f, 12.0f, 12.8f)
            dot(12.0f, 16.4f, 1.25f)
        }
    }

    /** 事件（Event） */
    val Event: ImageVector by lazy {
        glassIcon("Event", autoMirror = false) {
            rrect(4.0f, 5.5f, 20.0f, 20.5f, 3.0f)
            line(4.0f, 10.0f, 20.0f, 10.0f)
            line(8.0f, 3.8f, 8.0f, 7.4f)
            line(16.0f, 3.8f, 16.0f, 7.4f)
            dot(12.0f, 15.2f, 1.9f)
        }
    }

    /** 日程（EventNote） */
    val EventNote: ImageVector by lazy {
        glassIcon("EventNote", autoMirror = true) {
            rrect(4.0f, 5.5f, 20.0f, 20.5f, 3.0f)
            line(4.0f, 10.0f, 20.0f, 10.0f)
            line(8.0f, 3.8f, 8.0f, 7.4f)
            line(16.0f, 3.8f, 16.0f, 7.4f)
            line(8.0f, 13.6f, 16.0f, 13.6f)
            line(8.0f, 17.1f, 16.0f, 17.1f)
        }
    }

    /** 座位（EventSeat） */
    val EventSeat: ImageVector by lazy {
        glassIcon("EventSeat", autoMirror = false) {
            rrect(8.5f, 3.5f, 15.5f, 12.5f, 2.5f)
            rrect(5.0f, 12.5f, 19.0f, 16.5f, 2.0f)
            line(7.5f, 16.5f, 7.5f, 20.0f)
            line(16.5f, 16.5f, 16.5f, 20.0f)
        }
    }

    /** 扩展（Extension） */
    val Extension: ImageVector by lazy {
        glassIcon("Extension", autoMirror = false) {
            pane { moveTo(6.1f, 7.5f); lineTo(8.714f, 7.5f); curveTo(8.29f, 6.659f, 8.511f, 5.636f, 9.244f, 5.044f); curveTo(9.977f, 4.452f, 11.023f, 4.452f, 11.756f, 5.044f); curveTo(12.489f, 5.636f, 12.71f, 6.659f, 12.286f, 7.5f); lineTo(14.9f, 7.5f); curveTo(15.784f, 7.5f, 16.5f, 8.216f, 16.5f, 9.1f); lineTo(16.5f, 11.714f); curveTo(17.341f, 11.29f, 18.364f, 11.511f, 18.956f, 12.244f); curveTo(19.548f, 12.977f, 19.548f, 14.023f, 18.956f, 14.756f); curveTo(18.364f, 15.489f, 17.341f, 15.71f, 16.5f, 15.286f); lineTo(16.5f, 17.9f); curveTo(16.5f, 18.784f, 15.784f, 19.5f, 14.9f, 19.5f); lineTo(12.4f, 19.5f); curveTo(12.4f, 18.451f, 11.549f, 17.6f, 10.5f, 17.6f); curveTo(9.451f, 17.6f, 8.6f, 18.451f, 8.6f, 19.5f); lineTo(6.1f, 19.5f); curveTo(5.216f, 19.5f, 4.5f, 18.784f, 4.5f, 17.9f); lineTo(4.5f, 15.4f); curveTo(5.549f, 15.4f, 6.4f, 14.549f, 6.4f, 13.5f); curveTo(6.4f, 12.451f, 5.549f, 11.6f, 4.5f, 11.6f); lineTo(4.5f, 9.1f); curveTo(4.5f, 8.216f, 5.216f, 7.5f, 6.1f, 7.5f); close() }
        }
    }

    /** 收藏（Favorite） */
    val Favorite: ImageVector by lazy {
        glassIcon("Favorite", autoMirror = false) {
            pane { moveTo(12.0f, 19.6f); curveTo(6.2f, 15.6f, 3.5f, 12.4f, 3.5f, 8.9f); curveTo(3.5f, 6.3f, 5.5f, 4.4f, 8.0f, 4.4f); curveTo(9.8f, 4.4f, 11.2f, 5.3f, 12.0f, 6.7f); curveTo(12.8f, 5.3f, 14.2f, 4.4f, 16.0f, 4.4f); curveTo(18.5f, 4.4f, 20.5f, 6.3f, 20.5f, 8.9f); curveTo(20.5f, 12.4f, 17.8f, 15.6f, 12.0f, 19.6f); close() }
        }
    }

    /** 收藏（描边）（FavoriteBorder） */
    val FavoriteBorder: ImageVector by lazy {
        glassIcon("FavoriteBorder", autoMirror = false) {
            stroke { moveTo(12.0f, 19.6f); curveTo(6.2f, 15.6f, 3.5f, 12.4f, 3.5f, 8.9f); curveTo(3.5f, 6.3f, 5.5f, 4.4f, 8.0f, 4.4f); curveTo(9.8f, 4.4f, 11.2f, 5.3f, 12.0f, 6.7f); curveTo(12.8f, 5.3f, 14.2f, 4.4f, 16.0f, 4.4f); curveTo(18.5f, 4.4f, 20.5f, 6.3f, 20.5f, 8.9f); curveTo(20.5f, 12.4f, 17.8f, 15.6f, 12.0f, 19.6f); close() }
        }
    }

    /** 打开文件（FileOpen） */
    val FileOpen: ImageVector by lazy {
        glassIcon("FileOpen", autoMirror = false) {
            pane { moveTo(6.1f, 19.0f); quadTo(3.5f, 19.0f, 4.409f, 16.564f); lineTo(5.391f, 13.936f); quadTo(6.3f, 11.5f, 8.9f, 11.5f); lineTo(17.9f, 11.5f); quadTo(20.5f, 11.5f, 19.591f, 13.936f); lineTo(18.609f, 16.564f); quadTo(17.7f, 19.0f, 15.1f, 19.0f); close() }
            poly(3.5f, 19.0f, 3.5f, 5.5f, 9.4f, 5.5f, 11.4f, 8.2f, 18.5f, 8.2f, 18.5f, 11.5f)
        }
    }

    /** 文件夹（Folder） */
    val Folder: ImageVector by lazy {
        glassIcon("Folder", autoMirror = false) {
            pane { moveTo(3.5f, 8.5f); quadTo(3.5f, 5.5f, 6.45f, 5.5f); lineTo(6.45f, 5.5f); quadTo(9.4f, 5.5f, 10.4f, 6.85f); lineTo(10.4f, 6.85f); quadTo(11.4f, 8.2f, 14.4f, 8.2f); lineTo(17.5f, 8.2f); quadTo(20.5f, 8.2f, 20.5f, 11.2f); lineTo(20.5f, 16.0f); quadTo(20.5f, 19.0f, 17.5f, 19.0f); lineTo(6.5f, 19.0f); quadTo(3.5f, 19.0f, 3.5f, 16.0f); close() }
        }
    }

    /** 全屏（Fullscreen） */
    val Fullscreen: ImageVector by lazy {
        glassIcon("Fullscreen", autoMirror = false) {
            poly(4.0f, 9.0f, 4.0f, 4.0f, 9.0f, 4.0f)
            poly(15.0f, 4.0f, 20.0f, 4.0f, 20.0f, 9.0f)
            poly(20.0f, 15.0f, 20.0f, 20.0f, 15.0f, 20.0f)
            poly(9.0f, 20.0f, 4.0f, 20.0f, 4.0f, 15.0f)
        }
    }

    /** 退出全屏（FullscreenExit） */
    val FullscreenExit: ImageVector by lazy {
        glassIcon("FullscreenExit", autoMirror = false) {
            poly(9.0f, 4.0f, 9.0f, 9.0f, 4.0f, 9.0f)
            poly(20.0f, 9.0f, 15.0f, 9.0f, 15.0f, 4.0f)
            poly(15.0f, 20.0f, 15.0f, 15.0f, 20.0f, 15.0f)
            poly(4.0f, 15.0f, 9.0f, 15.0f, 9.0f, 20.0f)
        }
    }

    /** 评分（Grading） */
    val Grading: ImageVector by lazy {
        glassIcon("Grading", autoMirror = true) {
            pane { moveTo(5.5f, 9.6f); quadTo(5.5f, 6.6f, 7.4f, 6.6f); lineTo(8.3f, 6.6f); quadTo(9.3f, 6.6f, 9.3f, 5.6f); lineTo(9.3f, 5.3f); quadTo(9.3f, 4.0f, 10.9f, 4.0f); lineTo(13.1f, 4.0f); quadTo(14.7f, 4.0f, 14.7f, 5.3f); lineTo(14.7f, 5.6f); quadTo(14.7f, 6.6f, 15.7f, 6.6f); lineTo(16.6f, 6.6f); quadTo(18.5f, 6.6f, 18.5f, 9.6f); lineTo(18.5f, 17.5f); quadTo(18.5f, 20.5f, 15.5f, 20.5f); lineTo(8.5f, 20.5f); quadTo(5.5f, 20.5f, 5.5f, 17.5f); close() }
            poly(8.8f, 13.4f, 11.2f, 15.8f, 15.4f, 11.0f)
        }
    }

    /** 历史（History） */
    val History: ImageVector by lazy {
        glassIcon("History", autoMirror = false) {
            arc(12.0f, 12.0f, 8.0f, 240.0f, 320.0f)
            line(10.954f, 5.593f, 8.0f, 5.072f)
            line(9.026f, 2.253f, 8.0f, 5.072f)
            poly(12.0f, 7.6f, 12.0f, 12.0f, 15.2f, 14.0f)
        }
    }

    /** 首页（Home） */
    val Home: ImageVector by lazy {
        glassIcon("Home", autoMirror = false) {
            pane { moveTo(10.781f, 4.836f); quadTo(12.0f, 3.8f, 13.219f, 4.836f); lineTo(18.324f, 9.175f); quadTo(20.0f, 10.6f, 20.0f, 12.8f); lineTo(20.0f, 16.8f); quadTo(20.0f, 19.8f, 17.0f, 19.8f); lineTo(7.0f, 19.8f); quadTo(4.0f, 19.8f, 4.0f, 16.8f); lineTo(4.0f, 12.8f); quadTo(4.0f, 10.6f, 5.676f, 9.175f); close() }
            poly(10.0f, 19.8f, 10.0f, 14.8f, 14.0f, 14.8f, 14.0f, 19.8f)
        }
    }

    /** 身份核验（HowToReg） */
    val HowToReg: ImageVector by lazy {
        glassIcon("HowToReg", autoMirror = false) {
            circle(9.5f, 7.8f, 3.4f)
            pane { moveTo(3.0f, 18.5f); curveTo(3.0f, 16.2f, 5.9f, 14.4f, 9.5f, 14.4f); curveTo(13.1f, 14.4f, 16.0f, 16.2f, 16.0f, 18.5f); quadTo(16.0f, 20.5f, 14.0f, 20.5f); lineTo(5.0f, 20.5f); quadTo(3.0f, 20.5f, 3.0f, 18.5f); close() }
            poly(15.5f, 12.2f, 17.8f, 14.5f, 21.0f, 9.8f)
        }
    }

    /** 图片（Image） */
    val Image: ImageVector by lazy {
        glassIcon("Image", autoMirror = false) {
            rrect(3.5f, 4.5f, 20.5f, 19.5f, 3.0f)
            poly(4.5f, 16.5f, 9.2f, 11.2f, 12.8f, 14.8f, 15.8f, 11.8f, 19.5f, 16.5f)
            dot(15.6f, 8.2f, 1.4f)
        }
    }

    /** 提示（Info） */
    val Info: ImageVector by lazy {
        glassIcon("Info", autoMirror = false) {
            circle(12.0f, 12.0f, 8.5f)
            dot(12.0f, 7.8f, 1.2f)
            line(12.0f, 11.2f, 12.0f, 16.6f)
        }
    }

    /** 下箭头（KeyboardArrowDown） */
    val KeyboardArrowDown: ImageVector by lazy {
        glassIcon("KeyboardArrowDown", autoMirror = false) {
            poly(6.0f, 9.0f, 12.0f, 15.0f, 18.0f, 9.0f)
        }
    }

    /** 右箭头（KeyboardArrowRight） */
    val KeyboardArrowRight: ImageVector by lazy {
        glassIcon("KeyboardArrowRight", autoMirror = true) {
            poly(9.0f, 6.0f, 15.0f, 12.0f, 9.0f, 18.0f)
        }
    }

    /** 上箭头（KeyboardArrowUp） */
    val KeyboardArrowUp: ImageVector by lazy {
        glassIcon("KeyboardArrowUp", autoMirror = false) {
            poly(6.0f, 15.0f, 12.0f, 9.0f, 18.0f, 15.0f)
        }
    }

    /** 图层（Layers） */
    val Layers: ImageVector by lazy {
        glassIcon("Layers", autoMirror = false) {
            pane { moveTo(10.76f, 4.449f); quadTo(12.0f, 3.8f, 13.24f, 4.449f); lineTo(19.36f, 7.651f); quadTo(20.6f, 8.3f, 19.36f, 8.949f); lineTo(13.24f, 12.151f); quadTo(12.0f, 12.8f, 10.76f, 12.151f); lineTo(4.64f, 8.949f); quadTo(3.4f, 8.3f, 4.64f, 7.651f); close() }
            poly(3.6f, 11.8f, 12.0f, 16.2f, 20.4f, 11.8f)
            poly(3.6f, 15.3f, 12.0f, 19.7f, 20.4f, 15.3f)
        }
    }

    /** 链接（Link） */
    val Link: ImageVector by lazy {
        glassIcon("Link", autoMirror = false) {
            stroke { moveTo(7.899f, 10.162f); lineTo(6.555f, 11.505f); curveTo(4.915f, 13.145f, 4.915f, 15.805f, 6.555f, 17.445f); curveTo(8.195f, 19.085f, 10.855f, 19.085f, 12.495f, 17.445f); lineTo(13.838f, 16.101f) }
            stroke { moveTo(10.162f, 7.899f); lineTo(11.505f, 6.555f); curveTo(13.145f, 4.915f, 15.805f, 4.915f, 17.445f, 6.555f); curveTo(19.085f, 8.195f, 19.085f, 10.855f, 17.445f, 12.495f); lineTo(16.101f, 13.838f) }
            stroke { moveTo(10.162f, 13.838f); lineTo(13.838f, 10.162f) }
        }
    }

    /** 列表（List） */
    val List: ImageVector by lazy {
        glassIcon("List", autoMirror = false) {
            dot(5.0f, 7.0f, 1.4f)
            line(9.5f, 7.0f, 20.0f, 7.0f)
            dot(5.0f, 12.0f, 1.4f)
            line(9.5f, 12.0f, 20.0f, 12.0f)
            dot(5.0f, 17.0f, 1.4f)
            line(9.5f, 17.0f, 20.0f, 17.0f)
        }
    }

    /** 物流（LocalShipping） */
    val LocalShipping: ImageVector by lazy {
        glassIcon("LocalShipping", autoMirror = false) {
            rrect(3.0f, 5.5f, 13.5f, 16.0f, 2.5f)
            pane { moveTo(13.5f, 10.6f); quadTo(13.5f, 9.2f, 14.9f, 9.2f); lineTo(15.8f, 9.2f); quadTo(17.2f, 9.2f, 18.164f, 10.215f); lineTo(20.036f, 12.185f); quadTo(21.0f, 13.2f, 21.0f, 14.6f); lineTo(21.0f, 14.6f); quadTo(21.0f, 16.0f, 19.6f, 16.0f); lineTo(14.9f, 16.0f); quadTo(13.5f, 16.0f, 13.5f, 14.6f); close() }
            dot(7.5f, 18.3f, 2.0f)
            dot(17.0f, 18.3f, 2.0f)
        }
    }

    /** 锁定（Lock） */
    val Lock: ImageVector by lazy {
        glassIcon("Lock", autoMirror = false) {
            rrect(5.5f, 10.5f, 18.5f, 20.0f, 3.0f)
            arc(12.0f, 10.5f, 4.0f, 180.0f, 180.0f)
            dot(12.0f, 15.2f, 1.4f)
        }
    }

    /** 已解锁（LockOpen） */
    val LockOpen: ImageVector by lazy {
        glassIcon("LockOpen", autoMirror = false) {
            rrect(5.5f, 10.5f, 18.5f, 20.0f, 3.0f)
            stroke { moveTo(8.0f, 10.5f); lineTo(8.0f, 9.5f); curveTo(8.0f, 7.818f, 9.052f, 6.316f, 10.632f, 5.741f); curveTo(12.212f, 5.166f, 13.983f, 5.641f, 15.064f, 6.929f) }
            dot(12.0f, 15.2f, 1.4f)
        }
    }

    /** 菜单（Menu） */
    val Menu: ImageVector by lazy {
        glassIcon("Menu", autoMirror = false) {
            line(4.0f, 7.0f, 20.0f, 7.0f)
            line(4.0f, 12.0f, 20.0f, 12.0f)
            line(4.0f, 17.0f, 20.0f, 17.0f)
        }
    }

    /** 书籍（MenuBook） */
    val MenuBook: ImageVector by lazy {
        glassIcon("MenuBook", autoMirror = true) {
            pane { moveTo(3.0f, 6.2f); curveTo(5.6f, 5.1f, 8.6f, 5.2f, 11.0f, 6.6f); lineTo(11.0f, 19.0f); curveTo(8.6f, 17.6f, 5.6f, 17.5f, 3.0f, 18.6f); close() }
            pane { moveTo(21.0f, 6.2f); curveTo(18.4f, 5.1f, 15.4f, 5.2f, 13.0f, 6.6f); lineTo(13.0f, 19.0f); curveTo(15.4f, 17.6f, 18.4f, 17.5f, 21.0f, 18.6f); close() }
        }
    }

    /** 影视（Movie） */
    val Movie: ImageVector by lazy {
        glassIcon("Movie", autoMirror = false) {
            rrect(3.5f, 11.5f, 20.5f, 20.5f, 3.0f)
            pane { moveTo(3.743f, 9.27f); quadTo(3.5f, 8.3f, 4.46f, 8.021f); lineTo(18.74f, 3.879f); quadTo(19.7f, 3.6f, 19.95f, 4.568f); lineTo(20.25f, 5.732f); quadTo(20.5f, 6.7f, 19.541f, 6.984f); lineTo(5.259f, 11.216f); quadTo(4.3f, 11.5f, 4.057f, 10.53f); close() }
        }
    }

    /** 调色板（Palette） */
    val Palette: ImageVector by lazy {
        glassIcon("Palette", autoMirror = false) {
            pane { moveTo(20.011f, 14.841f); curveTo(21.339f, 11.097f, 19.896f, 6.933f, 16.537f, 4.812f); curveTo(13.178f, 2.692f, 8.798f, 3.181f, 5.99f, 5.99f); curveTo(3.181f, 8.798f, 2.692f, 13.178f, 4.812f, 16.537f); curveTo(6.933f, 19.896f, 11.097f, 21.339f, 14.841f, 20.011f); curveTo(14.65f, 18.59f, 15.133f, 17.161f, 16.147f, 16.147f); curveTo(17.161f, 15.133f, 18.59f, 14.65f, 20.011f, 14.841f); close() }
            dot(7.9f, 10.5f, 1.5f)
            dot(12.0f, 7.6f, 1.5f)
            dot(16.1f, 10.5f, 1.5f)
        }
    }

    /** 用户（Person） */
    val Person: ImageVector by lazy {
        glassIcon("Person", autoMirror = false) {
            circle(12.0f, 7.6f, 3.6f)
            pane { moveTo(4.0f, 18.5f); curveTo(4.0f, 16.1f, 7.6f, 14.4f, 12.0f, 14.4f); curveTo(16.4f, 14.4f, 20.0f, 16.1f, 20.0f, 18.5f); quadTo(20.0f, 20.5f, 18.0f, 20.5f); lineTo(6.0f, 20.5f); quadTo(4.0f, 20.5f, 4.0f, 18.5f); close() }
        }
    }

    /** 定位（Place） */
    val Place: ImageVector by lazy {
        glassIcon("Place", autoMirror = false) {
            pane { moveTo(12.0f, 20.2f); lineTo(8.184f, 14.813f); curveTo(6.033f, 13.175f, 5.166f, 10.348f, 6.031f, 7.786f); curveTo(6.895f, 5.225f, 9.297f, 3.5f, 12.0f, 3.5f); curveTo(14.703f, 3.5f, 17.105f, 5.225f, 17.969f, 7.786f); curveTo(18.834f, 10.348f, 17.967f, 13.175f, 15.816f, 14.813f); close(); moveTo(14.5f, 9.8f); curveTo(14.5f, 8.419f, 13.381f, 7.3f, 12.0f, 7.3f); curveTo(10.619f, 7.3f, 9.5f, 8.419f, 9.5f, 9.8f); curveTo(9.5f, 11.181f, 10.619f, 12.3f, 12.0f, 12.3f); curveTo(13.381f, 12.3f, 14.5f, 11.181f, 14.5f, 9.8f); close() }
        }
    }

    /** 播放（PlayArrow） */
    val PlayArrow: ImageVector by lazy {
        glassIcon("PlayArrow", autoMirror = false) {
            pane { moveTo(8.0f, 5.9f); quadTo(8.0f, 4.5f, 9.17f, 5.26f); lineTo(18.33f, 11.24f); quadTo(19.5f, 12.0f, 18.33f, 12.76f); lineTo(9.17f, 18.74f); quadTo(8.0f, 19.5f, 8.0f, 18.1f); close() }
        }
    }

    /** 播放列表（PlaylistPlay） */
    val PlaylistPlay: ImageVector by lazy {
        glassIcon("PlaylistPlay", autoMirror = true) {
            line(4.0f, 6.0f, 20.0f, 6.0f)
            line(4.0f, 12.0f, 11.0f, 12.0f)
            line(4.0f, 18.0f, 11.0f, 18.0f)
            pane { moveTo(15.0f, 11.5f); quadTo(15.0f, 10.5f, 15.77f, 11.13f); lineTo(19.73f, 14.37f); quadTo(20.5f, 15.0f, 19.73f, 15.63f); lineTo(15.77f, 18.87f); quadTo(15.0f, 19.5f, 15.0f, 18.5f); close() }
        }
    }

    /** 扫码（QrCodeScanner） */
    val QrCodeScanner: ImageVector by lazy {
        glassIcon("QrCodeScanner", autoMirror = false) {
            poly(4.0f, 8.5f, 4.0f, 4.0f, 8.5f, 4.0f)
            poly(15.5f, 4.0f, 20.0f, 4.0f, 20.0f, 8.5f)
            poly(4.0f, 15.5f, 4.0f, 20.0f, 8.5f, 20.0f)
            poly(15.5f, 20.0f, 20.0f, 20.0f, 20.0f, 15.5f)
            dot(12.0f, 12.0f, 2.0f)
        }
    }

    /** 练习（Quiz） */
    val Quiz: ImageVector by lazy {
        glassIcon("Quiz", autoMirror = false) {
            rrect(3.5f, 3.5f, 20.5f, 20.5f, 3.0f)
            stroke { moveTo(9.7f, 9.7f); curveTo(9.7f, 8.1f, 10.8f, 7.2f, 12.0f, 7.2f); curveTo(13.3f, 7.2f, 14.3f, 8.0f, 14.3f, 9.3f); curveTo(14.3f, 10.5f, 13.5f, 11.0f, 12.7f, 11.6f); curveTo(12.2f, 12.0f, 12.0f, 12.4f, 12.0f, 13.0f) }
            dot(12.0f, 16.9f, 1.15f)
        }
    }

    /** 刷新（Refresh） */
    val Refresh: ImageVector by lazy {
        glassIcon("Refresh", autoMirror = false) {
            arc(12.0f, 12.0f, 7.5f, 200.0f, 135.0f)
            line(19.6f, 5.836f, 18.797f, 8.83f)
            line(15.988f, 7.52f, 18.797f, 8.83f)
            arc(12.0f, 12.0f, 7.5f, 20.0f, 135.0f)
            line(4.4f, 18.164f, 5.203f, 15.17f)
            line(8.012f, 16.48f, 5.203f, 15.17f)
        }
    }

    /** 循环（Repeat） */
    val Repeat: ImageVector by lazy {
        glassIcon("Repeat", autoMirror = false) {
            poly(5.0f, 10.5f, 5.0f, 7.0f, 18.5f, 7.0f)
            line(16.202f, 5.072f, 18.5f, 7.0f)
            line(16.202f, 8.928f, 18.5f, 7.0f)
            poly(19.0f, 13.5f, 19.0f, 17.0f, 5.5f, 17.0f)
            line(7.798f, 18.928f, 5.5f, 17.0f)
            line(7.798f, 15.072f, 5.5f, 17.0f)
        }
    }

    /** 保存（Save） */
    val Save: ImageVector by lazy {
        glassIcon("Save", autoMirror = false) {
            pane { moveTo(7.0f, 4.0f); lineTo(15.5f, 4.0f); lineTo(20.0f, 8.5f); lineTo(20.0f, 17.5f); quadTo(20.0f, 20.5f, 17.0f, 20.5f); lineTo(7.0f, 20.5f); quadTo(4.0f, 20.5f, 4.0f, 17.5f); lineTo(4.0f, 7.0f); quadTo(4.0f, 4.0f, 7.0f, 4.0f); close() }
            poly(9.0f, 4.0f, 9.0f, 8.5f, 15.0f, 8.5f, 15.0f, 4.0f)
            rrect(9.0f, 13.5f, 15.0f, 20.5f, 2.0f)
        }
    }

    /** 定时（Schedule） */
    val Schedule: ImageVector by lazy {
        glassIcon("Schedule", autoMirror = false) {
            circle(12.0f, 12.0f, 8.5f)
            poly(12.0f, 7.2f, 12.0f, 12.0f, 15.4f, 14.0f)
        }
    }

    /** 学校（School） */
    val School: ImageVector by lazy {
        glassIcon("School", autoMirror = false) {
            pane { moveTo(11.11f, 4.95f); quadTo(12.0f, 4.5f, 12.89f, 4.95f); lineTo(20.11f, 8.55f); quadTo(21.0f, 9.0f, 20.11f, 9.45f); lineTo(12.89f, 13.05f); quadTo(12.0f, 13.5f, 11.11f, 13.05f); lineTo(3.89f, 9.45f); quadTo(3.0f, 9.0f, 3.89f, 8.55f); close() }
            stroke { moveTo(7.0f, 11.6f); lineTo(7.0f, 16.8f); curveTo(8.6f, 18.8f, 15.4f, 18.8f, 17.0f, 16.8f); lineTo(17.0f, 11.6f) }
            line(20.0f, 9.6f, 20.0f, 15.5f)
        }
    }

    /** 存储（SdStorage） */
    val SdStorage: ImageVector by lazy {
        glassIcon("SdStorage", autoMirror = false) {
            pane { moveTo(8.5f, 3.5f); lineTo(14.5f, 3.5f); lineTo(18.0f, 7.0f); lineTo(18.0f, 18.0f); quadTo(18.0f, 20.5f, 15.5f, 20.5f); lineTo(8.5f, 20.5f); quadTo(6.0f, 20.5f, 6.0f, 18.0f); lineTo(6.0f, 6.0f); quadTo(6.0f, 3.5f, 8.5f, 3.5f); close() }
            line(10.0f, 7.5f, 10.0f, 11.5f)
            line(14.0f, 7.5f, 14.0f, 11.5f)
        }
    }

    /** 搜索（Search） */
    val Search: ImageVector by lazy {
        glassIcon("Search", autoMirror = false) {
            circle(11.0f, 11.0f, 6.5f)
            line(15.6f, 15.6f, 20.0f, 20.0f)
        }
    }

    /** 安全（Security） */
    val Security: ImageVector by lazy {
        glassIcon("Security", autoMirror = false) {
            pane { moveTo(12.0f, 3.0f); lineTo(19.0f, 6.0f); lineTo(19.0f, 12.0f); curveTo(19.0f, 16.5f, 16.0f, 19.8f, 12.0f, 21.0f); curveTo(8.0f, 19.8f, 5.0f, 16.5f, 5.0f, 12.0f); lineTo(5.0f, 6.0f); close() }
            poly(8.8f, 12.2f, 11.2f, 14.6f, 15.4f, 9.8f)
        }
    }

    /** 发送（Send） */
    val Send: ImageVector by lazy {
        glassIcon("Send", autoMirror = false) {
            pane { moveTo(3.87f, 5.43f); quadTo(3.5f, 4.5f, 4.41f, 4.9f); lineTo(19.59f, 11.6f); quadTo(20.5f, 12.0f, 19.59f, 12.4f); lineTo(4.41f, 19.1f); quadTo(3.5f, 19.5f, 3.87f, 18.57f); lineTo(6.13f, 12.93f); quadTo(6.5f, 12.0f, 6.13f, 11.07f); close() }
            line(6.5f, 12.0f, 15.0f, 12.0f)
        }
    }

    /** 设置（Settings） */
    val Settings: ImageVector by lazy {
        glassIcon("Settings", autoMirror = false) {
            pane { moveTo(18.994f, 13.221f); lineTo(20.978f, 14.007f); lineTo(19.768f, 16.93f); lineTo(17.809f, 16.083f); lineTo(16.083f, 17.809f); lineTo(16.93f, 19.768f); lineTo(14.007f, 20.978f); lineTo(13.221f, 18.994f); lineTo(10.779f, 18.994f); lineTo(9.993f, 20.978f); lineTo(7.07f, 19.768f); lineTo(7.917f, 17.809f); lineTo(6.191f, 16.083f); lineTo(4.232f, 16.93f); lineTo(3.022f, 14.007f); lineTo(5.006f, 13.221f); lineTo(5.006f, 10.779f); lineTo(3.022f, 9.993f); lineTo(4.232f, 7.07f); lineTo(6.191f, 7.917f); lineTo(7.917f, 6.191f); lineTo(7.07f, 4.232f); lineTo(9.993f, 3.022f); lineTo(10.779f, 5.006f); lineTo(13.221f, 5.006f); lineTo(14.007f, 3.022f); lineTo(16.93f, 4.232f); lineTo(16.083f, 6.191f); lineTo(17.809f, 7.917f); lineTo(19.768f, 7.07f); lineTo(20.978f, 9.993f); lineTo(18.994f, 10.779f); close(); moveTo(15.1f, 12.0f); curveTo(15.1f, 10.288f, 13.712f, 8.9f, 12.0f, 8.9f); curveTo(10.288f, 8.9f, 8.9f, 10.288f, 8.9f, 12.0f); curveTo(8.9f, 13.712f, 10.288f, 15.1f, 12.0f, 15.1f); curveTo(13.712f, 15.1f, 15.1f, 13.712f, 15.1f, 12.0f); close() }
        }
    }

    /** 分享（Share） */
    val Share: ImageVector by lazy {
        glassIcon("Share", autoMirror = false) {
            circle(17.5f, 6.0f, 2.5f)
            circle(17.5f, 18.0f, 2.5f)
            circle(6.5f, 12.0f, 2.5f)
            line(8.7f, 10.8f, 15.3f, 7.2f)
            line(8.7f, 13.2f, 15.3f, 16.8f)
        }
    }

    /** 趋势（ShowChart） */
    val ShowChart: ImageVector by lazy {
        glassIcon("ShowChart", autoMirror = false) {
            poly(4.0f, 4.0f, 4.0f, 20.0f, 20.0f, 20.0f)
            poly(8.0f, 14.5f, 11.5f, 10.0f, 14.5f, 13.0f, 19.5f, 6.5f)
        }
    }

    /** 拼写检查（Spellcheck） */
    val Spellcheck: ImageVector by lazy {
        glassIcon("Spellcheck", autoMirror = false) {
            poly(3.5f, 12.5f, 8.0f, 3.5f, 12.5f, 12.5f)
            line(5.0f, 9.8f, 11.0f, 9.8f)
            poly(12.5f, 16.5f, 15.0f, 19.0f, 20.5f, 13.0f)
        }
    }

    /** 缩小字号（TextDecrease） */
    val TextDecrease: ImageVector by lazy {
        glassIcon("TextDecrease", autoMirror = false) {
            poly(3.5f, 13.5f, 8.0f, 4.0f, 12.5f, 13.5f)
            line(5.0f, 10.5f, 11.0f, 10.5f)
            line(14.7f, 16.8f, 20.3f, 16.8f)
        }
    }

    /** 放大字号（TextIncrease） */
    val TextIncrease: ImageVector by lazy {
        glassIcon("TextIncrease", autoMirror = false) {
            poly(3.5f, 13.5f, 8.0f, 4.0f, 12.5f, 13.5f)
            line(5.0f, 10.5f, 11.0f, 10.5f)
            line(14.7f, 16.8f, 20.3f, 16.8f)
            line(17.5f, 14.0f, 17.5f, 19.6f)
        }
    }

    /** 今天（Today） */
    val Today: ImageVector by lazy {
        glassIcon("Today", autoMirror = false) {
            rrect(4.0f, 5.0f, 20.0f, 20.5f, 3.0f)
            line(8.5f, 3.0f, 8.5f, 6.5f)
            line(15.5f, 3.0f, 15.5f, 6.5f)
            line(4.0f, 9.5f, 20.0f, 9.5f)
            solid { moveTo(11.0f, 12.8f); lineTo(13.0f, 12.8f); curveTo(13.663f, 12.8f, 14.2f, 13.337f, 14.2f, 14.0f); lineTo(14.2f, 16.0f); curveTo(14.2f, 16.663f, 13.663f, 17.2f, 13.0f, 17.2f); lineTo(11.0f, 17.2f); curveTo(10.337f, 17.2f, 9.8f, 16.663f, 9.8f, 16.0f); lineTo(9.8f, 14.0f); curveTo(9.8f, 13.337f, 10.337f, 12.8f, 11.0f, 12.8f); close() }
        }
    }

    /** 调节（Tune） */
    val Tune: ImageVector by lazy {
        glassIcon("Tune", autoMirror = false) {
            line(4.0f, 7.5f, 7.8f, 7.5f)
            circle(10.0f, 7.5f, 2.2f)
            line(12.2f, 7.5f, 20.0f, 7.5f)
            line(4.0f, 16.5f, 11.8f, 16.5f)
            circle(14.0f, 16.5f, 2.2f)
            line(16.2f, 16.5f, 20.0f, 16.5f)
        }
    }

    /** 影视库（VideoLibrary） */
    val VideoLibrary: ImageVector by lazy {
        glassIcon("VideoLibrary", autoMirror = false) {
            rrect(3.0f, 4.5f, 21.0f, 19.5f, 3.0f)
            pane { moveTo(10.0f, 10.0f); quadTo(10.0f, 9.2f, 10.7f, 9.58f); lineTo(14.5f, 11.62f); quadTo(15.2f, 12.0f, 14.5f, 12.38f); lineTo(10.7f, 14.42f); quadTo(10.0f, 14.8f, 10.0f, 14.0f); close() }
            dot(6.5f, 8.6f, 0.85f)
            dot(6.5f, 15.4f, 0.85f)
            dot(17.5f, 8.6f, 0.85f)
            dot(17.5f, 15.4f, 0.85f)
        }
    }

    /** 显示（Visibility） */
    val Visibility: ImageVector by lazy {
        glassIcon("Visibility", autoMirror = false) {
            pane { moveTo(3.0f, 12.0f); curveTo(5.8f, 7.0f, 9.2f, 5.2f, 12.0f, 5.2f); curveTo(14.8f, 5.2f, 18.2f, 7.0f, 21.0f, 12.0f); curveTo(18.2f, 17.0f, 14.8f, 18.8f, 12.0f, 18.8f); curveTo(9.2f, 18.8f, 5.8f, 17.0f, 3.0f, 12.0f); close() }
            circle(12.0f, 12.0f, 3.0f)
        }
    }

    /** 隐藏（VisibilityOff） */
    val VisibilityOff: ImageVector by lazy {
        glassIcon("VisibilityOff", autoMirror = false) {
            pane { moveTo(3.0f, 12.0f); curveTo(5.8f, 7.0f, 9.2f, 5.2f, 12.0f, 5.2f); curveTo(14.8f, 5.2f, 18.2f, 7.0f, 21.0f, 12.0f); curveTo(18.2f, 17.0f, 14.8f, 18.8f, 12.0f, 18.8f); curveTo(9.2f, 18.8f, 5.8f, 17.0f, 3.0f, 12.0f); close() }
            circle(12.0f, 12.0f, 3.0f)
            line(4.5f, 4.5f, 19.5f, 19.5f)
        }
    }

    /** 密钥（VpnKey） */
    val VpnKey: ImageVector by lazy {
        glassIcon("VpnKey", autoMirror = false) {
            circle(8.0f, 12.0f, 4.0f)
            dot(8.0f, 12.0f, 1.1f)
            line(12.0f, 12.0f, 20.0f, 12.0f)
            line(16.5f, 12.0f, 16.5f, 15.2f)
            line(20.0f, 12.0f, 20.0f, 16.0f)
        }
    }

    /** 警告（Warning） */
    val Warning: ImageVector by lazy {
        glassIcon("Warning", autoMirror = false) {
            pane { moveTo(11.25f, 4.91f); quadTo(12.0f, 3.5f, 12.75f, 4.91f); lineTo(20.25f, 19.09f); quadTo(21.0f, 20.5f, 19.4f, 20.5f); lineTo(4.6f, 20.5f); quadTo(3.0f, 20.5f, 3.75f, 19.09f); close() }
            line(12.0f, 9.8f, 12.0f, 13.2f)
            dot(12.0f, 16.9f, 1.1f)
        }
    }

    /** 小组件（Widgets） */
    val Widgets: ImageVector by lazy {
        glassIcon("Widgets", autoMirror = false) {
            rrect(3.5f, 3.5f, 10.0f, 10.0f, 2.2f)
            rrect(3.5f, 14.0f, 10.0f, 20.5f, 2.2f)
            rrect(14.0f, 14.0f, 20.5f, 20.5f, 2.2f)
            pane { moveTo(16.43f, 4.57f); quadTo(17.0f, 4.0f, 17.57f, 4.57f); lineTo(19.63f, 6.63f); quadTo(20.2f, 7.2f, 19.63f, 7.77f); lineTo(17.57f, 9.83f); quadTo(17.0f, 10.4f, 16.43f, 9.83f); lineTo(14.37f, 7.77f); quadTo(13.8f, 7.2f, 14.37f, 6.63f); close() }
        }
    }

}

// ───────────────────────── 绘制基础设施 ─────────────────────────

/** 图标视口边长（dp）。 */
private const val GRID = 24f

/** 边缘（描边）线宽：2dp 是这套图标统一的「玻璃边缘」粗细。 */
private const val RIM_WIDTH = 2f

/** 玻璃体透明度：够淡才不会糊住底下的内容，又得看得出「里面有一片玻璃」。 */
private const val PANE_ALPHA = 0.22f

/** 绘制用墨色。Icon 会用 tint 整体覆盖，这里取什么颜色都不影响最终观感。 */
private val Ink = SolidColor(Color.Black)

private fun glassIcon(name: String, autoMirror: Boolean = false, block: IconScope.() -> Unit): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = GRID.dp,
        defaultHeight = GRID.dp,
        viewportWidth = GRID,
        viewportHeight = GRID,
        autoMirror = autoMirror,
    )
    IconScope(builder).block()
    return builder.build()
}

/**
 * 一个图标的画布。
 *
 * [pane] 是「玻璃片」（体 + 边），[stroke] 是纯线条，[solid] 是实心块；
 * 其余方法都是这三者的常用组合，写图标时按形状挑一个就行。
 */
private class IconScope(private val builder: ImageVector.Builder) {

    /** 纯线条：箭头、勾、分隔线这类开放形状。 */
    fun stroke(block: PathBuilder.() -> Unit) {
        builder.path(
            stroke = Ink,
            strokeAlpha = 1f,
            strokeLineWidth = RIM_WIDTH,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    /** 玻璃片：先铺一层半透明玻璃体，再压一圈实色边缘。 */
    fun pane(block: PathBuilder.() -> Unit) {
        builder.path(fill = Ink, fillAlpha = PANE_ALPHA, pathBuilder = block)
        stroke(block)
    }

    /** 实心块：圆点、实心小图标。 */
    fun solid(block: PathBuilder.() -> Unit) {
        builder.path(fill = Ink, fillAlpha = 1f, pathBuilder = block)
    }

    /** 玻璃圆片。 */
    fun circle(cx: Float, cy: Float, r: Float) = pane { circlePath(cx, cy, r) }

    /** 只描边的圆（内部要留白时用）。 */
    fun ring(cx: Float, cy: Float, r: Float) = stroke { circlePath(cx, cy, r) }

    /** 实心圆点。 */
    fun dot(cx: Float, cy: Float, r: Float) = solid { circlePath(cx, cy, r) }

    /** 玻璃圆角矩形。 */
    fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) =
        pane { rrectPath(l, t, r, b, rad) }

    /** 线段。 */
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = stroke {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }

    /** 开放折线，参数是扁平坐标 x1, y1, x2, y2 … */
    fun poly(vararg p: Float) = stroke {
        moveTo(p[0], p[1])
        var i = 2
        while (i + 1 < p.size) {
            lineTo(p[i], p[i + 1])
            i += 2
        }
    }

    /** 闭合多边形（玻璃片），参数同 [poly]。 */
    fun polyc(vararg p: Float) = pane {
        moveTo(p[0], p[1])
        var i = 2
        while (i + 1 < p.size) {
            lineTo(p[i], p[i + 1])
            i += 2
        }
        close()
    }

    /**
     * 圆弧。角度制，sweep 为正表示顺时针（屏幕坐标 y 向下）。
     * 超过半圈时自动切成两段，避免 [PathBuilder.arcTo] 的 large-arc 歧义。
     */
    fun arc(cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float) = stroke {
        if (kotlin.math.abs(sweepDeg) >= 359.9f) {
            circlePath(cx, cy, r)
        } else {
            val a0 = Math.toRadians(startDeg.toDouble())
            moveTo(cx + r * kotlin.math.cos(a0).toFloat(), cy + r * kotlin.math.sin(a0).toFloat())
            val a1 = Math.toRadians((startDeg + sweepDeg).toDouble())
            arcTo(
                horizontalEllipseRadius = r,
                verticalEllipseRadius = r,
                theta = 0f,
                isMoreThanHalf = kotlin.math.abs(sweepDeg) > 180f,
                isPositiveArc = sweepDeg > 0f,
                x1 = cx + r * kotlin.math.cos(a1).toFloat(),
                y1 = cy + r * kotlin.math.sin(a1).toFloat(),
            )
        }
    }
}

private fun PathBuilder.circlePath(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy)
    arcTo(r, r, 0f, true, true, cx + r, cy)
    arcTo(r, r, 0f, true, true, cx - r, cy)
    close()
}

private fun PathBuilder.rrectPath(l: Float, t: Float, r: Float, b: Float, rad: Float) {
    val cr = rad.coerceIn(0f, minOf((r - l) / 2f, (b - t) / 2f))
    moveTo(l + cr, t)
    lineTo(r - cr, t)
    arcTo(cr, cr, 0f, false, true, r, t + cr)
    lineTo(r, b - cr)
    arcTo(cr, cr, 0f, false, true, r - cr, b)
    lineTo(l + cr, b)
    arcTo(cr, cr, 0f, false, true, l, b - cr)
    lineTo(l, t + cr)
    arcTo(cr, cr, 0f, false, true, l + cr, t)
    close()
}
