package com.brawldraft.assistant.data.meta

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数据新鲜度判定。
 *
 * 这段逻辑一旦跑偏，表现是「后端更新了却提示已是最新」或「把本地回滚成旧数据」，
 * 都属于最难复现的那类 bug，所以逐条钉住。
 */
class MetaDatesTest {

    @Test
    fun `schema version bump wins regardless of timestamp`() {
        // 升版必换：即使远端时间戳更旧
        assertTrue(
            MetaDates.shouldReplace(
                incomingVersion = 6,
                incomingUpdatedAt = "2026-11-01T00:00:00Z",
                currentVersion = 5,
                currentUpdatedAt = "2026-11-29T00:00:00Z",
                hasCache = true,
            ),
        )
        // 降版不换：避免把本地回滚成旧结构
        assertFalse(
            MetaDates.shouldReplace(
                incomingVersion = 4,
                incomingUpdatedAt = "2026-11-29T00:00:00Z",
                currentVersion = 5,
                currentUpdatedAt = "2026-11-01T00:00:00Z",
                hasCache = true,
            ),
        )
    }

    @Test
    fun `newer timestamp replaces, older does not`() {
        assertTrue(
            MetaDates.shouldReplace(
                incomingVersion = 5,
                incomingUpdatedAt = "2026-11-29T10:00:00Z",
                currentVersion = 5,
                currentUpdatedAt = "2026-11-29T09:00:00Z",
                hasCache = true,
            ),
        )
        assertFalse(
            MetaDates.shouldReplace(
                incomingVersion = 5,
                incomingUpdatedAt = "2026-11-29T09:00:00Z",
                currentVersion = 5,
                currentUpdatedAt = "2026-11-29T10:00:00Z",
                hasCache = true,
            ),
        )
    }

    @Test
    fun `same timestamp only persists when there is no cache yet`() {
        val same = "2026-11-29T10:00:00Z"
        assertFalse(
            MetaDates.shouldReplace(5, same, 5, same, hasCache = true),
        )
        assertTrue(
            MetaDates.shouldReplace(5, same, 5, same, hasCache = false),
        )
    }

    @Test
    fun `unparsable timestamps fall back to the safe side`() {
        // 远端时间戳解析不了 → 拒绝脏数据
        assertFalse(
            MetaDates.shouldReplace(5, "not-a-date", 5, "2026-11-29T10:00:00Z", hasCache = true),
        )
        // 本地解析不了 → 直接覆盖
        assertTrue(
            MetaDates.shouldReplace(5, "2026-11-29T10:00:00Z", 5, "", hasCache = true),
        )
    }

    @Test
    fun `microsecond precision is truncated before parsing`() {
        // 后端会给出 6 位微秒，ISO 8601 只保证 3 位
        val parsed = MetaDates.parseUpdatedAt("2026-11-23T01:11:11.656144Z")
        assertNotNull(parsed)
        // 截断到 .656 之后应当与 3 位毫秒写法解析出同一个时刻
        assertEquals(MetaDates.parseUpdatedAt("2026-11-23T01:11:11.656Z"), parsed)
    }

    @Test
    fun `local date string keeps the calendar day`() {
        assertEquals("2026-11-29", MetaDates.toLocalDateString("2026-11-29T10:00:00Z"))
        assertEquals("2026-11-29", MetaDates.toLocalDateString("2026-11-29"))
        assertNull(MetaDates.toLocalDateString(""))
        assertNull(MetaDates.toLocalDateString(null))
    }
}
