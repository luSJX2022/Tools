package com.qzkt.timetable.plugin

import android.content.Context
import com.qzkt.kotion.KotionPlugin
import com.qzkt.kotion.PluginError
import com.qzkt.timetable.data.PluginLog
import com.qzkt.timetable.data.net.Ipv4FirstDns
import dalvik.system.DexClassLoader
import okhttp3.Dns
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 外置（第三方）插件装载（方案七.1 预留的「APK 外插件 + 动态源」）：
 *
 * 放置位置：`filesDir/kotion/plugins/`，一个插件一个 `.dex` / `.apk` 文件 + 同名 `.json` 清单：
 * ```json
 * {"entries": ["com.example.MyPlugin", "com.example.AnotherPlugin"]}
 * ```
 * entries 是实现 `com.qzkt.kotion.KotionPlugin` 的全限定类名；name / version 等由插件实例自己声明。
 * 一个 dex 也可以打包多个插件类，用 entries 一次声明。
 *
 * 加载用 [DexClassLoader]，parent 是宿主的 PathClassLoader —— 第三方 dex 编译时以
 * :core（com.qzkt.kotion）的 API jar 为依赖，运行时协议类从宿主侧解析，两边共享同一份接口。
 *
 * 信任边界：外置插件 = 在本应用内执行的任意代码，只放自己编译或信任来源的文件。
 * 单个文件损坏 / 类缺失只停用自己（失败经 recordPreloadFailures 进插件管理页），不影响其余插件；
 * 停用开关与内置插件共用 plugins.json 的 disabled 清单（按插件名）。
 * 管理页可对装载成功的外置插件直接移除（registry 名字→文件映射 + 确认删除）。
 */
object ExternalPlugins {

    /** 外置插件目录（相对 filesDir）。 */
    const val DIR = "kotion/plugins"

    /** 外置清单：一个 dex 对应一个同名 .json。 */
    @Serializable
    data class Manifest(val entries: List<String> = emptyList())

    private val json = Json { ignoreUnknownKeys = true }

    /** 外置装载结果：加载成功的插件 + 失败清单（经 PluginHost.recordPreloadFailures 进管理页）。 */
    data class Result(
        val plugins: List<KotionPlugin>,
        val failures: List<PluginError>,
    )

    /**
     * 装载成功的外置插件名 → dex/apk 文件（进程内内存注册表，load 每次重建）。
     * 管理页「移除」据此定位要删的文件；装载失败 / 清单缺失的文件不在表里（只能手工删目录）。
     */
    internal val registry = mutableMapOf<String, File>()

    fun load(context: Context): Result {
        registry.clear()
        val dir = File(context.filesDir, DIR)
        if (!dir.isDirectory) return Result(emptyList(), emptyList())

        val plugins = mutableListOf<KotionPlugin>()
        val failures = mutableListOf<PluginError>()

        // 按文件名排序，保证装载顺序稳定
        val files = dir.listFiles().orEmpty()
            .filter { it.extension == "dex" || it.extension == "apk" }
            .sortedBy { it.name }
        for (file in files) {
            val entries = parseManifest(File(dir, file.nameWithoutExtension + ".json"))
            if (entries == null) {
                failures += PluginError(file.name, "外置插件", "缺少同名 .json 清单或清单损坏，跳过")
                PluginLog.w("Kotion", "外置插件 ${file.name} 清单缺失或损坏，已跳过")
                continue
            }
            if (entries.isEmpty()) continue

            // dex 必须是只读文件：Android 14 起 ART 拒绝可写 dex
            // （"Writable dex file ... is not allowed"）。市场安装时已经置只读，
            // 这里再兜一层，手工放进来的文件也能加载。
            runCatching { file.setReadOnly() }

            val loader = runCatching {
                DexClassLoader(file.absolutePath, context.codeCacheDir.absolutePath, null, context.classLoader)
            }.getOrElse {
                failures += PluginError(file.name, "外置插件", "dex 加载失败：${it.message}")
                PluginLog.e("Kotion", "外置插件 ${file.name} dex 加载失败", it)
                continue
            }

            for (entry in entries) {
                val plugin = runCatching {
                    val cls = Class.forName(entry, true, loader)
                    instantiate(cls, context)
                }.getOrElse {
                    failures += PluginError(entry, "外置插件", "入口类实例化失败：${it.message}")
                    PluginLog.e("Kotion", "外置插件入口 $entry 实例化失败", it)
                    null
                }
                if (plugin != null) {
                    plugins += plugin
                    registry[plugin.name] = file
                    PluginLog.i("Kotion", "外置插件已装载：${plugin.name} v${plugin.version}（${file.name}）")
                }
            }
        }
        return Result(plugins, failures)
    }

    /**
     * 实例化入口类：按「宿主能给什么」逐个试构造器，最后退回无参。
     *
     * 为什么要给上下文：插件（图书）要用应用上下文读本地书架。内置时宿主直接
     * new 得出 Context；从插件市场装进来的插件只能走构造器注入，少了 Context
     * 就注册不出工具条目（页面工厂拿不到数据源），路由会落「未启用」占位页。
     *
     * 试的顺序：[Context] → [Context, Dns] → 无参。插件作者写哪种签名都能装上：
     * 只要它接了宿主的上下文或出网 DNS，就用宿主的那份；都不接就走无参。
     */
    internal fun instantiate(cls: Class<*>, context: Context): KotionPlugin {
        val attempts: List<Pair<Array<Class<*>>, Array<Any>>> = listOf(
            arrayOf<Class<*>>(Context::class.java) to arrayOf<Any>(context),
            arrayOf<Class<*>>(Context::class.java, Dns::class.java) to
                arrayOf<Any>(context, Ipv4FirstDns),
        )
        for ((types, args) in attempts) {
            val instance = runCatching {
                cls.getDeclaredConstructor(*types).newInstance(*args)
            }.getOrNull()
            if (instance is KotionPlugin) return instance
        }
        return cls.getDeclaredConstructor().newInstance() as? KotionPlugin
            ?: error("${cls.name} 未实现 com.qzkt.kotion.KotionPlugin")
    }

    /**
     * 移除外置插件：删除其 dex/apk 与同名清单，并清出注册表；返回是否删除了文件。
     * 调用方随后 reload 宿主——重建装载时目录里已无该文件，插件自然消失。
     * 只对装载成功（注册表里有名字）的外置插件有效；坏文件仍需手工删目录。
     */
    fun remove(pluginName: String): Boolean {
        val file = registry.remove(pluginName) ?: return false
        val manifest = File(file.parentFile, file.nameWithoutExtension + ".json")
        // 制品是只读文件（Android 14 要求 dex 只读），删之前先恢复可写
        file.setWritable(true)
        file.delete()
        manifest.delete()
        PluginLog.i("Kotion", "外置插件已移除：$pluginName（${file.name}）")
        return true
    }

    /**
     * 解析清单文件（供宿主装载与单测共用）：文件缺失 / JSON 损坏返回 null，
     * 合法清单返回 entries 列表（可能为空，表示占位文件）。
     */
    internal fun parseManifest(file: File): List<String>? {
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString(Manifest.serializer(), file.readText()).entries
        }.getOrNull()
    }
}
