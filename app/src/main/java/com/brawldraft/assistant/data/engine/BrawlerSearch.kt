package com.brawldraft.assistant.data.engine

import com.brawldraft.assistant.data.model.Brawler

/**
 * 英雄池关键词搜索。
 *
 * 匹配方式：查询串与英雄的 key、三语名称、俗称各自归一化后做子串包含。
 * 归一化 = 转小写 + 只保留字母与数字（丢弃空格、点、连字符、`&`、破折号等）
 * + 繁体字折成简体。
 *
 * 因此 `MR. P` / `mr p` / `mrp` 等价，`R—T`（繁体名里的长破折号）与 `rt` 等价，
 * 首尾空格不再导致零结果；`絲塔諾娃` 与 `丝塔诺娃` 等价（前者是 `brawlers.json`
 * 里的官方繁体名，后者是它的简体写法）。
 *
 * 三语名称**全部参与**匹配，不再跟随界面语言：简体界面下输入繁体名、英文界面下
 * 输入中文名都能命中。代价是每个英雄多两次字符串比对（全池 100 余个英雄，可忽略）。
 */
object BrawlerSearch {

    /* ---------------- 归一化 ---------------- */

    /**
     * 名称表里出现过的繁体字 → 简体字，两张表按下标一一对应。
     *
     * 只覆盖 `brawlers.json` 的 `names.zhTW` 实际用到的 45 组字，用来把官方繁体名
     * 折成简体，让 `丝塔诺娃`（官方繁体名 `絲塔諾娃` 的简体写法）这类输入能命中。
     * 新增英雄若带来新的繁体字，在这里补一对即可；缺字只会少一种写法，不会误命中。
     */
    private const val TRADITIONAL = "亞倫傑兒凱嗶奧寶彈愛憲樂歐溫漢潔烏爾獵異範納絲羅茲蓋蘭蘿號諾謎謝貝賢賴載達風駛騰魯鴉鷹麥電"
    private const val SIMPLIFIED = "亚伦杰儿凯哔奥宝弹爱宪乐欧温汉洁乌尔猎异范纳丝罗兹盖兰萝号诺谜谢贝贤赖载达风驶腾鲁鸦鹰麦电"

    private val TRAD_TO_SIMP: Map<Char, Char> = TRADITIONAL.zip(SIMPLIFIED).toMap()

    /** 俗称表的分隔符：半角空白 + 全角空格。 */
    private val WHITESPACE = Regex("[\\s\\u3000]+")

    init {
        // 两张表必须一一对应，长度错位会让折叠结果整体串位
        check(TRADITIONAL.length == SIMPLIFIED.length) {
            "繁简对照表长度不一致：${TRADITIONAL.length} vs ${SIMPLIFIED.length}"
        }
    }

    /** 归一化：转小写、只保留字母与数字、繁体折简体。 */
    fun normalize(raw: String): String {
        val out = StringBuilder(raw.length)
        for (ch in raw) {
            if (!ch.isLetterOrDigit()) continue
            val lower = ch.lowercaseChar()
            out.append(TRAD_TO_SIMP[lower] ?: lower)
        }
        return out.toString()
    }

    /* ---------------- 俗称表 ---------------- */

