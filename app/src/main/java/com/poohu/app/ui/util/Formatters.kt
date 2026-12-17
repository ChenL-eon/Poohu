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