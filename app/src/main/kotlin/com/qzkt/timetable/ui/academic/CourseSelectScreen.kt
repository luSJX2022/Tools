package com.qzkt.timetable.ui.academic

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.qzkt.timetable.data.xsxk.XsxkRound
import com.qzkt.timetable.ui.CourseRoundsUiState
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 选课页（原生）：列出学生选课中心里的选课轮次。
 *
 * 数据来自学校的选课中心页面（会话 cookie 直拉，会话过期自动登录续上）；
 * 没有开放轮次时显示空态（和学校页面上的「未查询到数据」一致）。
 * 点某一轮的「进入选课」跳系统浏览器 —— 那一步是学校自己的重 JS 页面，
 * 在外部浏览器里登录一次就是长期登录态。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseSelectScreen(
    state: CourseRoundsUiState,
    onRefresh: () -> Unit,
    onSaveEntryUrl: (String) -> Unit,
    onBack: () -> Unit,
    onOpenWebLogin: () -> Unit = {},
) {
    val context = LocalContext.current

    fun openInBrowser(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        }
    }

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "选课",
                subtitle = if (state.rounds.isEmpty()) {
                    "学校选课中心开放的轮次"
                } else {
                    "${state.rounds.size} 个选课轮次"
                },
                onBack = onBack,
                actions = {
                    IconButton(onClick = onRefresh, enabled = !state.loading) {
                        Icon(GlassIcons.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                GlassLoadingState(message = "正在查询选课轮次…")
            }

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    // 底部不垫：悬浮底栏浮在内容之上，内容要能滚到胶囊底下
                    .padding(top = padding.calculateTopPadding()),
            ) {
                state.error?.let { error ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(UiTokens.spaceXl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GlassErrorState(message = error)
                        Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                            if (state.needsRelogin) {
                                Button(onClick = onOpenWebLogin) { Text("去应用内登录") }
                            }
                            OutlinedButton(onClick = onRefresh) { Text("重试") }
                        }
                        // 入口地址未知时给一个手动粘贴的地方（电脑上右键菜单项复制链接）
                        if (state.needsEntryUrl) {
                            Spacer(Modifier.height(UiTokens.spaceXl))
                            ManualEntryRow(onSave = onSaveEntryUrl)
                        }
                        // 试过的候选入口 + 各自的内容摘要：发截图给开发就能对着真实页面写解析
                        if (state.tried.isNotEmpty()) {
                            Spacer(Modifier.height(UiTokens.spaceMd))
                            Text(
                                text = "试过的入口：\n" + state.tried.joinToString("\n") { c ->
                                    "${c.url}\n　└ ${c.snippet.take(120)}"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (state.entrySnippet.isNotBlank()) {
                            Spacer(Modifier.height(UiTokens.spaceLg))
                            Text(
                                text = "入口页面内容（前 600 字）：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(UiTokens.spaceXs))
                            Text(
                                text = state.entrySnippet,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = UiTokens.spaceXs),
                            )
                        }
                    }
                }

                if (state.error == null) {
                    if (state.rounds.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(UiTokens.spaceXl),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassEmptyState(
                                icon = GlassIcons.School,
                                title = "当前没有开放的选课轮次",
                                message = "学校开放选课后，轮次会显示在这里。",
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
                            contentPadding = PaddingValues(
                                start = UiTokens.spaceMd,
                                top = UiTokens.spaceSm,
                                end = UiTokens.spaceMd,
                                bottom = UiTokens.spaceXl + floatingTabBarBottomInset(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                        ) {
                            items(state.rounds, key = { it.name + it.term }) { round ->
                                RoundCard(
                                    round = round,
                                    onEnter = { round.entryUrl?.let { openInBrowser(it) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundCard(round: XsxkRound, onEnter: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(UiTokens.spaceLg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = round.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                )
                val meta = listOf(round.term, round.time).filter { it.isNotBlank() }
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(UiTokens.spaceXxs))
                    Text(
                        text = meta.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (round.entryUrl != null) {
                Button(onClick = onEnter) { Text("进入选课") }
            }
        }
    }
}

/** 手动粘贴选课中心网址（电脑上右键菜单里的「学生选课中心」→ 复制链接地址）。 */
@Composable
private fun ManualEntryRow(onSave: (String) -> Unit) {
    var manualUrl by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "也可以手动设置选课入口：在学校电脑上右键左侧菜单的「学生选课中心」→ 复制链接地址，粘贴到这里：",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(UiTokens.spaceSm))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            OutlinedTextField(
                value = manualUrl,
                onValueChange = { manualUrl = it },
                placeholder = { Text("https://…", style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val url = manualUrl.trim()
                    if (url.isNotBlank()) onSave(url)
                },
            ) { Text("保存") }
        }
    }
}
