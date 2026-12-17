package com.poohu.app.data.update

/** 一次检查更新得到的新版本信息（来自 GitHub Releases）。 */
data class AppUpdate(
    /** 去掉 "v" 前缀后的版本号，例如 "0.0.2-preview" */
    val version: String,
    /** Release 标题 */
    val title: String,
    /** Release 更新说明（Markdown 原文） */
    val notes: String,
    /** Release 页面地址 */
    val releaseUrl: String,
    /** 可直接下载的 APK 地址，没有上传 APK 时为 null */
    val apkUrl: String?,
)

/**
 * 版本号比较器：a 比 b 新返回正数，相同返回 0，更旧返回负数。
 * 规则：先逐段比较主版本号（数字），主版本相同则正式版 > 预发布版，都是预发布版时按后缀字典序比较。
 */
object VersionComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        val (aMain, aPre) = split(a)
        val (bMain, bPre) = split(b)
        val length = maxOf(aMain.size, bMain.size)
        for (i in 0 until length) {
            val x = aMain.getOrElse(i) { 0 }
            val y = bMain.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        if (aPre.isEmpty() && bPre.isEmpty()) return 0
        if (aPre.isEmpty()) return 1
        if (bPre.isEmpty()) return -1
        return aPre.compareTo(bPre)
    }

    /** 把 "v0.0.2-preview" 拆成 ([0, 0, 2], "preview")。 */
    private fun split(version: String): Pair<List<Int>, String> {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        val dash = cleaned.indexOf('-')
        val mainPart = if (dash >= 0) cleaned.substring(0, dash) else cleaned
        val prePart = if (dash >= 0) cleaned.substring(dash + 1) else ""
        val numbers = mainPart.split('.').map { it.toIntOrNull() ?: 0 }
        return numbers to prePart
    }
}