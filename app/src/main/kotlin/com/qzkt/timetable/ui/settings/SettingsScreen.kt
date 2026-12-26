package com.qzkt.timetable.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassIcons
import com.qzkt.timetable.ui.common.GlassListRow
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens

/**
 * 设置首页：只列分类入口，真正的设置项都在二级子页里。
 *
 * 之前这里把所有设置铺成一条长列表（个性化 / 存储 / 备份 / 插件 / 日志 / 关于），
 * 想改一项得先滚过一大半屏幕。现在改成「入口 + 子页」：首页一眼看清有哪几类设置，
 * 点进去才是那一类的具体项，也好找。
 *
 * 这里只放**通用**设置。模块专属项留在各自模块里 —— 影视的源管理与内容过滤在
 * 影视页的「设置」页签，学期 / 作息 / 上课提醒在课表页右上角「教务账号」，
 * 阅读偏好在图书页的「设置」页签。同一个开关只存一份，不会出现改了一处
 * 另一处没跟着变的情况。
 */
@Composable
fun SettingsScreen(
    onOpenPersonalization: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    Scaffold(
        topBar = {
            // 设置是底栏页签（顶级页），顶栏既没有返回也没有菜单
            GlassTopBar(
                masked = false,
                title = "设置",
                subtitle = "外观 · 数据 · 插件 · 关于",
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // 设置是底栏页签：底部留白让出悬浮胶囊，最后一张卡才能滑到胶囊上方
                .padding(
                    start = UiTokens.spaceMd,
                    end = UiTokens.spaceMd,
                    top = UiTokens.spaceSm,
                    bottom = UiTokens.spaceSm + floatingTabBarBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            SettingsEntryGroup(
                title = "外观",
                subtitle = "主题与配色",
                entries = listOf(
                    SettingsEntry(
                        title = "个性化",
                        subtitle = "主题模式、强调色、浅色与深色背景",
                        icon = GlassIcons.Palette,
                        onClick = onOpenPersonalization,
                    ),
                ),
            )
            SettingsEntryGroup(
                title = "应用",
                subtitle = "占用与数据",
                entries = listOf(
                    SettingsEntry(
                        title = "存储与缓存",
                        subtitle = "软件占用、播放与图片缓存清理",
                        icon = GlassIcons.SdStorage,
                        onClick = onOpenStorage,
                    ),
                    SettingsEntry(
                        title = "数据备份",
                        subtitle = "导出 / 导入设置、书架与追番进度",
                        icon = GlassIcons.Save,
                        onClick = onOpenBackup,
                    ),
                ),
            )
            SettingsEntryGroup(
                title = "扩展与排查",
                subtitle = "插件、日志与版本",
                entries = listOf(
                    SettingsEntry(
                        title = "插件管理",
                        subtitle = "安装、启用与移除工具插件",
                        icon = GlassIcons.Extension,
                        onClick = onOpenPlugins,
                    ),
                    SettingsEntry(
                        title = "应用日志",
                        subtitle = "运行与崩溃记录，可复制或导出",
                        icon = GlassIcons.Description,
                        onClick = onOpenLogs,
                    ),
                    SettingsEntry(
                        title = "关于",
                        subtitle = "当前版本与检查更新",
                        icon = GlassIcons.Info,
                        onClick = onOpenAbout,
                    ),
                ),
            )
            SettingsNote(
                "模块自己的设置留在模块里：影视的源管理与内容过滤在影视页的「设置」页签，" +
                    "学期 / 作息 / 上课提醒在课表页右上角「教务账号」，阅读偏好在图书页的「设置」页签。",
            )
        }
    }
}

/** 一个分类入口：标题 + 一句说明 + 图标。 */
private data class SettingsEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

/** 一组分类入口：分组标题 + 一张卡，卡里每行一个入口。 */
@Composable
private fun SettingsEntryGroup(
    title: String,
    subtitle: String,
    entries: List<SettingsEntry>,
) {
    GlassSectionHeader(title = title, subtitle = subtitle)
    GlassCard {
        Column {
            entries.forEachIndexed { index, entry ->
                if (index > 0) {
                    // 分隔线留出和列表行一样的左右内边距，别贴着卡片边
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                }
                GlassListRow(
                    title = entry.title,
                    subtitle = entry.subtitle,
                    icon = entry.icon,
                    trailing = {
                        Icon(
                            GlassIcons.KeyboardArrowRight,
                            contentDescription = null,
                        )
                    },
                    onClick = entry.onClick,
                )
            }
        }
    }
}

/** 页尾的一句说明。 */
@Composable
private fun SettingsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(
            start = UiTokens.spaceSm,
            end = UiTokens.spaceSm,
            top = UiTokens.spaceXs,
            bottom = UiTokens.spaceXs,
        ),
    )
}
