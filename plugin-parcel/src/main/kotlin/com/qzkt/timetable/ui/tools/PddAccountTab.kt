package com.qzkt.timetable.ui.tools

import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.qzkt.timetable.ui.common.floatingTabBarBottomInset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qzkt.timetable.data.tools.ExpressOverview
import com.qzkt.timetable.data.tools.ExpressSavedState
import com.qzkt.timetable.data.tools.ExpressStore
import com.qzkt.timetable.data.tools.PddProfile
import kotlinx.coroutines.launch

/**
 * 个人中心页签。
 *
 * 小程序里的「个人中心」其实是拼多多账号页；这里是快递信息这个工具自己的账号与数据管理：
 * 拼多多登录态、清除登录态、网页版入口。外观仍沿用页面的设计值。
 */
@Composable
fun PddAccountTab(
    store: ExpressStore,
    express: ExpressSavedState,
    overview: ExpressOverview?,
    profile: PddProfile? = null,
    /** 头像昵称接口失败（以前静默失败，界面只会显示误导性的「拼多多账号」）。 */
    profileFailed: Boolean = false,
    onRefreshProfile: () -> Unit = {},
    onLogin: () -> Unit,
    onOpenPddPage: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // 底部留白：悬浮底栏浮在内容之上，最后一项要能滑到胶囊上方
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + floatingTabBarBottomInset()),
    ) {
        // 账号卡
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PddSkin.card, RoundedCornerShape(8.dp))
                .border(1.dp, PddSkin.divider, RoundedCornerShape(8.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 头像：接口给了就加载（Coil），没给就显示昵称首字，不编造
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(PddSkin.identityBg),
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = profile
                    if (shown != null && shown.hasAvatar) {
                        AsyncImage(
                            model = shown.avatarUrl,
                            contentDescription = "拼多多头像",
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Text(shown?.displayName?.take(1) ?: "拼", fontSize = 18.sp, color = PddSkin.sub)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        profile?.displayName ?: "拼多多账号",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = PddSkin.text,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (express.hasCookie) "已登录（Cookie 保存在本机）" else "未登录：登录后才能读取取件点的包裹与身份码",
                        fontSize = 13.sp,
                        color = if (express.hasCookie) PddSkin.sub else PddSkin.red,
                    )
                    overview?.count?.let {
                        Spacer(Modifier.height(2.dp))
                        Text("当前包裹数：" + it, fontSize = 12.sp, color = PddSkin.muted)
                    }
                }
            }
            // 接口失败时明确说「没拿到」+ 给重试入口，别让用户以为显示的是真账号名
            if (profile == null && profileFailed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "头像和昵称没拿到（接口失败），包裹和身份码不受影响",
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp,
                        color = PddSkin.muted,
                    )
                    TextButton(onClick = onRefreshProfile) { Text("重试", fontSize = 12.sp) }
                }
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PddButton(if (express.hasCookie) "重新登录" else "登录拼多多", filled = true) { onLogin() }
                PddButton("打开拼多多网页", filled = false) { onOpenPddPage() }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 其他
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PddSkin.card, RoundedCornerShape(8.dp))
                .border(1.dp, PddSkin.divider, RoundedCornerShape(8.dp))
                .padding(14.dp),
        ) {
            Text("关于", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = PddSkin.text)
            if (express.hasCookie) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "清除登录态",
                    fontSize = 14.sp,
                    color = PddSkin.red,
                    modifier = Modifier.clickable {
                        scope.launch {
                            store.update { it.copy(cookie = "", overviewJson = "", overviewAt = 0L, pickupJson = "", pickupAt = 0L) }
                            Toast.makeText(context, "已清除拼多多登录态", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PddButton(text: String, filled: Boolean, onClick: () -> Unit) {
    val bg = if (filled) PddSkin.redSolid else PddSkin.card
    val fg = if (filled) PddSkin.onSolid else PddSkin.red
    Box(
        modifier = Modifier
            .height(34.dp)
            .background(bg, RoundedCornerShape(4.dp))
            .then(if (filled) Modifier else Modifier.border(1.dp, PddSkin.red, RoundedCornerShape(4.dp)))
            .clickable { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, color = fg)
    }
}
