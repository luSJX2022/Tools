package com.qzkt.timetable.plugin

import androidx.compose.runtime.Composable
import com.qzkt.kotion.PluginArtifact

/**
 * :core 是纯 Kotlin 模块，不能引用 Compose 类型；
 * 页面工厂用这个 app 侧工件承载，宿主路由处向下转型后调用（见 QzktApp 的 Routes.RIZI）。
 */
class ComposableToolScreen(
    /** 传入 onBack，返回该工具的完整页面。 */
    val factory: @Composable (onBack: () -> Unit) -> Unit,
) : PluginArtifact
