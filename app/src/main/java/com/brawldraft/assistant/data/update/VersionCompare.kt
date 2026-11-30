package com.brawldraft.assistant.data.update

/**
 * 语义化版本（SemVer 2.0）解析与比较。
 *
 * 只做更新检测需要的那部分：三段数字 + 预发布标识。刻意不引第三方依赖——
 * 这点逻辑自己写清楚比多一个包更可控，也方便单测。
 */
object VersionCompare {

    private val SEMVER = Regex(
        "^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$",
    )

    /** 去掉 `refs/tags/`、`v` / `V` 前缀与首尾空白（GitHub tag 常见 `v1.1.0`）。 */
    fun normalize(tag: String): String = tag
        .trim()
        .replace(Regex("^refs/tags/", RegexOption.IGNORE_CASE), "")
        .replace(Regex("^[vV]"), "")
        .trim()

    /** 一个预发布标识段：纯数字按数值比，其余按字典序比，数字永远低于字母。 */
    private data class PrePart(
        val number: Int?,
        val text: String,
    ) : Comparable<PrePart> {
        override fun compareTo(other: PrePart): Int {
            if (number != null && other.number != null) return number.compareTo(other.number)
            if (number != null) return -1
            if (other.number != null) return 1
            return text.compareTo(other.text)
        }
    }

    /** 解析后的三段数字 + 预发布标识；解析不了返回 null。 */
    private data class Semver(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val pre: List<PrePart>,
    )

    private fun parse(input: String): Semver? {
        val match = SEMVER.find(normalize(input)) ?: return null
        val (major, minor, patch, pre) = match.destructured
        val preParts: List<PrePart> = if (pre.isEmpty()) {
            emptyList()
        } else {
            pre.split('.').map { segment ->
                PrePart(number = segment.toIntOrNull(), text = segment)
            }
        }
        return Semver(
            major = major.toInt(),
            minor = minor.toIntOrNull() ?: 0,
            patch = patch.toIntOrNull() ?: 0,
            pre = preParts,
        )
    }

    fun isValid(version: String): Boolean = parse(version) != null

    /**
     * 比较两个版本：`a > b` 返回 1，`a < b` 返回 -1，相等或无法解析返回 0。
     *
     * 预发布标识的优先级规则与 SemVer 一致：正式版 > 预发布版；数字标识低于字母标识。
     */
    fun compare(a: String, b: String): Int {
        val left = parse(a) ?: return 0
        val right = parse(b) ?: return 0

        if (left.major != right.major) return if (left.major < right.major) -1 else 1
        if (left.minor != right.minor) return if (left.minor < right.minor) -1 else 1
        if (left.patch != right.patch) return if (left.patch < right.patch) -1 else 1
        return comparePre(left.pre, right.pre)
    }

    private fun comparePre(a: List<PrePart>, b: List<PrePart>): Int {
        // 没有预发布标识 = 正式版，优先级高于任何预发布版本
        if (a.isEmpty() && b.isEmpty()) return 0
        if (a.isEmpty()) return 1
        if (b.isEmpty()) return -1

        val length = maxOf(a.size, b.size)
        for (index in 0 until length) {
            val x = a.getOrNull(index) ?: return -1
            val y = b.getOrNull(index) ?: return 1
            val cmp = x.compareTo(y)
            if (cmp != 0) return if (cmp < 0) -1 else 1
        }
        return 0
    }

    /** [candidate] 是否比 [current] 更新。 */
    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}
