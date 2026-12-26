# R8 混淆规则：只保留运行时按名字反射查找的东西，其余全部压缩。

# kotlinx.serialization：$$serializer 是编译期生成的，运行时经 Companion 按名查找
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.qzkt.timetable.**$$serializer { *; }
-keepclassmembers class com.qzkt.timetable.** {
    *** Companion;
}
-keepclasseswithmembers class com.qzkt.timetable.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# 应用内登录（WebImportScreen）通过 @JavascriptInterface 把 cookie 传回 App
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# --- 外置插件（插件市场装的 dex 制品）兼容 ---
#
# 市场装的插件是独立 dex，运行时由 DexClassLoader 按原始类名加载：入口类
# （如 com.qzkt.timetable.plugin.keyguard.KeyGuardPlugin）、框架接口
# （com.qzkt.kotion.KotionPlugin 等）以及它引用的 Compose 等库类都按原名链接宿主。
# R8 一旦把这些名字混淆掉，只有 release 包会炸：Class.forName 找不到类 →
# 插件管理页报「入口类实例化失败」（debug 包不混淆，看不出问题）。
# 所以整个包关掉名称混淆，插件相关的类再显式保留，避免被当成无用代码删掉。
-dontobfuscate
-keep class com.qzkt.kotion.** { *; }
-keep class com.qzkt.timetable.** { *; }
