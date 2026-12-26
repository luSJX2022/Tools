package com.qzkt.timetable.ui.player

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.qzkt.timetable.ui.common.GlassErrorState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.player.link.MediaPlatform
import com.qzkt.timetable.ui.player.link.ResolveAccountProfile
import com.qzkt.timetable.ui.player.link.ResolveAccountStore
import com.qzkt.timetable.ui.common.isDeepLinkScheme
import com.qzkt.timetable.ui.common.mergeCookieStrings
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 应用内网页登录 B站 / 抖音 / 芒果 TV：在官方页面里正常登录（扫码 / 短信都行），
 * 登录态出现后点「保存账号」，把 Cookie 抓下来存进解析模块的账号列表，
 * 之后解析对应平台链接自动携带 —— 不用再去电脑浏览器复制 Cookie。
 *
 * 写法和快递页的拼多多登录一致：拦深链（登录页会试图拉起官方 App，
 * WebView 打不开那种 scheme 会把登录页顶掉），页面加载完就刷新 Cookie 检测。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResolveLoginScreen(
    platform: MediaPlatform,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountStore = remember { ResolveAccountStore(context) }
    val loginUrl = remember(platform) { resolveLoginUrl(platform) }
    var currentUrl by remember { mutableStateOf(loginUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var loggedIn by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // 浏览器类型（UA）：有的站按 UA 给完全不同的页面 —— 芒果 TV 手机 UA 会跳到 m 站，
    // 登录所需的 HDCN Cookie 只在 PC 登录链路里下发；抖音手机页加载不出来时换电脑页也常能开。
    var userAgent by rememberSaveable { mutableStateOf(resolveDefaultLoginUa(platform)) }
    var showUaPicker by remember { mutableStateOf(false) }
    // factory 创建 WebView 时已经用了当时的 userAgent；只有用户主动换才需要重载
    var appliedUserAgent by remember { mutableStateOf(userAgent) }

    LaunchedEffect(userAgent) {
        if (appliedUserAgent == userAgent) return@LaunchedEffect
        appliedUserAgent = userAgent
        val view = webView ?: return@LaunchedEffect
        view.settings.userAgentString = userAgent.agent
        loggedIn = false
        hint = "已切换为${userAgent.label}，正在重新加载…"
        view.loadUrl(currentUrl)
    }

    fun recheck() {
        loggedIn = resolveLoginReady(platform, harvestResolveCookie(platform))
    }

    fun save() {
        scope.launch {
            val cookie = harvestResolveCookie(platform).let { raw ->
                // 咪咕的 UserInfo 有可能只落在页面的 localStorage 里
                // （站点脚本是用 getItem("UserInfo") 读的），Cookie 里没有就补上 ——
                // 少了这一份，取链接口照样按游客处理，解析出来只有 540P。
                if (platform == MediaPlatform.MIGUVIDEO && !hasMiguCredential(raw)) {
                    val local = readMiguLocalCredential(webView)
                    if (local != null) raw + "; " + local else raw
                } else {
                    raw
                }
            }
            if (!resolveLoginReady(platform, cookie)) {
                val names = cookie.split(';').map { it.trim().substringBefore('=') }.filter { it.isNotEmpty() }
                hint = "还没检测到登录态。当前抓到 ${names.size} 个 Cookie" +
                    (if (names.isEmpty()) "（没有）" else "：" + names.joinToString("、")) +
                    "\n需要 " + resolveLoginCookieHint(platform) + "。请先在页面里完成登录再点保存。"
                return@launch
            }
            accountStore.add(platform, platform.label + "账号（网页登录）", cookie)
            // 顺手拿昵称 / 头像给账号列表显示；接口挂了就退回读页面缓存，都不行保持备注名
            val id = accountStore.entries().firstOrNull()?.id
            val pageUser = readPageUserJson(webView)
            val profile = ResolveAccountProfile().fetch(platform, cookie, pageUser)
            if (id != null && profile != null) {
                accountStore.updateProfile(id, profile.username, profile.avatar)
            } else if (platform == MediaPlatform.MANGOTV) {
                hint = "账号已保存，但没拿到昵称 / 头像（Cookie 里" +
                    (if (pageUser == null) "没有页面缓存的用户信息" else "缓存内容认不出来") +
                    "）。解析和下载不受影响，界面继续显示备注名。"
            }
            onSaved()
        }
    }

    /** 深链一律拦下；http(s) 才让 WebView 自己加载。 */
    fun intercept(target: String?): Boolean {
        val url = target.orEmpty()
        if (!isDeepLinkScheme(url)) return false
        hint = "已忽略拉起 App 的跳转，请继续在页面内登录"
        recheck()
        return true
    }

    Scaffold(
        topBar = {
            // 玻璃顶栏：副标题说明这页在干什么（登录态抓到后存进本地账号）
            GlassTopBar(
                masked = false,
                title = platform.label + "登录",
                subtitle = "在官方页面登录，登录态只保存在本机",
                onBack = onBack,
                actions = {
                    // 切换浏览器类型（UA）：芒果 TV 要电脑 UA 才种 HDCN，抖音白屏时可换电脑页试试
                    TextButton(onClick = { showUaPicker = true }) {
                        Text(if (userAgent == LoginUserAgent.DESKTOP) "电脑" else "手机")
                    }
                    TextButton(onClick = { save() }) {
                        Text(if (loggedIn) "保存账号" else "完成登录")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = currentUrl,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = UiTokens.spaceMd, vertical = UiTokens.spaceXs),
            )
            if (loggedIn) {
                Text(
                    text = "已检测到${platform.label}登录态，点右上角「保存账号」即可",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = UiTokens.spaceMd, vertical = UiTokens.spaceXxs),
                )
            } else {
                Text(
                    text = resolveLoginGuide(platform),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = UiTokens.spaceMd, vertical = UiTokens.spaceXxs),
                )
            }
            hint?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = UiTokens.spaceMd, vertical = UiTokens.spaceXxs),
                )
            }
            pageError?.let { message ->
                // 页面加载失败：统一到公共错误态，带重试
                GlassErrorState(
                    message = message,
                    onRetry = { pageError = null; webView?.loadUrl(loginUrl) },
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.userAgentString = userAgent.agent
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                                intercept(request?.url?.toString())

                            @Suppress("OVERRIDE_DEPRECATION")
                            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                                intercept(url)

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                pageError = null
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                currentUrl = url ?: currentUrl
                                CookieManager.getInstance().flush()
                                recheck()
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    pageError = "页面加载失败：" + (error?.description ?: "网络错误")
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        loadUrl(loginUrl)
                    }.also { webView = it }
                },
                onRelease = { it.destroy() },
            )
        }
    }

    if (showUaPicker) {
        AlertDialog(
            onDismissRequest = { showUaPicker = false },
            title = { Text("浏览器类型") },
            text = {
                Column {
                    Text(
                        text = "有些网站按浏览器类型给完全不同的页面。打不开、找不到登录入口，" +
                            "或芒果 TV 登录后抓不到会员信息时，换一种再试。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 用 for 遍历枚举：forEach 在 @Composable 里会解析成 Java 的 Iterable.forEach(Consumer)，
                    // 非 inline，里面就不能调 @Composable
                    for (option in LoginUserAgent.entries) {
                        FilterChip(
                            selected = userAgent == option,
                            onClick = {
                                userAgent = option
                                showUaPicker = false
                            },
                            label = { Text(option.label) },
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    Text(
                        text = "芒果 TV 请用「电脑」：手机端页面会把登录跳到 App，" +
                            "抓不到保存会员信息需要的 Cookie。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showUaPicker = false }) { Text("关闭") }
            },
        )
    }
}

/**
 * 读登录页里缓存的用户信息。
 *
 * 芒果 TV 前端登录后会把用户对象写进 `localStorage.userInfo`（源码里有
 * `localStorage.getItem("userInfo")`），比我们自己猜接口参数可靠。
 * 这里把所有像是用户信息的键都抓回来，由 [parseMangoUserJson] 逐个试。
 *
 * WebView 已销毁 / JS 没回调回来时返回 null，不影响账号保存。
 */
private suspend fun readPageUserJson(webView: WebView?): String? {
    val view = webView ?: return null
    return withTimeoutOrNull(2500L) {
        suspendCancellableCoroutine { continuation ->
            // 只回传键名像用户信息的项，并截断超长值，避免把整个存储拽回来
            view.evaluateJavascript(PAGE_USER_SCRIPT) { result ->
                // evaluateJavascript 回的是 JS 字符串字面量（带引号 + 转义），
                // 套一层 JSON 让解析器负责还原，不手写 replace（会把 \/ 等搞坏）
                val decoded = result?.takeIf { it.isNotBlank() && it != "null" }?.let { literal ->
                    runCatching {
                        org.json.JSONObject("""{"v":$literal}""").optString("v")
                    }.getOrNull()
                }
                continuation.resume(decoded?.takeIf { it.isNotBlank() && it != "[]" })
            }
        }
    }
}

private const val PAGE_USER_SCRIPT = """
    (function () {
        try {
            var store = window.localStorage;
            if (!store) return '[]';
            var hit = [];
            var pattern = /(user|info|nick|profile|account|member)/i;
            for (var i = 0; i < store.length; i++) {
                var key = store.key(i);
                if (!key || !pattern.test(key)) continue;
                var value = store.getItem(key) || '';
                if (value.length > 20000) value = value.slice(0, 20000);
                hit.push({ key: key, value: value });
            }
            return JSON.stringify(hit);
        } catch (e) { return '[]'; }
    })()
"""

/** Cookie 里有没有咪咕取链接口真正认的那份凭据（`UserInfo` / `userInfo`）。 */
private fun hasMiguCredential(cookie: String): Boolean = cookie.split(';').any { part ->
    val item = part.trim()
    val eq = item.indexOf('=')
    if (eq <= 0) return@any false
    val name = item.substring(0, eq).trim()
    val value = item.substring(eq + 1).trim()
    (name.equals("UserInfo", true) || name.equals("userInfo", true)) && value.isNotBlank()
}

/**
 * 从页面的 localStorage 里捞咪咕的 `UserInfo` / `userInfo`。
 *
 * 站点脚本是用 `getItem("UserInfo")` 读这份凭据的（值形如「用户id|用户token」），
 * 它不一定以 Cookie 的形式落在 WebView 的 Cookie 库里 —— Cookie 里没有时，
 * 从 localStorage 补一份，格式化成 Cookie 串交给账号存储，解析时照样认得出来。
 *
 * `UserInfo`（大写 U/I，管道分隔）和 `userInfo`（小写 u，JSON）**只差大小写**，
 * 所以先按原样各找一次，找不到再按值的形状兜底。
 */
private suspend fun readMiguLocalCredential(webView: WebView?): String? {
    val array = runCatching { org.json.JSONArray(readPageUserJson(webView).orEmpty()) }.getOrNull()
        ?: return null
    val entries = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        item.optString("key") to item.optString("value").trim()
    }
    // 1) UserInfo = 用户id|用户token
    entries.firstOrNull { it.first == "UserInfo" && it.second.contains('|') }
        ?.let { return "UserInfo=" + it.second }
    // 2) userInfo = {"userId":…,"userToken":…}
    entries.firstOrNull { it.first == "userInfo" && it.second.startsWith("{") }
        ?.let { (_, value) ->
            val obj = runCatching { org.json.JSONObject(value) }.getOrNull()
            if (obj != null && obj.optString("userId").isNotBlank() && obj.optString("userToken").isNotBlank()) {
                return "userInfo=" + value
            }
        }
    // 3) 名字对不上时按值的形状兜底
    entries.firstOrNull { it.second.contains('|') && it.first.contains("UserInfo", true) }
        ?.let { return "UserInfo=" + it.second }
    entries.firstOrNull { (_, value) ->
        value.startsWith("{") && runCatching {
            val obj = org.json.JSONObject(value)
            obj.optString("userId").isNotBlank() && obj.optString("userToken").isNotBlank()
        }.getOrDefault(false)
    }?.let { (_, value) -> return "userInfo=" + value }
    return null
}

/** 登录页可选的浏览器类型（决定 WebView 的 User-Agent）。 */
internal enum class LoginUserAgent(val label: String, val agent: String) {
    MOBILE("手机浏览器", DESKTOP_INDEPENDENT_MOBILE_UA),

    /**
     * 桌面 Chrome 的 UA。
     *
     * 芒果 TV 只有 PC 端登录链路会下发 HDCN（手机 UA 直接被 302 到 m 站，
     * 登录要拉 App），所以它的默认值是这里 —— 见 [resolveDefaultLoginUa]。
     */
    DESKTOP("电脑浏览器", DESKTOP_LOGIN_UA),
}

/** 默认 UA：芒果 TV 走电脑页（拿得到 HDCN），其余平台仍用浏览器默认。 */
internal fun resolveDefaultLoginUa(platform: MediaPlatform): LoginUserAgent = when (platform) {
    MediaPlatform.MANGOTV -> LoginUserAgent.DESKTOP
    // 咪咕走电脑页：登录弹窗（LoginModal.js）在 PC 端站里，
    // 手机 UA 下拿不到它下发的 UserInfo 凭据。
    MediaPlatform.MIGUVIDEO -> LoginUserAgent.DESKTOP
    MediaPlatform.BILIBILI, MediaPlatform.DOUYIN -> LoginUserAgent.MOBILE
}

private const val DESKTOP_LOGIN_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

private const val DESKTOP_INDEPENDENT_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/** 官方登录入口：B站直接进登录页；抖音在主站点页面里的「登录」入口完成。 */
internal fun resolveLoginUrl(platform: MediaPlatform): String = when (platform) {
    MediaPlatform.BILIBILI -> "https://passport.bilibili.com/login"
    MediaPlatform.DOUYIN -> "https://www.douyin.com/"
    // 芒果 TV 直接进登录页：www.mgtv.com/ 会 302 到 m.mgtv.com 首页，首页弹「打开方式」
    // 引导下载 App，用户在 WebView 里根本找不到登录入口（实测 /login 返回 200 不跳转）。
    MediaPlatform.MANGOTV -> "https://www.mgtv.com/login"
    // 咪咕要在**咪咕视频站自己页面**里登录，不能直接开通行证。
    //
    // 原因：取链接口认的凭据是 www.miguvideo.com 域下的 `UserInfo` Cookie
    // （值是「用户id|用户token」），它由站点登录弹窗（LoginModal.js → passport 的
    // iframe）整条链路跑完才种下来。只开 passport.migu.cn 那个裸页面，
    // 拿到的只有通行证会话（mg_uem_user_id_* / mgpt_session_id），
    // 取链接口不认 —— 表现就是「会员账号也只有 540P」。
    MediaPlatform.MIGUVIDEO -> "https://www.miguvideo.com/"
}

internal fun resolveLoginGuide(platform: MediaPlatform): String = when (platform) {
    MediaPlatform.BILIBILI -> "在页面里用扫码或短信登录 B站，登录成功后点右上角「保存账号」"
    MediaPlatform.DOUYIN -> "点页面里的「登录」，用扫码或短信登录抖音，登录成功后点右上角「保存账号」"
    MediaPlatform.MANGOTV -> "在登录页用扫码或手机号登录芒果 TV，登录成功后点右上角「保存账号」"
    MediaPlatform.MIGUVIDEO ->
        "在咪咕视频网页版点右上角「登录」，用手机号登录（短信验证码），登录成功后点右上角「保存账号」"
}

internal fun resolveLoginCookieHint(platform: MediaPlatform): String = when (platform) {
    MediaPlatform.BILIBILI -> "SESSDATA"
    MediaPlatform.DOUYIN -> "sessionid（或 sessionid_ss）"
    MediaPlatform.MANGOTV -> "HDCN（登录后才有，内含 ticket）"
    MediaPlatform.MIGUVIDEO -> "UserInfo（咪咕视频站点的用户凭据，值形如 用户id|用户token）"
}

/**
 * 登录态判定：B站看 SESSDATA，抖音看 sessionid / sessionid_ss。
 *
 * 芒果 TV 只看 HDCN / ticket —— **不能用 sessionid**：实测游客态访问 m.mgtv.com
 * 页面 JS 也会种 sessionid（和 xff、locale 一起），按它判会「没登录也显示已登录」。
 * HDCN 是登录后才下发的，昵称接口 GetUserInfo 也拿它里面的 ticket 换数据。
 */
internal fun resolveLoginReady(platform: MediaPlatform, cookie: String): Boolean {
    val values = cookie.split(';').mapNotNull { part ->
        val item = part.trim()
        val eq = item.indexOf('=')
        if (eq <= 0) null else item.substring(0, eq).trim() to item.substring(eq + 1).trim()
    }.toMap()
    val hasValue: (String) -> Boolean = { name ->
        values.entries.any { it.key.equals(name, ignoreCase = true) && it.value.isNotBlank() }
    }
    return when (platform) {
        MediaPlatform.BILIBILI -> hasValue("SESSDATA")
        MediaPlatform.DOUYIN -> hasValue("sessionid") || hasValue("sessionid_ss")
        // 键名大小写不敏感：芒果 TV 有版本下发小写 hdcn，硬对 HDCN 会漏判成未登录
        MediaPlatform.MANGOTV -> hasValue("HDCN") || hasValue("ticket")
        // 咪咕要看**取链接口真正认**的那份凭据：www.miguvideo.com 域下的
        // `UserInfo`（值是「用户id|用户token」）或 `userInfo`（JSON）。
        //
        // 之前只认通行证会话（pacmtoken / mg_uem_user_id_*），那种 Cookie 取链接口
        // 根本不认 —— 界面显示「已登录」，解析出来照样只有 540P。
        // 通行证会话仍然算「已登录」（它确实是登录态），只是不足以拿到高清。
        MediaPlatform.MIGUVIDEO -> hasValue("UserInfo") || hasValue("userInfo") ||
            hasValue("pacmtoken") || hasValue("mg_auth_pacmtoken") ||
            hasValue("mgpt_session_id") ||
            values.keys.any { it.startsWith("mg_uem_user_id", ignoreCase = true) }
    }
}

/** 从 WebView 的 Cookie 库里把对应平台几个域的 Cookie 合起来。 */
internal fun harvestResolveCookie(platform: MediaPlatform): String {
    val manager = CookieManager.getInstance()
    manager.flush()
    val domains = when (platform) {
        MediaPlatform.BILIBILI -> listOf(
            "https://www.bilibili.com/",
            "https://bilibili.com/",
            "https://passport.bilibili.com/",
            "https://api.bilibili.com/",
        )
        MediaPlatform.DOUYIN -> listOf(
            "https://www.douyin.com/",
            "https://douyin.com/",
            "https://sso.douyin.com/",
        )
        MediaPlatform.MANGOTV -> listOf(
            "https://www.mgtv.com/",
            "https://mgtv.com/",
            // 实测 www.mgtv.com 会 302 到 m.mgtv.com，登录态 Cookie 可能只种在移动端域下
            "https://m.mgtv.com/",
            "https://passport.mgtv.com/",
            "https://sso.mgtv.com/",
        )
        MediaPlatform.MIGUVIDEO -> listOf(
            // UserInfo / userInfo 是取链接口认的凭据，种在 www.miguvideo.com 域下
            "https://www.miguvideo.com/",
            "https://m.miguvideo.com/",
            "https://miguvideo.com/",
            "https://passport.migu.cn/",
            "https://migu.cn/",
        )
    }
    return mergeCookieStrings(*domains.map { manager.getCookie(it) }.toTypedArray())
}