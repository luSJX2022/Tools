package com.qzkt.kotion.v2

/**
 * 自检程序：不依赖 JUnit，可直接 java -cp 运行。
 *
 * 覆盖与 Python 侧 kotion 相同的核心语义，作为跨语言一致性的最小验证。
 */
object SelfCheck {

    private var failures = 0

    private fun check(name: String, condition: Boolean) {
        if (condition) {
            println("  PASS  " + name)
        } else {
            failures++
            println("  FAIL  " + name)
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        println("Kotion v2 self check")
        checkSemVer()
        checkResolver()
        checkLifecycle()
        checkEventBus()
        checkManifest()
        if (failures == 0) {
            println("ALL CHECKS PASSED")
        } else {
            println(failures.toString() + " CHECK(S) FAILED")
            System.exit(1)
        }
    }

    private fun checkSemVer() {
        println("[semver]")
        check("版本解析", KVersion.parse("1.2.3").toString() == "1.2.3")
        check("短版本补齐", KVersion.parse("1.2").toString() == "1.2.0")
        check("预发布优先级", KVersion.parse("1.0.0-alpha") < KVersion.parse("1.0.0"))
        check("数值标识符优先", KVersion.parse("1.0.0-alpha.1") < KVersion.parse("1.0.0-alpha.beta"))
        check("插入符范围", KVersionRange.parse("^1.2.3").matches(KVersion.parse("1.9.9")))
        check("插入符上界", !KVersionRange.parse("^1.2.3").matches(KVersion.parse("2.0.0")))
        check("0.x 插入符", !KVersionRange.parse("^0.2.3").matches(KVersion.parse("0.3.0")))
        check("近似范围", KVersionRange.parse("~1.2.3").matches(KVersion.parse("1.2.9")))
        check("近似上界", !KVersionRange.parse("~1.2.3").matches(KVersion.parse("1.3.0")))
        check("AND 区间", KVersionRange.parse(">=1.0.0 <2.0.0").matches(KVersion.parse("1.5.0")))
        check("OR 区间", KVersionRange.parse("^1.0.0 || ^3.0.0").matches(KVersion.parse("3.2.0")))
        check("通配范围", KVersionRange.parse("1.2.x").matches(KVersion.parse("1.2.7")))
        check("通配上界", !KVersionRange.parse("1.2.x").matches(KVersion.parse("1.3.0")))
        check("连字符区间", KVersionRange.parse("1.0.0 - 2.0.0").matches(KVersion.parse("1.5.0")))
        check("预发布需显式提及",
            !KVersionRange.parse(">=1.0.0 <3.0.0").matches(KVersion.parse("2.0.0-alpha.1")))
        check("同核心预发布可满足",
            KVersionRange.parse(">=2.0.0-alpha.1 <3.0.0").matches(KVersion.parse("2.0.0-beta.1")))
    }

    private fun checkResolver() {
        println("[resolver]")
        val base = PluginSpec(name = "base")
        val top = PluginSpec(name = "top", dependencies = listOf(DependencySpec("base")))
        val order = DependencyResolver.resolve(listOf(top, base)).order
        check("依赖先于被依赖", order == listOf("base", "top"))

        val missing = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "top", dependencies = listOf(DependencySpec("nope")))
            )
        )
        check("缺失依赖被跳过",
            missing.skipped["top"] == SkipReason.MISSING_DEPENDENCY)

        val disabled = DependencyResolver.resolve(
            listOf(PluginSpec(name = "off", enabled = false))
        )
        check("禁用被跳过", disabled.skipped["off"] == SkipReason.DISABLED)

        val tooNew = DependencyResolver.resolve(
            listOf(PluginSpec(name = "new", requiresApi = 5)),
            hostApiVersion = 2
        )
        check("API 版本过高被跳过", tooNew.skipped["new"] == SkipReason.API_VERSION)

        val conflict = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "high", priority = 10, conflicts = listOf(DependencySpec("low"))),
                PluginSpec(name = "low", priority = 1)
            )
        )
        check("冲突时低优先级被跳过", conflict.skipped["low"] == SkipReason.CONFLICT)

        val capability = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "consumer", requires = listOf(CapabilityRequirement("x.y"))),
                PluginSpec(name = "provider", provides = listOf(CapabilitySpec("x.y", "1.0.0")))
            )
        )
        check("能力提供者先于消费者", capability.order == listOf("provider", "consumer"))

        val cycle = DependencyResolver.resolve(
            listOf(
                PluginSpec(name = "a", dependencies = listOf(DependencySpec("b"))),
                PluginSpec(name = "b", dependencies = listOf(DependencySpec("a")))
            )
        )
        check("依赖成环被识别", cycle.order.isEmpty() && cycle.skipped["a"] == SkipReason.CYCLE)
    }

    private fun checkLifecycle() {
        println("[lifecycle]")
        val controller = LifecycleController(null)
        val handle = PluginHandle(name = "demo")
        check("初始阶段", handle.phase == PluginPhase.DISCOVERED)
        check("合法迁移", controller.canTransition(PluginPhase.DISCOVERED, PluginPhase.VALIDATED))
        check("非法迁移被拒",
            !controller.canTransition(PluginPhase.DISCOVERED, PluginPhase.ACTIVE))
        controller.transition(handle, PluginPhase.VALIDATED)
        controller.transition(handle, PluginPhase.RESOLVED)
        controller.transition(handle, PluginPhase.INSTALLED)
        controller.transition(handle, PluginPhase.LOADED)
        controller.transition(handle, PluginPhase.ACTIVE)
        check("到达激活态", handle.phase == PluginPhase.ACTIVE)
        var released = false
        handle.resources.add { released = true }
        controller.suspendPlugin(handle)
        check("挂起释放资源", released && handle.phase == PluginPhase.SUSPENDED)
        controller.resumePlugin(handle)
        check("恢复激活", handle.phase == PluginPhase.ACTIVE)
    }

    private fun checkEventBus() {
        println("[event bus]")
        val bus = EventBusV2(null, null)
        val seen = ArrayList<String>()
        bus.on("tool.opened", "a", priority = 10) { seen.add("a") }
        bus.on("tool.*", "b") { seen.add("b") }
        bus.on("tool.**", "c") { seen.add("c") }
        val result = bus.emit("tool.opened", "host")
        check("订阅全部收到", result.delivered == 3)
        check("优先级顺序", seen.first() == "a")

        val failing = EventBusV2(null, null)
        failing.on("x", "bad") { throw IllegalStateException("boom") }
        var reached = false
        failing.on("x", "good") { reached = true }
        val r2 = failing.emit("x", "host")
        check("异常被隔离", r2.failed == 1 && reached)

        val owned = EventBusV2(null, null)
        owned.on("x", "plugin-1") { }
        check("按 owner 摘除", owned.removeOwner("plugin-1") == 1)
        check("摘除后无订阅", owned.subscriberCount() == 0)
    }

    private fun checkManifest() {
        println("[manifest]")
        val legacy = ManifestParser.parse(
            "{\"name\":\"legacy\",\"version\":\"0.1.0\",\"dependsOn\":[\"core\"],\"requiresApi\":1}"
        )
        check("v1 迁移到 v2", legacy.astVersion == 2 && legacy.migrationSteps == listOf("v1->v2"))
        check("v1 依赖被转换", legacy.dependencies.isNotEmpty() && legacy.dependencies[0].name == "core")

        val v2 = ManifestParser.parse(
            "{\"astVersion\":2,\"name\":\"hello-kotion\",\"version\":\"1.0.0\"," +
                "\"api\":{\"minVersion\":1},\"provides\":[{\"id\":\"hello.greet\",\"version\":\"1.0.0\"}]}"
        )
        check("v2 直接解析", v2.astVersion == 2 && v2.provides[0].id == "hello.greet")

        var rejected = false
        try {
            ManifestParser.parse("{\"astVersion\":99,\"name\":\"x\",\"version\":\"1.0.0\"}")
        } catch (e: ManifestException) {
            rejected = e.code == "UNSUPPORTED_AST_VERSION"
        }
        check("未来 AST 版本被拒", rejected)
    }
}
