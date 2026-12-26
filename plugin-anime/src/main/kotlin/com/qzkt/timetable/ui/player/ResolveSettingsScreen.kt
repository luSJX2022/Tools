package com.qzkt.timetable.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.SectionCard
import com.qzkt.timetable.ui.common.floatingBarOverlay
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.player.link.MediaPlatform
import com.qzkt.timetable.ui.player.link.ResolveAccountProfile
import com.qzkt.timetable.ui.player.link.ResolveAccountStore
import com.qzkt.timetable.ui.player.link.ResolveHistoryStore
import com.qzkt.timetable.ui.player.link.ResolveSettingsStore
import com.qzkt.timetable.ui.player.link.ResolveTaskCenter
import kotlinx.coroutines.launch

/**
 * 链接解析模块自己的设置页 —— 和全局设置页是两回事，改这里不影响应用其他部分。
 *
 * - 默认请求头：解析页 / 批量页没手填时兜底（防盗链站不用每次粘贴）。
 * - 记录解析历史开关。
 * - 清空解析历史 / 已结束下载任务的入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveSettingsScreen(
    onBack: () -> Unit,
    onSelectTab: (ResolveTab) -> Unit,
    onOpenWebLogin: (MediaPlatform) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { ResolveSettingsStore(context) }
    val historyStore = remember { ResolveHistoryStore(context) }
    val accountStore = remember { ResolveAccountStore(context) }
    val taskCenter = remember { ResolveTaskCenter.get(context) }
    val taskBadge by taskCenter.activeCount.collectAsState()
    val snackbarHost = remember { SnackbarHostState() }

    val saved = remember { settingsStore.load() }
    var defaultHeaders by remember { mutableStateOf(saved.defaultHeaders) }
    var saveHistory by remember { mutableStateOf(saved.saveHistory) }
    var downloadMaxHeight by remember { mutableStateOf(saved.downloadMaxHeight) }
    var accounts by remember { mutableStateOf(accountStore.entries()) }
    // 添加账号弹窗：null = 关闭，非空 = 打开并预选这个平台
    var addingPlatform by remember { mutableStateOf<MediaPlatform?>(null) }

    // 返回（按钮 / 系统返回键）与其他工具统一：退出整个解析模块回工具页，不在页签间绕圈
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            // 玻璃顶栏：副标题说明这个设置只作用于解析模块
            GlassTopBar(
                masked = false,
                title = "解析设置",
                subtitle = "只作用于链接解析模块",
                onBack = onBack,
            )
        },
        bottomBar = {
            // floatingBarOverlay：底栏不占布局，浮在内容之上，内容从胶囊底下穿过去
            ResolveTabBar(
                selected = ResolveTab.SETTINGS,
                onSelect = onSelectTab,
                taskBadge = taskBadge,
                modifier = Modifier.floatingBarOverlay(),
            )
        },
        snackbarHost = {
            // 提示条浮在胶囊之上，别被胶囊压住
            Box(modifier = Modifier.padding(bottom = floatingTabBarBottomInset())) {
                SnackbarHost(snackbarHost)
            }
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Top),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
                .padding(
                    start = UiTokens.spaceMd,
                    end = UiTokens.spaceMd,
                    top = UiTokens.spaceSm,
                    bottom = UiTokens.spaceSm + floatingTabBarBottomInset(),
                ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            SectionCard("账号") {
                Text(
                    text = "登录后解析时自动携带 Cookie，仅保存在本机。" +
                        "抖音的公开作品不用登录也能解析，登录只是多解锁「仅自己可见」的那部分。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceXs))
                for (platform in MediaPlatform.entries) {
                    val platformAccounts = accounts.filter { it.platform == platform }
                    val active = platformAccounts.firstOrNull { it.enabled } ?: platformAccounts.firstOrNull()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active?.avatar != null) {
                            AsyncImage(
                                model = active.avatar,
                                contentDescription = "账号头像",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(32.dp).clip(CircleShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = platform.label.take(1),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.width(UiTokens.spaceSm))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(platform.label, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(UiTokens.spaceSm))
                                Text(
                                    text = if (active != null) "已登录" else "未登录",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Text(
                                text = active?.let { account ->
                                    (account.username ?: account.name) +
                                        if (platformAccounts.size > 1) " · 共 ${platformAccounts.size} 个账号" else ""
                                } ?: platformLoginHint(platform),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { onOpenWebLogin(platform) }) {
                            Text(if (active == null) "登录" else "更换")
                        }
                        TextButton(onClick = { addingPlatform = platform }) { Text("手动") }
                    }
                    for (account in platformAccounts) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = account.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = account.enabled,
                                onCheckedChange = { on ->
                                    accountStore.setEnabled(account.id, on)
                                    accounts = accountStore.entries()
                                },
                            )
                            TextButton(onClick = {
                                accountStore.remove(account.id)
                                accounts = accountStore.entries()
                                scope.launch { snackbarHost.showSnackbar("已删除「${account.name}」") }
                            }) { Text("删除") }
                        }
                    }
                }
            }

            SectionCard("默认请求头") {
                Text(
                    text = "解析页和批量页没手填请求头时，用这里兜底。适合常年要带 Referer / Cookie 的站。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceSm))
                OutlinedTextField(
                    value = defaultHeaders,
                    onValueChange = { defaultHeaders = it },
                    label = { Text("每行一个「名称: 值」", style = MaterialTheme.typography.bodySmall) },
                    placeholder = {
                        Text(
                            "Referer: https://www.example.com/\nCookie: SESSDATA=…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard("下载清晰度") {
                Text(
                    text = "解析完默认选不超过这个清晰度的最高一档，批量解析也按它取；" +
                        "结果卡上随时能逐条改。选「最高画质」就是平台给到的最好一档。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(UiTokens.spaceXs))
                MaxHeightPicker(value = downloadMaxHeight, onChange = { downloadMaxHeight = it })
                Text(
                    text = "B站 1080P+ / 4K 需要登录账号并走 DASH；芒果 TV 会员档需要已登录的会员账号。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard("解析历史") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("记录解析历史", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "解析成功的链接记进首页「最近解析」，点一下重新解析",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = saveHistory, onCheckedChange = { saveHistory = it })
                }
                TextButton(onClick = {
                    historyStore.clear()
                    scope.launch { snackbarHost.showSnackbar("解析历史已清空") }
                }) { Text("清空解析历史") }
            }

            SectionCard("下载任务") {
                Text(
                    text = "删除已结束（完成 / 失败 / 取消）的任务记录，不影响已保存的文件；下载中的任务不受影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = {
                    taskCenter.clearFinished()
                    scope.launch { snackbarHost.showSnackbar("已结束的任务记录已清理") }
                }) { Text("清理已结束任务") }
            }

            Button(
                onClick = {
                    settingsStore.save(
                        ResolveSettingsStore.Settings(
                            defaultHeaders = defaultHeaders,
                            saveHistory = saveHistory,
                            downloadMaxHeight = downloadMaxHeight,
                        ),
                    )
                    scope.launch { snackbarHost.showSnackbar("已保存") }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存设置") }

            Text(
                text = "这里的设置只作用于链接解析模块，和全局设置页互不影响。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(UiTokens.spaceXl))
        }
    }

    addingPlatform?.let { initial ->
        AddAccountDialog(
            initialPlatform = initial,
            onDismiss = { addingPlatform = null },
            onSave = { platform, name, cookie ->
                accountStore.add(platform, name, cookie)
                accounts = accountStore.entries()
                addingPlatform = null
                scope.launch { snackbarHost.showSnackbar("已添加，解析${platform.label}链接时自动携带") }
                // 顺手补昵称 / 头像；接口挂了就保持备注名
                val id = accountStore.entries().firstOrNull()?.id
                scope.launch {
                    val profile = ResolveAccountProfile().fetch(platform, cookie)
                    if (id != null && profile != null) {
                        accountStore.updateProfile(id, profile.username, profile.avatar)
                        accounts = accountStore.entries()
                    }
                }
            },
        )
    }
}

/** 添加账号：选平台、填备注名和登录 Cookie。 */
/**
 * 未登录时账号那一行写什么。
 *
 * 抖音的**公开作品不用登录**就能解析（实测游客态就能从分享页拿到完整作品数据），
 * 登录只是多解锁「仅自己可见 / 好友可见」的那部分。写成「登录后可提升清晰度」
 * 会让人以为不登录就没法用。
 */
