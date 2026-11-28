package com.qzkt.timetable.ui.academic

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.Grading
import androidx.compose.material.icons.filled.HowToReg
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem

/** 教务页的四个页签：课表 / 成绩 / 考试 / 选课。 */
private val ACADEMIC_TABS = listOf(
    FloatingTabItem("课表", Icons.Default.CalendarMonth),
    FloatingTabItem("成绩", Icons.AutoMirrored.Filled.Grading),
    FloatingTabItem("考试", Icons.AutoMirrored.Filled.EventNote),
    FloatingTabItem("选课", Icons.Default.HowToReg),
)

/**
 * 教务页：课表、成绩、考试安排、选课的聚合入口，底部页签切换。
 *
 * 各子页面自己带 Scaffold 和状态逻辑，由外部以槽位传入；
 * 这里用 SaveableStateHolder 保活，切页签不丢课表的周次选择等状态。
 */
@Composable
fun AcademicScreen(
    timetableContent: @Composable () -> Unit,
    gradesContent: @Composable () -> Unit,
    courseSelectContent: @Composable () -> Unit,
    examsContent: @Composable () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val stateHolder = rememberSaveableStateHolder()

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f)) {
            when (tab) {
                0 -> stateHolder.SaveableStateProvider("academic_timetable") { timetableContent() }
                1 -> stateHolder.SaveableStateProvider("academic_grades") { gradesContent() }
                2 -> stateHolder.SaveableStateProvider("academic_exams") { examsContent() }
                else -> stateHolder.SaveableStateProvider("academic_course_select") { courseSelectContent() }
            }
        }
        // 液态玻璃胶囊底栏，与工具页 / 快递信息页同一套视觉
        FloatingTabBar(
            items = ACADEMIC_TABS,
            selectedIndex = tab,
            onSelect = { tab = it },
        )
    }
}
