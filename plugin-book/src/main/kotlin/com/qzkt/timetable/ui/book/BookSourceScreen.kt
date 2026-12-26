package com.qzkt.timetable.ui.book

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.qzkt.timetable.data.book.CustomBookSource
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassIconBadge
import com.qzkt.timetable.ui.common.GlassSectionHeader
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 图书源管理：切换内置 / 自定义在线书源，添加或删除自定义源。
 *
 * 结构和影视的「源管理」一致 —— 从「图书 → 设置 → 源管理」进来，
 * 独立页面而不是弹窗：书源列表本身就有好几行，弹窗里塞不下还不好滚动。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSourceScreen(
    viewModel: BookViewModel,
    onBack: () -> Unit,
) {
    val selectedSourceKey by viewModel.sourceKey.collectAsStateWithLifecycle()
    val customSources by viewModel.customSources.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CustomBookSource?>(null) }

    val sources = viewModel.availableSources

    Scaffold(
        // 玻璃要采样 App 的渐变背景，Scaffold 自身必须透明，否则会盖住背景
        containerColor = Color.Transparent,
        topBar = {
            GlassTopBar(
                masked = false,
                title = "图书源管理",
                subtitle = "共 ${sources.size} 个可用书源 · 内置 + 自定义",
                onBack = onBack,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(
                horizontal = UiTokens.spaceLg,
                vertical = UiTokens.spaceSm,
            ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            item(key = "header") {
                GlassSectionHeader(
                    title = "在线书源",
                    subtitle = "共 " + sources.size + " 个可用书源",
                )
            }

            if (sources.isEmpty()) {
                item(key = "empty") {
                    GlassEmptyState(
                        icon = GlassIcons.MenuBook,
                        title = "没有可用书源",
                        message = "添加一个自定义书源，或检查网络后重新进入本页",
                    )
                }
            } else {
                items(sources, key = { it.key }) { source ->
                    val custom = customSources.firstOrNull { it.key == source.key }
                    BookSourceRow(
                        name = source.name,
                        key = source.key,
                        selected = source.key == selectedSourceKey,
                        isCustom = custom != null,
                        onSelect = { viewModel.setOnlineSource(source.key) },
                        onDelete = custom?.let { { pendingDelete = it } },
                    )
                }
            }

            item(key = "add") {
                Button(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(GlassIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(UiTokens.spaceXs))
                    Text("添加自定义书源")
                }
                Text(
                    text = "小说站没有统一接口，需要填几条 CSS 选择器；站点改版时自己改就行，不用等 App 更新。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = UiTokens.spaceXs),
                )
            }
        }
    }

    if (showAddDialog) {
        CustomBookSourceDialog(
            onDismiss = { showAddDialog = false },
            onSave = { source ->
                val error = viewModel.addCustomSource(source)
                if (error == null) showAddDialog = false
                error
            },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${target.name}」？") },
            text = { Text("删除后书源列表里不再出现，已经加进书架的书不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeCustomSource(target.key)
                    pendingDelete = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

/** 一个书源行：书名 + 单选 + 删除（自定义源才有）。 */
@Composable
private fun BookSourceRow(
    name: String,
    key: String,
    selected: Boolean,
    isCustom: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    // 每个书源一张玻璃卡片，行间靠卡片自身的间距分隔，不再需要分割线
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceMd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconBadge(icon = GlassIcons.MenuBook)
            Spacer(Modifier.width(UiTokens.spaceMd))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (selected) {
                        Spacer(Modifier.width(UiTokens.spaceSm))
                        Text(
                            text = "使用中",
                            fontSize = UiTokens.textMicro,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(AbsoluteRoundedCornerShape(UiTokens.radiusXs))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                .padding(horizontal = UiTokens.spaceXs, vertical = UiTokens.spaceXxs),
                        )
                    }
                }
                Text(
                    text = if (isCustom) "自定义书源 · " + key.removePrefix("custom:") else "内置书源",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        GlassIcons.DeleteOutline,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            RadioButton(selected = selected, onClick = onSelect)
        }
    }
}

/**
 * 添加自定义书源的弹窗：填站点地址 + 几个 CSS 选择器。
 *
 * 小说站没有像影视站那样的统一接口，每家 HTML 都不一样，所以只能让用户
 * 把「哪个选择器是搜索结果 / 目录 / 正文」告诉程序。字段说明直接写在输入框下面，
 * 用户拿着浏览器 F12 就能填对。
 */
@Composable
fun CustomBookSourceDialog(
    onDismiss: () -> Unit,
    /** 返回 null 表示保存成功，否则是给用户看的错误。 */
    onSave: (CustomBookSource) -> String?,
) {
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var searchUrl by remember { mutableStateOf("") }
    var resultSelector by remember { mutableStateOf("") }
    var titleSelector by remember { mutableStateOf("a") }
    var chapterSelector by remember { mutableStateOf("") }
    var contentSelector by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加自定义书源") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "小说站没有统一接口，需要告诉 App 页面上哪块是搜索结果、目录和正文。" +
                        "用浏览器打开目标站，F12 看元素的 class / id 就能填。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("书源名称") },
                    placeholder = { Text("例如：某某小说") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("站点地址") },
                    placeholder = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = searchUrl,
                    onValueChange = { searchUrl = it },
                    label = { Text("搜索地址（{kw} 会被替换）") },
                    placeholder = { Text("https://example.com/search/{kw}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = resultSelector,
                    onValueChange = { resultSelector = it },
                    label = { Text("搜索结果选择器") },
                    placeholder = { Text(".bookbox") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = titleSelector,
                    onValueChange = { titleSelector = it },
                    label = { Text("书名 / 链接选择器（结果块内）") },
                    placeholder = { Text("h4 a") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chapterSelector,
                    onValueChange = { chapterSelector = it },
                    label = { Text("章节目录选择器（书籍页内）") },
                    placeholder = { Text(".listmain a") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = contentSelector,
                    onValueChange = { contentSelector = it },
                    label = { Text("正文选择器（章节页内）") },
                    placeholder = { Text("#content") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val result = onSave(
                    CustomBookSource(
                        name = name,
                        baseUrl = baseUrl,
                        searchUrl = searchUrl,
                        resultSelector = resultSelector,
                        titleSelector = titleSelector,
                        chapterSelector = chapterSelector,
                        contentSelector = contentSelector,
                    ),
                )
                error = result
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}