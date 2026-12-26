package com.qzkt.timetable.ui.tools

import androidx.compose.runtime.Composable

/**
 * 快递信息入口。
 *
 * 界面已按拼多多「取快递」小程序 1:1 原生复刻（见 [PddExpressScreen]）：
 * 取快递 / 身份码 / 个人中心三个页签 + 底部 tab 栏，颜色、字号、图标、文案都取自页面本身。
 * 这里沿用旧入口名（历史兼容），由插件自身的工件工厂调用。
 */
@Composable
fun ParcelPickupScreen(onBack: () -> Unit) {
    PddExpressScreen(onBack = onBack)
}
