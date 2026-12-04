package com.qzkt.timetable.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.qzkt.timetable.ui.player.link.MediaQuality

/**
 * 清晰度选择的共用零件：解析首页的结果卡、批量页的每条结果、设置页的默认画质都用它。
 *
 * 只有一档（或平台没给分档）时调用方不该显示选择器 —— [hasChoice] 就是这个判断。
 */
internal fun hasChoice(qualities: List<MediaQuality>): Boolean = qualities.size > 1

/** 当前档位的显示文案；没有分档时给「默认」。 */
internal fun qualityLabelOf(qualities: List<MediaQuality>, key: String?): String =
    qualities.firstOrNull { it.key == key }?.label ?: qualities.firstOrNull()?.label ?: "默认"

/**
 * 「清晰度：1080P」按钮 + 可选档位弹窗。
 *
 * @param switching 正在换档（B站要再问一次接口），按钮转圈、弹窗里不让重复点。
 * @param onPick 用户选中一档；调用方负责换地址（本地挑或重新解析）。
 */
@Composable
internal fun QualityPicker(
    qualities: List<MediaQuality>,
    selectedKey: String?,
    switching: Boolean,
    onPick: (MediaQuality) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "选择清晰度",
    hint: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }

    TextButton(
        onClick = { expanded = true },
        enabled = !switching && hasChoice(qualities),
        modifier = modifier,
    ) {
        if (switching) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp).padding(end = 6.dp),
                strokeWidth = 2.dp,
            )
        }
        Text(
            text = "清晰度 " + qualityLabelOf(qualities, selectedKey),
            style = MaterialTheme.typography.bodySmall,
        )
    }

    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(title) },
            text = {
                Column {
                    hint?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    qualities.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            RadioButton(
                                selected = option.key == selectedKey,
                                onClick = {
                                    expanded = false
                                    onPick(option)
                                },
                                enabled = !switching,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = option.menuLabel, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) { Text("关闭") }
            },
        )
    }
}

/**
 * 设置页 / 批量页的「默认清晰度」限高选择：不限高（最高画质）/ 1080P / 720P / 480P。
 *
 * 存的是分辨率高（0=不限高），不是某个平台的具体档位 —— 各平台档位不一样，
 * 用限高才能统一表达「我要不超过这个清晰度的最高一档」。
 */
@Composable
internal fun MaxHeightPicker(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = listOf(0 to "最高画质", 1080 to "1080P", 720 to "720P", 480 to "480P")
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { (height, label) ->
            TextButton(onClick = { onChange(height) }) {
                Text(
                    text = if (value == height) "● $label" else label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (value == height) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
