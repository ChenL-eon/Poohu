// 根构建脚本：只声明插件版本，不写业务依赖
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}