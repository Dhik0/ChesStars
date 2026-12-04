package com.brawldraft.assistant.data.engine

import com.brawldraft.assistant.data.model.Brawler
import com.brawldraft.assistant.data.model.BrawlerClass
import com.brawldraft.assistant.data.model.LocalizedNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 英雄搜索的归一化与别名回归测试。
 *
 * 锁住三件事：空格与标点不再导致零结果；三语名称互通；别名表按 key 生效。
 */
class BrawlerSearchTest {

    private fun brawler(
        id: Int,
        key: String,
        name: String,
        en: String = name,
        zhCN: String = name,
        zhTW: String = name,
    ) = Brawler(
        id = id,
        key = key,
        name = name,
        brawlerClass = BrawlerClass.DAMAGE,
        avatarAsset = null,
        names = LocalizedNames(en = en, zhCN = zhCN, zhTW = zhTW),
    )

    private val shelly = brawler(1, "shelly", "SHELLY", zhCN = "雪莉", zhTW = "雪莉")
    private val colt = brawler(2, "colt", "COLT", zhCN = "柯尔特", zhTW = "柯爾特")
    private val mrP = brawler(3, "mrp", "MR. P", zhCN = "P先生", zhTW = "Mr.P")
    private val rt = brawler(4, "rt", "R-T", zhCN = "RT", zhTW = "R—T")
    private val bit8 = brawler(5, "8bit", "8-BIT", zhCN = "8比特", zhTW = "比特8號")
    private val elPrimo = brawler(6, "elprimo", "EL PRIMO", zhCN = "普里莫", zhTW = "艾爾普里莫")
    private val starrNova = brawler(7, "starrnova", "STARR NOVA", zhCN = "斯塔诺娃", zhTW = "絲塔諾娃")

    @Test
    fun `normalize drops spaces and punctuation and lowercases`() {
        assertEquals("mrp", BrawlerSearch.normalize("MR. P"))
        assertEquals("8bit", BrawlerSearch.normalize(" 8-BIT "))
        assertEquals("rt", BrawlerSearch.normalize("R—T"))
        assertEquals("larrylawrie", BrawlerSearch.normalize("LARRY & LAWRIE"))
        assertEquals("雪莉", BrawlerSearch.normalize(" 雪莉 "))
    }

    @Test
    fun `blank or punctuation-only query matches everything`() {
        assertTrue(BrawlerSearch.matches(shelly, ""))
        assertTrue(BrawlerSearch.matches(shelly, "   "))
        assertTrue(BrawlerSearch.matches(shelly, ". -"))
        assertTrue(BrawlerSearch.matches(null, ""))
    }

    @Test
    fun `null brawler never matches a real query`() {
        assertFalse(BrawlerSearch.matches(null, "shelly"))
    }

    @Test
    fun `english query ignores case and surrounding spaces`() {
        assertTrue(BrawlerSearch.matches(shelly, "shelly"))
        assertTrue(BrawlerSearch.matches(shelly, "SHELLY"))
        assertTrue(BrawlerSearch.matches(shelly, " shelly "))
    }

    @Test
    fun `punctuation variants of the same name all hit`() {
        assertTrue(BrawlerSearch.matches(mrP, "mr p"))
        assertTrue(BrawlerSearch.matches(mrP, "mr. p"))
        assertTrue(BrawlerSearch.matches(mrP, "MRP"))
        assertTrue(BrawlerSearch.matches(rt, "rt"))
        assertTrue(BrawlerSearch.matches(rt, "R-T"))
        assertTrue(BrawlerSearch.matches(bit8, "8bit"))
        assertTrue(BrawlerSearch.matches(bit8, "8-bit"))
    }

    @Test
    fun `multi word names match with or without the space`() {
        assertTrue(BrawlerSearch.matches(elPrimo, "el primo"))
        assertTrue(BrawlerSearch.matches(elPrimo, "elprimo"))
        assertTrue(BrawlerSearch.matches(elPrimo, "primo"))
    }

    @Test
    fun `all three localized names participate regardless of ui language`() {
        assertTrue(BrawlerSearch.matches(shelly, "雪莉"))
        assertTrue(BrawlerSearch.matches(colt, "柯尔特"))
        assertTrue(BrawlerSearch.matches(colt, "柯爾特"))
        assertTrue(BrawlerSearch.matches(bit8, "比特8號"))
    }

    @Test
    fun `traditional names fold to simplified`() {
        assertEquals("丝塔诺娃", BrawlerSearch.normalize("絲塔諾娃"))
        assertEquals("比特8号", BrawlerSearch.normalize("比特8號"))
        assertTrue(BrawlerSearch.matches(starrNova, "丝塔诺娃"))
        assertTrue(BrawlerSearch.matches(starrNova, "斯塔诺娃"))
        assertTrue(BrawlerSearch.matches(starrNova, "絲塔諾娃"))
        assertTrue(BrawlerSearch.matches(bit8, "比特8号"))
        assertTrue(BrawlerSearch.matches(colt, "柯尔特"))
    }

    @Test
    fun `alias text parses official name and aliases`() {
        val map = BrawlerSearch.parseAliases(
            """
            # 注释行
            雪莉 雪梨 谢莉

            柯尔特
            柯尔特 柯尔
            """.trimIndent(),
        )
        assertEquals(listOf("雪梨", "谢莉"), map["雪莉"])
        assertEquals(listOf("柯尔"), map["柯尔特"])
        assertEquals(2, map.size)
    }

    @Test
    fun `alias text accepts full width spaces`() {
        val map = BrawlerSearch.parseAliases("雪莉\u3000雪梨\u3000谢莉")
        assertEquals(listOf("雪梨", "谢莉"), map["雪莉"])
    }

    @Test
    fun `aliases resolve through official simplified name`() {
        val aliases = BrawlerSearch.parseAliases("雪莉 雪梨")
        assertTrue(BrawlerSearch.matches(shelly, "雪梨", aliases))
        assertFalse(BrawlerSearch.matches(colt, "雪梨", aliases))
    }

    @Test
    fun `unrelated query misses`() {
        assertFalse(BrawlerSearch.matches(shelly, "zzz"))
        assertFalse(BrawlerSearch.matches(colt, "雪莉"))
    }

    @Test
    fun `user aliases are matched alongside built in names`() {
        val custom = listOf("雪梨", "小谢")
        assertTrue(BrawlerSearch.matches(shelly, "雪梨", custom))
        assertTrue(BrawlerSearch.matches(shelly, "小谢", custom))
        // 归一化同样生效：大小写、空格、标点都不影响
        assertTrue(BrawlerSearch.matches(shelly, " XIAO XIE ", listOf("xiao xie")))
        // 别名只属于该英雄：柯尔特没加这条别名就查不到
        assertFalse(BrawlerSearch.matches(colt, "雪梨", emptyList()))
        // 没有别名时退回内置名称匹配（「雪梨」是内置俗称，不在这一条里断言）
        assertTrue(BrawlerSearch.matches(shelly, "雪莉", emptyList()))
        assertFalse(BrawlerSearch.matches(shelly, "小谢", emptyList()))
    }
}
