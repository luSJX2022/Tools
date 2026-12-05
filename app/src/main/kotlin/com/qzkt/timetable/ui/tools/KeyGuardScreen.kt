package com.qzkt.timetable.ui.tools

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.TopAppBar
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
import com.qzkt.timetable.ui.common.FloatingTabBar
import com.qzkt.timetable.ui.common.FloatingTabItem
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 底栏三个页签。 */
private val GUARD_TABS = listOf(
    FloatingTabItem("验证器", Icons.Default.Lock),
    FloatingTabItem("密钥检查", Icons.Default.Security),
    FloatingTabItem("设置", Icons.Default.Settings),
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
internal fun KeyGuardScreen(onBack: () -> Unit) {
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
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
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
            TopAppBar(
                title = { Text("密钥守护") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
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
            // 底栏和 App 其它工具保持一致（液态玻璃胶囊）
            FloatingTabBar(
                items = GUARD_TABS,
                selectedIndex = tab,
                onSelect = { tab = it },
            )
        }
    }
}

/**
 * 上锁页：输 pin 或 TOTP 码。
 *
 * 输错不锁定账号也不计时惩罚 —— 这是本机工具，锁的是「随手翻看」，
 * 加惩罚只会让忘密码的机主更难受。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardLockScreen(
    lock: GuardLock,
    onBack: () -> Unit,
    onUnlocked: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("密钥守护 · 已锁定") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                if (lock.kind == "totp") "输入验证器里的 6 位动态码" else "输入访问密码",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = input,
                onValueChange = { value ->
                    // totp 只收数字且限 6/8 位；pin 收数字
                    input = if (lock.kind == "totp") {
                        value.filter(Char::isDigit).take(8)
                    } else {
                        value.filter(Char::isDigit).take(12)
                    }
                    error = null
                },
                singleLine = true,
                label = { Text(if (lock.kind == "totp") "动态码" else "密码") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    val ok = when (lock.kind) {
                        "totp" -> Totp.verify(lock.totpSecret, input, skew = 1)
                        else -> lock.pin.isNotBlank() && input == lock.pin
                    }
                    if (ok) {
                        onUnlocked()
                    } else {
                        error = if (lock.kind == "totp") "验证码不对，请确认手机时间是否准确" else "密码不对"
                        input = ""
                    }
                },
                enabled = input.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("解锁")
            }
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (data.entries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.LockOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "还没有验证器条目",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "粘贴 otpauth:// 链接或 32 位 Base32 密钥，离线生成动态码",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            data.entries.forEach { entry ->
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

        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val hasPermission = androidx.core.content.ContextCompat.checkSelfPermission(
                        context,
                        android.Manifest.permission.CAMERA,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (hasPermission) scannerOpen = true else cameraPermission.launch(android.Manifest.permission.CAMERA)
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("扫码添加")
            }
            OutlinedButton(
                onClick = { imagePicker.launch(arrayOf("image/*")) },
                modifier = Modifier.weight(1f),
            ) {
                Text("从图片识别")
            }
        }
        OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
            Text("手动输入密钥 / 链接")
        }
        Text(
            "所有计算在本机完成，不上传密钥。但条目以明文保存在本机：能解锁手机的人可以看到它——" +
                "本工具的作用是防随手翻看，不构成加密防护。重要账号请同时备份恢复码。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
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

/** 一条验证器：大字动态码 + 剩余秒数进度条 + 复制 / 删除。 */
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                RoundedCornerShape(16.dp),
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = entry.algorithm + " · " + entry.period + "s · " + entry.digits + " 位",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "删除",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 动态码：分组显示更易读（123 456）
        Text(
            text = code?.let { if (it.length == 6) it.chunked(3).joinToString(" ") else it } ?: "密钥无效",
            fontSize = 32.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = if (code != null) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.error,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        // 倒计时条：越接近换码越短
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(2.dp),
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(
                        if (remaining <= 5) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(2.dp),
                    ),
            )
        }
        Text(
            text = remaining.toString() + " 秒后刷新",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        OutlinedButton(
            onClick = { code?.let { clipboard.setText(AnnotatedString(it)) } },
            enabled = code != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("复制验证码")
        }
    }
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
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

/** 设置页签：访问锁配置。 */
@Composable
private fun GuardSettingsTab(
    data: GuardData,
    store: KeyGuardStore,
    onDataChanged: (GuardData) -> Unit,
    onLockNow: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pin by remember(data.lock.pin) { mutableStateOf(data.lock.pin) }
    var kind by remember(data.lock.kind) { mutableStateOf(data.lock.kind) }
    var totpSecret by remember(data.lock.totpSecret) { mutableStateOf(data.lock.totpSecret) }
    var everyOpen by remember(data.lock.everyOpen) { mutableStateOf(data.lock.everyOpen) }
    var enabled by remember(data.lock.enabled) { mutableStateOf(data.lock.enabled) }
    var savedHint by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("访问锁", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "进工具时先验证一次。**这不是加密**：App 没有服务端，验证在本机判定，" +
                "知道密码、或能读到本机数据的人可以绕过。它的作用是防止别人随手翻看你的验证码。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth().clickable { enabled = !enabled }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("启用访问锁", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            androidx.compose.material3.Switch(checked = enabled, onCheckedChange = { enabled = it })
        }

        if (enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = kind == "pin",
                    onClick = { kind = "pin" },
                    label = { Text("数字密码", fontSize = 12.sp) },
                )
                FilterChip(
                    selected = kind == "totp",
                    onClick = { kind = "totp" },
                    label = { Text("用验证码解锁", fontSize = 12.sp) },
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
                )
            } else {
                Text(
                    "选一条已录入的验证器，用它生成的动态码解锁：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                data.entries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { totpSecret = entry.secret }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = totpSecret == entry.secret,
                            onClick = { totpSecret = entry.secret },
                        )
                        Text(entry.title, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (data.entries.isEmpty()) {
                    Text(
                        "还没有条目，先去「验证码」页添加一条",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().clickable { everyOpen = !everyOpen }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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

        Button(
            onClick = {
                scope.launch {
                    store.updateLock(
                        GuardLock(
                            enabled = enabled,
                            kind = kind,
                            pin = pin,
                            totpSecret = totpSecret,
                            everyOpen = everyOpen,
                        ),
                    )
                    onDataChanged(store.snapshot())
                    savedHint = "已保存"
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存设置") }
        savedHint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (enabled) {
            OutlinedButton(onClick = onLockNow, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("立即锁定")
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Text(
            "条目数：" + data.entries.size + "  ·  密钥仅保存在本机，不上传任何服务器。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}