private fun platformLoginHint(platform: MediaPlatform): String = when (platform) {
    MediaPlatform.BILIBILI -> "登录后可提升清晰度或解锁会员内容"
    MediaPlatform.DOUYIN -> "公开作品不用登录也能解析，登录只解锁仅自己可见的作品"
    MediaPlatform.MANGOTV -> "登录后可看会员内容"
    MediaPlatform.MIGUVIDEO -> "登录后可看高清 / 蓝光（未登录最高 540P）"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccountDialog(
    initialPlatform: MediaPlatform,
    onDismiss: () -> Unit,
    onSave: (MediaPlatform, String, String) -> Unit,
) {
    var platform by remember { mutableStateOf(initialPlatform) }
    var name by remember { mutableStateOf("") }
    var cookie by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加账号") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 用 for 遍历枚举：forEach 在 @Composable 里会解析成 Java 的 Iterable.forEach(Consumer)，
                    // 非 inline，里面就不能调 @Composable
                    for (option in MediaPlatform.entries) {
                        FilterChip(
                            selected = platform == option,
                            onClick = { platform = option },
                            label = { Text(option.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("备注名（选填，区分大小号）", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = cookie,
                    onValueChange = { cookie = it },
                    label = { Text("登录 Cookie", style = MaterialTheme.typography.bodySmall) },
                    placeholder = {
                        Text(
                            when (platform) {
                                MediaPlatform.BILIBILI -> "SESSDATA=…（整段 Cookie 贴进来也行）"
                                MediaPlatform.DOUYIN -> "sessionid=…（整段 Cookie 贴进来也行）"
                                MediaPlatform.MANGOTV -> "HDCN=…（整段 Cookie 贴进来也行）"
                                MediaPlatform.MIGUVIDEO -> "UserInfo=用户id|用户token（整段 Cookie 贴进来也行）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodySmall,
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = when (platform) {
                        MediaPlatform.BILIBILI ->
                            "获取：电脑浏览器登录 bilibili.com → F12 → Network → 复制 Cookie（至少含 SESSDATA）。"
                        MediaPlatform.DOUYIN ->
                            "获取：电脑浏览器登录 douyin.com → F12 → Network → 复制 Cookie（至少含 sessionid）。"
                        MediaPlatform.MANGOTV ->
                            "获取：电脑浏览器登录 mgtv.com → F12 → Network → 复制 Cookie（至少含 HDCN）。"
                        MediaPlatform.MIGUVIDEO ->
                            "获取：电脑浏览器登录 www.miguvideo.com → F12 → Application → Cookies → " +
                                "找到 UserInfo，复制它的值（形如 用户id|用户token）。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(platform, name, cookie) },
                enabled = cookie.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}