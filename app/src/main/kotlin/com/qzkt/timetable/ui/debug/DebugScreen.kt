package com.qzkt.timetable.ui.debug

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.qzkt.timetable.jw.RawExchange
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons

/**
 * 调试页：看最近几次接口请求的地址和原始返回。
 *
 * 各校强智返回的字段名差异很大，当课表显示不出内容时，先来这里看原始 JSON，
 * 再到 `FieldAliases` 里补一条键名即可。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugScreen(exchanges: List<RawExchange>, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "接口原始返回",
                subtitle = "最近 ${exchanges.size} 次请求",
                onBack = onBack,
            )
        },
    ) { padding ->
        if (exchanges.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = UiTokens.spaceXl),
                contentAlignment = Alignment.Center,
            ) {
                GlassEmptyState(
                    icon = GlassIcons.BugReport,
                    title = "还没有请求记录",
                    message = "先到设置页做一次「测试连接」，这里会显示学校返回的原始内容",
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(
                horizontal = UiTokens.spaceMd,
                vertical = UiTokens.spaceSm,
            ),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            item {
                Text(
                    text = "密码已在地址里打码。响应最多保留 4000 字。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(exchanges) { exchange -> ExchangeCard(exchange) }
        }
    }
}

@Composable
private fun ExchangeCard(exchange: RawExchange) {
    var expanded by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(UiTokens.spaceMd)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (exchange.ok) "OK" else "失败",
                    color = if (exchange.ok) Color(0xFF2E7D32) else Color(0xFFC62828),
                    fontWeight = FontWeight.Bold,
                    fontSize = UiTokens.textCaption,
                )
                Spacer(Modifier.padding(horizontal = UiTokens.spaceXs))
                Text(text = exchange.label, fontWeight = FontWeight.Medium, fontSize = UiTokens.textBody)
            }

            Spacer(Modifier.height(UiTokens.spaceXs))

            Text(
                text = exchange.url,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
            )

            Spacer(Modifier.height(UiTokens.spaceSm))
            HorizontalDivider()
            Spacer(Modifier.height(UiTokens.spaceSm))

            Text(
                text = exchange.responseSnippet.ifBlank { "(空响应)" },
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
            )

            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "收起" else "展开全文")
            }
        }
    }
}
