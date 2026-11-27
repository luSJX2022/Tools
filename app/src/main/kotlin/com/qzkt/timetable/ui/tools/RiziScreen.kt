package com.qzkt.timetable.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.qzkt.timetable.data.rizi.RiziLogic
import com.qzkt.timetable.data.rizi.RiziStore
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/* ---------------- 「日子 · 倒数日」网页版的设计值（取自页面真实 CSS） ---------------- */

/**
 * 页面配色按角色定义。浅色是 CSS 原值（:root）；深色对应 [data-theme="dark"]。
 * Hero 大卡浅色主题下是墨绿底白字，深色主题下换成浅底深字（--dark-card 互换），原样保留。
 */
@Immutable
internal data class RiziColors(
    val bg: Color,
    val surface: Color,
    val surfaceSoft: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val accentDark: Color,
    val accentSoft: Color,
    val heroBg: Color,
    val heroText: Color,
    val heroDot: Color,
)

internal val RiziLight = RiziColors(
    bg = Color(0xFFF6F5F1),
    surface = Color(0xFFFFFFFF),
    surfaceSoft = Color(0xFFF0EFE9),
    text = Color(0xFF202522),
    muted = Color(0xFF838780),
    line = Color(0xFFE8E7E1),
    accent = Color(0xFFE86F51),
    accentDark = Color(0xFFD75D40),
    accentSoft = Color(0xFFFBE9E3),
    heroBg = Color(0xFF293C35),
    heroText = Color(0xFFF8F7F2),
    heroDot = Color(0xFFF1B49F),
)

internal val RiziDark = RiziColors(
    bg = Color(0xFF171A18),
    surface = Color(0xFF222623),
    surfaceSoft = Color(0xFF2B302C),
    text = Color(0xFFF0F1ED),
    muted = Color(0xFF9A9F99),
    line = Color(0xFF353A36),
    accent = Color(0xFFE86F51),
    accentDark = Color(0xFFE88A70),
    accentSoft = Color(0xFF49322B),
    heroBg = Color(0xFFDFE7DB),
    heroText = Color(0xFF233029),
    heroDot = Color(0xFFC96A4E),
)

/** 纯函数，便于单测：给定是否深色，返回对应配色。 */
internal fun riziColors(isDark: Boolean): RiziColors = if (isDark) RiziDark else RiziLight

/** 页面颜色。跟随 App 主题（QzktTheme），设置里切浅色 / 深色即时生效。 */
internal object RiziSkin {
    @Composable
    private fun colors(): RiziColors = riziColors(isSystemInDarkTheme())

    val bg: Color @Composable get() = colors().bg
    val surface: Color @Composable get() = colors().surface
    val surfaceSoft: Color @Composable get() = colors().surfaceSoft
    val text: Color @Composable get() = colors().text
    val muted: Color @Composable get() = colors().muted
    val line: Color @Composable get() = colors().line
    val accent: Color @Composable get() = colors().accent
    val accentDark: Color @Composable get() = colors().accentDark
    val accentSoft: Color @Composable get() = colors().accentSoft
    val heroBg: Color @Composable get() = colors().heroBg
    val heroText: Color @Composable get() = colors().heroText
    val heroDot: Color @Composable get() = colors().heroDot
}

private val FILTER_TITLES = mapOf("all" to "所有日子", "upcoming" to "正在期待", "past" to "已经走过")

private fun formatDate(date: LocalDate): String = "${date.year}年${date.monthValue}月${date.dayOfMonth}日"

private fun greeting(hour: Int): String = when {
    hour < 6 -> "夜深了，好梦相伴。"
    hour < 11 -> "早上好，今天也很特别。"
    hour < 14 -> "中午好，记得好好休息。"
    hour < 18 -> "下午好，过得怎么样？"
    else -> "晚上好，辛苦了。"
}

private val WEEKDAYS = listOf("星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六")

/** 主题色非法时回退默认橘红（网页版 updateColorSelection 的对齐行为）。纯函数，单测可用。 */
internal fun safeColor(hex: String): Color {
    val cleaned = hex.trim().lowercase()
    if (!Regex("^#[0-9a-f]{6}$").matches(cleaned)) return Color(0xFFE86F51)
    return Color(
        red = cleaned.substring(1, 3).toInt(16),
        green = cleaned.substring(3, 5).toInt(16),
        blue = cleaned.substring(5, 7).toInt(16),
        alpha = 255,
    )
}

