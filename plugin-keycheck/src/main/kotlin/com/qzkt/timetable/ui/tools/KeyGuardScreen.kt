package com.qzkt.timetable.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import com.qzkt.timetable.ui.common.GlassEmptyState
import com.qzkt.timetable.ui.common.GlassLoadingState
import com.qzkt.timetable.ui.common.GlassTopBar
import com.qzkt.timetable.ui.common.LiquidGlassCard
import com.qzkt.timetable.ui.theme.UiTokens
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import com.qzkt.timetable.ui.common.FloatingTabItem
import com.qzkt.timetable.ui.common.GlassIcons
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 底栏三个页签。 */
private val GUARD_TABS = listOf(
    FloatingTabItem("验证器", GlassIcons.Lock),
    FloatingTabItem("密钥检查", GlassIcons.Security),
    FloatingTabItem("设置", GlassIcons.Settings),
)

/**
 * 密钥守护：两步验证（TOTP）动态码 + WireGuard 密钥检查 + 访问锁。
 *
 * 三块内容：
 * 1. **访问锁**：进工具先验证（pin 或某个 TOTP 条目），防止别人拿到手机直接看码。
 * 2. **验证码**：录入 Base32 密钥 / 扫二维码，显示 6 位动态码 + 倒计时。
 * 3. **密钥检查**：原来的 WireGuard 密钥 / 指纹 / 配置离线校验（保留原有功能）。
 *
 * 关于「2FA 保护本工具」的诚实说明：App 没有服务端，验证只能本地判定，
 * 知道 pin 的人能绕过。它的作用是「防止随手翻看」，不是加密边界。
 * 这一点在设置区明确写给用户。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
// public：旧入口兜底已移除，此 Screen 仅插件自身的工件工厂调用（保持 public 兼容）。
fun KeyGuardScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { KeyGuardStore(context) }
    val scope = rememberCoroutineScope()

    var unlocked by remember { mutableStateOf(false) }
    var guardData by remember { mutableStateOf<GuardData?>(null) }
    var tab by remember { mutableIntStateOf(0) }

    // 读一次配置：确认是否上锁
    LaunchedEffect(store) {
        val data = store.snapshot()
        guardData = data
        // 没上锁就不拦
        unlocked = !data.lock.enabled
    }

    val data = guardData
    if (data == null) {
        // 读配置期间的等待态走公共组件，和其它页面的加载态一致。
        GlassLoadingState(modifier = Modifier.fillMaxSize(), message = "正在读取访问锁配置…")
        return
    }

    if (!unlocked) {
        GuardLockScreen(
            lock = data.lock,
            onBack = onBack,
            onUnlocked = { unlocked = true },
        )
        return
    }

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "密钥守护",
                subtitle = if (data.entries.isEmpty()) {
                    "动态验证码 · 密钥检查 · 访问锁"
                } else {
                    "${data.entries.size} 个验证器条目 · 全部离线计算"
                },
                onBack = onBack,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            // 内容铺满整屏：悬浮底栏浮在内容之上，内容从胶囊底下穿过去
            Column(modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                Box(modifier = Modifier.weight(1f)) {
                    when (tab) {
                        0 -> TotpTab(
                            data = data,
                            store = store,
                            onDataChanged = { guardData = it },
                        )
                        1 -> KeyCheckScreen(onBack = onBack, embedded = true)
                        else -> GuardSettingsTab(
                            data = data,
                            store = store,
                            onDataChanged = { guardData = it },
                            onLockNow = { unlocked = false },
                        )
                    }
                }
            }
            // 底栏和 App 其它工具保持一致（悬浮胶囊，浮在内容之上）
            FloatingTabBar(
                items = GUARD_TABS,
                selectedIndex = tab,
                onSelect = { tab = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * 上锁页：指纹 / 面容 + 数字密码 / 动态码两条路。
 *
 * 输错不锁定账号也不计时惩罚 —— 这是本机工具，锁的是「随手翻看」，
 * 加惩罚只会让忘密码的机主更难受。
 *
 * 生物识别开启时自动弹一次系统识别框（用户点了取消就不再重复弹，
 * 免得每次进页面都糊一脸弹窗）；识别不可用时静默退回输入框，不报错吓人。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardLockScreen(
    lock: GuardLock,
    onBack: () -> Unit,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val maxLen = if (lock.kind == "totp") 8 else 12

    // 设备支持 + 用户开启，才给生物识别入口
    val biometricAvailable = remember(context, lock.biometric) {
        lock.biometric && BiometricUnlock.canUse(context)
    }
    // 自动弹一次：用状态记住「已经尝试过」，避免重组时反复弹
    var autoTried by remember { mutableStateOf(false) }
    var biometricRunning by remember { mutableStateOf(false) }

    fun startBiometric() {
        val activity = context as? androidx.fragment.app.FragmentActivity ?: return
        if (biometricRunning) return
        biometricRunning = true
        error = null
        BiometricUnlock.prompt(
            activity = activity,
            onSuccess = {
                biometricRunning = false
                onUnlocked()
            },
            onFail = { reason ->
                biometricRunning = false
                // 用户取消不当作错误，只提示一句可以改用密码
                error = reason
            },
        )
    }

    LaunchedEffect(biometricAvailable) {
        if (biometricAvailable && !autoTried) {
            autoTried = true
            startBiometric()
        }
    }

    Scaffold(
        topBar = {
            GlassTopBar(
                masked = false,
                title = "密钥守护",
                subtitle = "已锁定 · 验证后才能查看验证码",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(
                    start = UiTokens.spaceXl,
                    end = UiTokens.spaceXl,
                    bottom = floatingTabBarBottomInset(),
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(UiTokens.spaceXxl))

            Box(
                modifier = Modifier
                    .size(88.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        GlassIcons.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(UiTokens.spaceXl))
            Text("密钥守护已锁定", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(UiTokens.spaceSm))
            Text(
                when {
                    biometricAvailable -> "用指纹或面容解锁，也可以改用下面的方式"
                    lock.kind == "totp" -> "输入验证器当前的 6 位动态码"
                    else -> "输入访问密码后查看验证码"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (biometricAvailable) {
                Spacer(Modifier.height(UiTokens.spaceXl))
                Button(
                    onClick = { startBiometric() },
                    enabled = !biometricRunning,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
                ) {
                    Icon(GlassIcons.LockOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(UiTokens.spaceSm))
                    Text(if (biometricRunning) "正在验证…" else "指纹 / 面容解锁")
                }
                Spacer(Modifier.height(UiTokens.spaceLg))
                Text(
                    "或使用下面的方式",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(UiTokens.spaceLg))

            LiquidGlassCard(shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
                Column(modifier = Modifier.padding(UiTokens.spaceXl)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { value ->
                            input = value.filter(Char::isDigit).take(maxLen)
                            error = null
                        },
                        singleLine = true,
                        label = { Text(if (lock.kind == "totp") "动态码" else "访问密码") },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp,
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
                    )
                    error?.let {
                        Spacer(Modifier.height(UiTokens.spaceSm))
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.height(UiTokens.spaceLg))
                    Button(
                        onClick = {
                            val ok = when (lock.kind) {
                                "totp" -> Totp.verify(lock.totpSecret, input, skew = 1)
                                else -> lock.pin.isNotBlank() && input == lock.pin
                            }
                            if (ok) {
                                onUnlocked()
                            } else {
                                error = if (lock.kind == "totp") "验证码不对，请确认手机时间是否准确"
                                else "密码不对"
                                input = ""
                            }
                        },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
                    ) {
                        Text("解锁")
                    }
                }
            }

            Spacer(Modifier.height(UiTokens.spaceLg))
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    GlassIcons.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(14.dp).padding(top = UiTokens.spaceXxs),
                )
                Spacer(Modifier.width(UiTokens.spaceXs))
                Text(
                    "验证在本机完成。它的作用是防止别人随手打开你的验证码，不是加密防护。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(UiTokens.spaceXxl))
        }
    }
}

/** 验证码页签：条目列表 + 动态码 + 倒计时 + 录入入口。 */
@Composable
private fun TotpTab(
    data: GuardData,
    store: KeyGuardStore,
    onDataChanged: (GuardData) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAdd by remember { mutableStateOf(false) }
    // 扫码：相机 / 图库两条路，结果都丢给同一个入口
    var scannerOpen by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var scannedText by remember { mutableStateOf<String?>(null) }
    // 每秒推进一次，用来刷新动态码和倒计时
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick++
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching { decodeQrFromImage(context, uri) }.getOrNull()
            }
            if (decoded.isNullOrBlank()) {
                scanError = "图片里没有识别到二维码"
            } else {
                scannedText = decoded
            }
        }
    }
    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) scannerOpen = true else scanError = "相机权限未授予，可从相册选二维码图片"
    }

    /** 扫到的内容：是 otpauth 就直接加入，否则当作密钥/文本填进添加框。 */
    fun acceptScanned(text: String) {
        val parsed = Totp.parseOtpAuthUri(text)
        if (parsed != null) {
            scope.launch {
                store.addEntry(
                    StoredOtp(
                        issuer = parsed.issuer,
                        account = parsed.account,
                        secret = parsed.secret,
                        period = parsed.period,
                        digits = parsed.digits,
                        algorithm = parsed.algorithm.label,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
                onDataChanged(store.snapshot())
            }
        } else {
            // 不是 otpauth：把内容回填到添加框，让用户自己确认
            scannedText = text
            showAdd = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
            .padding(top = UiTokens.spaceSm, bottom = UiTokens.spaceSm + floatingTabBarBottomInset()),
        verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
    ) {
        // 标题区：条目数 + 一句用途说明，给页面一个明确的「头」
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceXxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "验证器",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (data.entries.isEmpty()) "离线生成两步验证动态码"
                    else data.entries.size.toString() + " 个条目 · 全部离线计算",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (data.entries.isEmpty()) {
            // 空状态统一走公共组件，和其它页面的「还没有…」保持一致。
            GlassEmptyState(
                icon = GlassIcons.LockOpen,
                title = "还没有验证器条目",
                message = "扫二维码或粘贴 otpauth:// 链接，离线生成动态码",
                modifier = Modifier.padding(horizontal = UiTokens.spaceMd),
            )
        } else {
            for (entry in data.entries) {
                OtpEntryCard(
                    entry = entry,
                    tick = tick,
                    onDelete = {
                        scope.launch {
                            store.removeEntry(entry.secret)
                            onDataChanged(store.snapshot())
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(UiTokens.spaceSm))

        // 添加入口：主操作（扫码）用玻璃按钮撑满，副操作用两列并排
        Button(
            onClick = {
                val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.CAMERA,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (hasPermission) scannerOpen = true else cameraPermission.launch(android.Manifest.permission.CAMERA)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = UiTokens.spaceMd)
                .height(46.dp),
            shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
        ) {
            Icon(GlassIcons.CameraAlt, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text("扫码添加验证器")
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = UiTokens.spaceMd),
            horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
        ) {
            OutlinedButton(
                onClick = { imagePicker.launch(arrayOf("image/*")) },
                modifier = Modifier.weight(1f).height(44.dp),
                shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
            ) {
                Text("从图片识别", fontSize = UiTokens.textBody)
            }
            OutlinedButton(
                onClick = { showAdd = true },
                modifier = Modifier.weight(1f).height(44.dp),
                shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
            ) {
                Text("手动输入", fontSize = UiTokens.textBody)
            }
        }

        // 安全提示：收进一个低调的说明块，不抢视觉重心
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = UiTokens.spaceLg, vertical = UiTokens.spaceXs),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                GlassIcons.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(14.dp).padding(top = UiTokens.spaceXxs),
            )
            Spacer(Modifier.width(UiTokens.spaceXs))
            Text(
                "密钥只在本机计算。条目为明文保存：能解锁手机的人可以看到它——" +
                    "本工具防的是随手翻看，不是加密防护。重要账号请同时备份恢复码。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(UiTokens.spaceXl))
    }

    if (showAdd) {
        AddOtpDialog(
            initialText = scannedText.orEmpty(),
            onDismiss = { showAdd = false; scannedText = null },
            onAdded = { entry ->
                showAdd = false
                scannedText = null
                scope.launch {
                    store.addEntry(entry)
                    onDataChanged(store.snapshot())
                }
            },
        )
    }

    if (scannerOpen) {
        CameraQrDialog(
            onDismiss = { scannerOpen = false },
            onScanned = { text ->
                scannerOpen = false
                acceptScanned(text)
            },
            onError = { scanError = it },
        )
    }

    scanError?.let { message ->
        AlertDialog(
            onDismissRequest = { scanError = null },
            title = { Text("扫描失败") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { scanError = null }) { Text("知道了") } },
        )
    }
}

/**
 * 一条验证器卡片。
 *
 * 视觉要点：
 * - 液态玻璃底（和 App 其它卡片一致），放在渐变背景上有质感
 * - 动态码大字号 + 等宽 + 分组，扫一眼就能读出来
 * - 剩余时间用环形进度（比细横条更容易看出「快过期了」）
 * - 到期前 5 秒整张卡的强调色转红，提醒别再拿去输
 */
@Composable
private fun OtpEntryCard(
    entry: StoredOtp,
    tick: Int,
    onDelete: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val algorithm = remember(entry.algorithm) {
        when (entry.algorithm.uppercase()) {
            "SHA256" -> Totp.Algorithm.SHA256
            "SHA512" -> Totp.Algorithm.SHA512
            else -> Totp.Algorithm.SHA1
        }
    }
    val code = remember(entry.secret, entry.period, entry.digits, algorithm, tick) {
        runCatching {
            Totp.code(
                secret = entry.secret,
                period = entry.period,
                digits = entry.digits,
                algorithm = algorithm,
            )
        }.getOrNull()
    }
    val remaining = remember(entry.period, tick) { Totp.secondsRemaining(period = entry.period) }
    val fraction = if (entry.period > 0) remaining.toFloat() / entry.period else 0f
    // 快过期时转红：这时候拿去输经常来不及
    val expiring = remaining <= 5
    val accent = if (expiring) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    LiquidGlassCard(
        modifier = Modifier.padding(horizontal = UiTokens.spaceMd),
        shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg),
    ) {
        Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
            // 顶部：首字徽标 + 服务名 + 参数 + 删除
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (entry.issuer.ifBlank { entry.account }).take(1)
                            .ifBlank { "?" }.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(UiTokens.spaceSm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.algorithm + " · " + entry.period + " 秒 · " + entry.digits + " 位",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        GlassIcons.Delete,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(UiTokens.spaceLg))

            // 中间：大号动态码 + 环形倒计时
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = code?.let { formatCode(it) } ?: "密钥无效",
                    fontSize = if (code == null) 18.sp else 36.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = if (code != null) accent else MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        modifier = Modifier.size(38.dp),
                        color = accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeWidth = 2.5.dp,
                    )
                    Text(
                        text = remaining.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Spacer(Modifier.height(UiTokens.spaceMd))

            OutlinedButton(
                onClick = {
                    code?.let {
                        clipboard.setText(AnnotatedString(it))
                        copied = true
                    }
                },
                enabled = code != null,
                modifier = Modifier.fillMaxWidth(),
                shape = AbsoluteRoundedCornerShape(UiTokens.radiusSm),
            ) {
                Icon(
                    if (copied) GlassIcons.Check else GlassIcons.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(UiTokens.spaceXs))
                Text(if (copied) "已复制" else "复制验证码")
            }
        }
    }
}

/**
 * 把动态码排版成「123 456」。
 *
 * 6 位按 3+3 断开（和大多数二次验证页面一致）；8 位按 4+4；其它长度原样返回。
 */
private fun formatCode(code: String): String = when (code.length) {
    6 -> code.chunked(3).joinToString(" ")
    8 -> code.chunked(4).joinToString(" ")
    else -> code
}

/** 添加验证器：粘贴 otpauth 链接或裸 Base32 密钥。 */
@Composable
private fun AddOtpDialog(
    /** 扫码/图库带过来的内容，直接预填（用户还能改）。 */
    initialText: String = "",
    onDismiss: () -> Unit,
    onAdded: (StoredOtp) -> Unit,
) {
    var input by remember(initialText) { mutableStateOf(initialText) }
    var issuer by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加验证器") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
            ) {
                Text(
                    "粘贴 otpauth:// 链接最省事；也可以只填 Base32 密钥，再手动写个名字。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = { Text("otpauth:// 链接 或 Base32 密钥") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = issuer,
                    onValueChange = { issuer = it },
                    label = { Text("服务名（可选，如 GitHub）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it },
                    label = { Text("账号（可选）") },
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
                val raw = input.trim()
                if (raw.isEmpty()) {
                    error = "请填写链接或密钥"
                    return@TextButton
                }
                // 优先当 otpauth 链接解析
                val parsed = Totp.parseOtpAuthUri(raw)
                if (parsed != null) {
                    onAdded(
                        StoredOtp(
                            issuer = issuer.ifBlank { parsed.issuer },
                            account = account.ifBlank { parsed.account },
                            secret = parsed.secret,
                            period = parsed.period,
                            digits = parsed.digits,
                            algorithm = parsed.algorithm.label,
                            addedAt = System.currentTimeMillis(),
                        ),
                    )
                    return@TextButton
                }
                // 否则当裸密钥：先验证能解出字节
                if (Totp.decodeBase32(raw).isEmpty()) {
                    error = "这不是合法的 Base32 密钥（只允许 A-Z 和 2-7）"
                    return@TextButton
                }
                onAdded(
                    StoredOtp(
                        issuer = issuer.trim(),
                        account = account.trim(),
                        secret = raw,
                        addedAt = System.currentTimeMillis(),
                    ),
                )
            }) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/**
 * 设置页签：访问锁配置。
 *
 * 做成「分组玻璃卡」：访问锁开关 / 解锁方式 / 行为 / 数据，各占一张卡，
 * 比原来一整列平铺的行更容易扫读。
 */
@Composable
private fun GuardSettingsTab(
    data: GuardData,
    store: KeyGuardStore,
    onDataChanged: (GuardData) -> Unit,
    onLockNow: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember(data.lock.pin) { mutableStateOf(data.lock.pin) }
    var kind by remember(data.lock.kind) { mutableStateOf(data.lock.kind) }
    var totpSecret by remember(data.lock.totpSecret) { mutableStateOf(data.lock.totpSecret) }
    var everyOpen by remember(data.lock.everyOpen) { mutableStateOf(data.lock.everyOpen) }
    var enabled by remember(data.lock.enabled) { mutableStateOf(data.lock.enabled) }
    var biometric by remember(data.lock.biometric) { mutableStateOf(data.lock.biometric) }
    var savedHint by remember { mutableStateOf<String?>(null) }
    // 设备本身能不能用生物识别（没录入指纹/面容时要提示，而不是给个点了没反应的开关）
    val biometricSupported = remember { BiometricUnlock.canUse(context) }

    fun persist() {
        scope.launch {
            store.updateLock(
                GuardLock(
                    enabled = enabled,
                    kind = kind,
                    pin = pin,
                    totpSecret = totpSecret,
                    everyOpen = everyOpen,
                    biometric = biometric,
                ),
            )
            onDataChanged(store.snapshot())
            savedHint = "已保存"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
            .padding(top = UiTokens.spaceSm, bottom = UiTokens.spaceSm + floatingTabBarBottomInset()),
        verticalArrangement = Arrangement.spacedBy(UiTokens.spaceMd),
    ) {
        Text(
            "设置",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
        )

        // ── 卡 1：访问锁总开关 ──
        LiquidGlassCard(modifier = Modifier.padding(horizontal = UiTokens.spaceMd), shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
            Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (enabled) GlassIcons.Lock else GlassIcons.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(UiTokens.spaceSm))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("访问锁", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (enabled) "打开本工具时需要验证" else "当前不需要验证",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    androidx.compose.material3.Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        }

        if (enabled) {
            // ── 卡 2：解锁方式 ──
            LiquidGlassCard(modifier = Modifier.padding(horizontal = UiTokens.spaceMd), shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
                Column(
                    modifier = Modifier.padding(UiTokens.spaceLg),
                    verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
                ) {
                    Text("解锁方式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(UiTokens.spaceSm)) {
                        FilterChip(
                            selected = kind == "pin",
                            onClick = { kind = "pin" },
                            label = { Text("数字密码", fontSize = UiTokens.textCaption) },
                        )
                        FilterChip(
                            selected = kind == "totp",
                            onClick = { kind = "totp" },
                            label = { Text("验证码", fontSize = UiTokens.textCaption) },
                        )
                    }

                    if (kind == "pin") {
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(12) },
                            label = { Text("访问密码（纯数字）") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            shape = AbsoluteRoundedCornerShape(UiTokens.radiusSm),
                        )
                    } else {
                        if (data.entries.isEmpty()) {
                            Text(
                                "还没有验证器条目，先去「验证器」页添加一条",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            Text(
                                "选一条已录入的验证器，用它生成的动态码解锁：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            for (entry in data.entries) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { totpSecret = entry.secret }
                                        .padding(vertical = UiTokens.spaceSm),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    androidx.compose.material3.RadioButton(
                                        selected = totpSecret == entry.secret,
                                        onClick = { totpSecret = entry.secret },
                                    )
                                    Spacer(Modifier.width(UiTokens.spaceXs))
                                    Text(
                                        entry.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 卡 3：生物识别 ──
            LiquidGlassCard(modifier = Modifier.padding(horizontal = UiTokens.spaceMd), shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
                Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "指纹 / 面容解锁",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                if (biometricSupported) "用系统生物识别快速解锁"
                                else "此设备未录入指纹或面容，暂不可用",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (biometricSupported) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                            )
                        }
                        androidx.compose.material3.Switch(
                            checked = biometric && biometricSupported,
                            onCheckedChange = { biometric = it },
                            enabled = biometricSupported,
                        )
                    }
                    Text(
                        "开启后仍保留上面选的解锁方式 —— 生物识别不可用时还能用密码进来，不会把自己锁在门外。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = UiTokens.spaceSm),
                    )
                }
            }

            // ── 卡 4：行为 ──
            LiquidGlassCard(modifier = Modifier.padding(horizontal = UiTokens.spaceMd), shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
                Column(modifier = Modifier.padding(UiTokens.spaceLg)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("每次打开都要验证", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "关掉则本次运行内只验证一次",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.Switch(checked = everyOpen, onCheckedChange = { everyOpen = it })
                    }
                }
            }
        }

        Button(
            onClick = ::persist,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = UiTokens.spaceMd)
                .height(46.dp),
            shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
        ) { Text("保存设置") }
        savedHint?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = UiTokens.spaceLg),
            )
        }

        if (enabled) {
            OutlinedButton(
                onClick = onLockNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = UiTokens.spaceMd)
                    .height(44.dp),
                shape = AbsoluteRoundedCornerShape(UiTokens.radiusMd),
            ) {
                Icon(GlassIcons.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(UiTokens.spaceXs))
                Text("立即锁定")
            }
        }

        // ── 卡 4：安全说明 + 数据概况 ──
        LiquidGlassCard(modifier = Modifier.padding(horizontal = UiTokens.spaceMd), shape = AbsoluteRoundedCornerShape(UiTokens.radiusLg)) {
            Column(
                modifier = Modifier.padding(UiTokens.spaceLg),
                verticalArrangement = Arrangement.spacedBy(UiTokens.spaceSm),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        GlassIcons.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(UiTokens.spaceSm))
                    Text("安全说明", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "这不是加密。App 没有服务端，验证在本机判定，知道密码、或能读到本机数据的人可以绕过。" +
                        "它的作用是防止别人随手翻看你的验证码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = UiTokens.spaceXs),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                Text(
                    "条目 " + data.entries.size + " 个 · 密钥仅保存在本机，不上传任何服务器",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(UiTokens.spaceXl))
    }
}
