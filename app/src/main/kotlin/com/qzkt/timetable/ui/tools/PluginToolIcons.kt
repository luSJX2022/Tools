package com.qzkt.timetable.ui.tools

import androidx.compose.ui.graphics.vector.ImageVector
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 插件工具的图标名 → 图标。
 *
 * 插件跑在 :core 上（纯 Kotlin，放不了 ImageVector），所以 [com.qzkt.kotion.ToolDescriptor.icon]
 * 只能给**名字**；宿主这边按名字查表渲染。
 *
 * 表里没收录的名字（插件写了别的字，或者拼错了）一律走默认图标 [GlassIcons.Extension]，
 * 不会因此注册失败 —— 图标是装饰，不该拦住插件可用。
 */
object PluginToolIcons {

    /** 宿主支持的图标名。第三方插件写这里的任意一个即可。 */
    val NAMES: Set<String> = setOf(
        "AccountBalanceWallet",
        "Assignment",
        "AutoAwesome",
        "Bookmark",
        "CalendarMonth",
        "CameraAlt",
        "CheckCircle",
        "Description",
        "Download",
        "Edit",
        "EventNote",
        "Extension",
        "Favorite",
        "FileOpen",
        "Folder",
        "Grading",
        "History",
        "Image",
        "Layers",
        "Link",
        "List",
        "LocalShipping",
        "MenuBook",
        "Movie",
        "Palette",
        "Person",
        "PlaylistPlay",
        "QrCodeScanner",
        "Quiz",
        "School",
        "Search",
        "Security",
        "Send",
        "Settings",
        "Share",
        "ShowChart",
        "Spellcheck",
        "Tune",
        "VideoLibrary",
        "Widgets",
    )

    private val ICONS: Map<String, ImageVector> = mapOf(
        "AccountBalanceWallet" to GlassIcons.AccountBalanceWallet,
        "Assignment" to GlassIcons.Assignment,
        "AutoAwesome" to GlassIcons.AutoAwesome,
        "Bookmark" to GlassIcons.Bookmark,
        "CalendarMonth" to GlassIcons.CalendarMonth,
        "CameraAlt" to GlassIcons.CameraAlt,
        "CheckCircle" to GlassIcons.CheckCircle,
        "Description" to GlassIcons.Description,
        "Download" to GlassIcons.Download,
        "Edit" to GlassIcons.Edit,
        "EventNote" to GlassIcons.EventNote,
        "Extension" to GlassIcons.Extension,
        "Favorite" to GlassIcons.Favorite,
        "FileOpen" to GlassIcons.FileOpen,
        "Folder" to GlassIcons.Folder,
        "Grading" to GlassIcons.Grading,
        "History" to GlassIcons.History,
        "Image" to GlassIcons.Image,
        "Layers" to GlassIcons.Layers,
        "Link" to GlassIcons.Link,
        "List" to GlassIcons.List,
        "LocalShipping" to GlassIcons.LocalShipping,
        "MenuBook" to GlassIcons.MenuBook,
        "Movie" to GlassIcons.Movie,
        "Palette" to GlassIcons.Palette,
        "Person" to GlassIcons.Person,
        "PlaylistPlay" to GlassIcons.PlaylistPlay,
        "QrCodeScanner" to GlassIcons.QrCodeScanner,
        "Quiz" to GlassIcons.Quiz,
        "School" to GlassIcons.School,
        "Search" to GlassIcons.Search,
        "Security" to GlassIcons.Security,
        "Send" to GlassIcons.Send,
        "Settings" to GlassIcons.Settings,
        "Share" to GlassIcons.Share,
        "ShowChart" to GlassIcons.ShowChart,
        "Spellcheck" to GlassIcons.Spellcheck,
        "Tune" to GlassIcons.Tune,
        "VideoLibrary" to GlassIcons.VideoLibrary,
        "Widgets" to GlassIcons.Widgets,
    )

    /** 按名字取图标；名字不认识（或没给）用默认插件图标。 */
    fun resolve(name: String?): ImageVector =
        ICONS[name?.trim().orEmpty()] ?: GlassIcons.Extension
}