/**
 * 「日子 · 倒数日」网页版（用户提供的单文件 HTML）的原生复刻。
 *
 * 布局按网页版的手机断点：问候语 + 最近期待大卡 + 筛选页签 + 卡片列表，
 * 新建 / 编辑走弹层。数据存 filesDir/rizi.json，字段名与网页版 localStorage 一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RiziScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val store = remember { RiziStore(context) }

    var today by remember { mutableStateOf(LocalDate.now()) }
    var events by remember { mutableStateOf(store.load()) }
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<RiziStore.Event?>(null) }
    var dialogOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<RiziStore.Event?>(null) }
    val yearView = remember { mutableStateSetOf<String>() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun toast(message: String) = scope.launch { snackbar.showSnackbar(message) }

    // 网页版在 visibilitychange / focus 时重算天数；等价做法：回到前台刷新「今天」
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && today != LocalDate.now()) {
                today = LocalDate.now()
                events = store.load()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun persist(updated: List<RiziStore.Event>) {
        events = updated
        store.save(updated)
    }

    val visible = remember(events, filter, query, today) {
        RiziLogic.filterVisible(events, filter, query, today)
    }
    val hero = remember(events, today) { RiziLogic.heroEvent(events, today) }

    fun openCreate() {
        editing = null
        dialogOpen = true
    }

    Scaffold(
        containerColor = RiziSkin.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("倒数日") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) query = ""
                    }) {
                        Icon(
                            if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = if (searchOpen) "关闭搜索" else "搜索日子",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = ::openCreate,
                containerColor = RiziSkin.accent,
                contentColor = Color.White,
            ) {
                Icon(Icons.Default.Add, contentDescription = "新建倒数日")
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${formatDate(today)} · ${WEEKDAYS[today.dayOfWeek.value % 7]}",
                fontSize = 12.sp,
                color = RiziSkin.muted,
            )
            Text(
                text = greeting(LocalDateTime.now().hour),
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = RiziSkin.text,
            )

            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索日子…", color = RiziSkin.muted, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                )
            }

            HeroCard(hero = hero, onAdd = ::openCreate)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("all" to "全部", "upcoming" to "未来", "past" to "过去").forEach { (key, label) ->
                    FilterChip(
                        selected = filter == key,
                        onClick = { filter = key },
                        label = { Text(label, fontSize = 12.sp) },
                        colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
                            containerColor = RiziSkin.surfaceSoft,
                            labelColor = RiziSkin.muted,
                            selectedContainerColor = RiziSkin.surface,
                            selectedLabelColor = RiziSkin.text,
                        ),
                        border = if (filter == key) BorderStroke(1.dp, RiziSkin.line) else null,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(text = "${visible.size} 个记录", fontSize = 12.sp, color = RiziSkin.muted)
            }

            Text(
                text = if (query.isNotBlank()) "搜索结果" else FILTER_TITLES[filter].orEmpty(),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = RiziSkin.text,
            )

            if (visible.isEmpty()) {
                EmptyState(query = query, hasEvents = events.isNotEmpty(), onAdd = ::openCreate)
            } else {
                visible.forEach { (event, info) ->
                    DayCard(
                        event = event,
                        info = info,
                        showYears = event.id in yearView,
                        onToggleYears = {
                            if (event.id in yearView) yearView.remove(event.id) else yearView.add(event.id)
                        },
                        onEdit = { editing = event; dialogOpen = true },
                        onDelete = { pendingDelete = event },
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }

    if (dialogOpen) {
        EventDialog(
            initial = editing,
            onDismiss = { dialogOpen = false },
            onSave = { data ->
                val existed = events.any { it.id == data.id }
                val updated = if (existed) {
                    events.map { if (it.id == data.id) data else it }
                } else {
                    events + data
                }
                persist(updated)
                dialogOpen = false
                toast(if (existed) "修改已保存" else "新的期待已记下")
            },
        )
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除倒数日") },
            text = { Text("确定删除“${deleteTarget.title}”吗？此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    persist(events.filterNot { it.id == deleteTarget.id })
                    yearView.remove(deleteTarget.id)
                    pendingDelete = null
                    toast("已删除这个日子")
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

/** Hero：最近的期待；没有期待时给空态和「添加」按钮（对应网页版 renderHero）。 */
@Composable
private fun HeroCard(hero: Pair<RiziStore.Event, RiziLogic.Info>?, onAdd: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    if (hero == null) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = RiziSkin.heroBg),
        ) {
            Column(Modifier.padding(25.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(6.dp).background(RiziSkin.heroDot, CircleShape))
                    Text(
                        "留一点期待",
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        color = RiziSkin.heroText.copy(alpha = 0.72f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("下一个特别的日子，由你定义。", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = RiziSkin.heroText)
                Spacer(Modifier.height(8.dp))
                Text("生日、旅行、纪念日，都值得认真倒数。", fontSize = 13.sp, color = RiziSkin.heroText.copy(alpha = 0.65f))
                Spacer(Modifier.height(16.dp))
                AccentButton("添加倒数日", onAdd)
            }
        }
        return
    }
    val (event, info) = hero
    val startedYearsAgo = event.repeat && info.target.year != info.original.year
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = RiziSkin.heroBg),
    ) {
        Row(modifier = Modifier.padding(25.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(6.dp).background(RiziSkin.heroDot, CircleShape))
                    Text(
                        text = when {
                            info.isToday -> "就是今天"
                            event.repeat -> "最近的期待 · 每年重复"
                            else -> "最近的期待"
                        },
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        color = RiziSkin.heroText.copy(alpha = 0.72f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        event.title,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = RiziSkin.heroText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    HeroTag(event.category)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = formatDate(info.target) + if (startedYearsAgo) " · 始于 ${info.original.year}" else "",
                    fontSize = 13.sp,
                    color = RiziSkin.heroText.copy(alpha = 0.65f),
                )
                if (event.note.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        event.note,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = RiziSkin.heroText.copy(alpha = 0.62f),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = info.days.toString(),
                    fontFamily = FontFamily.Serif,
                    fontSize = 62.sp,
                    lineHeight = 62.sp,
                    color = RiziSkin.heroText,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (info.isToday) "days · 好好庆祝" else "days to go · 天后",
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = RiziSkin.heroText.copy(alpha = 0.75f),
                )
            }
        }
    }
}

