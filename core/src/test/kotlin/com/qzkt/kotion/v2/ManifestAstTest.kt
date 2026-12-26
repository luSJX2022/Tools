package com.qzkt.kotion.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestAstTest {

    private val v2 = """
        {
          "astVersion": 2,
          "name": "hello-kotion",
          "version": "1.2.0",
          "api": {"minVersion": 1, "maxVersion": 3},
          "dependencies": [{"name": "core", "version": "^1.0.0"}],
          "provides": [{"id": "hello.greet", "version": "1.0.0"}],
          "requires": [{"id": "core.util", "version": ">=1.0.0"}],
          "events": {"subscribes": ["tool.opened"]},
          "tools": [{"id": "hello.tool", "title": "Hello"}]
        }
    """.trimIndent()

    @Test
    fun parsesV2() {
        val ast = ManifestParser.parse(v2)
        assertEquals(2, ast.astVersion)
        assertEquals("hello-kotion", ast.name)
        assertEquals(1, ast.apiMin)
        assertEquals(3, ast.apiMax)
        assertEquals("hello.greet", ast.provides[0].id)
        assertEquals("core.util", ast.requires[0].id)
        assertEquals("core", ast.dependencies[0].name)
        assertEquals(listOf("tool.opened"), ast.subscribeEvents)
    }

    @Test
    fun migratesLegacy() {
        val ast = ManifestParser.parse(
            "{\"name\":\"legacy\",\"version\":\"0.1.0\",\"dependsOn\":[\"core\"],\"requiresApi\":1}"
        )
        assertEquals(2, ast.astVersion)
        assertEquals(listOf("v1->v2"), ast.migrationSteps)
        assertEquals("core", ast.dependencies[0].name)
        assertEquals(1, ast.apiMin)
    }

    @Test
    fun rejectsFutureAstVersion() {
        var code = ""
        try {
            ManifestParser.parse("{\"astVersion\":99,\"name\":\"x\",\"version\":\"1.0.0\"}")
        } catch (e: ManifestException) {
            code = e.code
        }
        assertEquals("UNSUPPORTED_AST_VERSION", code)
    }

    @Test
    fun rejectsInvalidName() {
        var code = ""
        try {
            ManifestParser.parse("{\"astVersion\":2,\"name\":\"Bad Name\",\"version\":\"1.0.0\"}")
        } catch (e: ManifestException) {
            code = e.code
        }
        assertEquals("INVALID_NAME", code)
    }

    @Test
    fun rejectsDuplicateToolId() {
        var code = ""
        try {
            ManifestParser.parse(
                "{\"astVersion\":2,\"name\":\"ok\",\"version\":\"1.0.0\",\"tools\":[{\"id\":\"a\"},{\"id\":\"a\"}]}"
            )
        } catch (e: ManifestException) {
            code = e.code
        }
        assertEquals("DUPLICATE_TOOL", code)
    }

    @Test
    fun parsesBundle() {
        val asts = ManifestParser.parseBundle(
            "{\"entries\":[{\"name\":\"a\",\"version\":\"1.0.0\"},{\"name\":\"b\",\"version\":\"1.0.0\"}]}"
        )
        assertEquals(2, asts.size)
        assertEquals("a", asts[0].name)
    }

    @Test
    fun convertsToSpec() {
        val spec = ManifestParser.parse(v2).toSpec()
        assertEquals("hello-kotion", spec.name)
        assertEquals(1, spec.requiresApi)
        assertTrue(spec.provides.isNotEmpty())
    }
}
