// 顶层构建文件。
// AGP 9 起内置 Kotlin 支持，不再应用 org.jetbrains.kotlin.android；
// 此处声明的 Kotlin 编译器插件版本会把内置的 Kotlin Gradle 插件对齐到同一版本。
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