@Composable
private fun HeroTag(text: String) {
    Box(
        Modifier
            .border(1.dp, RiziSkin.heroText.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(text, fontSize = 10.sp, color = RiziSkin.heroText.copy(alpha = 0.85f))
    }
}

@Composable
internal fun AccentButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(RiziSkin.accent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** 一张日子卡片：分类 / 标题 / 日期 / 大数字；过去的日子可把单位在天 ↔ 年之间切换。 */
@Composable
private fun DayCard(
    event: RiziStore.Event,
    info: RiziLogic.Info,
    showYears: Boolean,
    onToggleYears: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val cardColor = safeColor(event.color)
    val canToggleYears = !info.isToday && !info.upcoming
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, RiziSkin.line),
        colors = CardDefaults.cardColors(containerColor = RiziSkin.surface),
    ) {
        Column(Modifier.padding(21.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(Modifier.size(8.dp).background(cardColor, CircleShape))
                    Text(event.category.ifBlank { "生活" }, fontSize = 11.sp, color = RiziSkin.muted)
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "编辑 ${event.title}", tint = RiziSkin.muted, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "删除 ${event.title}", tint = RiziSkin.muted, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                event.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = RiziSkin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = formatDate(info.target) + if (event.repeat) " · 每年" else "",
                fontSize = 11.sp,
                color = RiziSkin.muted,
            )
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = if (showYears) RiziLogic.formatYears(info.days) else info.days.toString(),
                    fontFamily = FontFamily.Serif,
                    fontSize = 34.sp,
                    lineHeight = 34.sp,
                    color = cardColor,
                )
                Spacer(Modifier.width(7.dp))
                val unitLabel = when {
                    info.isToday -> "就是今天"
                    !info.upcoming && showYears -> "年前"
                    !info.upcoming -> "天前"
                    else -> "天后"
                }
                if (canToggleYears) {
                    Text(
                        text = unitLabel,
                        fontSize = 11.sp,
                        color = RiziSkin.muted,
                        modifier = Modifier
                            .clickable(onClick = onToggleYears)
                            .padding(bottom = 3.dp),
                    )
                } else {
                    Text(
                        text = unitLabel,
                        fontSize = 11.sp,
                        color = RiziSkin.muted,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (info.isToday) {
                    Box(
                        Modifier
                            .background(RiziSkin.accentSoft, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text("值得庆祝", fontSize = 10.sp, color = RiziSkin.accentDark)
                    }
                } else if (event.repeat) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Repeat, contentDescription = null, tint = RiziSkin.muted, modifier = Modifier.size(13.dp))
                        Text("每年重复", fontSize = 10.sp, color = RiziSkin.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(query: String, hasEvents: Boolean, onAdd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, RiziSkin.line, RoundedCornerShape(22.dp))
            .padding(vertical = 44.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(58.dp)
                .background(RiziSkin.surfaceSoft, RoundedCornerShape(19.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Event, contentDescription = null, tint = RiziSkin.muted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = when {
                query.isNotBlank() -> "没有找到相关日子"
                hasEvents -> "这个分类还没有记录"
                else -> "还没有记录"
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = RiziSkin.text,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (query.isNotBlank()) "换个关键词试试，或新建一个倒数日。" else "添加一个值得等待或纪念的日子吧。",
            fontSize = 12.sp,
            color = RiziSkin.muted,
        )
        Spacer(Modifier.height(16.dp))
        AccentButton("新建倒数日", onAdd)
    }
}

/** 只读的「目标日期」字段：整块可点，弹出系统的日期选择器。 */
@Composable
private fun DateField(value: String, isValid: Boolean, onOpen: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, if (isValid) RiziSkin.line else RiziSkin.accent, RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("目标日期", fontSize = 11.sp, color = RiziSkin.muted)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (isValid) value else "请选择日期",
                    fontSize = 15.sp,
                    color = RiziSkin.text,
                )
            }
            Icon(Icons.Default.Event, contentDescription = "选择日期", tint = RiziSkin.muted)
        }
    }
}

/** 新建 / 编辑弹层。字段与网页版表单一一对应；[initial] 为空表示新建。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventDialog(
    initial: RiziStore.Event?,
    onDismiss: () -> Unit,
    onSave: (RiziStore.Event) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var dateText by remember { mutableStateOf(initial?.date ?: LocalDate.now().plusDays(30).toString()) }
    var category by remember { mutableStateOf(initial?.category ?: RiziStore.CATEGORY_LIFE) }
    var color by remember {
        mutableStateOf((initial?.color ?: RiziStore.DEFAULT_COLOR).lowercase())
    }
    var customColor by remember {
        mutableStateOf(initial != null && !RiziStore.PRESET_COLORS.contains((initial.color).lowercase()))
    }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var repeat by remember { mutableStateOf(initial?.repeat ?: false) }
    var error by remember { mutableStateOf("") }
    var datePickerOpen by remember { mutableStateOf(false) }

    val parsedDate = remember(dateText) { runCatching { LocalDate.parse(dateText) }.getOrNull() }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = parsedDate
            ?.atStartOfDay(ZoneOffset.UTC)
            ?.toInstant()
            ?.toEpochMilli(),
    )

    if (datePickerOpen) {
        DatePickerDialog(
            onDismissRequest = { datePickerOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        dateText = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC)
                            .toLocalDate()
                            .toString()
                    }
                    datePickerOpen = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { datePickerOpen = false }) { Text("取消") } },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    fun submit() {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) {
            error = "请给这个日子起一个名字。"
            return
        }
        val date = parsedDate ?: run {
            error = "请选择一个有效的目标日期。"
            return
        }
        onSave(
            RiziStore.Event(
                id = initial?.id ?: "${System.currentTimeMillis()}-${(1000..9999).random()}",
                title = trimmedTitle.take(30),
                date = date.toString(),
                category = category,
                color = color.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) } ?: RiziStore.DEFAULT_COLOR,
                note = note.trim().take(120),
                repeat = repeat,
                createdAt = initial?.createdAt ?: System.currentTimeMillis(),
            ),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新建倒数日" else "编辑倒数日") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(30) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("日子名称") },
                    placeholder = { Text("例如：出发去旅行") },
                    singleLine = true,
                )
                DateField(
                    value = if (parsedDate != null) formatDate(parsedDate) else dateText,
                    isValid = parsedDate != null,
                    onOpen = { datePickerOpen = true },
                )
                Text("分类", fontSize = 12.sp, color = RiziSkin.muted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RiziStore.CATEGORIES.chunked(3).forEach { rowCategories ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            rowCategories.forEach { option ->
                                FilterChip(
                                    selected = category == option,
                                    onClick = { category = option },
                                    label = { Text(option, fontSize = 12.sp) },
                                )
                            }
                        }
                    }
                }
                Text("主题颜色", fontSize = 12.sp, color = RiziSkin.muted)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RiziStore.PRESET_COLORS.forEach { preset ->
                        val selected = !customColor && color == preset
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(safeColor(preset), CircleShape)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) RiziSkin.surface else RiziSkin.line,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    color = preset
                                    customColor = false
                                },
                        )
                    }
                }
                OutlinedTextField(
                    value = if (customColor) color else "",
                    onValueChange = {
                        customColor = true
                        color = it.take(7)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("自定义颜色，如 #6d9482") },
                    singleLine = true,
                    leadingIcon = {
                        Box(
                            Modifier
                                .size(18.dp)
                                .background(safeColor(color), CircleShape)
                                .border(1.dp, RiziSkin.line, CircleShape),
                        )
                    },
                    trailingIcon = {
                        if (customColor && !Regex("^#[0-9a-fA-F]{6}$").matches(color)) {
                            Text("格式不对", fontSize = 10.sp, color = Color(0xFFD95440))
                        }
                    },
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(120) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("备注（可选）") },
                    placeholder = { Text("写下一点期待或回忆…") },
                    minLines = 2,
                )
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("每年重复", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = RiziSkin.text)
                        Text("适合生日和纪念日，自动倒数下一次", fontSize = 11.sp, color = RiziSkin.muted)
                    }
                    Switch(checked = repeat, onCheckedChange = { repeat = it })
                }
                if (error.isNotEmpty()) {
                    Text(error, fontSize = 12.sp, color = Color(0xFFD95440))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) {
                Text(
                    if (initial == null) "保存日子" else "保存修改",
                    color = RiziSkin.accentDark,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
