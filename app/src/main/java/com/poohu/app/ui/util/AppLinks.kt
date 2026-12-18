package com.poohu.app.ui.util

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

/** 应用相关的对外链接，统一放这里避免各处硬编码。 */
object AppLinks {
    const val REPOSITORY_URL = "https://github.com/ChenL-eon/Poohu"
    const val RELEASES_URL = "https://github.com/ChenL-eon/Poohu/releases"
    const val LICENSE_URL = "https://github.com/ChenL-eon/Poohu/blob/main/LICENSE"
    const val MIAPOU_URL = "https://github.com/KiritoXDone/Miaopu"
}

/** 用系统浏览器打开外部链接；设备上没有可用浏览器时退回 Toast 显示地址。 */
fun Context.openExternalUrl(url: String) {
    val intent = Intent(Intent.ACTION_VIEW, url.toUri())
    runCatching { startActivity(intent) }.onFailure {
        Toast.makeText(this, url, Toast.LENGTH_LONG).show()
    }
}