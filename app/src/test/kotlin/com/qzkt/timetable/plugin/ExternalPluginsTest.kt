package com.qzkt.timetable.plugin

import android.content.Context
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginAPI
import com.qzkt.timetable.data.net.Ipv4FirstDns
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 插件入口类只接宿主上下文的形态。 */
class CtxOnlyPlugin(private val ctx: Context) : KotionPlugin {
    override val name: String = "只接上下文"
    override val version: String = "1.0.0"
    override fun setup(api: PluginAPI) = Unit
    fun gotContext(): Context? = ctx
}

/** 插件入口类同时接宿主上下文与出网 DNS 的形态（图书就是这样）。 */
class CtxAndDnsPlugin(private val ctx: Context, private val dns: Dns) : KotionPlugin {
    override val name: String = "上下文加 DNS"
    override val version: String = "1.0.0"
    override fun setup(api: PluginAPI) = Unit
    fun gotContext(): Context? = ctx
    fun gotDns(): Dns? = dns
}

/** 不接宿主任何东西的入口类。 */
class PlainPlugin : KotionPlugin {
    override val name: String = "无参"
    override val version: String = "1.0.0"
    override fun setup(api: PluginAPI) = Unit
}

/**
 * 外置插件入口类的实例化策略。
 *
 * 插件从市场装进来时只能靠构造器拿到宿主的东西：宿主上下文（读本地数据）
 * 与出网 DNS。构造器签名对不上就注册不出工具，路由会落「未启用」占位页——
 * 图书插件就栽在这（它的构造器是 (Context?, Dns)）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalPluginsTest {

    @Test
    fun 只接上下文的入口类能拿到宿主上下文() {
        val context = RuntimeEnvironment.getApplication()
        val plugin = ExternalPlugins.instantiate(CtxOnlyPlugin::class.java, context)
        assertSame(context, (plugin as CtxOnlyPlugin).gotContext())
    }

    @Test
    fun 同时接上下文与dns的入口类两样都能拿到() {
        val context = RuntimeEnvironment.getApplication()
        val plugin = ExternalPlugins.instantiate(CtxAndDnsPlugin::class.java, context)
        val typed = plugin as CtxAndDnsPlugin
        assertSame(context, typed.gotContext())
        assertSame(Ipv4FirstDns, typed.gotDns())
    }

    @Test
    fun 不接宿主东西的入口类走无参构造() {
        val context = RuntimeEnvironment.getApplication()
        val plugin = ExternalPlugins.instantiate(PlainPlugin::class.java, context)
        assertEquals("无参", plugin.name)
    }

    @Test
    fun 不是插件的类要报错而不是静默通过() {
        val context = RuntimeEnvironment.getApplication()
        val error = runCatching {
            ExternalPlugins.instantiate(String::class.java, context)
        }.exceptionOrNull()
        assertTrue("应当报错", error != null)
    }
}