    /**
     * 俗称表，一行一个英雄：`官方简体名 别名 别名 …`，用空格分隔。
     *
     * 中文输入法下直接写即可，不需要引号、逗号；行首 `#` 是注释。
     * 行首的名字必须与 `brawlers.json` 的 `names.zhCN` 完全一致，写错只会静默失效。
     * 只写了名字、没跟别名的行会被忽略，所以下面这份 109 行清单可以直接当模板用——
     * 在名字后面补别名即可，不用管顺序，也不用管哪一行还没填。
     *
     * 现在每个英雄都带一条无声调全拼（`雪莉 xueli`）和一条首字母缩写（`雪莉 xueli xl`）。
     * 因为匹配是子串包含，全拼本身的前缀不用单独写：`keerte` 已经能命中 `keer`、`ke`；
     * 首字母缩写不是全拼的子串，所以要单独列一条。首字母只有 1 个字或已包含在全拼里
     * （如 `公牛 gongniu` 的 `gn`）时省略，输入时靠子串照样能命中。
     *
     * 不要写 `$`，Kotlin 字符串插值会把它当变量。
     */
    private val ALIASES_RAW = """        # 格式：官方简体名 全拼 首字母 …（空格分隔，# 开头是注释）
        雪莉 xueli xl 雪梨
        柯尔特 keerte ket
        公牛 gongniu
        布洛克 buluoke blk 猴子
        瑞科 ruike rk
        斯派克 sipaike spk 仙人掌
        巴利 bali bl
        杰西 jiexi jx
        妮塔 nita nt
        爆破麦克 baopomaike bpmk
        普里莫 pulimo plm 牢大 man
        莫提斯 motisi mts 铲子
        黑鸦 heiya hy
        波可 boke bk
        阿博 abo bo 
        佩佩 peipei pp
        帕姆 pamu pm
        塔拉 tala tl
        达里尔 dalier dle 筒子
        潘妮 panni pn
        弗兰克 fulanke flk
        吉恩 jien je
        迪克 dike dk
        里昂 liang la
        罗莎 luosha ls
        卡尔 kaer ke
        比比 bibi bb
        8比特 8bite 8bt 巴比特 八比特
        沙迪 shadi sd
        贝亚 beiya by
        艾魅 aimei am 暧昧 爱美
        P先生 pxiansheng pxs p 企鹅 qq
        麦克斯 maikesi mks max
        雅琪 yaqi yq
        格尔 geer
        纳尼 nani nn
        芽芽 yaya yy
        瑟奇 seqi sq
        科莱特 kelaite klt 柯莱特
        琥珀 hupo hp
        小罗 xiaoluo xl luo 罗
        拜伦 bailun bl
        埃德加 aidejia adj 506 围巾
        拉夫 lafu lf
        斯图 situ st
        贝尔 beier
        史魁克 shikuike skk 口水
        格罗姆 geluomu glm
        巴兹 bazi bz
        格里夫 gelifu glf
        阿拾 ashi
        梅格 meige mg
        萝拉 luola ll
        阿方 afang 方
        伊芙 yifu yf
        珍妮特 zhennite znt
        邦妮 bangni bn
        奥蒂斯 aodisi ads 奥提斯 aotisi
        山姆 shanmu sm
        格斯 gesi gs gus
        巴斯特 basite bst
        切斯特 qiesite qst
        戈雷 gelei gl
        曼迪 mandi md
        RT
        薇洛 weiluo wl
        麦茜 mx maixi
        汉克 hanke hk
        科迪琉斯 kediliusi kdls 蘑菇
        道格 daoge dg 格调 刀哥
        珀尔 poer pe
        查克 chake ck otto
        查理 chali cl
        米科 mike mk 猴子
        凯特 kaite kt 键帽
        拉里和劳里 lalihelaoli llhll
        麦乐迪 mailedi mld
        安吉洛 anjiluo ajl
        德拉科 delake dlk
        莉莉 lili ll
        拜瑞 bairui br
        克兰西 kelanxi klx
        钻地阿萌 zuandiameng zdam ameng
        健次 jianci jc
        谢德 xiede xd
        珠珠 zhuzhu zz
        谜宝 mibao mb
        奥利 aoli al
        露米 lumi lm
        芬克斯 fenkesi fks
        载勇 zaiyong zy
        风姬 fengji fj
        鳄梨 eli
        桩 zhuang 滚木
        米娜 mina mn
        兹奇 ziqi zq
        皮尔斯 piersi pes
        琪琪 qiqi qq
        格鲁伊 geluyi gly 格鲁伯特 gelubote
        西里乌斯 xiliwusi xlws
        娜吉亚 najiya njy
        达米安 damian dma
        斯塔诺娃 sitanuowa stnw
        博尔特 boerte bet
        阿宪 axian
        温蒂 wendi wd
        科斯莫 kesimo ksm
        文斯 wensi ws
        雷电蛙 leidianwa ldw
    """.trimIndent()

    /** 官方简体名（已归一化）→ 别名列表。只有写了别名的行才会进来。 */
    private val ALIASES: Map<String, List<String>> = parseAliases(ALIASES_RAW)

    /** 把 [ALIASES_RAW] 那样的文本解析成 `归一化官方名 → 别名`。 */
    internal fun parseAliases(raw: String): Map<String, List<String>> =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val tokens = line.split(WHITESPACE).filter { it.isNotEmpty() }
                val head = tokens.firstOrNull() ?: return@mapNotNull null
                val aliases = tokens.drop(1)
                // 只写了官方名、没跟别名的行视为占位，不产生条目
                if (aliases.isEmpty()) null else normalize(head) to aliases
            }
            .toMap()

    /* ---------------- 匹配 ---------------- */

    /**
     * 查询是否命中该英雄。
     *
     * 归一化后为空的查询（空串、纯空格、纯标点）视为不过滤，全部命中；
     * [brawler] 为空（配置缺该 id）时不命中。
     */
    fun matches(brawler: Brawler?, rawQuery: String): Boolean =
        matches(brawler, rawQuery, customAliases = emptyList())

    /**
     * 同上，但额外匹配用户在「自定义别名」里给该英雄加的别名。
     *
     * [customAliases] 只传**这一个英雄**的别名列表（调用方按英雄 ID 从
     * `CustomAliasRepository` 的快照里取），不在这里做全表遍历。
     */
    fun matches(
        brawler: Brawler?,
        rawQuery: String,
        customAliases: Collection<String>,
    ): Boolean = matchesInternal(brawler, rawQuery, ALIASES, customAliases)

    /** [matches] 的测试入口：允许传入自定义俗称表，验证「官方简体名 → 别名」这条链路。 */
    internal fun matches(
        brawler: Brawler?,
        rawQuery: String,
        aliases: Map<String, List<String>>,
    ): Boolean = matchesInternal(brawler, rawQuery, aliases, emptyList())

    private fun matchesInternal(
        brawler: Brawler?,
        rawQuery: String,
        aliases: Map<String, List<String>>,
        customAliases: Collection<String>,
    ): Boolean {
        val query = normalize(rawQuery)
        if (query.isEmpty()) return true
        if (brawler == null) return false
        return hit(brawler.key, query) ||
            hit(brawler.name, query) ||
            hit(brawler.names.en, query) ||
            hit(brawler.names.zhCN, query) ||
            hit(brawler.names.zhTW, query) ||
            aliases[normalize(brawler.names.zhCN)].orEmpty().any { hit(it, query) } ||
            customAliases.any { hit(it, query) }
    }

    private fun hit(haystack: String, normalizedQuery: String): Boolean =
        normalize(haystack).contains(normalizedQuery)
}
