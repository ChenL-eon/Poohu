package com.poohu.app.ui.util

import java.util.Locale

/** 把 10240 格式化成 "1万"，1024 保持 "1024"。 */
fun formatCount(count: Int): String = when {
    count >= 100_000_000 -> trimZero(count / 100_000_000f) + "亿"
    count >= 10_000 -> trimZero(count / 10_000f) + "万"
    else -> count.toString()
}

private fun trimZero(value: Float): String =
    String.format(Locale.US, "%.1f", value).removeSuffix(".0")

/** 把字节数格式化成 "0 B" / "12.3 KB" / "1.2 MB" / "1.05 GB"。 */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}