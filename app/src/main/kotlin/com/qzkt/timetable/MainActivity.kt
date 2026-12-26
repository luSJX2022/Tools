package com.qzkt.timetable

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qzkt.timetable.ui.MainViewModel
import com.qzkt.timetable.ui.MainViewModelFactory
import com.qzkt.timetable.ui.QzktApp
import com.qzkt.timetable.ui.anime.AnimeViewModel
import com.qzkt.timetable.ui.anime.AnimeViewModelFactory
import com.qzkt.timetable.ui.book.BookViewModel
import com.qzkt.timetable.ui.book.BookViewModelFactory
import com.qzkt.timetable.ui.common.LiquidGlassBackdrop
import com.qzkt.timetable.ui.common.LiquidGlassBackdropHost
import com.kyant.backdrop.backdrops.layerBackdrop
import com.qzkt.timetable.ui.theme.QzktTheme
import com.qzkt.timetable.ui.theme.parseHexColor
import com.qzkt.timetable.ui.theme.ThemeMode
import com.qzkt.timetable.ui.theme.rememberIsDarkTheme
import kotlinx.coroutines.launch

class MainActivity : androidx.fragment.app.FragmentActivity() {

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 拒绝就静默降级 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 深浅主题都走透明系统栏；图标颜色交给主题（见 setContent 里的 refreshSystemBars）
        enableEdgeToEdge()

        // 通知权限：Android 13+ 才有。拒绝不影响主要功能，只是收不到同步失败和上课提醒
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val container = appContainer

        setContent {
            val viewModel: MainViewModel = viewModel(factory = MainViewModelFactory(container))
            val animeViewModel: AnimeViewModel = viewModel(factory = AnimeViewModelFactory(container.animeStore))
            val bookViewModel: BookViewModel = viewModel(factory = BookViewModelFactory(container.bookStore))
                        val settings by viewModel.settings.collectAsStateWithLifecycle()
            val themeMode = remember(settings.themeMode) {
                runCatching { ThemeMode.valueOf(settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
            }

            // 主题可以是「强制深色」而系统仍是浅色，状态栏图标要跟着主题走，
            // 不然深色界面顶上会出现看不见的黑图标。
            // 用户自选的主题色 / 背景色（空串 = 用默认配色）
            val accentColor = remember(settings.accentColor) { parseHexColor(settings.accentColor) }
            val lightBackground = remember(settings.lightBackgroundColor) { parseHexColor(settings.lightBackgroundColor) }
            val darkBackground = remember(settings.darkBackgroundColor) { parseHexColor(settings.darkBackgroundColor) }

            val darkTheme = rememberIsDarkTheme(themeMode)
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
            }

            QzktTheme(
                themeMode = themeMode,
                dynamicColor = settings.dynamicColor,
                accentColor = accentColor,
                lightBackgroundColor = lightBackground,
                darkBackgroundColor = darkBackground,
            ) {
                // 背景画布录进 backdrop，下面所有玻璃控件才能采样到它做真实模糊/折射
                LiquidGlassBackdropHost { backdrop ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiquidGlassBackdrop(
                            modifier = Modifier.layerBackdrop(backdrop),
                            backgroundColor = if (darkTheme) darkBackground else lightBackground,
                        )
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ) {
                            QzktApp(viewModel, animeViewModel, bookViewModel)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 回到前台时顺手重排一次提醒：课表可能在别处（后台同步）刚更新过
        lifecycleScope.launch {
            runCatching { appContainer.classReminders.rescheduleUpcoming() }
        }
    }
}
