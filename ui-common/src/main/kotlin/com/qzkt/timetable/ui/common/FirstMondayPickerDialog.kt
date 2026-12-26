package com.qzkt.timetable.ui.common

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 选「第 1 周周一」。
 *
 * 课表要显示具体日期就必须有这个锚点：知道第 1 周从哪天开始，才能算出每一周每一天是几月几号。
 * 用户随便点一天也行，这里会**自动归到那一周的周一**——否则他填了周三，
 * 整个学期的日期都会偏两天。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstMondayPickerDialog(
    current: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val initial = current.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        ?: LocalDate.now()

    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onConfirm(mondayOf(picked).toString())
                    }
                },
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        // **不要**同时传 title 和 headline：DatePicker 自带一个标题位，
        // 再塞两个会叠在一起（真机上标题重复、中间那句被切成两行还溢出屏幕）。
        // 这里只留一句说明，且用 bodyMedium —— headline 默认字号太大，窄屏必溢出。
        DatePicker(
            state = state,
            title = {
                Column(modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 12.dp)) {
                    Text(
                        "选择第 1 周的周一",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "点这一周里的任意一天，会自动归到周一",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }
}

/** 取这一周的周一。 */
// public：app 侧 FirstMondayPickerTest 跨模块引用它。
fun mondayOf(date: LocalDate): LocalDate =
    date.minusDays((date.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
