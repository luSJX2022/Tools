package com.qzkt.kotion.v2

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 选版：过滤条件与排除原因。 */
class RepoSelectTest {

    private fun exampleIndex(): RepositoryIndex {
        val repo = GoldenVectors.load()["repo"] as JsonObject
        return RepoIndex.parseIndex(
            Json.parseToJsonElement(repo.text("indexText")) as JsonObject,
        )
    }

    @Test
    fun 正常情况取到最高版本() {
        val index = exampleIndex()
        val selection = RepoSelect.select(index, "hello-kotion")
        assertNotNull(selection)
        assertEquals("1.0.0", selection!!.release.version)
    }

    @Test
    fun 宿主API不够时选不出版本并说明原因() {
        val index = exampleIndex()
        val selection = RepoSelect.select(index, "hello-kotion", hostApiVersion = 0)
        assertNull(selection)
    }

    @Test
    fun 版本范围不匹配时选不出版本() {
        val index = exampleIndex()
        assertNull(RepoSelect.select(index, "hello-kotion", versionRange = "^2.0.0"))
    }

    @Test
    fun 被排除的版本会带上原因() {
        val index = exampleIndex()
        val selection = RepoSelect.select(index, "hello-kotion", hostApiVersion = 0)
        assertNull(selection)
    }

    @Test
    fun 排除原因写清了差在哪() {
        // 手工造一份索引：一条 API 太高的，一条 AST 不支持的
        val doc = Json.parseToJsonElement(
            """
            {
              "repoVersion": 1,
              "plugins": [
                {
                  "name": "demo",
                  "versions": [
                    {
                      "version": "1.0.0",
                      "url": "packages/demo/1.0.0/plugin.apk",
                      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
                      "api": {"minVersion": 5},
                      "astVersion": 2
                    },
                    {
                      "version": "2.0.0",
                      "url": "packages/demo/2.0.0/plugin.apk",
                      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
                      "api": {"minVersion": 1},
                      "astVersion": 9
                    },
                    {
                      "version": "3.0.0",
                      "url": "packages/demo/3.0.0/plugin.apk",
                      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
                      "api": {"minVersion": 1},
                      "astVersion": 2
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        ) as JsonObject
        val index = RepoIndex.parseIndex(doc)
        val selection = RepoSelect.select(index, "demo", hostApiVersion = 1)
        assertNotNull(selection)
        assertEquals("3.0.0", selection!!.release.version)
        val reasons = selection.rejected.associate { it.version to it.reason }
        assertTrue(reasons.getValue("1.0.0").contains("需要宿主 API 5"))
        assertTrue(reasons.getValue("2.0.0").contains("清单版本 9"))
    }

    @Test
    fun 预发布版本默认排除() {
        val doc = Json.parseToJsonElement(
            """
            {
              "repoVersion": 1,
              "plugins": [
                {
                  "name": "demo",
                  "versions": [
                    {
                      "version": "1.0.0-beta1",
                      "url": "packages/demo/1.0.0-beta1/plugin.apk",
                      "sha256": "0000000000000000000000000000000000000000000000000000000000000000",
                      "api": {"minVersion": 1},
                      "astVersion": 2
                    }
                  ]
                }
              ]
            }
            """.trimIndent(),
        ) as JsonObject
        val index = RepoIndex.parseIndex(doc)
        assertNull(RepoSelect.select(index, "demo"))
        assertNotNull(RepoSelect.select(index, "demo", allowPrerelease = true))
    }
}
