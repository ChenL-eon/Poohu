package com.poohu.app.ui.util

import android.content.Context

/** 读取应用 versionName，失败时返回 "未知"。 */
fun Context.appVersionName(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull().orEmpty().ifEmpty { "未知" }