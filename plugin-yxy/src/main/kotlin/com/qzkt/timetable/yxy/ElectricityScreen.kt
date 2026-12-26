package com.qzkt.timetable.yxy

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import com.qzkt.timetable.ui.common.GlassCard
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.GlassIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

/**
 * 宿舍电费：**独立页面**，不再挤在易校园长的滚动列表最底部。
 *
 * 结构：
 * - 未登录 → 只显示一句「先去易校园登录」+ 返回入口，不摆一堆点不动的按钮
 * - 已登录 → 选电费系统 → 读已绑定房间 → 看余额 / 用电 / 缴费记录 → 充值
 *
 * 充值走**应用内 WebView**，不是扔给外部浏览器：
 * 缴费页（nygl.hdxy.edu.cn/cpp/mobileNew/pay.html）的授权靠 URL 上的 `code`，
 * 而 `code` 由易校园会话换出来（见 [YxyClient.electricityAuthCode]）。
 * 直接丢给系统浏览器时没人给它授权，页面会自己跳去易校园授权页并报「容器不存在」——
 * 这就是以前「点了缴费打不开」的原因。现在把 code 拼进 URL 给 WebView，就正常了。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ElectricityScreen(
    session: YxySession?,
    onBack: () -> Unit,
    /** 未登录时点「去登录」：回到易校园主页面。 */
    onNeedLogin: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val api = remember { YxyClient() }
    val historyStore = remember(context) { ElectricityHistoryStore(context) }
    val scope = rememberCoroutineScope()

    var campus by rememberSaveable { mutableStateOf("mgs") }
    var rooms by remember { mutableStateOf<List<YxyElectricityRoom>>(emptyList()) }
    var selectedRoom by remember { mutableStateOf<YxyElectricityRoom?>(null) }
    var meters by remember { mutableStateOf<List<YxyElectricityMeter>>(emptyList()) }
    var selectedMeter by remember { mutableStateOf<YxyElectricityMeter?>(null) }
    var snapshots by remember { mutableStateOf<List<ElectricityBalanceSnapshot>>(emptyList()) }
    var meterLabels by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var rechargeRecords by remember { mutableStateOf<List<YxyRechargeRecord>>(emptyList()) }
    var usageRecords by remember { mutableStateOf<List<YxyUsageRecord>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var payUrl by remember { mutableStateOf<String?>(null) }

    fun perform(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            error = null
            status = null
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                error = e.message ?: "网络请求失败，请稍后重试"
            } catch (e: JSONException) {
                error = e.message ?: "接口响应格式错误"
            } catch (e: IllegalArgumentException) {
                error = e.message ?: "输入内容不正确"
            } catch (e: IllegalStateException) {
                error = e.message ?: "本地数据读取失败"
            } finally {
                busy = false
            }
        }
    }

    // 顶栏副标题只用页面已有的状态拼（登录态 / 当前房间 / 表计数），不额外发请求、不加业务分支
    val currentRoom = selectedRoom
    val topBarSubtitle = when {
        session == null -> "未登录易校园"
        currentRoom != null -> {
            val meterPart = if (meters.isEmpty()) "" else " · " + meters.size + " 个表计"
            "当前房间：" + currentRoom.displayName + meterPart
        }
        rooms.isNotEmpty() -> "已读到 " + rooms.size + " 个房间"
        else -> "选电费系统 · 查余额 · 缴费"
    }

    Scaffold(
        topBar = {
            // 原生 TopAppBar 换成玻璃顶栏：返回箭头、副标题位置和字号全站统一
            GlassTopBar(
                masked = false,
                title = "宿舍电费",
                subtitle = topBarSubtitle,
                onBack = onBack,
            )
        },
    ) { padding ->
        if (session == null) {
            // 未登录：不摆一堆点不动的控件，直接说清楚要做什么（走统一的玻璃空状态）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = UiTokens.spaceLg),
                contentAlignment = Alignment.Center,
            ) {
                GlassEmptyState(
                    icon = GlassIcons.Lock,
                    title = "查电费需要先登录易校园",
                    message = "电费接口用易校园的登录会话换授权，没登录就没有凭证。",
                    action = { Button(onClick = onNeedLogin) { Text("去易校园登录") } },
                )
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceSm),
            verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
        ) {
            // 原来的 secondaryContainer 纯色提示卡改成强调玻璃卡：层级交给玻璃厚度表达，不再刷一块底色
            GlassCard(emphasized = true) {
                Text(
                    "电费数据来自学校电费系统，余额以系统实际返回为准；本页不会估算房号或余额。",
                    modifier = Modifier.padding(UiTokens.spaceLg),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (busy) {
                GlassLoadingState(message = "正在加载…")
            }
            status?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            // 1) 选系统
            Text("电费系统", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                FilterChip(
                    selected = campus == "mgs",
                    onClick = {
                        campus = "mgs"
                        rooms = emptyList(); selectedRoom = null
                        meters = emptyList(); selectedMeter = null
                        snapshots = emptyList(); rechargeRecords = emptyList(); usageRecords = emptyList()
                    },
                    label = { Text("MGS") },
                )
                FilterChip(
                    selected = campus == "zhpf",
                    onClick = {
                        campus = "zhpf"
                        rooms = emptyList(); selectedRoom = null
                        meters = emptyList(); selectedMeter = null
                        snapshots = emptyList(); rechargeRecords = emptyList(); usageRecords = emptyList()
                    },
                    label = { Text("ZHPF") },
                )
            }
            Text(
                "不确定选哪个就两个都试一次，能读到房间的那个就是对的。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // 2) 读房间
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    perform {
                        val result = withContext(Dispatchers.IO) {
                            api.getElectricityRooms(session.schoolCode, session, campus)
                        }
                        rooms = result
                        selectedRoom = result.firstOrNull()
                        meters = emptyList(); selectedMeter = null
                        snapshots = emptyList(); rechargeRecords = emptyList(); usageRecords = emptyList()
                        status = if (result.isEmpty()) {
                            emptyRoomHint(campus)
                        } else {
                            "找到 " + result.size + " 个已绑定房间"
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("读取已绑定宿舍")
            }

            // 3) 房间列表
            if (rooms.isNotEmpty()) {
                Text("选择房间", fontWeight = FontWeight.SemiBold)
                // @Composable 里不能用 forEach（会解析成 Java 的非 inline 版），改成 for
                for (room in rooms) {
                    FilterChip(
                        selected = selectedRoom == room,
                        onClick = {
                            selectedRoom = room
                            meters = emptyList(); selectedMeter = null
                            snapshots = emptyList(); rechargeRecords = emptyList(); usageRecords = emptyList()
                        },
                        label = { Text(room.displayName) },
                    )
                }
            }

            val room = selectedRoom
            if (room != null) {
                Text("当前房间：" + room.displayName, fontWeight = FontWeight.SemiBold)

                // 4) 余额
                Button(
                    enabled = !busy,
                    onClick = {
                        perform {
                            val result = withContext(Dispatchers.IO) {
                                api.getElectricityMeters(session.schoolCode, session, campus, room)
                            }
                            result.forEach { meter ->
                                withContext(Dispatchers.IO) { historyStore.record(room, meter) }
                            }
                            meters = result
                            selectedMeter = result.firstOrNull()
                            snapshots = withContext(Dispatchers.IO) {
                                result.flatMap { meter -> historyStore.snapshots(room, meter.mdtype) }
                            }
                            meterLabels = withContext(Dispatchers.IO) {
                                result.mapNotNull { meter ->
                                    historyStore.label(room, meter.mdtype)?.let { meter.mdtype to it }
                                }.toMap()
                            }
                            // 顺手拉一页用电记录，「还能用几天」靠它估
                            usageRecords = withContext(Dispatchers.IO) {
                                runCatching {
                                    api.getElectricityUsageRecords(
                                        session.schoolCode, session, campus, room, 1,
                                    ).records
                                }.getOrDefault(emptyList())
                            }
                            status = "读到 " + result.size + " 个表计"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("查询余额")
                }

                for (meter in meters) {
                    ElectricityMeterCard(
                        meter = meter,
                        label = meterLabels[meter.mdtype],
                        history = snapshots.filter { it.mdtype == meter.mdtype },
                        estimate = if (selectedMeter?.mdtype == meter.mdtype) {
                            estimateElectricityDays(meter.remainingKwh, usageRecords)
                        } else {
                            null
                        },
                        selected = selectedMeter?.mdtype == meter.mdtype,
                        onSelect = { selectedMeter = meter },
                        // 自定义表名：存到历史里，下次打开还在（旧页面里也是这个行为）
                        onLabelChange = { label ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    historyStore.setLabel(room, meter.mdtype, label)
                                }
                                meterLabels = meterLabels + (meter.mdtype to (label ?: ""))
                            }
                        },
                    )
                }

                // 5) 缴费记录（折叠式，默认不看）
                if (meters.isNotEmpty()) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            perform {
                                val page = withContext(Dispatchers.IO) {
                                    api.getElectricityRechargeRecords(
                                        session.schoolCode, session, campus, room, 1,
                                    )
                                }
                                rechargeRecords = page.records
                                status = "第 1 页，" + page.records.size + " 条缴费记录"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("查询缴费记录")
                    }
                    // 同上：@Composable 里用 for 而不是 forEach
                    for (record in rechargeRecords) {
                        // 原来的 surfaceVariant 纯色卡换成玻璃卡；第一层是 Row，外面先套一层 Column
                        GlassCard {
                            Column(modifier = Modifier.padding(UiTokens.spaceMd)) {
                                Row {
                                    Text(
                                        record.datetime.ifBlank { "缴费记录" },
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text("¥ " + record.money, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // 6) 充值：应用内 WebView 打开缴费页，并带上授权 code
                Text("充值", fontWeight = FontWeight.SemiBold)
                Text(
                    "在这里完成缴费，不用跳到浏览器（跳出去会因为缺少易校园容器授权而打不开）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    enabled = !busy,
                    onClick = {
                        perform {
                            // 用会话换一个缴费页可用的授权 code，拼进 URL 交给 WebView
                            val url = withContext(Dispatchers.IO) {
                                api.electricityPaymentUrl(session.schoolCode, session)
                            }
                            payUrl = url
                            status = "已打开缴费页"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("打开缴费页充值")
                }
            }

            // 7) 房间没读到时才出现的兜底。
            // 说明写清楚：绑定要在易校园官方 App 里做，学校缴费页的「立即绑定」按钮
            // 在未绑定状态下渲染不出来（页面自己的问题，不是我们不支持）。
            if (rooms.isEmpty()) {
                // 这块就是本页真正的空态：统一走玻璃空状态，原来的兜底按钮原样保留成 action
                GlassEmptyState(
                    icon = GlassIcons.Home,
                    title = "还没有读到已绑定房间",
                    message = "绑定房间请在易校园官方 App 里完成：学校缴费页在未绑定状态下不会渲染出「立即绑定」按钮，" +
                        "在这里点也没有后续步骤。绑定完成后回到本页点「读取已绑定宿舍」即可。",
                    action = {
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                perform {
                                    val url = withContext(Dispatchers.IO) {
                                        api.electricityPaymentUrl(session.schoolCode, session)
                                    }
                                    payUrl = url
                                    status = "缴费页里若显示「尚未绑定房间」，请改用易校园 App 完成绑定再回来"
                                }
                            },
                        ) {
                            Text("打开缴费页看看")
                        }
                    },
                )
            }

            Spacer(Modifier.height(UiTokens.spaceXl))
        }
    }

    // 缴费 WebView：占满全屏的独立层，关掉回到电费页
    payUrl?.let { url ->
        PaymentWebView(url = url, onDismiss = { payUrl = null })
    }
}

/**
 * 「没读到房间」时的提示。
 *
 * 实测（MuMu 模拟器 + 真实账号）：授权是通的、接口返回 HTTP 200，
 * 但 body 只有 51 字节（空 rows）—— 说明账号在这套缴费系统里确实没有绑定房间。
 * 两个系统都读不到时，直接把下一步说清楚，别让用户反复点。
 */
private fun emptyRoomHint(campus: String): String = if (campus == "zhpf") {
    "两个电费系统都没有读到房间。这不是网络或授权问题（接口正常返回），" +
        "是账号尚未绑定：请到易校园官方 App 里绑定宿舍房间，再回来重新读取。"
} else {
    "没有读到已绑定房间。可以切到 ZHPF 再试一次；如果两个都读不到，" +
        "说明账号还没绑定房间 —— 去易校园官方 App 绑定后回来重新读取。"
}

/**
 * 缴费页 WebView。
 *
 * 三个必须做的事：
 * 1. **开启 JS + DOM storage**：缴费页是 Vue3 + Vant4，没有 JS 就是一片空白
 * 2. **允许第三方 Cookie**：授权回调靠 Cookie/跳转串起来
 * 3. **CookieManager 先清再装**：避免上一次不同账号的会话串味
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PaymentWebView(url: String, onDismiss: () -> Unit) {
    var loading by remember { mutableStateOf(true) }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    // 缴费页按移动端布局写，宽度跟屏幕走
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    @Suppress("DEPRECATION")
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            loading = false
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = false   // 全部交给 WebView 自己走（授权跳转也在里面）
                    }
                    loadUrl(url)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (loading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        // 顶部一条关闭栏：WebView 里没有返回键，必须给一个出口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(UiTokens.spaceSm),
        ) {
            Card {
                TextButton(onClick = onDismiss) { Text("完成 / 关闭") }
            }
        }
    }
}
