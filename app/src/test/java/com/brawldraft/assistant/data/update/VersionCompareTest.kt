package com.brawldraft.assistant.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 版本比较：只测更新检测真正依赖的那几条，不追求覆盖 SemVer 全量规范。
 */
class VersionCompareTest {

    @Test
    fun `tag prefix is stripped`() {
        assertEquals("3.0.0", VersionCompare.normalize("v3.0.0"))
        assertEquals("3.0.0", VersionCompare.normalize("refs/tags/v3.0.0"))
        assertEquals("3.0.0", VersionCompare.normalize("  V3.0.0 "))
    }

    @Test
    fun `patch bump is newer`() {
        assertTrue(VersionCompare.isNewer("3.0.1", "3.0.0"))
        assertFalse(VersionCompare.isNewer("3.0.0", "3.0.1"))
        assertFalse(VersionCompare.isNewer("3.0.0", "3.0.0"))
    }

    @Test
    fun `minor and major bumps win over lower segments`() {
        assertTrue(VersionCompare.isNewer("3.1.0", "3.0.9"))
        assertTrue(VersionCompare.isNewer("4.0.0", "3.99.99"))
        assertFalse(VersionCompare.isNewer("3.9.9", "4.0.0"))
    }

    @Test
    fun `release outranks prerelease`() {
        assertTrue(VersionCompare.isNewer("3.0.0", "3.0.0-beta.1"))
        assertFalse(VersionCompare.isNewer("3.0.0-beta.1", "3.0.0"))
        assertTrue(VersionCompare.isNewer("3.0.0-beta.2", "3.0.0-beta.1"))
        // 数字标识低于字母标识
        assertTrue(VersionCompare.isNewer("3.0.0-beta", "3.0.0-1"))
    }

    @Test
    fun `missing segments default to zero`() {
        assertTrue(VersionCompare.isNewer("3.1", "3.0.9"))
        assertEquals(0, VersionCompare.compare("3.1", "3.1.0"))
    }

    @Test
    fun `unparsable versions never look newer`() {
        assertFalse(VersionCompare.isNewer("abc", "3.0.0"))
        assertFalse(VersionCompare.isNewer("3.0.0", "abc"))
        assertFalse(VersionCompare.isValid("abc"))
        assertTrue(VersionCompare.isValid("3.0.0"))
    }

    @Test
    fun `mirror url joins prefix and apk url`() {
        assertEquals(
            "https://ghfast.top/https://github.com/a/b.apk",
            UpdateChecker.mirrorDownloadUrl(listOf("https://ghfast.top/"), "https://github.com/a/b.apk"),
        )
        // 前缀没写结尾斜杠时补一个
        assertEquals(
            "https://ghfast.top/https://github.com/a/b.apk",
            UpdateChecker.mirrorDownloadUrl(listOf("https://ghfast.top"), "https://github.com/a/b.apk"),
        )
        // 没有前缀就直连
        assertEquals(
            "https://github.com/a/b.apk",
            UpdateChecker.mirrorDownloadUrl(emptyList(), "https://github.com/a/b.apk"),
        )
    }

    @Test
    fun `release notes markdown is flattened`() {
        val notes = UpdateChecker.summarizeNotes(
            "## 更新\n- 支持自定义音效\n- **修复** 崩溃\n\n\n\n见 [文档](https://example.com)",
        )
        assertFalse(notes.contains("##"))
        assertFalse(notes.contains("**"))
        assertTrue(notes.contains("• 支持自定义音效"))
        assertTrue(notes.contains("修复 崩溃"))
        assertTrue(notes.contains("见 文档"))
    }
}
